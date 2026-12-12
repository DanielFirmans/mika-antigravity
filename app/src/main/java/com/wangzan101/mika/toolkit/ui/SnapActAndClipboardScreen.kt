package com.wangzan101.mika.toolkit.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.toolkit.SnapEntity
import com.wangzan101.mika.toolkit.SnapEntityKind
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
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

@Composable
fun SnapActAndClipboardScreen(
    onBack: () -> Unit,
    initialTab: Int = 0,
    onOpenFinance: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenEmail: () -> Unit,
    onAskMika: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val snap = remember { app.snapAct }
    val clipMgr = remember { app.clipboard }
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var tab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var rawText by remember { mutableStateOf("") }
    var entities by remember { mutableStateOf<List<SnapEntity>>(emptyList()) }
    var scanningImg by remember { mutableStateOf(false) }

    val clips by clipMgr.entries.collectAsState()

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scanningImg = true
            scope.launch {
                val txt = snap.extractTextFromImageUri(context, uri)
                scanningImg = false
                if (txt.isNotBlank()) {
                    rawText = txt
                    entities = snap.analyzeText(txt)
                } else {
                    Toast.makeText(context, context.getString(R.string.tk_snap_no_text), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    PageScaffold(title = stringResource(R.string.tk_mod_snap_clip), onBack = onBack) {
        SegmentedControl(
            options = listOf(stringResource(R.string.tk_tab_snap), stringResource(R.string.tk_tab_clipboard)),
            selected = tab,
            onSelect = { tab = it },
        )
        Spacer(Modifier.height(MikaSpace.S16))

        if (tab == 0) {
            GroupLabel(stringResource(R.string.tk_snap_input_label))
            GroupCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolkitInputField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        hint = stringResource(R.string.tk_snap_input_hint),
                        singleLine = false,
                        minHeightDp = 96,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            text = stringResource(R.string.tk_snap_paste_clip),
                            onClick = {
                                val entry = clipMgr.captureCurrentClipboard(context)
                                if (entry != null) {
                                    rawText = entry.text
                                    entities = snap.analyzeText(entry.text)
                                }
                            },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            modifier = Modifier.weight(1f),
                        )
                        MikaButton(
                            text = if (scanningImg) stringResource(R.string.tk_loading) else stringResource(R.string.tk_snap_pick_img),
                            onClick = { if (!scanningImg) pickImage.launch("image/*") },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            enabled = !scanningImg,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    MikaButton(
                        text = stringResource(R.string.tk_snap_analyze),
                        onClick = { entities = snap.analyzeText(rawText) },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(MikaSpace.S16))
            GroupLabel(stringResource(R.string.tk_snap_results_label))
            GroupCard {
                if (entities.isEmpty()) {
                    Text(stringResource(R.string.tk_snap_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                } else {
                    entities.forEachIndexed { idx, item ->
                        val icon = when (item.kind) {
                            SnapEntityKind.QrBarcode -> MikaIcons.Mark
                            SnapEntityKind.TrackingNumber -> MikaIcons.Globe
                            SnapEntityKind.PriceCurrency -> MikaIcons.Chart
                            SnapEntityKind.DateTime -> MikaIcons.Alarm
                            SnapEntityKind.UrlLink -> MikaIcons.Download
                            SnapEntityKind.PhoneNumber -> MikaIcons.Message
                            SnapEntityKind.EmailAddress -> MikaIcons.Copy
                        }
                        ListRow(
                            icon = icon,
                            tone = TileTone.Accent,
                            title = item.displayTitle,
                            subtitle = item.actionHint,
                            first = idx == 0,
                            onClick = {
                                when (item.kind) {
                                    SnapEntityKind.QrBarcode -> {
                                        if (item.rawValue.startsWith("http://", true) || item.rawValue.startsWith("https://", true)) {
                                            clipMgr.copyBack(context, item.rawValue)
                                            onOpenDownloads()
                                        } else {
                                            clipMgr.copyBack(context, item.rawValue)
                                            onAskMika("Info dari QR/Barcode ini: ${item.rawValue}")
                                        }
                                    }
                                    SnapEntityKind.TrackingNumber -> {
                                        val url = item.extraValue ?: "https://cekresi.com/?noresi=${item.rawValue}"
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    }
                                    SnapEntityKind.PriceCurrency -> onOpenFinance()
                                    SnapEntityKind.UrlLink -> {
                                        val idrHint = item.rawValue
                                        clipMgr.copyBack(context, idrHint)
                                        onOpenDownloads()
                                    }
                                    SnapEntityKind.DateTime -> {
                                        clipMgr.copyBack(context, item.rawValue)
                                        onOpenReminders()
                                    }
                                    SnapEntityKind.PhoneNumber -> {
                                        app.contactDrafter.openWhatsApp(context, item.rawValue, "")
                                    }
                                    SnapEntityKind.EmailAddress -> {
                                        clipMgr.copyBack(context, item.rawValue)
                                        onOpenEmail()
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(
                    text = stringResource(R.string.tk_clip_capture),
                    onClick = {
                        val added = clipMgr.captureCurrentClipboard(context)
                        if (added == null) Toast.makeText(context, context.getString(R.string.tk_clip_empty), Toast.LENGTH_SHORT).show()
                    },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                    modifier = Modifier.weight(1f),
                )
                MikaButton(
                    text = stringResource(R.string.tk_clip_clear_unpinned),
                    onClick = { clipMgr.clearUnpinned() },
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
            }
            Spacer(Modifier.height(MikaSpace.S16))
            GroupLabel("${stringResource(R.string.tk_tab_clipboard)} (${clips.size})")
            GroupCard {
                if (clips.isEmpty()) {
                    Text(stringResource(R.string.tk_clip_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                } else {
                    clips.forEachIndexed { idx, entry ->
                        ListRow(
                            icon = if (entry.pinned) MikaIcons.Pin else MikaIcons.Copy,
                            tone = if (entry.pinned) TileTone.Accent else TileTone.Neutral,
                            title = entry.text.take(120),
                            subtitle = entry.kind().name,
                            titleMaxLines = 2,
                            first = idx == 0,
                            onClick = {
                                clipMgr.copyBack(context, entry.text)
                                Toast.makeText(context, context.getString(R.string.tk_copied), Toast.LENGTH_SHORT).show()
                            },
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                ToolkitPillChip(
                                    label = if (entry.pinned) stringResource(R.string.tk_unpin) else stringResource(R.string.tk_pin),
                                    selected = entry.pinned,
                                    onClick = { clipMgr.togglePin(entry.id) },
                                )
                                ToolkitPillChip(
                                    label = "AI",
                                    onClick = { onAskMika(entry.text) },
                                )
                                Icon(
                                    imageVector = MikaIcons.Trash,
                                    contentDescription = stringResource(R.string.delete),
                                    tint = MikaTheme.colors.bad,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .mikaPressClickable(clipShape = MikaShapes.Pill) { clipMgr.deleteEntry(entry.id) }
                                        .padding(1.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
