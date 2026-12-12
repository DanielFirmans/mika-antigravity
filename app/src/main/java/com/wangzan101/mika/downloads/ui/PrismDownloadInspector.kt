package com.wangzan101.mika.downloads.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import com.wangzan101.mika.ui.components.MikaDropdownItem
import com.wangzan101.mika.ui.components.MikaDropdownMenu
import com.wangzan101.mika.ui.components.mikaPressClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wangzan101.mika.R
import com.wangzan101.mika.downloads.DownloadCategory
import com.wangzan101.mika.downloads.DownloadConfig
import com.wangzan101.mika.downloads.DownloadItem
import com.wangzan101.mika.downloads.DownloadLiveTelemetry
import com.wangzan101.mika.downloads.DownloadStatus
import com.wangzan101.mika.downloads.DownloadTelemetryCalc
import com.wangzan101.mika.downloads.SegmentTelemetry
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.util.Locale

private val PRISM_PALETTE = listOf(
    Color(0xFF6366F1),
    Color(0xFF06B6D4),
    Color(0xFF10B981),
    Color(0xFF8B5CF6),
    Color(0xFFF59E0B),
    Color(0xFFEC4899),
    Color(0xFF3B82F6),
    Color(0xFF14B8A6),
)

private val SPEED_LIMIT_PRESETS = listOf(
    500L * 1024L,
    1024L * 1024L,
    2L * 1024L * 1024L,
    5L * 1024L * 1024L,
    10L * 1024L * 1024L,
    25L * 1024L * 1024L,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrismDownloadInspectorSheet(
    item: DownloadItem,
    telemetry: DownloadLiveTelemetry?,
    config: DownloadConfig,
    onDismiss: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onOpenFolder: () -> Unit,
    onToggleLimit: (Boolean, Long) -> Unit,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAllConnections by remember { mutableStateOf(false) }
    var showLimitMenu by remember { mutableStateOf(false) }
    var showCustomLimitDialog by remember { mutableStateOf(false) }
    var customLimitInput by remember { mutableStateOf("") }

    val fallbackSegments = remember(item.id, item.segments, item.totalBytes, item.downloadedBytes, item.status) {
        synthesizeSegments(item)
    }
    val segments = telemetry?.segments?.takeIf { it.isNotEmpty() } ?: fallbackSegments
    val totalConnections = telemetry?.totalConnections ?: segments.size.coerceAtLeast(1)
    val activeConnections = telemetry?.activeConnections ?: if (item.status == DownloadStatus.Downloading) totalConnections else 0
    val currentSpeed = telemetry?.currentSpeedBytesPerSec ?: item.speedBytesPerSec
    val avgSpeed = telemetry?.avgSpeedBytesPerSec ?: currentSpeed
    val peakSpeed = telemetry?.peakSpeedBytesPerSec ?: currentSpeed
    val etaSec = telemetry?.etaSeconds ?: DownloadTelemetryCalc.computeEtaSeconds(item.downloadedBytes, item.totalBytes, currentSpeed)
    val history = telemetry?.speedHistory.orEmpty()
    val resumable = telemetry?.resumable ?: (item.acceptsRanges || item.segments > 1)
    val progressFrac = item.progressFraction ?: if (item.status == DownloadStatus.Completed) 1f else 0f
    val pctText = String.format(Locale.US, "%.1f%%", progressFrac * 100f)

    val statusLabel = when (item.status) {
        DownloadStatus.Queued -> stringResource(R.string.downloads_status_queued)
        DownloadStatus.Resolving -> stringResource(R.string.downloads_status_resolving)
        DownloadStatus.Downloading -> stringResource(R.string.downloads_status_active)
        DownloadStatus.Paused -> stringResource(R.string.downloads_status_paused)
        DownloadStatus.Completed -> stringResource(R.string.downloads_status_done)
        DownloadStatus.Failed -> stringResource(R.string.downloads_status_failed)
        DownloadStatus.Cancelled -> stringResource(R.string.downloads_status_cancelled)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surface,
        shape = MikaShapes.SheetTop,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            // Top bar: status • % • filename | close
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(MikaShapes.Pill)
                        .background(
                            when (item.status) {
                                DownloadStatus.Completed -> c.ok
                                DownloadStatus.Failed -> c.bad
                                DownloadStatus.Downloading -> c.accent
                                else -> c.warn
                            },
                        ),
                )
                Text(
                    text = "$statusLabel • ${(progressFrac * 100f).toInt()}% • ${item.fileName}",
                    style = MikaType.Label,
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(MikaShapes.Pill)
                        .background(c.fill)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(MikaIcons.Close, contentDescription = null, modifier = Modifier.size(16.dp), tint = c.ink2)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // File identity + badges
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Card)
                        .background(c.fill)
                        .border(1.dp, c.hair, MikaShapes.Card)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(MikaShapes.Tile)
                                .background(c.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = inspectorCategoryIcon(item.category),
                                contentDescription = null,
                                tint = c.accent,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.fileName,
                                style = MikaType.BodyStrong,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.originalUrl,
                                style = MikaType.Micro,
                                color = c.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(MikaShapes.Pill)
                                .background(c.surface)
                                .clickable {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(ClipData.newPlainText("Download URL", item.originalUrl))
                                    Toast.makeText(context, R.string.downloads_url_copied, Toast.LENGTH_SHORT).show()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.Copy, contentDescription = null, modifier = Modifier.size(15.dp), tint = c.ink2)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = statusLabel,
                            style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                            color = c.accent,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(c.accentSoft)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                        if (resumable) {
                            Text(
                                text = stringResource(R.string.downloads_resumable),
                                style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                                color = c.ok,
                                modifier = Modifier
                                    .clip(MikaShapes.Pill)
                                    .background(c.okSoft)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = item.sourceKind,
                            style = MikaType.Micro,
                            color = c.ink2,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(c.surface)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }

                // Hero stats + main bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Card)
                        .background(c.fill)
                        .border(1.dp, c.hair, MikaShapes.Card)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(
                            text = pctText,
                            style = MikaType.LargeTitle.copy(fontSize = 30.sp, fontWeight = FontWeight.Bold),
                            color = c.ink,
                        )
                        Text(
                            text = buildString {
                                append(DownloadTelemetryCalc.formatBytes(item.downloadedBytes))
                                if (item.totalBytes > 0L) {
                                    append(" of ").append(DownloadTelemetryCalc.formatBytes(item.totalBytes))
                                }
                            },
                            style = MikaType.Caption,
                            color = c.ink2,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(MikaShapes.Pill)
                            .background(c.surface),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFrac.coerceIn(0f, 1f))
                                .height(8.dp)
                                .clip(MikaShapes.Pill)
                                .background(c.accent),
                        )
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        MetricColumn(
                            label = stringResource(R.string.downloads_inspector_speed),
                            value = if (currentSpeed > 0L) "${DownloadTelemetryCalc.formatBytes(currentSpeed)}/s" else "0 B/s",
                            modifier = Modifier.weight(1f),
                        )
                        MetricColumn(
                            label = stringResource(R.string.downloads_inspector_eta),
                            value = DownloadTelemetryCalc.formatEta(etaSec),
                            modifier = Modifier.weight(1f),
                        )
                        MetricColumn(
                            label = stringResource(R.string.downloads_inspector_connections),
                            value = "$activeConnections / $totalConnections",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // File Map (multi-segment colored strip)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Card)
                        .background(c.fill)
                        .border(1.dp, c.hair, MikaShapes.Card)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.downloads_inspector_file_map), style = MikaType.Label, color = c.ink2)
                        Text("${segments.size} segments", style = MikaType.Micro, color = c.ink3)
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(MikaShapes.Chip)
                            .background(c.surface),
                    ) {
                        val n = segments.size.coerceAtLeast(1)
                        val gap = 2.dp.toPx()
                        val segW = ((size.width - gap * (n - 1)) / n).coerceAtLeast(2f)
                        segments.forEachIndexed { i, seg ->
                            val x = i * (segW + gap)
                            val col = PRISM_PALETTE[i % PRISM_PALETTE.size]
                            drawRoundRect(
                                color = col.copy(alpha = 0.22f),
                                topLeft = Offset(x, 0f),
                                size = Size(segW, size.height),
                                cornerRadius = CornerRadius(4f, 4f),
                            )
                            val fillW = (segW * seg.progress).coerceAtLeast(if (seg.progress > 0f) 2f else 0f)
                            if (fillW > 0f) {
                                drawRoundRect(
                                    color = col,
                                    topLeft = Offset(x, 0f),
                                    size = Size(fillW, size.height),
                                    cornerRadius = CornerRadius(4f, 4f),
                                )
                            }
                        }
                    }
                }

                // Connections (per-ray table)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Card)
                        .background(c.fill)
                        .border(1.dp, c.hair, MikaShapes.Card)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.downloads_inspector_connections), style = MikaType.Label, color = c.ink2)
                        Text("$activeConnections / $totalConnections", style = MikaType.Micro, color = c.ink3)
                    }
                    val visibleCount = if (showAllConnections) segments.size else minOf(segments.size, 12)
                    segments.take(visibleCount).forEachIndexed { idx, seg ->
                        val col = PRISM_PALETTE[idx % PRISM_PALETTE.size]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = String.format(Locale.US, "%02d", seg.index),
                                style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                                color = c.ink3,
                                modifier = Modifier.width(20.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(MikaShapes.Pill)
                                    .background(c.surface),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(seg.progress)
                                        .height(6.dp)
                                        .clip(MikaShapes.Pill)
                                        .background(col),
                                )
                            }
                            Text(
                                text = "${DownloadTelemetryCalc.formatBytes(seg.startByte)}–${DownloadTelemetryCalc.formatBytes(seg.endByte)}",
                                style = MikaType.Micro,
                                color = c.ink3,
                                maxLines = 1,
                                modifier = Modifier.width(96.dp),
                            )
                            Text(
                                text = when {
                                    seg.done || seg.progress >= 1f -> stringResource(R.string.downloads_status_done)
                                    seg.speedBytesPerSec > 0L -> "${DownloadTelemetryCalc.formatBytes(seg.speedBytesPerSec)}/s"
                                    seg.active -> "…"
                                    else -> "Idle"
                                },
                                style = MikaType.Micro.copy(fontWeight = FontWeight.Medium),
                                color = if (seg.speedBytesPerSec > 0L) col else c.ink2,
                                maxLines = 1,
                                modifier = Modifier.width(62.dp),
                            )
                        }
                    }
                    if (segments.size > 12) {
                        Text(
                            text = if (showAllConnections) stringResource(R.string.downloads_inspector_show_less)
                            else stringResource(R.string.downloads_inspector_more_connections, segments.size - 12),
                            style = MikaType.Label,
                            color = c.accent,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .clickable { showAllConnections = !showAllConnections }
                                .padding(vertical = 4.dp, horizontal = 6.dp),
                        )
                    }
                }

                // Speed chart (60s window)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Card)
                        .background(c.fill)
                        .border(1.dp, c.hair, MikaShapes.Card)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(R.string.downloads_inspector_speed), style = MikaType.Label, color = c.ink2)
                        Text("60s window", style = MikaType.Micro, color = c.ink3)
                    }
                    SpeedAreaChart(
                        samples = if (history.isNotEmpty()) history else listOf(0L, currentSpeed),
                        accent = c.accent,
                        gridColor = c.hair,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clip(MikaShapes.Chip)
                            .background(c.surface)
                            .padding(8.dp),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedStatTile(
                            label = stringResource(R.string.downloads_inspector_now),
                            value = "${DownloadTelemetryCalc.formatBytes(currentSpeed)}/s",
                            modifier = Modifier.weight(1f),
                        )
                        SpeedStatTile(
                            label = stringResource(R.string.downloads_inspector_average),
                            value = "${DownloadTelemetryCalc.formatBytes(avgSpeed)}/s",
                            modifier = Modifier.weight(1f),
                        )
                        SpeedStatTile(
                            label = stringResource(R.string.downloads_inspector_peak),
                            value = "${DownloadTelemetryCalc.formatBytes(peakSpeed)}/s",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Bottom Action Bar: Speed Limit dropdown | Cancel | Folder | Pause/Resume
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    val limitValueLabel = if (!config.speedLimitEnabled) {
                        stringResource(R.string.downloads_limit_unlimited)
                    } else {
                        "${DownloadTelemetryCalc.formatBytes(config.speedLimitBytesPerSec)}/s"
                    }
                    Row(
                        modifier = Modifier
                            .mikaPressClickable(clipShape = MikaShapes.Pill) { showLimitMenu = true }
                            .background(if (config.speedLimitEnabled) c.accentSoft else c.fill)
                            .border(0.8.dp, if (config.speedLimitEnabled) c.accent else c.hair, MikaShapes.Pill)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = MikaIcons.Speedometer,
                            contentDescription = null,
                            tint = if (config.speedLimitEnabled) c.accent else c.ink2,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "${stringResource(R.string.downloads_inspector_limit)} $limitValueLabel",
                            style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
                            color = if (config.speedLimitEnabled) c.accent else c.ink2,
                            maxLines = 1,
                        )
                        Icon(
                            imageVector = MikaIcons.ChevronDown,
                            contentDescription = null,
                            tint = if (config.speedLimitEnabled) c.accent else c.ink3,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    MikaDropdownMenu(
                        expanded = showLimitMenu,
                        onDismissRequest = { showLimitMenu = false },
                        minWidth = 176.dp,
                    ) {
                        MikaDropdownItem(
                            label = stringResource(R.string.downloads_limit_unlimited),
                            icon = MikaIcons.Bolt,
                            selected = !config.speedLimitEnabled,
                            onClick = {
                                onToggleLimit(false, config.speedLimitBytesPerSec)
                                showLimitMenu = false
                            },
                        )
                        SPEED_LIMIT_PRESETS.forEach { presetBytes ->
                            val isSelected = config.speedLimitEnabled && config.speedLimitBytesPerSec == presetBytes
                            MikaDropdownItem(
                                label = "${DownloadTelemetryCalc.formatBytes(presetBytes)}/s",
                                icon = MikaIcons.Speedometer,
                                selected = isSelected,
                                onClick = {
                                    onToggleLimit(true, presetBytes)
                                    showLimitMenu = false
                                },
                            )
                        }
                        MikaDropdownItem(
                            label = stringResource(R.string.downloads_limit_custom),
                            icon = MikaIcons.Sliders,
                            showDividerBelow = false,
                            onClick = {
                                customLimitInput = (config.speedLimitBytesPerSec / (1024L * 1024L)).coerceAtLeast(1L).toString()
                                showLimitMenu = false
                                showCustomLimitDialog = true
                            },
                        )
                    }
                }
                if (showCustomLimitDialog) {
                    AlertDialog(
                        onDismissRequest = { showCustomLimitDialog = false },
                        title = { Text(stringResource(R.string.downloads_limit_custom)) },
                        text = {
                            OutlinedTextField(
                                value = customLimitInput,
                                onValueChange = { customLimitInput = it },
                                singleLine = true,
                                label = { Text("MB/s") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val mb = customLimitInput.replace(',', '.').toDoubleOrNull()
                                    if (mb != null && mb > 0.0) {
                                        val bytes = (mb * 1024.0 * 1024.0).toLong().coerceAtLeast(16L * 1024L)
                                        onToggleLimit(true, bytes)
                                        showCustomLimitDialog = false
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.finance_save))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCustomLimitDialog = false }) {
                                Text(stringResource(R.string.cancel))
                            }
                        },
                    )
                }

                Spacer(Modifier.weight(1f))

                if (item.isActive || item.status == DownloadStatus.Paused) {
                    MikaButton(
                        text = stringResource(R.string.downloads_cancel),
                        onClick = onCancel,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                }
                MikaButton(
                    text = stringResource(R.string.downloads_inspector_folder),
                    onClick = onOpenFolder,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
                if (item.isActive) {
                    MikaButton(
                        text = stringResource(R.string.downloads_pause),
                        onClick = onPause,
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                    )
                } else if (item.status == DownloadStatus.Paused || item.status == DownloadStatus.Failed) {
                    MikaButton(
                        text = stringResource(R.string.downloads_resume),
                        onClick = onResume,
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MikaType.Micro, color = c.ink3)
        Text(value, style = MikaType.BodyStrong, color = c.ink, maxLines = 1)
    }
}

@Composable
private fun SpeedStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val c = MikaTheme.colors
    Column(
        modifier = modifier
            .clip(MikaShapes.Tile)
            .background(c.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MikaType.Micro, color = c.ink3)
        Text(value, style = MikaType.Label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SpeedAreaChart(
    samples: List<Long>,
    accent: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val pts = if (samples.size >= 2) samples else listOf(0L, samples.firstOrNull() ?: 0L)
        val maxVal = (pts.maxOrNull() ?: 1L).coerceAtLeast(1024L).toFloat()
        val w = size.width
        val h = size.height

        for (i in 1..2) {
            val y = h * (i / 3f)
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
        }

        val stepX = w / (pts.size - 1).coerceAtLeast(1)
        val linePath = Path()
        val areaPath = Path()
        pts.forEachIndexed { index, v ->
            val x = index * stepX
            val y = h - ((v / maxVal).coerceIn(0f, 1f) * (h - 4.dp.toPx())) - 2.dp.toPx()
            if (index == 0) {
                linePath.moveTo(x, y)
                areaPath.moveTo(x, h)
                areaPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                areaPath.lineTo(x, y)
            }
        }
        areaPath.lineTo(w, h)
        areaPath.close()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(listOf(accent.copy(alpha = 0.35f), accent.copy(alpha = 0.02f))),
        )
        drawPath(
            path = linePath,
            color = accent,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun synthesizeSegments(item: DownloadItem): List<SegmentTelemetry> {
    val count = item.segments.coerceIn(1, 16)
    val total = item.totalBytes.takeIf { it > 0L } ?: item.downloadedBytes.coerceAtLeast(1L)
    val chunk = (total / count).coerceAtLeast(1L)
    val overallDone = item.status == DownloadStatus.Completed
    val frac = item.progressFraction ?: if (overallDone) 1f else 0f
    return (0 until count).map { idx ->
        val start = idx * chunk
        val end = if (idx == count - 1) total - 1L else ((idx + 1) * chunk - 1L).coerceAtLeast(start)
        val segLen = (end - start + 1L).coerceAtLeast(1L)
        val dl = if (overallDone) segLen else (segLen * frac).toLong()
        SegmentTelemetry(
            index = idx + 1,
            startByte = start,
            endByte = end,
            downloadedBytes = dl,
            speedBytesPerSec = if (item.status == DownloadStatus.Downloading) item.speedBytesPerSec / count else 0L,
            active = item.status == DownloadStatus.Downloading,
            done = overallDone || dl >= segLen,
        )
    }
}

private fun inspectorCategoryIcon(cat: DownloadCategory) = when (cat) {
    DownloadCategory.Video -> MikaIcons.Play
    DownloadCategory.Audio -> MikaIcons.Sound
    DownloadCategory.Document -> MikaIcons.Doc
    DownloadCategory.App -> MikaIcons.Apps
    DownloadCategory.Archive -> MikaIcons.Archive
    DownloadCategory.Image -> MikaIcons.Photo
    DownloadCategory.All, DownloadCategory.Other -> MikaIcons.Download
}
