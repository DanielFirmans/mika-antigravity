package com.wangzan101.mika.localai.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.localai.LocalAiCatalog
import com.wangzan101.mika.localai.LocalServerState
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageBackground
import com.wangzan101.mika.ui.components.RadioRow
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.components.ValueTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * Offline Local AI setup (`llama.cpp` server + Qwen 2.5 / Gemma 3 `.gguf` catalog,
 * custom SAF storage folder, `.gguf` import, Auto-Offline & Smart Fallback toggles).
 */
@Composable
fun LocalAiScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = app.localAi
    val scope = rememberCoroutineScope()
    val cfg by manager.store.config.collectAsState()
    val status by manager.status.collectAsState()
    val downloads by manager.downloader.progress.collectAsState()
    val isOnline by app.networkMonitor.isOnline.collectAsState()
    val c = MikaTheme.colors

    LaunchedEffect(Unit) { manager.syncProviderStore() }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val label = runCatching {
                DocumentsContract.getTreeDocumentId(uri).substringAfter(':').ifBlank { uri.lastPathSegment ?: uri.toString() }
            }.getOrDefault(uri.toString())
            manager.store.setCustomFolder(uri.toString(), label)
            scope.launch {
                val moved = manager.downloader.migrateExistingModelsToCustomFolder(uri.toString())
                if (moved > 0) {
                    Toast.makeText(context, context.getString(R.string.local_ai_migrated_models, moved), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            scope.launch {
                val res = manager.downloader.importGgufUri(uri)
                val msg = if (res.isSuccess) tr(R.string.local_ai_import_ok, res.getOrThrow().name)
                else tr(R.string.local_ai_import_failed, res.exceptionOrNull()?.message ?: "Error")
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            TopBar(stringResource(R.string.local_ai_title), MikaIcons.Back, onBack, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                GroupLabel(stringResource(R.string.local_ai_runtime_group))
                GroupCard {
                    val serverLabel = when (status.serverState) {
                        LocalServerState.Running -> stringResource(R.string.local_ai_server_running)
                        LocalServerState.Installing -> stringResource(R.string.local_ai_server_installing)
                        LocalServerState.Starting -> stringResource(R.string.local_ai_server_starting)
                        LocalServerState.Error -> stringResource(R.string.local_ai_server_error)
                        LocalServerState.Stopped -> stringResource(R.string.local_ai_server_stopped)
                    }
                    val tone = when (status.serverState) {
                        LocalServerState.Running -> ValueTone.Ok
                        LocalServerState.Error -> ValueTone.Bad
                        else -> ValueTone.Plain
                    }
                    ListRow(
                        MikaIcons.Spark,
                        stringResource(R.string.local_ai_server_status),
                        subtitle = status.error ?: if (isOnline) stringResource(R.string.local_ai_network_online)
                        else stringResource(R.string.local_ai_network_offline),
                        first = true,
                    ) { RowValue(serverLabel, tone) }

                    ListRow(
                        MikaIcons.Download,
                        stringResource(R.string.local_ai_auto_offline_title),
                        subtitle = stringResource(R.string.local_ai_auto_offline_note),
                        onClick = { manager.store.setAutoOffline(!cfg.autoOffline) },
                    ) {
                        MikaSwitch(checked = cfg.autoOffline, onCheckedChange = { manager.store.setAutoOffline(it) })
                    }

                    ListRow(
                        MikaIcons.Refresh,
                        stringResource(R.string.local_ai_smart_fallback_title),
                        subtitle = stringResource(R.string.local_ai_smart_fallback_note),
                        onClick = { manager.store.setSmartFallback(!cfg.smartFallback) },
                    ) {
                        MikaSwitch(checked = cfg.smartFallback, onCheckedChange = { manager.store.setSmartFallback(it) })
                    }
                }

                if (cfg.models.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (status.serverState == LocalServerState.Running || status.serverState == LocalServerState.Starting) {
                            MikaButton(
                                stringResource(R.string.local_ai_stop_server),
                                onClick = { manager.stopServer() },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.Secondary,
                                size = ButtonSize.Medium,
                            )
                        } else {
                            MikaButton(
                                stringResource(R.string.local_ai_start_server),
                                onClick = { manager.startServerAsync() },
                                modifier = Modifier.weight(1f),
                                size = ButtonSize.Medium,
                            )
                        }
                    }
                }

                GroupLabel(stringResource(R.string.local_ai_storage_group), Modifier.padding(top = 12.dp))
                GroupCard {
                    ListRow(
                        MikaIcons.Folder,
                        stringResource(R.string.local_ai_custom_folder),
                        subtitle = cfg.customFolderLabel ?: manager.downloader.displayDefaultFolderLabel(),
                        first = true,
                        onClick = { folderPicker.launch(null) },
                    )
                    if (cfg.customFolderUri != null) {
                        ListRow(
                            MikaIcons.Refresh,
                            stringResource(R.string.local_ai_reset_folder),
                            onClick = { manager.store.clearCustomFolder() },
                        )
                    }
                    ListRow(
                        MikaIcons.Plus,
                        stringResource(R.string.local_ai_import_gguf),
                        subtitle = stringResource(R.string.local_ai_import_gguf_hint),
                        titleColor = c.accent,
                        tone = TileTone.Accent,
                        onClick = { importPicker.launch(arrayOf("*/*")) },
                    )
                }

                if (cfg.models.isNotEmpty()) {
                    GroupLabel(stringResource(R.string.local_ai_installed_group), Modifier.padding(top = 12.dp))
                    GroupCard {
                        cfg.models.forEachIndexed { idx, model ->
                            val isSelected = model.id == (cfg.activeModelId ?: cfg.models.firstOrNull()?.id)
                            RadioRow(
                                title = model.name,
                                subtitle = "${formatBytes(model.sizeBytes)} · ${model.fileName}",
                                selected = isSelected,
                                first = idx == 0,
                                onClick = {
                                    manager.store.setActiveModel(model.id)
                                    manager.syncProviderStore()
                                },
                            )
                            ListRow(
                                MikaIcons.Trash,
                                stringResource(R.string.delete),
                                subtitle = model.fileName,
                                titleColor = c.bad,
                                tone = TileTone.Bad,
                                onClick = {
                                    if (status.runningModelId == model.id) manager.stopServer()
                                    manager.downloader.deleteModelFiles(model)
                                },
                            )
                        }
                    }
                }

                GroupLabel(stringResource(R.string.local_ai_catalog_group), Modifier.padding(top = 12.dp))
                LocalAiCatalog.models.forEach { spec ->
                    val installed = cfg.models.any { it.id == spec.id }
                    val prog = downloads[spec.id]
                    GroupCard(Modifier.padding(bottom = 8.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(spec.name, style = MikaType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
                                Text(
                                    if (spec.recommended) "${spec.sizeLabel} ★" else spec.sizeLabel,
                                    style = MikaType.Caption,
                                    color = if (spec.recommended) c.accent else c.ink2,
                                )
                            }
                            Text(spec.fileName, style = MikaType.Caption, color = c.ink3)
                            when {
                                installed -> {
                                    Text(stringResource(R.string.local_ai_installed_badge), style = MikaType.Caption, color = c.ok)
                                }
                                prog != null && prog.error == null -> {
                                    LinearProgressIndicator(
                                        progress = { prog.fraction },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${formatBytes(prog.bytesRead)} / ${formatBytes(prog.totalBytes)}", style = MikaType.Caption, color = c.ink2)
                                        MikaButton(
                                            stringResource(R.string.cancel),
                                            onClick = { manager.downloader.cancelDownload(spec.id) },
                                            kind = ButtonKind.Text,
                                            size = ButtonSize.Medium,
                                        )
                                    }
                                }
                                else -> {
                                    if (prog?.error != null) {
                                        Text(prog.error, style = MikaType.Caption, color = c.bad)
                                    }
                                    MikaButton(
                                        stringResource(R.string.local_ai_download),
                                        onClick = { manager.downloader.startDownload(spec) },
                                        modifier = Modifier.fillMaxWidth(),
                                        kind = ButtonKind.Secondary,
                                        size = ButtonSize.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
                FooterNote(stringResource(R.string.local_ai_footer_note))
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) String.format("%.2f GB", mb / 1024.0) else String.format("%.0f MB", mb)
}
