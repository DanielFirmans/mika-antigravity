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
import com.wangzan101.mika.settings.antigravityProvider
import com.wangzan101.mika.settings.connectAntigravity
import com.wangzan101.mika.settings.disconnectAntigravity
import com.wangzan101.mika.settings.setProviderNickname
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

data class AgyAccountUi(
    val id: String,
    val label: String,
    val signedIn: Boolean,
    val models: List<ListedModel> = emptyList(),
    val quota: AgyQuotaInfo? = null,
    val quotaLoading: Boolean = false,
    val refreshingModels: Boolean = false,
)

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
    val accounts: List<AgyAccountUi> = emptyList(),
    val signingInAccountId: String? = null,
    val signingInLabel: String? = null,
)

/**
 * Manages the lifecycle, Alpine dependency provisioning, multi-account Google OAuth sign-in,
 * model listing, and on-demand quota inspection for the official `agy` CLI inside Mika's sandbox.
 */
class AgyManager(private val app: MikaApp) {
    private val dirs by lazy { SandboxDirs(app) }
    private val sandbox by lazy { AndroidSandbox(app, SandboxState.get(app)) }
    private val accountStore by lazy { AgyAccountStore(File(app.filesDir, "settings")) }

    private val _state = MutableStateFlow(AgyUiState())
    val state: StateFlow<AgyUiState> = _state.asStateFlow()

    @Volatile private var loginProcess: SandboxProcess? = null
    @Volatile private var submittedCodeSignal: CompletableDeferred<Unit>? = null
    @Volatile private var activeAccountId: String = AgyPaths.DEFAULT_ACCOUNT_ID

    fun isSignedInFast(accountId: String = AgyPaths.DEFAULT_ACCOUNT_ID): Boolean =
        AgyPaths.isBinaryInstalled(dirs) && AgyPaths.hasOAuthToken(dirs, accountId)

    fun isAnySignedInFast(): Boolean {
        if (!AgyPaths.isBinaryInstalled(dirs)) return false
        val records = accountStore.migrateDefaultIfNeeded(AgyPaths.hasOAuthToken(dirs, AgyPaths.DEFAULT_ACCOUNT_ID))
        return records.any { AgyPaths.hasOAuthToken(dirs, it.id) } || AgyPaths.hasOAuthToken(dirs, AgyPaths.DEFAULT_ACCOUNT_ID)
    }

