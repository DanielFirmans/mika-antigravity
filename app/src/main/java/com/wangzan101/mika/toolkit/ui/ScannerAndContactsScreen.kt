package com.wangzan101.mika.toolkit.ui

import android.Manifest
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.toolkit.ContactEntry
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

@Composable
fun ScannerAndContactsScreen(
    onBack: () -> Unit,
    initialTab: Int = 0,
    onAskMika: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val scanner = remember { app.scanner }
    val drafter = remember { app.contactDrafter }
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var tab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    // Scanner state
    var scanTitle by remember { mutableStateOf("") }
    var scanBody by remember { mutableStateOf("") }
    var scanBusy by remember { mutableStateOf(false) }
    var lastPdfPath by remember { mutableStateOf<String?>(null) }

    val pickDocImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scanBusy = true
            scope.launch {
                val txt = scanner.ocrImageUri(context, uri)
                scanBusy = false
                if (txt.isNotBlank()) {
                    scanBody = if (scanBody.isBlank()) txt else "$scanBody\n\n$txt"
                } else {
                    Toast.makeText(context, context.getString(R.string.tk_snap_no_text), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Contacts state
    var contactsGranted by remember { mutableStateOf(drafter.hasContactsPermission(context)) }
    var contactQuery by remember { mutableStateOf("") }
    var contacts by remember { mutableStateOf<List<ContactEntry>>(emptyList()) }
    var recipientName by remember { mutableStateOf("") }
    var recipientPhone by remember { mutableStateOf("") }
    var draftIdea by remember { mutableStateOf("") }
    var draftBusy by remember { mutableStateOf(false) }

    val reqContactsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        contactsGranted = granted
        if (granted) {
            scope.launch { contacts = drafter.searchContacts(contactQuery) }
        }
    }

    PageScaffold(title = stringResource(R.string.tk_scanner_contacts_title), onBack = onBack) {
        SegmentedControl(
            options = listOf(stringResource(R.string.tk_tab_scanner), stringResource(R.string.tk_tab_contacts)),
            selected = tab,
            onSelect = { tab = it },
        )
        Spacer(Modifier.height(MikaSpace.S16))

        if (tab == 0) {
            GroupLabel(stringResource(R.string.tk_scan_doc_label))
            GroupCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        text = if (scanBusy) stringResource(R.string.tk_loading) else stringResource(R.string.tk_scan_pick_photo),
                        onClick = { if (!scanBusy) pickDocImage.launch("image/*") },
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                        enabled = !scanBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    ToolkitInputField(value = scanTitle, onValueChange = { scanTitle = it }, hint = stringResource(R.string.tk_scan_title_hint))
                    ToolkitInputField(
                        value = scanBody,
                        onValueChange = { scanBody = it },
                        hint = stringResource(R.string.tk_scan_body_hint),
                        singleLine = false,
                        minHeightDp = 150,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            text = stringResource(R.string.tk_scan_export_pdf),
                            onClick = {
                                if (!scanBusy) {
                                    scanBusy = true
                                    scope.launch {
                                        val res = scanner.exportTextToPdf(context, scanTitle, scanBody)
                                        scanBusy = false
                                        res.onSuccess { (_, path) ->
                                            lastPdfPath = path
                                            Toast.makeText(context, "PDF: $path", Toast.LENGTH_LONG).show()
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "PDF export failed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            kind = ButtonKind.Primary,
                            size = ButtonSize.Small,
                            enabled = !scanBusy && scanBody.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                        MikaButton(
                            text = "Obsidian",
                            onClick = {
                                scope.launch {
                                    val res = scanner.saveToObsidian(scanTitle, scanBody)
                                    Toast.makeText(
                                        context,
                                        res.fold(onSuccess = { "Obsidian: $it" }, onFailure = { it.message ?: "Obsidian failed" }),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            enabled = scanBody.isNotBlank(),
                        )
                    }
                    if (!lastPdfPath.isNullOrBlank()) {
                        Text(lastPdfPath!!, style = MikaType.Caption, color = c.ok)
                    }
                }
            }
        } else {
            GroupLabel(stringResource(R.string.tk_contacts_search_label))
            GroupCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!contactsGranted) {
                        MikaButton(
                            text = stringResource(R.string.tk_contacts_grant),
                            onClick = { reqContactsPerm.launch(Manifest.permission.READ_CONTACTS) },
                            kind = ButtonKind.Tonal,
                            size = ButtonSize.Small,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ToolkitInputField(
                                value = contactQuery,
                                onValueChange = { contactQuery = it },
                                hint = stringResource(R.string.tk_contacts_search_hint),
                                modifier = Modifier.weight(1f),
                            )
                            MikaButton(
                                text = stringResource(R.string.tk_search),
                                onClick = { scope.launch { contacts = drafter.searchContacts(contactQuery) } },
                                kind = ButtonKind.Primary,
                                size = ButtonSize.Small,
                            )
                        }
                    }
                }
                contacts.take(6).forEachIndexed { idx, ct ->
                    ListRow(
                        icon = MikaIcons.Person,
                        tone = TileTone.Accent,
                        title = ct.name,
                        subtitle = ct.phone,
                        first = idx == 0,
                        onClick = {
                            recipientName = ct.name
                            recipientPhone = ct.phone
                        },
                    )
                }
            }

            Spacer(Modifier.height(MikaSpace.S16))
            GroupLabel(stringResource(R.string.tk_contacts_compose_label))
            GroupCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolkitInputField(value = recipientName, onValueChange = { recipientName = it }, hint = stringResource(R.string.tk_contacts_name_hint))
                    ToolkitInputField(value = recipientPhone, onValueChange = { recipientPhone = it }, hint = stringResource(R.string.tk_contacts_phone_hint))
                    ToolkitInputField(
                        value = draftIdea,
                        onValueChange = { draftIdea = it },
                        hint = stringResource(R.string.tk_contacts_msg_hint),
                        singleLine = false,
                        minHeightDp = 96,
                    )
                    MikaButton(
                        text = if (draftBusy) stringResource(R.string.tk_loading) else stringResource(R.string.tk_contacts_ai_polish),
                        onClick = {
                            if (!draftBusy && draftIdea.isNotBlank()) {
                                draftBusy = true
                                scope.launch {
                                    draftIdea = drafter.polishMessage(recipientName.ifBlank { "Rekan" }, draftIdea)
                                    draftBusy = false
                                }
                            }
                        },
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                        enabled = !draftBusy && draftIdea.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            text = "WhatsApp",
                            onClick = {
                                if (!drafter.openWhatsApp(context, recipientPhone, draftIdea)) {
                                    Toast.makeText(context, context.getString(R.string.tk_open_failed), Toast.LENGTH_SHORT).show()
                                }
                            },
                            kind = ButtonKind.Primary,
                            size = ButtonSize.Small,
                            enabled = recipientPhone.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                        MikaButton(
                            text = "Telegram",
                            onClick = {
                                if (!drafter.openTelegram(context, recipientPhone, draftIdea)) {
                                    Toast.makeText(context, context.getString(R.string.tk_open_failed), Toast.LENGTH_SHORT).show()
                                }
                            },
                            kind = ButtonKind.Tonal,
                            size = ButtonSize.Small,
                            enabled = recipientPhone.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                        MikaButton(
                            text = "SMS",
                            onClick = {
                                if (!drafter.openSms(context, recipientPhone, draftIdea)) {
                                    Toast.makeText(context, context.getString(R.string.tk_open_failed), Toast.LENGTH_SHORT).show()
                                }
                            },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                            enabled = recipientPhone.isNotBlank(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    MikaButton(
                        text = stringResource(R.string.tk_ask_mika),
                        onClick = { onAskMika("Bantu susun pesan untuk $recipientName ($recipientPhone): $draftIdea") },
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
