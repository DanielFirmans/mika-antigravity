package com.wangzan101.mika.translator

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Color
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
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Orchestrates Live Screen Translation across 6 display modes (Live Auto scroll re-translate,
 * Full-Screen In-Place overlay, Area Select, Fixed Region Live, Comic/Manga Bubble Merging, and Floating Panel)
 * and 3 translation engines (ML Kit Offline, Cloud Fast, Local AI).
 */
@OptIn(FlowPreview::class)
class ScreenTranslateManager(private val app: MikaApp) {
    val store = TranslateStore(File(app.filesDir, "settings"))
    val config: StateFlow<TranslateConfig> = store.config

    private val _session = MutableStateFlow(TranslateSessionUi())
    val session: StateFlow<TranslateSessionUi> = _session.asStateFlow()

    private val overlay = LiveTranslateOverlay(app, this)
    private val captureBusy = AtomicBoolean(false)
    @Volatile private var lastShotAtMs = 0L
    private var liveJob: Job? = null

    private val cacheLock = Any()
    private val lruCache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > 250
    }

    fun showFloatingOverlay(scanImmediately: Boolean = false) {
        val service = ScreenAccessibility.instance.value
        if (service == null) {
            _session.update { it.copy(error = tr(R.string.translate_needs_accessibility)) }
            return
        }
        val cfg = store.current()
        overlay.show(service)
        val region = when (cfg.displayMode) {
            TranslateDisplayMode.FixedRegionLive -> cfg.fixedRegion
            else -> _session.value.activeRegion
        }
        _session.update {
            it.copy(
                overlayVisible = true,
                inPlaceHidden = false,
                activeRegion = region,
                error = null,
            )
        }
        if (cfg.displayMode == TranslateDisplayMode.LiveAuto ||
            (cfg.displayMode == TranslateDisplayMode.FixedRegionLive && region != null)
        ) {
            startLiveLoop()
        }
        if (scanImmediately) {
            if (cfg.displayMode == TranslateDisplayMode.AreaSelect ||
                (cfg.displayMode == TranslateDisplayMode.FixedRegionLive && region == null)
            ) {
                startAreaSelection()
            } else {
                app.appScope.launch { captureAndTranslateCurrentScreen(region) }
            }
        }
    }

    fun hideFloatingOverlay() {
        stopLiveLoop()
        overlay.hide()
        _session.update {
            it.copy(
                overlayVisible = false,
                liveActive = false,
                selectingArea = false,
                inPlaceHidden = false,
            )
        }
    }

    fun toggleFloatingOverlay() {
        if (_session.value.overlayVisible) hideFloatingOverlay() else showFloatingOverlay(scanImmediately = false)
    }

    fun setMode(mode: TranslateEngineMode) {
        store.setEngineMode(mode)
    }

    fun setDisplayMode(mode: TranslateDisplayMode) {
        store.setDisplayMode(mode)
        when (mode) {
            TranslateDisplayMode.LiveAuto -> {
                _session.update { it.copy(activeRegion = null, selectingArea = false, inPlaceHidden = false) }
                overlay.setSelectingArea(false)
                if (_session.value.overlayVisible) {
                    startLiveLoop()
                    app.appScope.launch { captureAndTranslateCurrentScreen(null) }
                }
            }
            TranslateDisplayMode.FixedRegionLive -> {
                val fixed = store.current().fixedRegion
                _session.update { it.copy(activeRegion = fixed, inPlaceHidden = false) }
                if (fixed == null && _session.value.overlayVisible) {
                    stopLiveLoop()
                    startAreaSelection()
                } else if (_session.value.overlayVisible && fixed != null) {
                    startLiveLoop()
                    app.appScope.launch { captureAndTranslateCurrentScreen(fixed) }
                }
            }
            TranslateDisplayMode.AreaSelect -> {
                stopLiveLoop()
                _session.update { it.copy(liveActive = false, inPlaceHidden = false) }
                if (_session.value.overlayVisible) {
                    startAreaSelection()
                }
            }
            TranslateDisplayMode.FullScreenInPlace,
            TranslateDisplayMode.ComicManga,
            TranslateDisplayMode.FloatingPanel -> {
                stopLiveLoop()
                _session.update {
                    it.copy(
                        liveActive = false,
                        selectingArea = false,
                        activeRegion = null,
                        inPlaceHidden = false,
                    )
                }
                overlay.setSelectingArea(false)
                if (_session.value.overlayVisible) {
                    app.appScope.launch { captureAndTranslateCurrentScreen(null) }
                }
            }
        }
    }

    fun toggleLive() {
        if (_session.value.liveActive) {
            stopLiveLoop()
        } else {
            startLiveLoop()
            app.appScope.launch { captureAndTranslateCurrentScreen(_session.value.activeRegion) }
        }
    }

    fun startAreaSelection() {
        if (!_session.value.overlayVisible) {
            val service = ScreenAccessibility.instance.value ?: return
            overlay.show(service)
        }
        stopLiveLoop()
        _session.update {
            it.copy(
                overlayVisible = true,
                selectingArea = true,
                liveActive = false,
                inPlaceHidden = false,
                error = null,
            )
        }
        overlay.setSelectingArea(true)
    }

    fun commitAreaSelection(rect: NormalizedRect) {
        val clean = NormalizedRect(
            left = rect.left.coerceIn(0, 960),
            top = rect.top.coerceIn(0, 960),
            right = rect.right.coerceIn(rect.left + 32, 999),
            bottom = rect.bottom.coerceIn(rect.top + 32, 999),
        )
        val cfg = store.current()
        if (cfg.displayMode == TranslateDisplayMode.FixedRegionLive) {
            store.setFixedRegion(clean)
        }
        _session.update {
            it.copy(
                selectingArea = false,
                activeRegion = clean,
                inPlaceHidden = false,
                error = null,
            )
        }
        overlay.setSelectingArea(false)
        if (cfg.displayMode == TranslateDisplayMode.FixedRegionLive) {
            startLiveLoop()
        }
        app.appScope.launch { captureAndTranslateCurrentScreen(clean) }
    }

    fun cancelAreaSelection() {
        _session.update { it.copy(selectingArea = false) }
        overlay.setSelectingArea(false)
    }

    fun toggleInPlaceVisibility() {
        _session.update { it.copy(inPlaceHidden = !it.inPlaceHidden) }
    }

    private fun startLiveLoop() {
        if (liveJob?.isActive == true) return
        val service = ScreenAccessibility.instance.value ?: return
        _session.update { it.copy(liveActive = true) }
        liveJob = app.appScope.launch {
            service.screenContentChanges()
                .debounce { store.current().liveDebounceMs }
                .collect {
                    val cur = _session.value
                    val mode = store.current().displayMode
                    val autoMode = mode == TranslateDisplayMode.LiveAuto || mode == TranslateDisplayMode.FixedRegionLive
                    if (cur.overlayVisible && cur.liveActive && autoMode && !cur.selectingArea && !cur.inPlaceHidden) {
                        val region = if (mode == TranslateDisplayMode.FixedRegionLive) {
                            cur.activeRegion ?: store.current().fixedRegion
                        } else null
                        if (mode != TranslateDisplayMode.FixedRegionLive || region != null) {
                            captureAndTranslateCurrentScreen(region)
                        }
                    }
                }
        }
    }

    private fun stopLiveLoop() {
        liveJob?.cancel()
        liveJob = null
        _session.update { it.copy(liveActive = false) }
    }

    suspend fun captureAndTranslateCurrentScreen() {
        captureAndTranslateCurrentScreen(null)
    }

    suspend fun captureAndTranslateCurrentScreen(regionOverride: NormalizedRect? = null) {
        val service = ScreenAccessibility.instance.value
        if (service == null) {
            _session.update { it.copy(scanning = false, error = tr(R.string.translate_needs_accessibility)) }
            return
        }
        if (!captureBusy.compareAndSet(false, true)) return
        val startedAt = System.currentTimeMillis()
        try {
            val sinceLast = startedAt - lastShotAtMs
            if (sinceLast in 0 until 1150L) {
                delay(1150L - sinceLast)
            }
            _session.update { it.copy(scanning = true, error = null) }

            val cfg = store.current()
            val effectiveRegion = regionOverride ?: when (cfg.displayMode) {
                TranslateDisplayMode.FixedRegionLive -> _session.value.activeRegion ?: cfg.fixedRegion
                TranslateDisplayMode.AreaSelect -> _session.value.activeRegion
                else -> null
            }

            val overlays = service.overlays()
            lastShotAtMs = System.currentTimeMillis()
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

            val extracted: List<OcrStyledLine> = withContext(Dispatchers.Default) {
                when (shot) {
                    is ScreenAccessibility.MainShot.Secure -> emptyList()
                    is ScreenAccessibility.MainShot.Failed -> {
                        read?.texts?.mapNotNull { t ->
                            val clean = t.trim()
                            if (clean.length >= 2) OcrStyledLine(clean, emptyList()) else null
                        }.orEmpty()
                    }
                    is ScreenAccessibility.MainShot.Ok -> {
                        val bmp = shot.bitmap
                        try {
                            val rawOcr: List<Pair<String, List<Int>>> = if (effectiveRegion != null && bmp.width >= 24 && bmp.height >= 24) {
                                val pxLeft = ((effectiveRegion.left.coerceIn(0, 998) / 999f) * bmp.width).toInt().coerceIn(0, bmp.width - 24)
                                val pxTop = ((effectiveRegion.top.coerceIn(0, 998) / 999f) * bmp.height).toInt().coerceIn(0, bmp.height - 24)
                                val pxRight = ((effectiveRegion.right.coerceIn(1, 999) / 999f) * bmp.width).toInt().coerceIn(pxLeft + 24, bmp.width)
                                val pxBottom = ((effectiveRegion.bottom.coerceIn(1, 999) / 999f) * bmp.height).toInt().coerceIn(pxTop + 24, bmp.height)
                                val cropped = Bitmap.createBitmap(bmp, pxLeft, pxTop, pxRight - pxLeft, pxBottom - pxTop)
                                val cropOcr = try {
                                    val copyForOcr = cropped.copy(Bitmap.Config.ARGB_8888, false)
                                    withTimeoutOrNull(7_000L) { PhoneOcr.read(copyForOcr) }.orEmpty()
                                } finally {
                                    if (cropped !== bmp && !cropped.isRecycled) cropped.recycle()
                                }
                                cropOcr.map { line -> line.text to remapCroppedBox(line.bounds, effectiveRegion) }
                            } else {
                                val copyForOcr = bmp.copy(Bitmap.Config.ARGB_8888, false)
                                withTimeoutOrNull(7_000L) { PhoneOcr.read(copyForOcr) }.orEmpty()
                                    .map { it.text to it.bounds }
                            }

                            val sanitized = rawOcr
                                .map { (txt, box) -> txt.replace('\n', ' ').trim() to box }
                                .filter { (txt, _) -> txt.length >= 2 && !txt.all { ch -> ch.isDigit() || !ch.isLetterOrDigit() } }

                            val deduped = deduplicateOcrLines(sanitized)
                            val finalLines = if (cfg.displayMode == TranslateDisplayMode.ComicManga) {
                                mergeComicBubbles(deduped)
                            } else {
                                deduped
                            }.take(36)

                            if (finalLines.isNotEmpty()) {
                                finalLines.map { (text, box) ->
                                    val (bg, fg) = sampleBoxColors(bmp, box)
                                    OcrStyledLine(
                                        text = text,
                                        box = box,
                                        bgColorArgb = bg,
                                        textColorArgb = fg,
                                        isBubble = cfg.displayMode == TranslateDisplayMode.ComicManga,
                                    )
                                }
                            } else {
                                read?.texts?.mapNotNull { t ->
                                    val clean = t.trim()
                                    if (clean.length >= 2) OcrStyledLine(clean, emptyList()) else null
                                }.orEmpty()
                            }
                        } finally {
                            if (!bmp.isRecycled) bmp.recycle()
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

            if (extracted.isEmpty()) {
                _session.update {
                    it.copy(
                        scanning = false,
                        sourceAppLabel = appLabel,
                        activeRegion = effectiveRegion,
                        segments = emptyList(),
                        error = tr(R.string.translate_no_text_found),
                    )
                }
                return
            }

            val (translatedList, engineUsed) = translateLinesBatchCached(extracted.map { it.text })
            val combined = extracted.mapIndexed { idx, item ->
                TranslatedSegment(
                    original = item.text,
                    translated = translatedList.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: item.text,
                    box = item.box,
                    bgColorArgb = item.bgColorArgb,
                    textColorArgb = item.textColorArgb,
                    isBubble = item.isBubble,
                )
            }
            val elapsed = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
            overlay.show(service)
            _session.update {
                it.copy(
                    overlayVisible = true,
                    scanning = false,
                    activeRegion = effectiveRegion,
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
        } finally {
            captureBusy.set(false)
        }
    }

    suspend fun translateSingleText(rawText: String): Result<Pair<String, TranslateEngineMode>> {
        val text = rawText.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException("Empty text"))
        return runCatching {
            val (lines, used) = translateLinesBatchCached(listOf(text))
            (lines.firstOrNull() ?: text) to used
        }
    }

    private suspend fun translateLinesBatchCached(lines: List<String>): Pair<List<String>, TranslateEngineMode> {
        val cfg = store.current()
        val keyPrefix = "${cfg.targetLanguage}|${cfg.engineMode.name}|"
        val cachedResults = arrayOfNulls<String>(lines.size)
        val missingTexts = ArrayList<String>()
        val missingIndices = ArrayList<Int>()

        synchronized(cacheLock) {
            lines.forEachIndexed { idx, line ->
                val hit = lruCache[keyPrefix + line]
                if (hit != null) {
                    cachedResults[idx] = hit
                } else {
                    missingTexts += line
                    missingIndices += idx
                }
            }
        }

        if (missingTexts.isEmpty()) {
            return cachedResults.mapIndexed { idx, s -> s ?: lines[idx] } to cfg.engineMode
        }

        val (translatedMissing, usedMode) = translateLinesBatch(missingTexts, cfg)
        synchronized(cacheLock) {
            missingIndices.forEachIndexed { i, origIdx ->
                val translated = translatedMissing.getOrNull(i)?.takeIf { it.isNotBlank() } ?: lines[origIdx]
                cachedResults[origIdx] = translated
                lruCache[keyPrefix + lines[origIdx]] = translated
            }
        }
        return cachedResults.mapIndexed { idx, s -> s ?: lines[idx] } to usedMode
    }

    private suspend fun translateLinesBatch(
        lines: List<String>,
        cfg: TranslateConfig = store.current(),
    ): Pair<List<String>, TranslateEngineMode> {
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

    private fun sampleBoxColors(bmp: Bitmap, box: List<Int>): Pair<Long, Long> {
        if (box.size < 4 || bmp.width <= 2 || bmp.height <= 2 || bmp.isRecycled) {
            return 0xE6141418L to 0xFFF7F7FAL
        }
        val maxX = bmp.width - 1
        val maxY = bmp.height - 1
        val l = (box[0].coerceIn(0, 999) * maxX) / 999
        val t = (box[1].coerceIn(0, 999) * maxY) / 999
        val r = (box[2].coerceIn(0, 999) * maxX) / 999
        val b = (box[3].coerceIn(0, 999) * maxY) / 999
        val mx = ((l + r) / 2).coerceIn(0, maxX)
        val my = ((t + b) / 2).coerceIn(0, maxY)

        val coords = listOf(
            (l - 2).coerceIn(0, maxX) to my,
            (r + 2).coerceIn(0, maxX) to my,
            mx to (t - 2).coerceIn(0, maxY),
            mx to (b + 2).coerceIn(0, maxY),
            (l + 1).coerceIn(0, maxX) to (t + 1).coerceIn(0, maxY),
            (r - 1).coerceIn(0, maxX) to (b - 1).coerceIn(0, maxY),
        )
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        for ((x, y) in coords) {
            val px = bmp.getPixel(x, y)
            sumR += Color.red(px)
            sumG += Color.green(px)
            sumB += Color.blue(px)
        }
        val avgR = (sumR / coords.size).coerceIn(0L, 255L)
        val avgG = (sumG / coords.size).coerceIn(0L, 255L)
        val avgB = (sumB / coords.size).coerceIn(0L, 255L)
        val bgArgb = 0xEB000000L or (avgR shl 16) or (avgG shl 8) or avgB
        return bgArgb to pickContrastTextColor(bgArgb)
    }

    private data class OcrStyledLine(
        val text: String,
        val box: List<Int>,
        val bgColorArgb: Long = 0xEB141418L,
        val textColorArgb: Long = 0xFFF7F7FAL,
        val isBubble: Boolean = false,
    )
}

/** Removes duplicate OCR hits produced by parallel recognizers on the same screen region. */
internal fun deduplicateOcrLines(lines: List<Pair<String, List<Int>>>): List<Pair<String, List<Int>>> {
    if (lines.size <= 1) return lines
    val kept = ArrayList<Pair<String, List<Int>>>(lines.size)
    for (candidate in lines) {
        val (text, box) = candidate
        if (box.size < 4) {
            if (kept.none { it.first.equals(text, ignoreCase = true) }) kept += candidate
            continue
        }
        val dupIdx = kept.indexOfFirst { (_, existingBox) ->
            existingBox.size >= 4 && (boxIoU(box, existingBox) >= 0.45f || centerInside(box, existingBox))
        }
        if (dupIdx < 0) {
            kept += candidate
        } else if (text.length > kept[dupIdx].first.length) {
            kept[dupIdx] = candidate
        }
    }
    return kept
}

/** Clusters vertically stacked speech-bubble lines into combined blocks for Comic/Manga mode. */
internal fun mergeComicBubbles(lines: List<Pair<String, List<Int>>>): List<Pair<String, List<Int>>> {
    val withBoxes = lines.filter { it.second.size >= 4 }
        .sortedWith(compareBy({ it.second[1] }, { it.second[0] }))
    val noBoxes = lines.filter { it.second.size < 4 }
    if (withBoxes.isEmpty()) return lines

    data class MutableBubble(
        var text: String,
        var l: Int,
        var t: Int,
        var r: Int,
        var b: Int,
    )

    val clusters = ArrayList<MutableBubble>()
    for ((txt, box) in withBoxes) {
        val bl = box[0]
        val bt = box[1]
        val br = box[2]
        val bb = box[3]
        val bw = (br - bl).coerceAtLeast(1)
        val bh = (bb - bt).coerceAtLeast(1)

        val match = clusters.firstOrNull { c ->
            val cw = (c.r - c.l).coerceAtLeast(1)
            val horizOverlap = min(c.r, br) - max(c.l, bl)
            val minWidth = min(cw, bw)
            val centerClose = abs(((c.l + c.r) / 2) - ((bl + br) / 2)) <= max(cw, bw) / 2
            val horizAligned = horizOverlap >= minWidth * 0.25f || centerClose
            val vGap = bt - c.b
            horizAligned && vGap in -bh..max(28, (bh * 0.9f).toInt())
        }
        if (match != null) {
            match.text = "${match.text} $txt"
            match.l = min(match.l, bl)
            match.t = min(match.t, bt)
            match.r = max(match.r, br)
            match.b = max(match.b, bb)
        } else {
            clusters += MutableBubble(txt, bl, bt, br, bb)
        }
    }

    return clusters.map { it.text to listOf(it.l, it.t, it.r, it.b) } + noBoxes
}

/** Projects a normalized [0..999] box from a cropped screenshot back into full-screen [0..999] coordinates. */
internal fun remapCroppedBox(box: List<Int>, region: NormalizedRect): List<Int> {
    if (box.size < 4) return box
    val rw = region.width.coerceAtLeast(1)
    val rh = region.height.coerceAtLeast(1)
    val l = (region.left + (box[0].coerceIn(0, 999) * rw) / 999).coerceIn(0, 999)
    val t = (region.top + (box[1].coerceIn(0, 999) * rh) / 999).coerceIn(0, 999)
    val r = (region.left + (box[2].coerceIn(0, 999) * rw) / 999).coerceIn(l, 999)
    val b = (region.top + (box[3].coerceIn(0, 999) * rh) / 999).coerceIn(t, 999)
    return listOf(l, t, r, b)
}

/** Chooses high-contrast dark or light text ink for a sampled ARGB background color. */
internal fun pickContrastTextColor(bgColorArgb: Long): Long {
    val r = (bgColorArgb shr 16) and 0xFFL
    val g = (bgColorArgb shr 8) and 0xFFL
    val b = bgColorArgb and 0xFFL
    val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
    return if (luminance >= 145.0) 0xFF111114L else 0xFFF7F7FAL
}

private fun boxIoU(a: List<Int>, b: List<Int>): Float {
    val x1 = max(a[0], b[0])
    val y1 = max(a[1], b[1])
    val x2 = min(a[2], b[2])
    val y2 = min(a[3], b[3])
    val inter = max(0, x2 - x1) * max(0, y2 - y1)
    if (inter <= 0) return 0f
    val areaA = max(1, a[2] - a[0]) * max(1, a[3] - a[1])
    val areaB = max(1, b[2] - b[0]) * max(1, b[3] - b[1])
    return inter.toFloat() / max(1, areaA + areaB - inter).toFloat()
}

private fun centerInside(a: List<Int>, b: List<Int>): Boolean {
    val cxA = (a[0] + a[2]) / 2
    val cyA = (a[1] + a[3]) / 2
    val inB = cxA in b[0]..b[2] && cyA in b[1]..b[3]
    val cxB = (b[0] + b[2]) / 2
    val cyB = (b[1] + b[3]) / 2
    val inA = cxB in a[0]..a[2] && cyB in a[1]..a[3]
    return inB || inA
}