    fun refreshLocalStatus() {
        val installed = AgyPaths.isBinaryInstalled(dirs)
        val records = accountStore.migrateDefaultIfNeeded(installed && AgyPaths.hasOAuthToken(dirs, AgyPaths.DEFAULT_ACCOUNT_ID))
        val store = runCatching { ProviderStore.get(app) }.getOrNull()
        _state.update { cur ->
            val prevById = cur.accounts.associateBy { it.id }
            val nextAccounts = records.map { rec ->
                val prev = prevById[rec.id]
                val providerModels = store?.antigravityProvider(rec.id)?.models.orEmpty()
                val signed = installed && AgyPaths.hasOAuthToken(dirs, rec.id)
                AgyAccountUi(
                    id = rec.id,
                    label = rec.label,
                    signedIn = signed,
                    models = prev?.models?.takeIf { it.isNotEmpty() } ?: providerModels,
                    quota = prev?.quota,
                    quotaLoading = prev?.quotaLoading == true,
                    refreshingModels = prev?.refreshingModels == true,
                )
            }
            val anySigned = nextAccounts.any { it.signedIn } || (installed && AgyPaths.hasOAuthToken(dirs, AgyPaths.DEFAULT_ACCOUNT_ID))
            val phase = when {
                cur.phase is AgyAuthPhase.Preparing || cur.phase is AgyAuthPhase.WaitingForCode || cur.phase is AgyAuthPhase.SubmittingCode -> cur.phase
                anySigned -> AgyAuthPhase.SignedIn
                else -> AgyAuthPhase.SignedOut
            }
            val primaryModels = nextAccounts.firstOrNull { it.models.isNotEmpty() }?.models ?: cur.models
            cur.copy(
                binaryInstalled = installed,
                signedIn = anySigned,
                phase = phase,
                models = primaryModels,
                accounts = nextAccounts,
            )
        }
    }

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
     * Launches official `agy` Google OAuth login inside a PTY with foreground-service keepalive
     * for either the primary or an additional account profile (isolated per account `HOME`).
     */
    fun startSignIn(
        openBrowser: (String) -> Unit,
        label: String = "",
        accountId: String? = null,
        onConnected: () -> Unit = {},
    ) {
        if (app.chatGptSignIn.running.value) return
        val existingRecords = accountStore.migrateDefaultIfNeeded(AgyPaths.hasOAuthToken(dirs, AgyPaths.DEFAULT_ACCOUNT_ID))
        val targetId = accountId?.trim()?.takeIf { it.isNotEmpty() } ?: accountStore.nextAccountId()
        val displayLabel = label.trim().ifEmpty {
            if (targetId == AgyPaths.DEFAULT_ACCOUNT_ID && existingRecords.isEmpty()) "Google Pro"
            else "Google Account ${existingRecords.size + 1}"
        }
        activeAccountId = targetId
        _state.update {
            it.copy(
                phase = AgyAuthPhase.Preparing(tr(R.string.agy_step_sandbox)),
                signingInAccountId = targetId,
                signingInLabel = displayLabel,
                error = null,
            )
        }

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

                withContext(Dispatchers.IO) {
                    File(AgyPaths.hostAccountHome(dirs, targetId), ".gemini/antigravity-cli").mkdirs()
                    val tok = AgyPaths.hostToken(dirs, targetId)
                    if (!AgyPaths.hasOAuthToken(dirs, targetId) && tok.exists()) tok.delete()
                }

                if (AgyPaths.hasOAuthToken(dirs, targetId)) {
                    accountStore.addOrUpdate(targetId, displayLabel)
                    val models = withContext(Dispatchers.IO) { fetchAndConnectModels(targetId, displayLabel) }
                    onAccountConnected(targetId, models)
                    withContext(Dispatchers.Main) { onConnected() }
                    return@start
                }

                _state.update { it.copy(phase = AgyAuthPhase.Preparing(tr(R.string.agy_step_oauth))) }

                val sandboxHome = shellQuote(AgyPaths.sandboxAccountHome(targetId))
                process = withContext(Dispatchers.IO) {
                    sandbox.openProcess(
                        workspace = AUTH_WORKSPACE,
                        argv = listOf(
                            "/bin/sh", "-c",
                            "mkdir -p $sandboxHome/.gemini/antigravity-cli && export HOME=$sandboxHome PATH=${AgyPaths.SANDBOX_PATH} TERM=xterm-256color; exec script -qec '${AgyPaths.SANDBOX_BIN} -p \"Reply with just: ok\"' /dev/null",
                        ),
                        cwd = null,
                        environment = emptyMap(),
                    )
                }
                loginProcess = process

                val authUrlFound = CompletableDeferred<String>()
                submittedCodeSignal = CompletableDeferred()
                val collected = StringBuilder()

                val p = process
                thread(isDaemon = true, name = "agy-oauth-stdout") {
                    readOAuthStream(p.stdout, collected, authUrlFound)
                }
                thread(isDaemon = true, name = "agy-oauth-stderr") {
                    readOAuthStream(p.stderr, collected, authUrlFound)
                }

                val startWaitMs = System.currentTimeMillis()
                while (!authUrlFound.isCompleted && !AgyPaths.hasOAuthToken(dirs, targetId) && System.currentTimeMillis() - startWaitMs < 45_000L) {
                    if (p.awaitExit(100) != null) break
                    delay(150)
                }

                if (authUrlFound.isCompleted) {
                    val url = authUrlFound.await()
                    _state.update { it.copy(phase = AgyAuthPhase.WaitingForCode(url)) }
                    withContext(Dispatchers.Main) { openBrowser(url) }
                } else if (!AgyPaths.hasOAuthToken(dirs, targetId)) {
                    error(tr(R.string.agy_error_no_url, collected.toString().takeLast(250)))
                }

                val deadline = System.currentTimeMillis() + 15 * 60_000L
                while (!AgyPaths.hasOAuthToken(dirs, targetId) && System.currentTimeMillis() < deadline) {
                    if (p.awaitExit(200) != null) break
                    delay(250)
                }

                if (!AgyPaths.hasOAuthToken(dirs, targetId)) {
                    error(tr(R.string.agy_error_signin_incomplete))
                }

                accountStore.addOrUpdate(targetId, displayLabel)
                val models = withContext(Dispatchers.IO) { fetchAndConnectModels(targetId, displayLabel) }
                onAccountConnected(targetId, models)
                withContext(Dispatchers.Main) { onConnected() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MikaLog.w(TAG, "Antigravity sign-in failed", e)
                val installed = AgyPaths.isBinaryInstalled(dirs)
                val anySigned = isAnySignedInFast()
                _state.update {
                    it.copy(
                        binaryInstalled = installed,
                        signedIn = anySigned,
                        phase = if (anySigned) AgyAuthPhase.SignedIn else AgyAuthPhase.SignedOut,
                        signingInAccountId = null,
                        signingInLabel = null,
                        error = e.message ?: e.javaClass.simpleName,
                    )
                }
                refreshLocalStatus()
            } finally {
                submittedCodeSignal = null
                loginProcess = null
                runCatching { process?.close() }
            }
        }
    }

    private fun onAccountConnected(accountId: String, models: List<ListedModel>) {
        _state.update { cur ->
            val updatedAccounts = cur.accounts.map {
                if (it.id == accountId) it.copy(signedIn = true, models = models) else it
            }
            cur.copy(
                binaryInstalled = true,
                signedIn = true,
                phase = AgyAuthPhase.SignedIn,
                models = models,
                accounts = updatedAccounts,
                signingInAccountId = null,
                signingInLabel = null,
                error = null,
            )
        }
        refreshLocalStatus()
    }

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
        val targetId = activeAccountId
        val prevUrl = (_state.value.phase as? AgyAuthPhase.WaitingForCode)?.authUrl.orEmpty()
        _state.update { it.copy(phase = AgyAuthPhase.SubmittingCode, error = null) }
        app.appScope.launch(Dispatchers.IO) {
            try {
                proc.stdin.write("$code\r\n".toByteArray(Charsets.UTF_8))
                proc.stdin.flush()
                val start = System.currentTimeMillis()
                while (!AgyPaths.hasOAuthToken(dirs, targetId) && System.currentTimeMillis() - start < 25_000L) {
                    delay(200)
                }
                if (!AgyPaths.hasOAuthToken(dirs, targetId)) {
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
        _state.update {
            val anySigned = isAnySignedInFast()
            it.copy(
                phase = if (anySigned) AgyAuthPhase.SignedIn else AgyAuthPhase.SignedOut,
                signingInAccountId = null,
                signingInLabel = null,
            )
        }
        refreshLocalStatus()
    }

    fun renameAccount(accountId: String, label: String) {
        val clean = label.trim()
        if (clean.isEmpty()) return
        app.appScope.launch(Dispatchers.IO) {
            accountStore.rename(accountId, clean)
            val store = ProviderStore.get(app)
            store.antigravityProvider(accountId)?.let { store.setProviderNickname(it.id, clean) }
            refreshLocalStatus()
        }
    }

    fun signOut(accountId: String = AgyPaths.DEFAULT_ACCOUNT_ID) {
        if (_state.value.signingInAccountId == accountId) cancelSignIn()
        app.appScope.launch(Dispatchers.IO) {
            runCatching { AgyPaths.hostToken(dirs, accountId).delete() }
            if (accountId == AgyPaths.DEFAULT_ACCOUNT_ID) {
                runCatching { File(dirs.home, ".mika-agy").deleteRecursively() }
            } else {
                runCatching { AgyPaths.hostAccountHome(dirs, accountId).deleteRecursively() }
            }
            accountStore.remove(accountId)
            runCatching { ProviderStore.get(app).disconnectAntigravity(accountId) }
            val anySigned = isAnySignedInFast()
            _state.update { cur ->
                cur.copy(
                    binaryInstalled = AgyPaths.isBinaryInstalled(dirs),
                    signedIn = anySigned,
                    phase = if (anySigned) AgyAuthPhase.SignedIn else AgyAuthPhase.SignedOut,
                    quota = if (accountId == AgyPaths.DEFAULT_ACCOUNT_ID) null else cur.quota,
                    error = null,
                )
            }
            refreshLocalStatus()
        }
    }

    suspend fun refreshModels(accountId: String = AgyPaths.DEFAULT_ACCOUNT_ID): ModelListResult {
        if (!isSignedInFast(accountId)) return ModelListResult.Failed(ListFailure.Auth)
        setAccountBusy(accountId, refreshing = true)
        return try {
            withContext(Dispatchers.IO) {
                val home = shellQuote(AgyPaths.sandboxAccountHome(accountId))
                val res = sandbox.run(
                    workspace = AUTH_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", "export HOME=$home PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} models 2>&1"),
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
                val label = accountStore.get(accountId)?.label
                ProviderStore.get(app).connectAntigravity(listed, accountId, label)
                _state.update { cur ->
                    cur.copy(
                        models = listed,
                        signedIn = true,
                        accounts = cur.accounts.map { if (it.id == accountId) it.copy(models = listed, signedIn = true) else it },
                    )
                }
                ModelListResult.Ok(listed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ModelListResult.Failed(ListFailure.Server, e.message.orEmpty())
        } finally {
            setAccountBusy(accountId, refreshing = false)
        }
    }

    fun checkQuota(accountId: String = AgyPaths.DEFAULT_ACCOUNT_ID) {
        if (!isSignedInFast(accountId)) return
        val currentlyLoading = _state.value.accounts.firstOrNull { it.id == accountId }?.quotaLoading == true
        if (currentlyLoading || _state.value.quotaLoading) return
        setAccountBusy(accountId, quotaLoading = true)
        app.appScope.launch(Dispatchers.IO) {
            try {
                val home = shellQuote(AgyPaths.sandboxAccountHome(accountId))
                val res = sandbox.run(
                    workspace = AUTH_WORKSPACE,
                    argv = listOf("/bin/sh", "-c", "export HOME=$home PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} usage --json 2>&1"),
                    cwd = null,
                    timeoutMs = 25_000L,
                    onProgress = {},
                )
                if (res.exitCode != 0) {
                    val err = AgyErrorClassifier.classify(res.exitCode, res.output)
                    _state.update { cur ->
                        cur.copy(
                            quotaLoading = false,
                            error = err.message,
                            accounts = cur.accounts.map { if (it.id == accountId) it.copy(quotaLoading = false) else it },
                        )
                    }
                } else {
                    val info = AgyQuotaParser.parse(res.output)
                    _state.update { cur ->
                        cur.copy(
                            quotaLoading = false,
                            quota = info,
                            accounts = cur.accounts.map { if (it.id == accountId) it.copy(quotaLoading = false, quota = info) else it },
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { cur ->
                    cur.copy(
                        quotaLoading = false,
                        error = e.message ?: "Quota check failed",
                        accounts = cur.accounts.map { if (it.id == accountId) it.copy(quotaLoading = false) else it },
                    )
                }
            }
        }
    }

    private fun setAccountBusy(accountId: String, refreshing: Boolean? = null, quotaLoading: Boolean? = null) {
        _state.update { cur ->
            cur.copy(
                refreshingModels = refreshing ?: cur.refreshingModels,
                quotaLoading = quotaLoading ?: cur.quotaLoading,
                error = if (refreshing == true || quotaLoading == true) null else cur.error,
                accounts = cur.accounts.map {
                    if (it.id == accountId) {
                        it.copy(
                            refreshingModels = refreshing ?: it.refreshingModels,
                            quotaLoading = quotaLoading ?: it.quotaLoading,
                        )
                    } else it
                },
            )
        }
    }

    private suspend fun fetchAndConnectModels(accountId: String, label: String): List<ListedModel> {
        val home = shellQuote(AgyPaths.sandboxAccountHome(accountId))
        val result = sandbox.run(
            workspace = AUTH_WORKSPACE,
            argv = listOf("/bin/sh", "-c", "export HOME=$home PATH=${AgyPaths.SANDBOX_PATH}; ${AgyPaths.SANDBOX_BIN} models 2>&1"),
            cwd = null,
            timeoutMs = 30_000L,
            onProgress = {},
        )
        val parsed = AgyModelsParser.parse(result.output, useFallbackWhenEmpty = true).map { it.toListedModel() }
        ProviderStore.get(app).connectAntigravity(parsed, accountId, label)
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

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    companion object {
        private const val TAG = "MikaAgy"
        private const val AUTH_WORKSPACE = "antigravity-auth"
        private val ANSI_STRIP = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
        private val OAUTH_URL = Regex("""https://accounts\.google\.com/o/oauth2/(?:v2/)?auth\?[^\s"'<>]+""")

        internal fun extractGoogleOAuthUrl(raw: String): String? {
            val noAnsi = ANSI_STRIP.replace(raw, "").replace("\r", "")
            val unwrapped = noAnsi.replace(Regex("([^\n])\n([^\n])")) { m ->
                val left = m.groupValues[1]
                val right = m.groupValues[2]
                if (left.endsWith(" ")) "$left$right" else "$left$right"
            }
            return OAUTH_URL.find(noAnsi)?.value ?: OAUTH_URL.find(unwrapped)?.value
        }
    }
}
