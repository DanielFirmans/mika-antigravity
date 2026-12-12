package com.wangzan101.mika.translator

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.mikaPressClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.a11y.OverlayDrag
import com.wangzan101.mika.cap.phone.a11y.OverlayPlacement
import com.wangzan101.mika.cap.phone.a11y.OverlayWindow
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Coordinates 3 Accessibility overlays for Live Screen Translation:
 * 1. [canvasWindow]: Non-touchable full-screen canvas rendering in-place translations over original boxes.
 * 2. [areaSelectWindow]: Interactive drag-box selector enabled only during [TranslateSessionUi.selectingArea].
 * 3. [controlWindow]: Compact draggable floating pill (and scrollable panel in [TranslateDisplayMode.FloatingPanel]).
 */
internal class LiveTranslateOverlay(
    private val app: MikaApp,
    private val manager: ScreenTranslateManager,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var canvasWindow: OverlayWindow? = null
    private var areaSelectWindow: OverlayWindow? = null
    private var controlWindow: OverlayWindow? = null
    private var xOffset = 28
    private var yOffset = 220

    private inline fun onMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun show(service: ScreenAccessibility) = onMain {
        if (controlWindow?.isOpen == true) return@onMain
        val overlays = service.overlays()

        if (canvasWindow?.isOpen != true) {
            val cw = overlays.open(
                placement = OverlayPlacement(Gravity.TOP or Gravity.START, x = 0, y = 0),
                touchable = false,
            ) {
                MikaTheme { InPlaceTranslationCanvas(manager) }
            }
            if (cw != null) {
                cw.setFullScreen(true)
                cw.fillContent()
                canvasWindow = cw
            }
        }

        if (areaSelectWindow?.isOpen != true) {
            val aw = overlays.open(
                placement = OverlayPlacement(Gravity.TOP or Gravity.START, x = 0, y = 0),
                touchable = false,
            ) {
                MikaTheme { AreaSelectionOverlay(manager) }
            }
            if (aw != null) {
                aw.setFullScreen(true)
                aw.fillContent()
                aw.setVisible(false)
                areaSelectWindow = aw
            }
        }

        val placement = OverlayPlacement(Gravity.TOP or Gravity.END, x = xOffset, y = yOffset)
        val win = overlays.open(placement = placement, touchable = true) {
            MikaTheme {
                LiveTranslateControlCard(
                    manager = manager,
                    onScan = { app.appScope.launch { manager.captureAndTranslateCurrentScreen(manager.session.value.activeRegion) } },
                    onCopy = {
                        manager.copyAllTranslated()
                        Toast.makeText(app, tr(R.string.translate_copied), Toast.LENGTH_SHORT).show()
                    },
                    onClose = { manager.hideFloatingOverlay() },
                )
            }
        }
        if (win != null) {
            var baseX = xOffset
            var baseY = yOffset
            win.draggable(object : OverlayDrag {
                override fun start() {
                    baseX = xOffset
                    baseY = yOffset
                }

                override fun move(dx: Float, dy: Float) {
                    xOffset = (baseX - dx.toInt()).coerceAtLeast(0)
                    yOffset = (baseY + dy.toInt()).coerceAtLeast(48)
                    win.place(OverlayPlacement(Gravity.TOP or Gravity.END, x = xOffset, y = yOffset))
                }

                override fun end(dx: Float, dy: Float) {
                    move(dx, dy)
                }
            })
            controlWindow = win
        }
    }

    fun setSelectingArea(selecting: Boolean) = onMain {
        val aw = areaSelectWindow ?: return@onMain
        if (!aw.isOpen) return@onMain
        aw.setVisible(selecting)
        aw.setTouchable(selecting)
    }

    fun hide() = onMain {
        runCatching { canvasWindow?.close() }
        runCatching { areaSelectWindow?.close() }
        runCatching { controlWindow?.close() }
        canvasWindow = null
        areaSelectWindow = null
        controlWindow = null
    }
}

