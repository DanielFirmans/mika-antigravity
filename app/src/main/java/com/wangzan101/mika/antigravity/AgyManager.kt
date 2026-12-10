package com.wangzan101.mika.antigravity

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.cap.sandbox.SandboxProcess
import com.wangzan101.mika.core.cap.sandbox.SandboxStatus
import com.wangzan101.mika.core.model.ListFailure
import com.wangzan101.mika.core.model.ListedModel
import com.wangzan101.mika.core.model.ModelListResult
import com.wangzan101.mika.core.model.antigravity.AgyErrorClassifier
import com.wangzan101.mika.core.model.antigravity.AgyModelsParser
import com.wangzan101.mika.core.model.antigravity.AgyQuotaInfo
import com.wangzan101.mika.core.model.antigravity.AgyQuotaParser
import com.wangzan101.mika.diag.MikaLog
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.SignInTarget
import com.wangzan101.mika.settings.connectAntigravity
import com.wangzan101.mika.settings.disconnectAntigravity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.concurrent.thread

sealed interface AgyAuthPhase {
    data object SignedOut : AgyAuthPhase
    data class Preparing(val step: String) : AgyAuthPhase
    data class WaitingForCode(val authUrl: String) : AgyAuthPhase
    data object SubmittingCode : AgyAuthPhase
    data object SignedIn : AgyAuthPhase
}

data class AgyUiState(
    val binaryInstalled: Boolean = false,
    val signedIn: Boolean = false,
    val phase: AgyAuthPhase = AgyAuthPhase.SignedOut,
    val cliVersion: String? = null,
    val models: List<ListedModel> = emptyList(),
    val quota: AgyQuotaInfo? = null,
    val quotaLoading: Boolean = false,
    val refreshingModels: Boolean = false,
    val error: String? = null,
)

/**
 * Manages the lifecycle, Alpine dependency provisioning, official Google OAuth sign-in,
 * model listing, and on-demand quota inspection for the official `agy` CLI inside Mika's sandbox.
 */
class AgyManager(private val app: MikaApp) {
    private val dirs by lazy { SandboxDirs(app) }
    private val sandbox by lazy { AndroidSandbox(app, SandboxState.get(app)) }

    private val _state = MutableStateFlow(AgyUiState())
    val state: StateFlow<AgyUiState> = _state.asStateFlow()

    @Volatile private var loginProcess: SandboxProcess? = null
    @Volatile private var submittedCodeSignal: CompletableDeferred<Unit>? = null

    fun isSignedInFast(): Boolean = AgyPaths.isBinaryInstalled(dirs) && AgyPaths.hasOAuthToken(dirs)

    fun refreshLocalStatus() {
        val installed = AgyPaths.isBinaryInstalled(dirs)
        val signed = installed && AgyPaths.hasOAuthToken(dirs)
        _state.update { cur ->
            val phase = when {
                cur.phase is AgyAuthPhase.Preparing || cur.phase is AgyAuthPhase.WaitingForCode || cur.phase is AgyAuthPhase.SubmittingCode -> cur.phase
                signed -> AgyAuthPhase.SignedIn
                else -> AgyAuthPhase.SignedOut
            }
            cur.copy(binaryInstalled = installed, signedIn = signed, phase = phase)
        }
    }

