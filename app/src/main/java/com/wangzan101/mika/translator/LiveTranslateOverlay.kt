package com.wangzan101.mika.translator

import android.view.Gravity
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.a11y.OverlayDrag
import com.wangzan101.mika.cap.phone.a11y.OverlayPlacement
import com.wangzan101.mika.cap.phone.a11y.OverlayWindow
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * Floating draggable Accessibility overlay window for 1-tap Live Screen Translation over any app.
 */
internal class LiveTranslateOverlay(
    private val app: MikaApp,
    private val manager: ScreenTranslateManager,
) {
    private var window: OverlayWindow? = null
    private var xOffset = 28
    private var yOffset = 220

    fun show(service: ScreenAccessibility) {
        if (window?.isOpen == true) return
        val overlays = service.overlays()
        val placement = OverlayPlacement(Gravity.TOP or Gravity.END, x = xOffset, y = yOffset)
        val win = overlays.open(placement = placement, touchable = true) {
            MikaTheme {
                LiveTranslateCard(
                    manager = manager,
                    onScan = { app.appScope.launch { manager.captureAndTranslateCurrentScreen() } },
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
            window = win
        }
    }

    fun hide() {
        runCatching { window?.close() }
        window = null
    }
}

@Composable
private fun LiveTranslateCard(
    manager: ScreenTranslateManager,
    onScan: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
) {
    val cfg by manager.config.collectAsState()
    val ui by manager.session.collectAsState()
    val c = MikaTheme.colors
    var expanded by remember(ui.segments, ui.error) {
        mutableStateOf(ui.segments.isNotEmpty() || ui.error != null || ui.scanning)
    }

    Column(
        modifier = Modifier
            .widthIn(min = 170.dp, max = 328.dp)
            .clip(MikaShapes.Card)
            .background(c.surface.copy(alpha = 0.96f))
            .border(1.dp, c.hair, MikaShapes.Card)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.accent)
                    .clickable(enabled = !ui.scanning, onClick = onScan)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (ui.scanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = c.onAccent,
                        )
                    } else {
                        Icon(MikaIcons.Globe, contentDescription = null, modifier = Modifier.size(14.dp), tint = c.onAccent)
                    }
                    Text(
                        text = stringResource(if (ui.scanning) R.string.translate_scanning else R.string.translate_scan_now),
                        style = MikaType.Label,
                        color = c.onAccent,
                    )
                }
            }

            // Quick switch between ML Kit Offline, Cloud Fast, and Local AI directly from overlay
            Text(
                text = when (cfg.engineMode) {
                    TranslateEngineMode.MlKitOffline -> "ML Kit"
                    TranslateEngineMode.CloudFast -> "Cloud"
                    TranslateEngineMode.LocalAi -> "Local AI"
                },
                style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                color = c.accent,
                modifier = Modifier
                    .clip(MikaShapes.Pill)
                    .background(c.accentSoft)
                    .clickable {
                        val next = when (cfg.engineMode) {
                            TranslateEngineMode.MlKitOffline -> TranslateEngineMode.CloudFast
                            TranslateEngineMode.CloudFast -> TranslateEngineMode.LocalAi
                            TranslateEngineMode.LocalAi -> TranslateEngineMode.MlKitOffline
                        }
                        manager.setMode(next)
                    }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            )

            Spacer(Modifier.weight(1f))

            if (ui.segments.isNotEmpty()) {
                Icon(
                    imageVector = MikaIcons.Copy,
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onCopy)
                        .padding(2.dp),
                )
            }

            Icon(
                imageVector = MikaIcons.Close,
                contentDescription = null,
                tint = c.ink2,
                modifier = Modifier
                    .size(20.dp)
                    .clickable {
                        if (expanded && ui.segments.isNotEmpty()) expanded = false else onClose()
                    }
                    .padding(2.dp),
            )
        }

        if (expanded) {
            ui.error?.let { err ->
                Text(
                    text = err,
                    style = MikaType.Caption,
                    color = c.bad,
                )
            }

            if (ui.segments.isNotEmpty()) {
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
                        .heightIn(max = 280.dp)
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
                            Text(
                                text = seg.translated,
                                style = MikaType.Body,
                                color = c.ink,
                            )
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
            }
        }
    }
}