@Composable
private fun InPlaceTranslationCanvas(manager: ScreenTranslateManager) {
    val cfg by manager.config.collectAsState()
    val ui by manager.session.collectAsState()
    val c = MikaTheme.colors

    if (!ui.overlayVisible || ui.inPlaceHidden || ui.selectingArea || cfg.displayMode == TranslateDisplayMode.FloatingPanel) {
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        val region = ui.activeRegion
        if (region != null && (cfg.displayMode == TranslateDisplayMode.FixedRegionLive || cfg.displayMode == TranslateDisplayMode.AreaSelect)) {
            val rx = (region.left / 999f) * maxW
            val ry = (region.top / 999f) * maxH
            val rw = ((region.width / 999f) * maxW).coerceAtLeast(16f)
            val rh = ((region.height / 999f) * maxH).coerceAtLeast(16f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    color = c.accent.copy(alpha = 0.72f),
                    topLeft = Offset(rx, ry),
                    size = Size(rw, rh),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    ),
                )
            }
        }

        val minHpx = with(density) { 20.dp.toPx() }
        val minWpx = with(density) { 32.dp.toPx() }
        val padPx = with(density) { 2.dp.toPx() }

        ui.segments.forEach { seg ->
            if (seg.box.size >= 4) {
                val l = seg.box[0].coerceIn(0, 999)
                val t = seg.box[1].coerceIn(0, 999)
                val r = seg.box[2].coerceIn(l, 999)
                val b = seg.box[3].coerceIn(t, 999)

                val pxL = ((l / 999f) * maxW - padPx).coerceIn(0f, maxW - minWpx)
                val pxT = ((t / 999f) * maxH - padPx).coerceIn(0f, maxH - minHpx)
                val pxW = (((r - l) / 999f) * maxW + padPx * 2f).coerceIn(minWpx, maxW - pxL)
                val pxH = (((b - t) / 999f) * maxH + padPx * 2f).coerceIn(minHpx, maxH - pxT)

                val wDp = with(density) { pxW.toDp() }
                val hDp = with(density) { pxH.toDp() }
                val bg = Color(seg.bgColorArgb.toInt()).copy(alpha = cfg.overlayOpacity.coerceIn(0.45f, 1.0f))
                val fg = Color(seg.textColorArgb.toInt())
                val shape = RoundedCornerShape(if (seg.isBubble) 12.dp else 5.dp)

                val textLen = seg.translated.length.coerceAtLeast(1)
                val estFontSp = when {
                    seg.isBubble -> (hDp.value * 0.24f).coerceIn(10f, 15f)
                    hDp.value >= 38f -> 13f
                    hDp.value >= 24f && textLen < 28 -> 11.5f
                    else -> 10f
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(pxL.roundToInt(), pxT.roundToInt()) }
                        .size(width = wDp, height = hDp)
                        .clip(shape)
                        .background(bg)
                        .then(
                            if (seg.isBubble) Modifier.border(0.75.dp, fg.copy(alpha = 0.28f), shape)
                            else Modifier
                        )
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    contentAlignment = if (seg.isBubble) Alignment.Center else Alignment.CenterStart,
                ) {
                    Text(
                        text = seg.translated,
                        color = fg,
                        fontSize = estFontSp.sp,
                        lineHeight = (estFontSp + 2f).sp,
                        fontWeight = if (seg.isBubble) FontWeight.Medium else FontWeight.Normal,
                        textAlign = if (seg.isBubble) TextAlign.Center else TextAlign.Start,
                        maxLines = max(1, (hDp.value / (estFontSp + 3f)).roundToInt()),
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AreaSelectionOverlay(manager: ScreenTranslateManager) {
    val c = MikaTheme.colors
    var dragStart by remember { mutableStateOf<Offset?>(null) }
    var dragEnd by remember { mutableStateOf<Offset?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        dragStart = start
                        dragEnd = start
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        dragEnd = change.position
                    },
                )
            },
    ) {
        val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val p1 = dragStart
        val p2 = dragEnd

        if (p1 != null && p2 != null) {
            val l = min(p1.x, p2.x).coerceIn(0f, maxW)
            val t = min(p1.y, p2.y).coerceIn(0f, maxH)
            val r = max(p1.x, p2.x).coerceIn(0f, maxW)
            val b = max(p1.y, p2.y).coerceIn(0f, maxH)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    color = c.accent.copy(alpha = 0.16f),
                    topLeft = Offset(l, t),
                    size = Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f)),
                )
                drawRect(
                    color = c.accent,
                    topLeft = Offset(l, t),
                    size = Size((r - l).coerceAtLeast(1f), (b - t).coerceAtLeast(1f)),
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(18.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(c.surface.copy(alpha = 0.96f))
                .border(1.dp, c.hair, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.translate_area_instruction),
                style = MikaType.Caption,
                color = c.ink,
                textAlign = TextAlign.Center,
            )
            val validSelection = p1 != null && p2 != null && abs(p2.x - p1.x) >= 36f && abs(p2.y - p1.y) >= 24f
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MikaButton(
                    text = stringResource(R.string.cancel),
                    onClick = {
                        dragStart = null
                        dragEnd = null
                        manager.cancelAreaSelection()
                    },
                    kind = ButtonKind.Tonal,
                    size = ButtonSize.Small,
                )
                MikaButton(
                    text = stringResource(R.string.translate_area_confirm),
                    onClick = {
                        if (p1 != null && p2 != null) {
                            val nl = ((min(p1.x, p2.x) / maxW) * 999f).roundToInt()
                            val nt = ((min(p1.y, p2.y) / maxH) * 999f).roundToInt()
                            val nr = ((max(p1.x, p2.x) / maxW) * 999f).roundToInt()
                            val nb = ((max(p1.y, p2.y) / maxH) * 999f).roundToInt()
                            dragStart = null
                            dragEnd = null
                            manager.commitAreaSelection(NormalizedRect(nl, nt, nr, nb))
                        }
                    },
                    enabled = validSelection,
                    size = ButtonSize.Small,
                )
            }
        }
    }
}

