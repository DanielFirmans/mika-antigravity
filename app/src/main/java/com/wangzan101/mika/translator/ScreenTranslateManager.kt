package com.wangzan101.mika.translator

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.a11y.MainScreenCapture
import com.wangzan101.mika.cap.phone.a11y.PhoneOcr
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.modelFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Orchestrates 2-mode Live Screen Translation:
 * - [TranslateEngineMode.CloudFast]: low-latency (~1s) batch translation via Mika's Sub/Main cloud model.
 * - [TranslateEngineMode.LocalAi]: offline private translation via on-device Local GGUF model (Qwen 2.5 etc.).
 */
class ScreenTranslateManager(private val app: MikaApp) {
    val store = TranslateStore(File(app.filesDir, "settings"))
    val config: StateFlow<TranslateConfig> = store.config

    private val _session = MutableStateFlow(TranslateSessionUi())
    val session: StateFlow<TranslateSessionUi> = _session.asStateFlow()

    private val overlay = LiveTranslateOverlay(app, this)

    fun showFloatingOverlay(scanImmediately: Boolean = false) {
        val service = ScreenAccessibility.instance.value
        if (service == null) {
            _session.update { it.copy(error = tr(R.string.translate_needs_accessibility)) }
            return
        }
        overlay.show(service)
        _session.update { it.copy(overlayVisible = true, error = null) }
        if (scanImmediately) {
            app.appScope.launch { captureAndTranslateCurrentScreen() }
        }
    }

    fun hideFloatingOverlay() {
        overlay.hide()
        _session.update { it.copy(overlayVisible = false) }
    }

    fun toggleFloatingOverlay() {
        if (_session.value.overlayVisible) hideFloatingOverlay() else showFloatingOverlay(scanImmediately = false)
    }

    fun setMode(mode: TranslateEngineMode) {
        store.setEngineMode(mode)
    }

    suspend fun captureAndTranslateCurrentScreen() {
        val service = ScreenAccessibility.instance.value
        if (service == null) {
            _session.update { it.copy(scanning = false, error = tr(R.string.translate_needs_accessibility)) }
            return
        }
        _session.update { it.copy(scanning = true, error = null) }
        val startedAt = System.currentTimeMillis()
        try {
            val overlays = service.overlays()
            val (shot, read) = withContext(Dispatchers.Main) {
                val conceal = overlays.conceal()
                try {
                    overlays.awaitFrames()
                    MainScreenCapture.shoot(service)
                } finally {
                    conceal.restore()
                }
            }

            val pkg = read?.topPackage
            val appLabel = pkg?.let { p ->
                runCatching {
                    val pm = app.packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString()
                }.getOrDefault(p)
            }

            val rawLines: List<Pair<String, List<Int>>> = withContext(Dispatchers.Default) {
                when (shot) {
                    is ScreenAccessibility.MainShot.Secure -> {
                        emptyList()
                    }
                    is ScreenAccessibility.MainShot.Failed -> {
                        // Fall back to accessibility visible text tree if screenshot was blocked/failed.
                        read?.texts
                            ?.mapNotNull { t ->
                                val clean = t.trim()
                                if (clean.length >= 2) clean to emptyList<Int>() else null
                            }
                            .orEmpty()
                    }
                    is ScreenAccessibility.MainShot.Ok -> {
                        val bmp = shot.bitmap
                        val ocrLines = try {
                            val copy = bmp.copy(Bitmap.Config.ARGB_8888, false)
                            withTimeoutOrNull(7_000L) { PhoneOcr.read(copy) }.orEmpty()
                        } finally {
                            bmp.recycle()
                        }
                        if (ocrLines.isNotEmpty()) {
                            ocrLines.map { it.text to it.bounds }
                        } else {
                            read?.texts?.mapNotNull { t ->
                                val clean = t.trim()
                                if (clean.length >= 2) clean to emptyList<Int>() else null
                            }.orEmpty()
                        }
                    }
                }
            }

            if (shot is ScreenAccessibility.MainShot.Secure) {
                _session.update {
                    it.copy(
                        scanning = false,
                        sourceAppLabel = appLabel,
                        error = tr(R.string.translate_screen_secure),
                    )
                }
                return
            }

            val cleaned = rawLines
                .map { (text, box) -> text.replace('\n', ' ').trim() to box }
                .filter { (text, _) -> text.length >= 2 && !text.all { ch -> ch.isDigit() || !ch.isLetterOrDigit() } }
                .distinctBy { it.first }
                .take(28)

            if (cleaned.isEmpty()) {
                _session.update {
                    it.copy(
                        scanning = false,
                        sourceAppLabel = appLabel,
                        segments = emptyList(),
                        error = tr(R.string.translate_no_text_found),
                    )
                }
                return
            }

            val (translatedList, engineUsed) = translateLinesBatch(cleaned.map { it.first })
            val combined = cleaned.mapIndexed { idx, (orig, box) ->
                TranslatedSegment(
                    original = orig,
                    translated = translatedList.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: orig,
                    box = box,
                )
            }
            val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            overlay.show(service)
            _session.update {
                it.copy(
                    overlayVisible = true,
                    scanning = false,
                    sourceAppLabel = appLabel,
                    engineUsed = engineUsed,
                    elapsedMs = elapsed,
                    segments = combined,
                    error = null,
                )
            }
        } catch (e: Exception) {
            _session.update {
                it.copy(
                    scanning = false,
                    error = e.message ?: "Translation failed",
                )
            }
        }
    }

