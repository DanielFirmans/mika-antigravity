package com.wangzan101.mika.toolkit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.general.EmailDetailResult
import com.wangzan101.mika.toolkit.EmailImapAccount
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

@Composable
fun EmailScreen(
    onBack: () -> Unit,
    onAskMika: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val emailMgr = remember { app.email }
    val account by emailMgr.account.collectAsState()
    val emails by emailMgr.emails.collectAsState()
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var showConfig by remember { mutableStateOf(!account.isConfigured) }
    var host by remember(account) { mutableStateOf(account.host) }
    var port by remember(account) { mutableStateOf(account.port.toString()) }
    var address by remember(account) { mutableStateOf(account.email) }
    var pass by remember(account) { mutableStateOf(account.appPassword) }

    var searchQuery by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var openedEmail by remember { mutableStateOf<EmailDetailResult?>(null) }

    PageScaffold(title = stringResource(R.string.tk_mod_email), onBack = onBack) {
        GroupLabel(stringResource(R.string.tk_email_setup_label))
        GroupCard {
            ListRow(
                icon = MikaIcons.Lock,
                tone = if (account.isConfigured) TileTone.Ok else TileTone.Warn,
                title = if (account.isConfigured) account.email else stringResource(R.string.tk_email_not_configured),
                subtitle = if (account.isConfigured) "${account.host}:${account.port} (Keystore AES-256)" else stringResource(R.string.tk_email_setup_sub),
                first = true,
                onClick = { showConfig = !showConfig },
            ) { RowChevron() }
            if (showConfig) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ToolkitPillChip(label = "Gmail", selected = host.contains("gmail", true), onClick = {
                            host = "imap.gmail.com"; port = "993"
                        })
                        ToolkitPillChip(label = "Outlook", selected = host.contains("outlook", true), onClick = {
                            host = "outlook.office365.com"; port = "993"
                        })
                        ToolkitPillChip(label = "Yahoo", selected = host.contains("yahoo", true), onClick = {
                            host = "imap.mail.yahoo.com"; port = "993"
                        })
                    }
                    ToolkitInputField(value = host, onValueChange = { host = it }, hint = "imap.gmail.com")
                    ToolkitInputField(value = port, onValueChange = { port = it }, hint = "993", numeric = true)
                    ToolkitInputField(value = address, onValueChange = { address = it }, hint = stringResource(R.string.tk_email_addr_hint))
                    ToolkitInputField(value = pass, onValueChange = { pass = it }, hint = stringResource(R.string.tk_email_pass_hint), secret = true)
                    MikaButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            emailMgr.saveAccount(
                                EmailImapAccount(
                                    host = host.trim().ifEmpty { "imap.gmail.com" },
                                    port = port.trim().toIntOrNull() ?: 993,
                                    email = address.trim(),
                                    appPassword = pass.trim(),
                                ),
                            )
                            showConfig = false
                            Toast.makeText(context, context.getString(R.string.tk_saved), Toast.LENGTH_SHORT).show()
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                    )
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.tk_email_inbox_label))
        GroupCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolkitInputField(value = searchQuery, onValueChange = { searchQuery = it }, hint = stringResource(R.string.tk_email_search_hint))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        text = if (busy) stringResource(R.string.tk_loading) else stringResource(R.string.tk_email_sync),
                        onClick = {
                            if (!busy) {
                                busy = true
                                errorMsg = null
                                scope.launch {
                                    val res = if (searchQuery.isBlank()) emailMgr.fetchRecent(15) else emailMgr.search(searchQuery, 15)
                                    busy = false
                                    if (!res.ok) errorMsg = res.reason ?: "IMAP error"
                                }
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (!errorMsg.isNullOrBlank()) {
                    Text(errorMsg!!, style = MikaType.Caption, color = c.bad)
                }
            }
            if (emails.isEmpty()) {
                Text(
                    stringResource(R.string.tk_email_empty),
                    style = MikaType.Caption,
                    color = c.ink3,
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                emails.forEach { item ->
                    ListRow(
                        icon = MikaIcons.Message,
                        tone = TileTone.Neutral,
                        title = item.subject,
                        subtitle = "${item.from} • ${item.date}",
                        titleMaxLines = 2,
                        onClick = {
                            if (!busy) {
                                busy = true
                                scope.launch {
                                    val res = emailMgr.readMessage(item.uid)
                                    busy = false
                                    if (res.ok) openedEmail = res else Toast.makeText(context, res.reason ?: "Error", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    ) { RowChevron() }
                }
            }
        }
    }

    openedEmail?.let { detail ->
        ToolkitModalDialog(onDismissRequest = { openedEmail = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(detail.subject, style = MikaType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                Text("${detail.from} • ${detail.date}", style = MikaType.Caption, color = c.ink3)
                Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text(detail.body.ifBlank { "(No body)" }, style = MikaType.Body, color = c.ink2)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        text = stringResource(R.string.tk_copy),
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Email", detail.body))
                            Toast.makeText(context, context.getString(R.string.tk_copied), Toast.LENGTH_SHORT).show()
                        },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                    MikaButton(
                        text = stringResource(R.string.tk_ask_mika),
                        onClick = {
                            val prompt = "Tolong ringkas & bantu tindak lanjut email ini:\nDari: ${detail.from}\nSubjek: ${detail.subject}\n\n${detail.body.take(1500)}"
                            openedEmail = null
                            onAskMika(prompt)
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
