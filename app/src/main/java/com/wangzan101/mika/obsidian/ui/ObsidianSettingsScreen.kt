package com.wangzan101.mika.obsidian.ui

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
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
import com.wangzan101.mika.obsidian.ObsidianMarkdown
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageBackground
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.components.ValueTone
import com.wangzan101.mika.ui.theme.MikaIcons
import kotlinx.coroutines.launch

/**
 * Obsidian Local Vault sync settings: SAF vault folder picker, encrypted internal storage
 * preservation guarantee, per-category sync switches, sensitive data redaction toggle,
 * and zero-quota vault search toggle.
 */
@Composable
fun ObsidianSettingsScreen(onBack: () -> Unit, onOpenBackup: (() -> Unit)? = null) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val obsidian = app.obsidian
    val cfg by obsidian.settings.config.collectAsState()
    val status by obsidian.status.collectAsState()
    val scope = rememberCoroutineScope()

    val vaultPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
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
            obsidian.settings.setTree(uri.toString(), label)
        }
    }

    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            TopBar(stringResource(R.string.obsidian_title), MikaIcons.Back, onBack, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                GroupLabel(stringResource(R.string.obsidian_vault_group))
                GroupCard {
                    ListRow(
                        MikaIcons.Folder,
                        stringResource(R.string.obsidian_pick_folder),
                        subtitle = cfg.folderLabel ?: stringResource(R.string.obsidian_not_connected),
                        first = true,
                        onClick = { vaultPicker.launch(null) },
                    ) {
                        RowValue(
                            if (cfg.treeUri != null) stringResource(R.string.obsidian_connected_badge)
                            else stringResource(R.string.settings_not_set),
                            if (cfg.treeUri != null) ValueTone.Ok else ValueTone.Plain,
                        )
                    }

                    if (cfg.treeUri != null) {
                        ListRow(
                            MikaIcons.Refresh,
                            stringResource(R.string.obsidian_enable_sync),
                            subtitle = if (cfg.lastSyncedAtMs > 0L) {
                                stringResource(R.string.obsidian_last_synced, ObsidianMarkdown.formatDateTime(cfg.lastSyncedAtMs))
                            } else null,
                            onClick = { obsidian.settings.setEnabled(!cfg.enabled) },
                        ) {
                            MikaSwitch(checked = cfg.enabled, onCheckedChange = { obsidian.settings.setEnabled(it) })
                        }
                    }
                }

                if (cfg.treeUri != null) {
                    MikaButton(
                        text = if (status.syncing) stringResource(R.string.obsidian_syncing) else stringResource(R.string.obsidian_sync_now),
                        onClick = {
                            scope.launch {
                                val res = obsidian.syncAll()
                                val msg = if (res.isSuccess) tr(R.string.obsidian_sync_done, res.getOrThrow())
                                else res.exceptionOrNull()?.message ?: "Sync failed"
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        enabled = !status.syncing,
                    )

                    GroupLabel(stringResource(R.string.obsidian_categories_group), Modifier.padding(top = 12.dp))
                    GroupCard {
                        ListRow(MikaIcons.Chats, stringResource(R.string.obsidian_sync_chats), first = true,
                            onClick = { obsidian.settings.setSyncChats(!cfg.syncChats) }) {
                            MikaSwitch(checked = cfg.syncChats, onCheckedChange = { obsidian.settings.setSyncChats(it) })
                        }
                        ListRow(MikaIcons.Spark, stringResource(R.string.obsidian_sync_memory),
                            subtitle = stringResource(R.string.obsidian_encrypted_note),
                            onClick = { obsidian.settings.setSyncMemory(!cfg.syncMemory) }) {
                            MikaSwitch(checked = cfg.syncMemory, onCheckedChange = { obsidian.settings.setSyncMemory(it) })
                        }
                        ListRow(MikaIcons.Message, stringResource(R.string.obsidian_sync_profile),
                            onClick = { obsidian.settings.setSyncProfile(!cfg.syncProfile) }) {
                            MikaSwitch(checked = cfg.syncProfile, onCheckedChange = { obsidian.settings.setSyncProfile(it) })
                        }
                        ListRow(MikaIcons.Doc, stringResource(R.string.obsidian_sync_skills),
                            onClick = { obsidian.settings.setSyncSkills(!cfg.syncSkills) }) {
                            MikaSwitch(checked = cfg.syncSkills, onCheckedChange = { obsidian.settings.setSyncSkills(it) })
                        }
                        ListRow(MikaIcons.Mic, stringResource(R.string.obsidian_sync_meetings),
                            onClick = { obsidian.settings.setSyncMeetings(!cfg.syncMeetings) }) {
                            MikaSwitch(checked = cfg.syncMeetings, onCheckedChange = { obsidian.settings.setSyncMeetings(it) })
                        }
                    }

                    GroupLabel(stringResource(R.string.obsidian_privacy_group), Modifier.padding(top = 12.dp))
                    GroupCard {
                        ListRow(
                            MikaIcons.Lock,
                            stringResource(R.string.obsidian_redact_title),
                            subtitle = stringResource(R.string.obsidian_redact_note),
                            first = true,
                            onClick = { obsidian.settings.setRedactSensitive(!cfg.redactSensitive) },
                        ) {
                            MikaSwitch(checked = cfg.redactSensitive, onCheckedChange = { obsidian.settings.setRedactSensitive(it) })
                        }
                        ListRow(
                            MikaIcons.Search,
                            stringResource(R.string.obsidian_search_prompts_title),
                            subtitle = stringResource(R.string.obsidian_search_prompts_note),
                            onClick = { obsidian.settings.setSearchInPrompts(!cfg.searchInPrompts) },
                        ) {
                            MikaSwitch(checked = cfg.searchInPrompts, onCheckedChange = { obsidian.settings.setSearchInPrompts(it) })
                        }
                    }
                }

                onOpenBackup?.let { openBackup ->
                    GroupCard(Modifier.padding(top = 12.dp)) {
                        ListRow(
                            MikaIcons.Archive,
                            stringResource(R.string.backup_title),
                            subtitle = stringResource(R.string.obsidian_backup_hint),
                            first = true,
                            onClick = openBackup,
                        )
                    }
                }
                FooterNote(stringResource(R.string.obsidian_footer_note))
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
