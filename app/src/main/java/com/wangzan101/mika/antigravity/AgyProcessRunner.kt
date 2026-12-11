package com.wangzan101.mika.antigravity

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.Usage
import com.wangzan101.mika.core.model.antigravity.AgyCapacityWatcher
import com.wangzan101.mika.core.model.antigravity.AgyErrorClassifier
import com.wangzan101.mika.core.model.antigravity.AgyMcpBinding
import com.wangzan101.mika.core.model.antigravity.AgyRunner
import com.wangzan101.mika.core.model.antigravity.AgyStreamEvent
import com.wangzan101.mika.core.model.antigravity.AgyStreamParser
import com.wangzan101.mika.core.model.antigravity.AgyTurnRequest
import com.wangzan101.mika.core.model.antigravity.AgyTurnResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * Executes one turn of the official Antigravity CLI (`agy`) inside Mika's bundled Alpine Linux
 * sandbox. Each chat/task session runs under its own isolated `HOME` (`/root/.mika-agy/<key>`)
 * with only its authorized Mika loopback MCP endpoint in `mcp_config.json`, while keeping the
 * shared Google OAuth token synchronized cleanly.
 */
class AgyProcessRunner(private val app: MikaApp) : AgyRunner {
    private val dirs by lazy { SandboxDirs(app) }
    private val sandbox by lazy { AndroidSandbox(app, SandboxState.get(app)) }

    private val paceMutex = Mutex()
    @Volatile private var lastLaunchAtMs = 0L