@Composable
private fun LiveTranslateControlCard(
    manager: ScreenTranslateManager,
    onScan: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    val cfg by manager.config.collectAsState()
    val ui by manager.session.collectAsState()
    val c = MikaTheme.colors
    var modeMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .widthIn(min = 180.dp, max = if (cfg.displayMode == TranslateDisplayMode.FloatingPanel) 328.dp else 300.dp)
            .clip(MikaShapes.Card)
            .background(c.surface.copy(alpha = 0.94f))
            .border(1.dp, c.hair, MikaShapes.Card)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val isAutoMode = cfg.displayMode == TranslateDisplayMode.LiveAuto || cfg.displayMode == TranslateDisplayMode.FixedRegionLive
            Box(
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(if (ui.liveActive) c.ok else c.accent)
                    .clickable(enabled = !ui.scanning) {
                        if (isAutoMode) manager.toggleLive() else onScan()
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (ui.scanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.8.dp,
                            color = c.onAccent,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(c.onAccent),
                        )
                    }
                    Text(
                        text = when {
                            ui.scanning -> stringResource(R.string.translate_scanning)
                            ui.liveActive -> stringResource(R.string.translate_live_badge)
                            else -> stringResource(R.string.translate_scan_now)
                        },
                        style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                        color = c.onAccent,
                    )
                }
            }

            Box {
                Row(
                    modifier = Modifier
                        .mikaPressClickable(clipShape = MikaShapes.Pill) { modeMenuOpen = true }
                        .background(c.fill)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = displayModeShortLabel(cfg.displayMode),
                        style = MikaType.Micro,
                        color = c.ink,
                    )
                    Icon(
                        imageVector = MikaIcons.ChevronDown,
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(11.dp),
                    )
                }
                MikaDropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }, minWidth = 200.dp) {
                    val modes = TranslateDisplayMode.entries
                    modes.forEachIndexed { idx, mode ->
                        MikaDropdownItem(
                            label = stringResource(displayModeTitleRes(mode)),
                            icon = displayModeVectorIcon(mode),
                            selected = cfg.displayMode == mode,
                            showDividerBelow = idx < modes.lastIndex,
                            onClick = {
                                modeMenuOpen = false
                                manager.setDisplayMode(mode)
                            },
                        )
                    }
                }
            }

            if (cfg.displayMode == TranslateDisplayMode.AreaSelect || cfg.displayMode == TranslateDisplayMode.FixedRegionLive) {
                Icon(
                    imageVector = MikaIcons.Apps,
                    contentDescription = stringResource(R.string.translate_mode_area),
                    tint = c.ink2,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(c.fill)
                        .clickable { manager.startAreaSelection() }
                        .padding(4.dp),
                )
            }

            if (cfg.displayMode != TranslateDisplayMode.FloatingPanel) {
                Icon(
                    imageVector = if (ui.inPlaceHidden) MikaIcons.EyeOff else MikaIcons.Eye,
                    contentDescription = null,
                    tint = if (ui.inPlaceHidden) c.warn else c.ink2,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(c.fill)
                        .clickable { manager.toggleInPlaceVisibility() }
                        .padding(4.dp),
                )
            }

            if (ui.segments.isNotEmpty()) {
                Icon(
                    imageVector = MikaIcons.Doc,
                    contentDescription = stringResource(R.string.tk_copy),
                    tint = c.ink2,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(c.fill)
                        .clickable(onClick = onCopy)
                        .padding(4.dp),
                )
            }

            Icon(
                imageVector = MikaIcons.Close,
                contentDescription = stringResource(R.string.translate_hide_overlay),
                tint = c.ink2,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(c.fill)
                    .clickable(onClick = onClose)
                    .padding(4.dp),
            )
        }

        ui.error?.let { err ->
            Text(text = err, style = MikaType.Micro, color = c.bad)
        }

        if (cfg.displayMode == TranslateDisplayMode.FloatingPanel && ui.segments.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${ui.sourceAppLabel ?: "Screen"} -> ${cfg.targetLanguage}",
                    style = MikaType.Micro,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                val engineStr = when (ui.engineUsed) {
                    TranslateEngineMode.MlKitOffline -> "ML Kit"
                    TranslateEngineMode.LocalAi -> "Local"
                    else -> "Cloud"
                }
                Text(
                    text = "$engineStr • ${ui.elapsedMs}ms",
                    style = MikaType.Micro,
                    color = c.accent,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ui.segments.forEach { seg ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MikaShapes.Chip)
                            .background(c.fill)
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                    ) {
                        Text(text = seg.translated, style = MikaType.Body, color = c.ink)
                        Text(
                            text = seg.original,
                            style = MikaType.Micro,
                            color = c.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else if (ui.segments.isNotEmpty() && !ui.scanning) {
            val engineStr = when (ui.engineUsed) {
                TranslateEngineMode.MlKitOffline -> "ML Kit"
                TranslateEngineMode.LocalAi -> "Local"
                else -> "Cloud"
            }
            Text(
                text = "${ui.segments.size} • $engineStr • ${ui.elapsedMs}ms",
                style = MikaType.Micro,
                color = c.ink3,
            )
        }
    }
}

private fun displayModeShortLabel(mode: TranslateDisplayMode): String = when (mode) {
    TranslateDisplayMode.LiveAuto -> "Live"
    TranslateDisplayMode.FullScreenInPlace -> "In-Place"
    TranslateDisplayMode.AreaSelect -> "Area"
    TranslateDisplayMode.FixedRegionLive -> "Fixed"
    TranslateDisplayMode.ComicManga -> "Comic"
    TranslateDisplayMode.FloatingPanel -> "Panel"
}

private fun displayModeTitleRes(mode: TranslateDisplayMode): Int = when (mode) {
    TranslateDisplayMode.LiveAuto -> R.string.translate_mode_live_auto
    TranslateDisplayMode.FullScreenInPlace -> R.string.translate_mode_inplace
    TranslateDisplayMode.AreaSelect -> R.string.translate_mode_area
    TranslateDisplayMode.FixedRegionLive -> R.string.translate_mode_fixed_live
    TranslateDisplayMode.ComicManga -> R.string.translate_mode_comic
    TranslateDisplayMode.FloatingPanel -> R.string.translate_mode_panel
}

private fun displayModeVectorIcon(mode: TranslateDisplayMode) = when (mode) {
    TranslateDisplayMode.LiveAuto -> MikaIcons.Ripple
    TranslateDisplayMode.FullScreenInPlace -> MikaIcons.Layers
    TranslateDisplayMode.AreaSelect -> MikaIcons.Scan
    TranslateDisplayMode.FixedRegionLive -> MikaIcons.Pin
    TranslateDisplayMode.ComicManga -> MikaIcons.Chats
    TranslateDisplayMode.FloatingPanel -> MikaIcons.Screens
}