    /**
     * Ensures Alpine Linux runtime, required helper packages, and the official `agy` CLI binary
     * are installed inside Mika's sandbox. Safe to call repeatedly; already-installed steps are fast.
     */
    suspend fun ensureInstalled(onStep: (String) -> Unit = {}) {
        withContext(Dispatchers.IO) {
            val sbState = SandboxState.get(app)
            if (!sbState.networkAllowed) {
                sbState.networkAllowed = true
            }
            onStep(tr(R.string.agy_step_sandbox))
            val ready = sandbox.awaitReady(120_000L)
            when (ready) {
                is SandboxStatus.Unsupported -> error(tr(R.string.agy_error_unsupported))
                is SandboxStatus.Broken -> error(ready.reason)
                is SandboxStatus.Ready -> Unit
                else -> error(tr(R.string.agy_error_sandbox_timeout))
            }

            onStep(tr(R.string.agy_step_packages))
            val checkDeps = sandbox.run(
                workspace = AUTH_WORKSPACE,
                argv = listOf(
                    "/bin/sh", "-c",
                    "for c in bash curl grep ps script; do command -v \$c >/dev/null 2>&1 || exit 1; done",
                ),
                cwd = null,
                timeoutMs = 20_000L,
                onProgress = {},
            )
            if (checkDeps.exitCode != 0) {
                val apk = sandbox.run(
                    workspace = AUTH_WORKSPACE,
                    argv = listOf(
                        "/bin/sh", "-c",
                        "apk update >/dev/null 2>&1; apk add --no-cache bash curl ca-certificates ripgrep procps coreutils findutils util-linux-misc",
                    ),
                    cwd = null,
                    timeoutMs = 120_000L,
                    onProgress = {},
                )
                if (apk.exitCode != 0) {
                    error(tr(R.string.agy_error_packages, apk.output.takeLast(300)))
                }
            }

            if (!AgyPaths.isBinaryInstalled(dirs)) {
                onStep(tr(R.string.agy_step_cli))
                val install = sandbox.run(
                    workspace = AUTH_WORKSPACE,
                    argv = listOf(
                        "/bin/sh", "-c",
                        "export HOME=/root PATH=${AgyPaths.SANDBOX_PATH}; mkdir -p /root/.local/bin && curl -fsSL ${AgyPaths.INSTALLER_URL} | bash",
                    ),
                    cwd = null,
                    timeoutMs = 240_000L,
                    onProgress = {},
                )
                if (install.exitCode != 0 || !AgyPaths.isBinaryInstalled(dirs)) {
                    error(tr(R.string.agy_error_cli_install, install.output.takeLast(400)))
                }
            }

            val ver = sandbox.run(
                workspace = AUTH_WORKSPACE,
                argv = listOf("/bin/sh", "-c", "export HOME=/root PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} --version 2>&1"),
                cwd = null,
                timeoutMs = 15_000L,
                onProgress = {},
            )
            val versionText = ver.output.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
            _state.update { it.copy(binaryInstalled = true, cliVersion = versionText ?: it.cliVersion) }
        }
    }