    override suspend fun runTurn(
        request: AgyTurnRequest,
        onTextDelta: (String) -> Unit,
        onToolStep: (AgyStreamEvent.ToolStep) -> Unit,
    ): AgyTurnResult {
        paceLaunch()

        val accountId = request.accountId.ifBlank { AgyPaths.DEFAULT_ACCOUNT_ID }
        if (!AgyPaths.isBinaryInstalled(dirs) || !AgyPaths.hasOAuthToken(dirs, accountId)) {
            throw ModelError.SignInExpired("Google Antigravity")
        }

        val scopedKey = if (accountId == AgyPaths.DEFAULT_ACCOUNT_ID) request.sessionKey else "$accountId-${request.sessionKey}"
        val sessionHomeHost = AgyPaths.hostSessionDir(dirs, scopedKey)
        val sessionHomeSandbox = AgyPaths.sandboxSessionDir(scopedKey)
        val sharedTokenHost = AgyPaths.hostToken(dirs, accountId)
        val sessionTokenHost = File(sessionHomeHost, ".gemini/antigravity-cli/antigravity-oauth-token")
        val logFileHost = File(sessionHomeHost, "agy-run.log")
        val promptFileHost = File(sessionHomeHost, "prompt.txt")

        withContext(Dispatchers.IO) {
            prepareSessionHome(sessionHomeHost, sessionHomeSandbox, sharedTokenHost, sessionTokenHost, request, promptFileHost, logFileHost)
        }

        val scriptCmd = buildShellCommand(sessionHomeSandbox, accountId, request)
        val process = sandbox.openProcess(
            workspace = "agy-${AgyPaths.safeSessionKey(scopedKey)}",
            argv = listOf("/bin/sh", "-c", scriptCmd),
            cwd = null,
            environment = emptyMap(),
        )

        var resolvedConvId = request.conversationId
        var finalUsage: Usage? = null
        var resultSuccess: Boolean? = null
        var resultError: String? = null
        var deniedActions: List<String> = emptyList()
        val capacityModel = AtomicReference<String?>(null)

        val stepTexts = LinkedHashMap<Int, StringBuilder>()
        val stderrBuf = StringBuilder()

        val stderrThread = thread(isDaemon = true, name = "agy-stderr") {
            runCatching {
                BufferedReader(InputStreamReader(process.stderr, Charsets.UTF_8)).use { r ->
                    while (true) {
                        val line = r.readLine() ?: break
                        if (stderrBuf.length < 4096) stderrBuf.appendLine(line)
                    }
                }
            }
        }

        return try {
            coroutineScope {
                // Watch `agy-run.log` for HTTP 503 capacity messages so we fail fast instead of stalling minutes.
                val logWatchJob = launch(Dispatchers.IO) {
                    var offset = 0L
                    while (isActive) {
                        if (logFileHost.isFile && logFileHost.length() > offset) {
                            runCatching {
                                logFileHost.inputStream().use { ins ->
                                    ins.skip(offset)
                                    val bytes = ins.readBytes()
                                    offset += bytes.size
                                    val chunk = String(bytes, Charsets.UTF_8)
                                    for (line in chunk.lineSequence()) {
                                        AgyCapacityWatcher.extractCapacityModel(line)?.let { m ->
                                            capacityModel.set(m)
                                            process.close()
                                            return@launch
                                        }
                                    }
                                }
                            }
                        }
                        delay(300)
                    }
                }

                try {
                    runInterruptible(Dispatchers.IO) {
                        process.stdin.close()
                        BufferedReader(InputStreamReader(process.stdout, Charsets.UTF_8)).use { reader ->
                            while (true) {
                                val line = reader.readLine() ?: break
                                when (val ev = AgyStreamParser.parseLine(line)) {
                                    is AgyStreamEvent.Init -> {
                                        resolvedConvId = ev.conversationId
                                    }
                                    is AgyStreamEvent.TextDelta -> {
                                        if (ev.textDelta.isNotEmpty()) {
                                            val sb = stepTexts.getOrPut(ev.stepIndex) { StringBuilder() }
                                            sb.append(ev.textDelta)
                                            onTextDelta(combineStepTexts(stepTexts))
                                        }
                                    }
                                    is AgyStreamEvent.ToolStep -> {
                                        onToolStep(ev)
                                    }
                                    is AgyStreamEvent.Result -> {
                                        resultSuccess = ev.success
                                        resultError = ev.error
                                        deniedActions = ev.deniedActions
                                        ev.usage?.let { finalUsage = it }
                                    }
                                    null -> Unit
                                }
                            }
                        }
                    }
                } finally {
                    logWatchJob.cancel()
                }
            }

            val exitCode = withContext(Dispatchers.IO) {
                runCatching { stderrThread.join(1_500) }
                process.awaitExit(5_000L) ?: -1
            }

            val finalText = combineStepTexts(stepTexts).trim()
            val capModel = capacityModel.get()
            if (capModel != null || resultSuccess == false || (exitCode != 0 && finalText.isEmpty())) {
                throw AgyErrorClassifier.classify(exitCode, stderrBuf.toString(), resultError, capModel)
            }

            AgyTurnResult(
                conversationId = resolvedConvId,
                text = finalText,
                usage = finalUsage,
                deniedActions = deniedActions,
            )
        } catch (e: CancellationException) {
            throw e
        } finally {
            runCatching { process.close() }
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { syncTokenBack(sharedTokenHost, sessionTokenHost) }
                runCatching { promptFileHost.delete() }
            }
        }
    }

    private suspend fun paceLaunch() {
        paceMutex.withLock {
            val now = System.currentTimeMillis()
            val wait = MIN_PACE_MS - (now - lastLaunchAtMs)
            if (wait > 0) delay(wait)
            lastLaunchAtMs = System.currentTimeMillis()
        }
    }

    private fun prepareSessionHome(
        sessionHomeHost: File,
        sessionHomeSandbox: String,
        sharedTokenHost: File,
        sessionTokenHost: File,
        request: AgyTurnRequest,
        promptFileHost: File,
        logFileHost: File,
    ) {
        val geminiConfig = File(sessionHomeHost, ".gemini/config").apply { mkdirs() }
        val agyCliDir = File(sessionHomeHost, ".gemini/antigravity-cli").apply { mkdirs() }
        val brainDir = File(agyCliDir, "brain")
        if (java.nio.file.Files.isSymbolicLink(brainDir.toPath())) brainDir.delete()
        brainDir.mkdirs()

        syncTokenIn(sharedTokenHost, sessionTokenHost)

        File(geminiConfig, "mcp_config.json").writeText(buildMcpConfigJson(request.mcp))
        File(agyCliDir, "settings.json").writeText(buildSettingsJson(request.mcp, sessionHomeSandbox))
        promptFileHost.writeText(request.prompt)
        logFileHost.writeText("")
    }

    private fun syncTokenIn(sharedToken: File, sessionToken: File) {
        if (!sharedToken.isFile) return
        if (!sessionToken.exists() || sharedToken.lastModified() >= sessionToken.lastModified()) {
            sharedToken.copyTo(sessionToken, overwrite = true)
        }
    }

    private fun syncTokenBack(sharedToken: File, sessionToken: File) {
        if (!sessionToken.isFile || sessionToken.length() < 10L) return
        if (!sharedToken.exists() || sessionToken.lastModified() > sharedToken.lastModified()) {
            sharedToken.parentFile?.mkdirs()
            sessionToken.copyTo(sharedToken, overwrite = true)
        }
    }

    private fun buildMcpConfigJson(mcp: AgyMcpBinding?): String = buildJsonObject {
        putJsonObject("mcpServers") {
            if (mcp != null) {
                putJsonObject("mika") {
                    put("url", mcp.url)
                    putJsonObject("headers") {
                        put("Authorization", "Bearer ${mcp.bearerToken}")
                    }
                    put("timeoutSeconds", 600)
                }
            }
        }
    }.toString()

    private fun buildSettingsJson(mcp: AgyMcpBinding?, sandboxHome: String): String = buildJsonObject {
        putJsonObject("permissions") {
            put(
                "allow",
                buildJsonArray {
                    mcp?.toolNames?.forEach { name ->
                        add(kotlinx.serialization.json.JsonPrimitive("mcp(mika/$name)"))
                    }
                    add(kotlinx.serialization.json.JsonPrimitive("read_file($sandboxHome/.gemini/antigravity-cli/brain)"))
                    add(kotlinx.serialization.json.JsonPrimitive("read_file($sandboxHome/.gemini/antigravity-cli/mcp)"))
                },
            )
        }
    }.toString()

    private fun buildShellCommand(sandboxHome: String, accountId: String, request: AgyTurnRequest): String {
        val convArg = request.conversationId?.takeIf { it.isNotBlank() }?.let { " --conversation ${shellQuote(it)}" }.orEmpty()
        val effortArg = request.reasoningEffort?.takeIf { it.isNotBlank() }?.let { " --effort ${shellQuote(it)}" }.orEmpty()
        val modelArg = if (request.modelId.isNotBlank()) " --model ${shellQuote(request.modelId)}" else ""
        val quotedHome = shellQuote(sandboxHome)
        val quotedAccountCli = shellQuote("${AgyPaths.sandboxAccountHome(accountId)}/.gemini/antigravity-cli")
        return """
            H=$quotedHome
            G=$quotedAccountCli
            for f in "${'$'}G"/*; do
              [ -e "${'$'}f" ] || continue
              base="${'$'}{f##*/}"
              case "${'$'}base" in settings.json|brain|antigravity-oauth-token) continue ;; esac
              ln -sfn "${'$'}f" "${'$'}H/.gemini/antigravity-cli/${'$'}base"
            done
            export HOME="${'$'}H" PATH="${AgyPaths.SANDBOX_PATH}"
            PROMPT="${'$'}(cat "${'$'}H/prompt.txt")"
            exec ${AgyPaths.SANDBOX_BIN} -p "${'$'}PROMPT" --output-format stream-json --log-file "${'$'}H/agy-run.log"$convArg$modelArg$effortArg
        """.trimIndent()
    }

    private fun combineStepTexts(stepTexts: Map<Int, StringBuilder>): String =
        stepTexts.values.map { it.toString().trim() }.filter { it.isNotEmpty() }.joinToString("\n\n")

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    companion object {
        private const val MIN_PACE_MS = 1_500L
    }
}
