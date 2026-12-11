package com.wangzan101.mika.localai

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.AndroidSandbox
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.core.cap.sandbox.SandboxProcess
import com.wangzan101.mika.core.cap.sandbox.SandboxStatus
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.ListedModel
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.OpenAiCompatModel
import com.wangzan101.mika.diag.MikaLog
import com.wangzan101.mika.settings.ProviderConfig
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.connect
import com.wangzan101.mika.settings.removeProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

enum class LocalServerState {
    Stopped,
    Installing,
    Starting,
    Running,
    Error,
}

data class LocalAiStatusUi(
    val serverState: LocalServerState = LocalServerState.Stopped,
    val runningModelId: String? = null,
    val error: String? = null,
)

/**
 * Manages Alpine `llama.cpp` server lifecycle, model registration inside [ProviderStore],
 * and zero-quota offline / fallback ChatModel construction.
 */
class LocalAiManager(private val app: MikaApp) {
    private val dirs by lazy { SandboxDirs(app) }
    private val sandbox by lazy { AndroidSandbox(app, SandboxState.get(app)) }
    val store: LocalAiStore by lazy { LocalAiStore(File(app.filesDir, "settings")) }
    val downloader: LocalAiDownloader by lazy {
        LocalAiDownloader(app, store, app.appScope) {
            syncProviderStore()
        }
    }

    private val _status = MutableStateFlow(LocalAiStatusUi())
    val status: StateFlow<LocalAiStatusUi> = _status.asStateFlow()

    private val startMutex = Mutex()
    private val healthHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    @Volatile private var serverProcess: SandboxProcess? = null
    @Volatile private var lastUsedAtMs: Long = 0L
    private var idleJob: Job? = null

    fun isLocalAiBaseUrl(baseUrl: String): Boolean =
        baseUrl.trimEnd('/').equals(LOCAL_AI_BASE_URL, ignoreCase = true)

    fun wrapChatModelIfLocal(cfg: ProviderConfig, model: ChatModel): ChatModel =
        if (isLocalAiBaseUrl(cfg.baseUrl)) {
            LocalAiLazyModel(model) {
                store.setActiveModel(cfg.model)
                if (!ensureServerRunning()) {
                    val reason = _status.value.error ?: "Local AI server unavailable"
                    throw ModelError.Network(IllegalStateException(reason))
                }
            }
        } else model

    fun buildOfflineFallbackModel(): ChatModel? {
        val cfg = store.current()
        val active = store.activeModel() ?: return null
        val base = OpenAiCompatModel(
            baseUrl = LOCAL_AI_BASE_URL,
            apiKey = null,
            model = active.id,
            capabilities = Capabilities(
                toolCalls = true,
                vision = false,
                contextTokens = cfg.contextSize,
                reasoning = false,
            ),
            http = ProviderStore.modelHttp,
        )
        return LocalAiLazyModel(base) {
            if (!ensureServerRunning()) {
                val reason = _status.value.error ?: "Local AI server failed to start"
                throw ModelError.Network(IllegalStateException(reason))
            }
        }
    }

    fun syncProviderStore() {
        val providerStore = runCatching { ProviderStore.get(app) }.getOrNull() ?: return
        val cfg = store.current()
        if (cfg.models.isEmpty()) {
            providerStore.providers.value
                .filter { isLocalAiBaseUrl(it.baseUrl) }
                .forEach { providerStore.removeProvider(it.id) }
            return
        }
        val listed = cfg.models.map { m ->
            ListedModel(
                id = m.id,
                displayName = m.name,
                toolCalls = true,
                vision = false,
                contextTokens = cfg.contextSize,
                reasoning = false,
            )
        }
        providerStore.connect(
            name = LOCAL_AI_PROVIDER_NAME,
            kind = ProviderConfig.Kind.OpenAiCompat,
            baseUrl = LOCAL_AI_BASE_URL,
            apiKey = null,
            models = listed,
        )
    }

