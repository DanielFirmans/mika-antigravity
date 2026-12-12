package com.wangzan101.mika.downloads.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.downloads.DownloadCategory
import com.wangzan101.mika.downloads.DownloadItem
import com.wangzan101.mika.downloads.DownloadStatus
import com.wangzan101.mika.downloads.EmbeddedMediaEngine
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private enum class DownloadFilter { All, Active, Completed, Failed }

@Composable
fun DownloadsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.downloads }
    val state by manager.state.collectAsState()
    val telemetryMap by manager.telemetry.collectAsState()
    val scope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf("") }
    var filenameInput by remember { mutableStateOf("") }
    var audioOnly by remember { mutableStateOf(false) }
    var updatingYtdlp by remember { mutableStateOf(false) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(DownloadFilter.All) }
    var openNotice by remember { mutableStateOf<String?>(null) }
    var inspectedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        clipboardUrl = readClipboardUrl(context)
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val label = DocumentsContract.getTreeDocumentId(uri).substringAfter(':')
                .ifBlank { uri.lastPathSegment ?: uri.toString() }
            manager.store.setCustomFolder(uri.toString(), label.ifBlank { "Custom Folder" })
        }
    }

    val filtered = remember(state.items, filter) {
        when (filter) {
            DownloadFilter.All -> state.items
            DownloadFilter.Active -> state.items.filter { it.isActive || it.status == DownloadStatus.Paused }
            DownloadFilter.Completed -> state.items.filter { it.status == DownloadStatus.Completed }
            DownloadFilter.Failed -> state.items.filter { it.status == DownloadStatus.Failed || it.status == DownloadStatus.Cancelled }
        }
    }

    PageScaffold(
        title = stringResource(R.string.downloads_title),
        onBack = onBack,
    ) {
        GroupLabel(stringResource(R.string.downloads_add_heading))
        GroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MikaSpace.S16),
                verticalArrangement = Arrangement.spacedBy(MikaSpace.S12),
            ) {
                clipboardUrl?.takeIf { it != urlInput.trim() }?.let { clip ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .mikaPressClickable(clipShape = MikaShapes.Chip) { urlInput = clip }
                            .background(MikaTheme.colors.accentSoft)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(MikaIcons.Link, contentDescription = null, modifier = Modifier.size(16.dp), tint = MikaTheme.colors.accent)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.downloads_clipboard_detected),
                                style = MikaType.Label,
                                color = MikaTheme.colors.accent,
                            )
                            Text(
                                text = clip,
                                style = MikaType.Caption,
                                color = MikaTheme.colors.ink2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = stringResource(R.string.downloads_paste_chip),
                            style = MikaType.Label,
                            color = MikaTheme.colors.accent,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Chip)
                        .background(MikaTheme.colors.fill)
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    if (urlInput.isEmpty()) {
                        Text(
                            text = stringResource(R.string.downloads_url_hint),
                            style = MikaType.Body,
                            color = MikaTheme.colors.ink3,
                        )
                    }
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        textStyle = MikaType.Body.copy(color = MikaTheme.colors.ink),
                        cursorBrush = SolidColor(MikaTheme.colors.accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Chip)
                        .background(MikaTheme.colors.fill)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (filenameInput.isEmpty()) {
                        Text(
                            text = stringResource(R.string.downloads_filename_hint),
                            style = MikaType.Caption,
                            color = MikaTheme.colors.ink3,
                        )
                    }
                    BasicTextField(
                        value = filenameInput,
                        onValueChange = { filenameInput = it },
                        textStyle = MikaType.Caption.copy(color = MikaTheme.colors.ink),
                        cursorBrush = SolidColor(MikaTheme.colors.accent),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        text = stringResource(if (audioOnly) R.string.downloads_mode_audio else R.string.downloads_mode_video),
                        onClick = { audioOnly = !audioOnly },
                        kind = if (audioOnly) ButtonKind.Tonal else ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                    MikaButton(
                        text = if (updatingYtdlp) stringResource(R.string.tk_loading) else stringResource(R.string.downloads_update_ytdlp),
                        onClick = {
                            if (!updatingYtdlp) {
                                updatingYtdlp = true
                                scope.launch {
                                    val res = EmbeddedMediaEngine.updateYoutubeDl(context)
                                    updatingYtdlp = false
                                    openNotice = res.fold(
                                        onSuccess = { "yt-dlp engine: $it" },
                                        onFailure = { it.message ?: "yt-dlp update error" },
                                    )
                                }
                            }
                        },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        enabled = !updatingYtdlp,
                        modifier = Modifier.weight(1f),
                    )
                }

                MikaButton(
                    text = stringResource(R.string.downloads_start_action),
                    onClick = {
                        val trimmed = urlInput.trim()
                        if (trimmed.isNotEmpty()) {
                            manager.enqueue(trimmed, preferredName = filenameInput.trim().takeIf { it.isNotEmpty() }, audioOnly = audioOnly)
                            urlInput = ""
                            filenameInput = ""
                        }
                    },
                    enabled = urlInput.trim().let {
                        it.startsWith("http://", true) ||
                            it.startsWith("https://", true) ||
                            it.startsWith("magnet:", true) ||
                            it.startsWith("ftp://", true) ||
                            it.startsWith("ftps://", true)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        GroupLabel(stringResource(R.string.downloads_settings_heading))
        GroupCard {
            ListRow(
                icon = MikaIcons.Folder,
                title = stringResource(R.string.downloads_folder_title),
                subtitle = state.config.activeFolderLabel,
                tone = TileTone.Accent,
                first = true,
                onClick = { folderPicker.launch(null) },
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (state.config.customFolderUri != null) {
                            MikaButton(
                                text = stringResource(R.string.downloads_folder_reset),
                                onClick = { manager.store.clearCustomFolder() },
                                kind = ButtonKind.Text,
                                size = ButtonSize.Small,
                            )
                        }
                        MikaButton(
                            text = stringResource(R.string.downloads_folder_pick),
                            onClick = { folderPicker.launch(null) },
                            kind = ButtonKind.Tonal,
                            size = ButtonSize.Small,
                        )
                    }
                },
            )
            ListRow(
                icon = MikaIcons.Spark,
                title = stringResource(R.string.downloads_social_extract_title),
                subtitle = stringResource(R.string.downloads_social_extract_sub),
                tone = TileTone.Ok,
                trailing = {
                    MikaSwitch(
                        checked = state.config.extractSocialVideo,
                        onCheckedChange = manager.store::setExtractSocialVideo,
                    )
                },
            )
            ListRow(
                icon = MikaIcons.Download,
                title = stringResource(R.string.downloads_wifi_only_title),
                subtitle = stringResource(R.string.downloads_wifi_only_sub),
                trailing = {
                    MikaSwitch(
                        checked = state.config.wifiOnly,
                        onCheckedChange = manager.store::setWifiOnly,
                    )
                },
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MikaSpace.S16, vertical = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.downloads_segments_title),
                        style = MikaType.BodyStrong,
                        color = MikaTheme.colors.ink,
                    )
                    Text(
                        text = stringResource(R.string.downloads_segments_value, state.config.parallelSegments),
                        style = MikaType.Label,
                        color = MikaTheme.colors.accent,
                    )
                }
                Slider(
                    value = state.config.parallelSegments.toFloat(),
                    onValueChange = { manager.store.setParallelSegments(it.roundToInt()) },
                    valueRange = 1f..16f,
                    steps = 14,
                    colors = SliderDefaults.colors(
                        thumbColor = MikaTheme.colors.accent,
                        activeTrackColor = MikaTheme.colors.accent,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupLabel(stringResource(R.string.downloads_queue_heading))
            if (state.items.any { !it.isActive && it.status != DownloadStatus.Paused }) {
                MikaButton(
                    text = stringResource(R.string.downloads_clear_done),
                    onClick = { manager.store.clearFinished() },
                    kind = ButtonKind.Text,
                    size = ButtonSize.Small,
                )
            }
        }
        val filterOptions = listOf(
            stringResource(R.string.downloads_filter_all),
            stringResource(R.string.downloads_filter_active),
            stringResource(R.string.downloads_filter_done),
            stringResource(R.string.downloads_filter_failed),
        )
        val filterEntries = DownloadFilter.entries
        SegmentedControl(
            options = filterOptions,
            selected = filterEntries.indexOf(filter).coerceAtLeast(0),
            onSelect = { idx -> filter = filterEntries.getOrElse(idx) { DownloadFilter.All } },
        )

        openNotice?.let { msg ->
            Text(
                text = msg,
                style = MikaType.Caption,
                color = MikaTheme.colors.warn,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }

        if (filtered.isEmpty()) {
            GroupCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.downloads_empty),
                        style = MikaType.Body,
                        color = MikaTheme.colors.ink3,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(MikaSpace.S12)) {
                filtered.forEach { item ->
                    DownloadItemCard(
                        item = item,
                        onInspect = { inspectedId = item.id },
                        onPause = { manager.pause(item.id) },
                        onResume = { manager.resume(item.id) },
                        onCancel = { manager.cancel(item.id) },
                        onDelete = { manager.remove(item.id) },
                        onOpen = {
                            if (!manager.openFile(context, item)) {
                                openNotice = context.getString(R.string.downloads_open_unavailable, item.savedPath ?: item.folderLabel)
                            }
                        },
                        onShare = { manager.shareFile(context, item) },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    inspectedId?.let { id ->
        state.items.firstOrNull { it.id == id }?.let { inspectedItem ->
            PrismDownloadInspectorSheet(
                item = inspectedItem,
                telemetry = telemetryMap[id],
                config = state.config,
                onDismiss = { inspectedId = null },
                onPause = { manager.pause(id) },
                onResume = { manager.resume(id) },
                onCancel = { manager.cancel(id) },
                onOpenFolder = {
                    if (!manager.openFile(context, inspectedItem)) {
                        openNotice = context.getString(R.string.downloads_open_unavailable, inspectedItem.savedPath ?: inspectedItem.folderLabel)
                    }
                },
                onToggleLimit = { enabled, bps -> manager.setSpeedLimit(enabled, bps) },
            )
        }
    }
}

@Composable
private fun DownloadItemCard(
    item: DownloadItem,
    onInspect: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
) {
    val c = MikaTheme.colors
    GroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .mikaPressClickable(clipShape = MikaShapes.Card, onClick = onInspect)
                .padding(MikaSpace.S16),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(MikaShapes.Tile)
                        .background(if (item.status == DownloadStatus.Completed) c.okSoft else if (item.status == DownloadStatus.Failed) c.badSoft else c.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = categoryIcon(item.category),
                        contentDescription = null,
                        tint = if (item.status == DownloadStatus.Completed) c.ok else if (item.status == DownloadStatus.Failed) c.bad else c.accent,
                        modifier = Modifier.size(18.dp),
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
                        text = "${item.sourceKind} • ${item.folderLabel}",
                        style = MikaType.Caption,
                        color = c.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                StatusBadge(item.status)
            }

            if (item.isActive || item.status == DownloadStatus.Paused) {
                val frac = item.progressFraction
                if (frac != null) {
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(MikaShapes.Micro),
                        color = c.accent,
                        trackColor = c.fill,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(MikaShapes.Micro),
                        color = c.accent,
                        trackColor = c.fill,
                    )
                }
            }

            val sizeLine = buildString {
                append(formatBytes(item.downloadedBytes))
                if (item.totalBytes > 0L) append(" / ").append(formatBytes(item.totalBytes))
                if (item.speedBytesPerSec > 0L && item.status == DownloadStatus.Downloading) {
                    append(" • ").append(formatBytes(item.speedBytesPerSec)).append("/s")
                    append(" • ").append(item.segments).append(" rays")
                }
            }
            Text(
                text = sizeLine,
                style = MikaType.Caption,
                color = c.ink2,
            )

            item.error?.let { err ->
                Text(
                    text = err,
                    style = MikaType.Caption,
                    color = c.bad,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MikaButton(
                    text = stringResource(R.string.downloads_inspect),
                    onClick = onInspect,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
                if (item.isActive) {
                    MikaButton(
                        text = stringResource(R.string.downloads_pause),
                        onClick = onPause,
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                    MikaButton(
                        text = stringResource(R.string.downloads_cancel),
                        onClick = onCancel,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                } else if (item.status == DownloadStatus.Paused || item.status == DownloadStatus.Failed) {
                    MikaButton(
                        text = stringResource(if (item.status == DownloadStatus.Failed) R.string.downloads_retry else R.string.downloads_resume),
                        onClick = onResume,
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                    MikaButton(
                        text = stringResource(R.string.downloads_delete),
                        onClick = onDelete,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                } else if (item.status == DownloadStatus.Completed) {
                    if (item.contentUri != null) {
                        MikaButton(
                            text = stringResource(R.string.downloads_open),
                            onClick = onOpen,
                            kind = ButtonKind.Tonal,
                            size = ButtonSize.Small,
                        )
                        MikaButton(
                            text = stringResource(R.string.downloads_share),
                            onClick = onShare,
                            kind = ButtonKind.Text,
                            size = ButtonSize.Small,
                        )
                    }
                    MikaButton(
                        text = stringResource(R.string.downloads_delete),
                        onClick = onDelete,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                } else {
                    MikaButton(
                        text = stringResource(R.string.downloads_delete),
                        onClick = onDelete,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: DownloadStatus) {
    val c = MikaTheme.colors
    val (bg, fg, resId) = when (status) {
        DownloadStatus.Queued -> Triple(c.fill, c.ink2, R.string.downloads_status_queued)
        DownloadStatus.Resolving -> Triple(c.accentSoft, c.accent, R.string.downloads_status_resolving)
        DownloadStatus.Downloading -> Triple(c.accentSoft, c.accent, R.string.downloads_status_active)
        DownloadStatus.Paused -> Triple(c.warnSoft, c.warn, R.string.downloads_status_paused)
        DownloadStatus.Completed -> Triple(c.okSoft, c.ok, R.string.downloads_status_done)
        DownloadStatus.Failed -> Triple(c.badSoft, c.bad, R.string.downloads_status_failed)
        DownloadStatus.Cancelled -> Triple(c.fill, c.ink3, R.string.downloads_status_cancelled)
    }
    Text(
        text = stringResource(resId),
        style = MikaType.Micro.copy(fontWeight = FontWeight.SemiBold),
        color = fg,
        modifier = Modifier
            .clip(MikaShapes.Pill)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private fun categoryIcon(cat: DownloadCategory): ImageVector = when (cat) {
    DownloadCategory.Video -> MikaIcons.Film
    DownloadCategory.Audio -> MikaIcons.Music
    DownloadCategory.Document -> MikaIcons.Doc
    DownloadCategory.App -> MikaIcons.Apps
    DownloadCategory.Archive -> MikaIcons.Archive
    DownloadCategory.Image -> MikaIcons.Photo
    DownloadCategory.All, DownloadCategory.Other -> MikaIcons.Download
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

private fun readClipboardUrl(context: Context): String? = runCatching {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return@runCatching null
    val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
    if (txt.startsWith("http://", true) || txt.startsWith("https://", true) || txt.startsWith("magnet:", true) || txt.startsWith("ftp://", true)) txt else null
}.getOrNull()