    /**
     * Launches official `agy` Google OAuth login inside a PTY with foreground-service keepalive.
     * Opens the official Google OAuth URL in the system browser and waits for user confirmation code.
     */
    fun startSignIn(openBrowser: (String) -> Unit, onConnected: () -> Unit = {}) {
        if (app.chatGptSignIn.running.value) return
        _state.update { it.copy(phase = AgyAuthPhase.Preparing(tr(R.string.agy_step_sandbox)), error = null) }

        app.chatGptSignIn.start(
            target = SignInTarget.Antigravity,
            noticeTitle = tr(R.string.agy_notif_signin_title),
            noticeBody = tr(R.string.agy_notif_signin_body),
        ) {
            var process: SandboxProcess? = null
            try {
                ensureInstalled { step ->
                    _state.update { it.copy(phase = AgyAuthPhase.Preparing(step)) }
                }

                // Clear any half-written old token so we cleanly detect fresh login completion.
                withContext(Dispatchers.IO) {
                    val tok = AgyPaths.hostToken(dirs)
                    if (!AgyPaths.hasOAuthToken(dirs) && tok.exists()) tok.delete()
                }

                if (AgyPaths.hasOAuthToken(dirs)) {
                    val models = withContext(Dispatchers.IO) { fetchAndConnectModels() }
                    _state.update {
                        it.copy(binaryInstalled = true, signedIn = true, phase = AgyAuthPhase.SignedIn, models = models, error = null)
                    }
                    withContext(Dispatchers.Main) { onConnected() }
                    return@start
                }

                _state.update { it.copy(phase = AgyAuthPhase.Preparing(tr(R.string.agy_step_oauth))) }

                process = withContext(Dispatchers.IO) {
                    sandbox.openProcess(
                        workspace = AUTH_WORKSPACE,
                        argv = listOf(
                            "/bin/sh", "-c",
                            "export HOME=/root PATH=${AgyPaths.SANDBOX_PATH} TERM=xterm-256color; exec script -qec '${AgyPaths.SANDBOX_BIN} -p \"Reply with just: ok\"' /dev/null",
                        ),
                        cwd = null,
                        environment = emptyMap(),
                    )
                }
                loginProcess = process

                val authUrlFound = CompletableDeferred<String>()
                val doneSignal = CompletableDeferred<Unit>().also { submittedCodeSignal = it }
                val collected = StringBuilder()

                val p = process
                thread(isDaemon = true, name = "agy-oauth-stdout") {
                    readOAuthStream(p.stdout, collected, authUrlFound)
                }
                thread(isDaemon = true, name = "agy-oauth-stderr") {
                    readOAuthStream(p.stderr, collected, authUrlFound)
                }

                // Wait until either OAuth URL appears or token is already written.
                val startWaitMs = System.currentTimeMillis()
                while (!authUrlFound.isCompleted && !AgyPaths.hasOAuthToken(dirs) && System.currentTimeMillis() - startWaitMs < 45_000L) {
                    if (p.awaitExit(100) != null) break
                    delay(150)
                }

                if (authUrlFound.isCompleted) {
                    val url = authUrlFound.await()
                    _state.update { it.copy(phase = AgyAuthPhase.WaitingForCode(url)) }
                    withContext(Dispatchers.Main) { openBrowser(url) }
                } else if (!AgyPaths.hasOAuthToken(dirs)) {
                    error(tr(R.string.agy_error_no_url, collected.toString().takeLast(250)))
                }

                // Wait for user code submission + token creation (max 15 minutes).
                val deadline = System.currentTimeMillis() + 15 * 60_000L
                while (!AgyPaths.hasOAuthToken(dirs) && System.currentTimeMillis() < deadline) {
                    if (p.awaitExit(200) != null) break
                    delay(250)
                }

                if (!AgyPaths.hasOAuthToken(dirs)) {
                    error(tr(R.string.agy_error_signin_incomplete))
                }

                val models = withContext(Dispatchers.IO) { fetchAndConnectModels() }
                _state.update {
                    it.copy(
                        binaryInstalled = true,
                        signedIn = true,
                        phase = AgyAuthPhase.SignedIn,
                        models = models,
                        error = null,
                    )
                }
                withContext(Dispatchers.Main) { onConnected() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MikaLog.w(TAG, "Antigravity sign-in failed", e)
                val installed = AgyPaths.isBinaryInstalled(dirs)
                val signed = AgyPaths.hasOAuthToken(dirs)
                _state.update {
                    it.copy(
                        binaryInstalled = installed,
                        signedIn = signed,
                        phase = if (signed) AgyAuthPhase.SignedIn else AgyAuthPhase.SignedOut,
                        error = e.message ?: e.javaClass.simpleName,
                    )
                }
            } finally {
                submittedCodeSignal = null
                loginProcess = null
                runCatching { process?.close() }
            }
        }
    }

    /** Sends the pasted Google OAuth code (or full localhost redirect URL) to the running CLI PTY. */
    fun submitAuthCode(rawInput: String) {
        val code = AgyPaths.extractOAuthCode(rawInput)
        if (code == null) {
            _state.update { it.copy(error = tr(R.string.agy_error_invalid_code)) }
            return
        }
        val proc = loginProcess
        if (proc == null) {
            _state.update { it.copy(error = tr(R.string.agy_error_no_active_login)) }
            return
        }
        val prevUrl = (_state.value.phase as? AgyAuthPhase.WaitingForCode)?.authUrl.orEmpty()
        _state.update { it.copy(phase = AgyAuthPhase.SubmittingCode, error = null) }
        app.appScope.launch(Dispatchers.IO) {
            try {
                proc.stdin.write("$code\r\n".toByteArray(Charsets.UTF_8))
                proc.stdin.flush()
                // Wait briefly for agy to persist the token; signIn coroutine also watches the token file.
                val start = System.currentTimeMillis()
                while (!AgyPaths.hasOAuthToken(dirs) && System.currentTimeMillis() - start < 25_000L) {
                    delay(200)
                }
                if (!AgyPaths.hasOAuthToken(dirs)) {
                    _state.update {
                        it.copy(
                            phase = if (prevUrl.isNotEmpty()) AgyAuthPhase.WaitingForCode(prevUrl) else AgyAuthPhase.SignedOut,
                            error = tr(R.string.agy_error_code_rejected),
                        )
                    }
                } else {
                    submittedCodeSignal?.complete(Unit)
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        phase = if (prevUrl.isNotEmpty()) AgyAuthPhase.WaitingForCode(prevUrl) else AgyAuthPhase.SignedOut,
                        error = e.message ?: "Failed to submit code",
                    )
                }
            }
        }
    }

    fun cancelSignIn() {
        app.chatGptSignIn.cancel()
        runCatching { loginProcess?.close() }
        loginProcess = null
        refreshLocalStatus()
    }