    suspend fun translateSingleText(rawText: String): Result<Pair<String, TranslateEngineMode>> {
        val text = rawText.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Empty text"))
        return runCatching {
            val (lines, used) = translateLinesBatch(listOf(text))
            (lines.firstOrNull() ?: text) to used
        }
    }

    private suspend fun translateLinesBatch(lines: List<String>): Pair<List<String>, TranslateEngineMode> {
        val cfg = store.current()
        val targetLang = cfg.targetLanguage

        if (cfg.engineMode == TranslateEngineMode.MlKitOffline) {
            val mlkitAttempt = runCatching {
                MlKitOfflineTranslator.translateBatch(lines, targetLang)
            }
            if (mlkitAttempt.isSuccess) {
                return mlkitAttempt.getOrThrow() to TranslateEngineMode.MlKitOffline
            }
        }

        val modelPair = selectModel(cfg)
            ?: throw IllegalStateException(tr(R.string.translate_no_model_available))

        val (primaryModel, primaryMode) = modelPair
        val numberedInput = lines.mapIndexed { index, line -> "${index + 1}| $line" }.joinToString("\n")
        val sys = """
You are a precise, natural translator. Translate each numbered line below into $targetLang.
Preserve exact line count and numbering format `N| translated text`. Output ONLY the translated lines, no commentary.
        """.trimIndent()

        val firstAttempt = runCatching {
            completeLines(primaryModel, sys, numberedInput, lines.size)
        }
        if (firstAttempt.isSuccess) {
            return firstAttempt.getOrThrow() to primaryMode
        }

        if (primaryMode == TranslateEngineMode.CloudFast && cfg.autoFallbackToLocal) {
            val local = app.localAi.buildOfflineFallbackModel()
            if (local != null) {
                val fallbackAttempt = runCatching {
                    completeLines(local, sys, numberedInput, lines.size)
                }
                if (fallbackAttempt.isSuccess) {
                    return fallbackAttempt.getOrThrow() to TranslateEngineMode.LocalAi
                }
            }
        }

        throw firstAttempt.exceptionOrNull() ?: IllegalStateException("Translation failed")
    }

    private fun selectModel(cfg: TranslateConfig): Pair<ChatModel, TranslateEngineMode>? {
        val cloudModel = runCatching {
            val ps = ProviderStore.get(app)
            ps.modelFor(ModelRole.Light) ?: ps.modelFor(ModelRole.Main)
        }.getOrNull()
        val localModel = app.localAi.buildOfflineFallbackModel()
        return when (cfg.engineMode) {
            TranslateEngineMode.MlKitOffline -> {
                localModel?.let { it to TranslateEngineMode.LocalAi }
                    ?: cloudModel?.let { it to TranslateEngineMode.CloudFast }
            }
            TranslateEngineMode.LocalAi -> {
                localModel?.let { it to TranslateEngineMode.LocalAi }
                    ?: cloudModel?.let { it to TranslateEngineMode.CloudFast }
            }
            TranslateEngineMode.CloudFast -> {
                cloudModel?.let { it to TranslateEngineMode.CloudFast }
                    ?: if (cfg.autoFallbackToLocal) localModel?.let { it to TranslateEngineMode.LocalAi } else null
            }
        }
    }

    private suspend fun completeLines(
        model: ChatModel,
        sys: String,
        numberedInput: String,
        expectedCount: Int,
    ): List<String> = withContext(Dispatchers.IO) {
        val reply = model.complete(
            sys,
            listOf(Message(Role.User, listOf(Part.Text(numberedInput)), Author.User)),
            emptyList(),
        )
        val raw = reply.parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }.trim()
        parseNumberedOutput(raw, expectedCount)
    }

    internal fun parseNumberedOutput(raw: String, expectedCount: Int): List<String> {
        val byIndex = HashMap<Int, String>()
        val rawLines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        for (line in rawLines) {
            val match = Regex("""^(\d{1,3})\s*[|.:)\-]\s*(.+)$""").find(line)
            if (match != null) {
                val idx = match.groupValues[1].toIntOrNull()?.minus(1) ?: continue
                if (idx in 0 until expectedCount) {
                    byIndex[idx] = match.groupValues[2].trim()
                }
            }
        }
        return if (byIndex.isNotEmpty()) {
            (0 until expectedCount).map { idx -> byIndex[idx] ?: rawLines.getOrNull(idx).orEmpty() }
        } else {
            (0 until expectedCount).map { idx -> rawLines.getOrNull(idx) ?: rawLines.joinToString(" ") }
        }
    }

    fun copyAllTranslated() {
        val text = _session.value.segments.joinToString("\n") { it.translated }.trim()
        if (text.isEmpty()) return
        val cm = app.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Mika Translation", text))
    }
}
