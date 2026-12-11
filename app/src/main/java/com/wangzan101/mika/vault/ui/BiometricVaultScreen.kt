package com.wangzan101.mika.vault.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.security.AppLockManager
import com.wangzan101.mika.toolkit.ui.ToolkitInputField
import com.wangzan101.mika.toolkit.ui.ToolkitModalDialog
import com.wangzan101.mika.toolkit.ui.ToolkitPillChip
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.vault.VaultCategory
import com.wangzan101.mika.vault.VaultEntry

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun BiometricVaultScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val app = context.applicationContext as MikaApp
    val vault = remember { app.vault }
    val unlocked by vault.unlocked.collectAsState()
    val entries by vault.entries.collectAsState()
    val c = MikaTheme.colors

    var filterCategory by remember { mutableStateOf<VaultCategory?>(null) }
    var editingEntry by remember { mutableStateOf<VaultEntry?>(null) }
    var showAddModal by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { vault.lock() }
    }

    PageScaffold(title = stringResource(R.string.vt_title), onBack = onBack) {
        if (!unlocked) {
            GroupCard {
                Column(
                    Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.vt_locked_title), style = MikaType.Title, color = c.ink)
                    Text(stringResource(R.string.vt_locked_sub), style = MikaType.Caption, color = c.ink3)
                    MikaButton(
                        text = stringResource(R.string.vt_unlock_btn),
                        onClick = {
                            if (activity == null) {
                                Toast.makeText(context, context.getString(R.string.tk_open_failed), Toast.LENGTH_SHORT).show()
                            } else if (AppLockManager.canAuthenticate(context)) {
                                AppLockManager.authenticate(
                                    activity = activity,
                                    onSuccess = { vault.unlockAfterBiometricAuth() },
                                    onFailure = { msg ->
                                        if (!msg.isNullOrBlank()) {
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                )
                            } else {
                                // Device has no screen lock configured; fall back cleanly while still using Keystore AES-GCM
                                vault.unlockAfterBiometricAuth()
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToolkitPillChip(label = stringResource(R.string.vt_filter_all), selected = filterCategory == null, onClick = { filterCategory = null })
                    VaultCategory.entries.forEach { cat ->
                        ToolkitPillChip(label = cat.name, selected = filterCategory == cat, onClick = { filterCategory = cat })
                    }
                }
                ToolkitPillChip(label = stringResource(R.string.vt_lock_now), onClick = { vault.lock() })
            }

            Spacer(Modifier.height(MikaSpace.S16))
            val visible = remember(entries, filterCategory) {
                if (filterCategory == null) entries else entries.filter { it.category == filterCategory }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                GroupLabel("${stringResource(R.string.vt_secrets_heading)} (${visible.size})")
                ToolkitPillChip(label = "+ ${stringResource(R.string.vt_add_btn)}", selected = true, onClick = {
                    editingEntry = null
                    showAddModal = true
                })
            }

            GroupCard {
                if (visible.isEmpty()) {
                    Text(stringResource(R.string.vt_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                } else {
                    visible.forEachIndexed { idx, item ->
                        ListRow(
                            icon = MikaIcons.Key,
                            tone = TileTone.Accent,
                            title = item.title,
                            subtitle = "${item.category.name} • ••••••••",
                            first = idx == 0,
                            onClick = { editingEntry = item; showAddModal = true },
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                ToolkitPillChip(label = stringResource(R.string.tk_copy), onClick = {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(ClipData.newPlainText(item.title, item.secret))
                                    Toast.makeText(context, context.getString(R.string.tk_copied), Toast.LENGTH_SHORT).show()
                                })
                                MikaButton(
                                    text = "✕",
                                    onClick = { vault.delete(item.id) },
                                    kind = ButtonKind.Text,
                                    size = ButtonSize.Small,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddModal) {
        val cur = editingEntry
        var title by remember(cur) { mutableStateOf(cur?.title.orEmpty()) }
        var category by remember(cur) { mutableStateOf(cur?.category ?: VaultCategory.Note) }
        var secret by remember(cur) { mutableStateOf(cur?.secret.orEmpty()) }
        var notes by remember(cur) { mutableStateOf(cur?.notes.orEmpty()) }

        ToolkitModalDialog(onDismissRequest = { showAddModal = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.vt_modal_title), style = MikaType.Title.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    VaultCategory.entries.forEach { cat ->
                        ToolkitPillChip(label = cat.name, selected = category == cat, onClick = { category = cat })
                    }
                }
                ToolkitInputField(value = title, onValueChange = { title = it }, hint = stringResource(R.string.vt_title_hint))
                ToolkitInputField(value = secret, onValueChange = { secret = it }, hint = stringResource(R.string.vt_secret_hint), singleLine = false, minHeightDp = 72)
                ToolkitInputField(value = notes, onValueChange = { notes = it }, hint = stringResource(R.string.vt_notes_hint))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MikaButton(text = stringResource(R.string.cancel), onClick = { showAddModal = false }, kind = ButtonKind.Text, size = ButtonSize.Small)
                    MikaButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            if (title.trim().isNotEmpty() && secret.isNotEmpty()) {
                                vault.upsert(
                                    VaultEntry(
                                        id = cur?.id.orEmpty(),
                                        title = title.trim(),
                                        category = category,
                                        secret = secret,
                                        notes = notes.trim(),
                                    ),
                                )
                                showAddModal = false
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        enabled = title.trim().isNotEmpty() && secret.isNotEmpty(),
                    )
                }
            }
        }
    }
}