    fun signOut() {
        cancelSignIn()
        app.appScope.launch(Dispatchers.IO) {
            runCatching { AgyPaths.hostToken(dirs).delete() }
            runCatching { File(dirs.home, ".mika-agy").deleteRecursively() }
            runCatching { ProviderStore.get(app).disconnectAntigravity() }
            _state.update {
                it.copy(
                    binaryInstalled = AgyPaths.isBinaryInstalled(dirs),
                    signedIn = false,
                    phase = AgyAuthPhase.SignedOut,
                    quota = null,
                    error = null,
                )
            }
        }
    }

    suspend fun refreshModels(): ModelListResult {
        if (!isSignedInFast()) return ModelListResult.Failed(ListFailure.Auth)
        _state.update { it.copy(refreshingModels = true, error = null) }
        return try {
            withContext(Dispatchers.IO) {
                val res = sandbox.run(
                    workspace = AUTH_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", "export HOME=/root PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} models 2>&1"),
                    cwd = null,
                    timeoutMs = 30_000L,
                    onProgress = {},
                )
                val lower = res.output.lowercase()
                if (res.exitCode != 0 && ("not logged in" in lower || "unauthenticated" in lower || "sign in" in lower)) {
                    return@withContext ModelListResult.Failed(ListFailure.Auth)
                }
                val parsed = AgyModelsParser.parse(res.output, useFallbackWhenEmpty = res.exitCode == 0)
                if (parsed.isEmpty()) {
                    return@withContext ModelListResult.Failed(ListFailure.Server, res.output.take(160))
                }
                val listed = parsed.map { it.toListedModel() }
                ProviderStore.get(app).connectAntigravity(listed)
                _state.update { it.copy(models = listed, signedIn = true) }
                ModelListResult.Ok(listed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ModelListResult.Failed(ListFailure.Server, e.message.orEmpty())
        } finally {
            _state.update { it.copy(refreshingModels = false) }
        }
    }

    fun checkQuota() {
        if (_state.value.quotaLoading || !isSignedInFast()) return
        _state.update { it.copy(quotaLoading = true, error = null) }
        app.appScope.launch(Dispatchers.IO) {
            try {
                val res = sandbox.run(
                    workspace = AUTH_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", "export HOME=/root PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} usage --json 2>&1"),
                    cwd = null,
                    timeoutMs = 25_000L,
                    onProgress = {},
                )
                if (res.exitCode != 0) {
                    val err = AgyErrorClassifier.classify(res.exitCode, res.output)
                    _state.update { it.copy(quotaLoading = false, error = err.message) }
                } else {
                    val info = AgyQuotaParser.parse(res.output)
                    _state.update { it.copy(quotaLoading = false, quota = info) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(quotaLoading = false, error = e.message ?: "Quota check failed") }
            }
        }
    }

    private suspend fun fetchAndConnectModels(): List<ListedModel> {
        val result = sandbox.run(
            workspace = AUTH_WORKSPACE,
            argv = listOf("/bin/sh", "-c", "export HOME=/root PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} models 2>&1"),
            cwd = null,
            timeoutMs = 30_000L,
            onProgress = {},
        )
        val parsed = AgyModelsParser.parse(result.output, useFallbackWhenEmpty = true).map { it.toListedModel() }
        ProviderStore.get(app).connectAntigravity(parsed)
        return parsed
    }

    private fun readOAuthStream(
        stream: java.io.InputStream,
        collected: StringBuilder,
        urlSignal: CompletableDeferred<String>,
    ) {
        runCatching {
            val buf = ByteArray(1024)
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                val chunk = String(buf, 0, n, Charsets.UTF_8)
                synchronized(collected) {
                    collected.append(chunk)
                    if (!urlSignal.isCompleted) {
                        extractGoogleOAuthUrl(collected.toString())?.let { urlSignal.complete(it) }
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = "MikaAgy"
        private const val AUTH_WORKSPACE = "antigravity-auth"
        private val ANSI_STRIP = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
        private val OAUTH_URL = Regex("""https://accounts\.google\.com/o/oauth2/(?:v2/)?auth\?[^\s"'<>]+""")

        internal fun extractGoogleOAuthUrl(raw: String): String? {
            val noAnsi = ANSI_STRIP.replace(raw, "").replace("\r", "")
            // Join wrapped lines that continue an OAuth URL (no space before newline inside long query string).
            val unwrapped = noAnsi.replace(Regex("([^\n])\n([^\n])")) { m ->
                val left = m.groupValues[1]
                val right = m.groupValues[2]
                if (left.endsWith(" ")) "$left$right" else "$left$right"
            }
            return OAUTH_URL.find(noAnsi)?.value ?: OAUTH_URL.find(unwrapped)?.value
        }
    }
}