    suspend fun ensureServerRunning(): Boolean = startMutex.withLock {
        val active = store.activeModel()
        if (active == null) {
            _status.update { LocalAiStatusUi(LocalServerState.Error, null, "No local GGUF model installed") }
            return@withLock false
        }
        lastUsedAtMs = System.currentTimeMillis()
        if (_status.value.serverState == LocalServerState.Running &&
            _status.value.runningModelId == active.id &&
            isHealthOk()
        ) {
            return@withLock true
        }

        stopProcessLocked()
        return@withLock withContext(Dispatchers.IO) {
            try {
                _status.update { LocalAiStatusUi(LocalServerState.Installing, active.id, null) }
                ensureLlamaCppInstalled()
                val staged = downloader.ensureActiveModelStaged(active)
                val sandboxModelPath = "/root/.local-ai-models/${staged.name}"

                _status.update { LocalAiStatusUi(LocalServerState.Starting, active.id, null) }
                val cfg = store.current()
                val cmd = "exec llama-server --host $HOST --port $PORT -m ${shellQuote(sandboxModelPath)} --ctx-size ${cfg.contextSize} -t ${cfg.threads} >/dev/null 2>&1"
                val proc = sandbox.openProcess(
                    workspace = SERVER_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", cmd),
                    cwd = null,
                    environment = emptyMap(),
                )
                serverProcess = proc

                val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
                var healthy = false
                while (System.currentTimeMillis() < deadline) {
                    if (proc.awaitExit(50) != null) break
                    if (isHealthOk()) {
                        healthy = true
                        break
                    }
                    delay(400)
                }

                if (!healthy) {
                    stopProcessLocked()
                    _status.update { LocalAiStatusUi(LocalServerState.Error, active.id, "llama-server timed out on port $PORT") }
                    false
                } else {
                    lastUsedAtMs = System.currentTimeMillis()
                    _status.update { LocalAiStatusUi(LocalServerState.Running, active.id, null) }
                    startIdleWatcher()
                    true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MikaLog.w(TAG, "Local AI start failed", e)
                stopProcessLocked()
                _status.update { LocalAiStatusUi(LocalServerState.Error, active.id, e.message ?: "Start failed") }
                false
            }
        }
    }

    fun startServerAsync() {
        app.appScope.launch { ensureServerRunning() }
    }

    fun stopServer() {
        app.appScope.launch(Dispatchers.IO) {
            startMutex.withLock {
                stopProcessLocked()
                _status.update { LocalAiStatusUi(LocalServerState.Stopped, null, null) }
            }
        }
    }

    private suspend fun ensureLlamaCppInstalled() {
        val sbState = SandboxState.get(app)
        if (!sbState.networkAllowed) sbState.networkAllowed = true
        val ready = sandbox.awaitReady(90_000L)
        if (ready !is SandboxStatus.Ready) {
            error("Sandbox is not ready: $ready")
        }
        val check = sandbox.run(
            workspace = SERVER_WORKSPACE,
            argv = listOf("/bin/sh", "-c", "command -v llama-server >/dev/null 2>&1"),
            cwd = null,
            timeoutMs = 15_000L,
            onProgress = {},
        )
        if (check.exitCode == 0) return
        val install = sandbox.run(
            workspace = SERVER_WORKSPACE,
            argv = listOf(
                "/bin/sh", "-c",
                "apk update >/dev/null 2>&1 && apk add --no-cache --repository=https://dl-cdn.alpinelinux.org/alpine/edge/community llama.cpp",
            ),
            cwd = null,
            timeoutMs = 180_000L,
            onProgress = {},
        )
        if (install.exitCode != 0) {
            error("Failed to install llama.cpp: ${install.output.takeLast(240)}")
        }
    }

    private fun stopProcessLocked() {
        idleJob?.cancel()
        idleJob = null
        runCatching { serverProcess?.close() }
        serverProcess = null
    }

    private fun startIdleWatcher() {
        idleJob?.cancel()
        idleJob = app.appScope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(60_000L)
                if (_status.value.serverState == LocalServerState.Running &&
                    System.currentTimeMillis() - lastUsedAtMs > IDLE_TIMEOUT_MS
                ) {
                    stopServer()
                    break
                }
            }
        }
    }

    private fun isHealthOk(): Boolean = runCatching {
        val req = Request.Builder().url("http://$HOST:$PORT/health").get().build()
        healthHttp.newCall(req).execute().use { it.code == 200 }
    }.getOrDefault(false)

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    companion object {
        private const val TAG = "MikaLocalAi"
        private const val HOST = "127.0.0.1"
        private const val PORT = 18432
        private const val SERVER_WORKSPACE = "local-ai-server"
        private const val START_TIMEOUT_MS = 60_000L
        private const val IDLE_TIMEOUT_MS = 15 * 60_000L
        const val LOCAL_AI_PROVIDER_NAME = "Local AI"
        const val LOCAL_AI_BASE_URL = "http://$HOST:$PORT/v1"
    }
}
