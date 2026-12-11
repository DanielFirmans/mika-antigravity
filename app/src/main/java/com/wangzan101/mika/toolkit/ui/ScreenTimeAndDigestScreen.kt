package com.wangzan101.mika.toolkit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.wangzan101.mika.toolkit.AppUsageEntry
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.ValueTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScreenTimeAndDigestScreen(
    onBack: () -> Unit,
    initialTab: Int = 0,
    onAskMika: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val screenTime = remember { app.screenTime }
    val digestMgr = remember { app.notifDigest }
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var tab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var hasUsageAccess by remember { mutableStateOf(screenTime.hasUsageAccess()) }
    var usageList by remember { mutableStateOf<List<AppUsageEntry>>(emptyList()) }
    var editingLimitApp by remember { mutableStateOf<AppUsageEntry?>(null) }

    val notices by digestMgr.items.collectAsState()
    var digestSummary by remember { mutableStateOf<String?>(null) }
    var digestBusy by remember { mutableStateOf(false) }

    suspend fun reloadUsage() {
        val (ok, list) = screenTime.queryTodayUsage()
        hasUsageAccess = ok
        usageList = list
    }

    LaunchedEffect(tab) {
        if (tab == 0) reloadUsage()
    }

    PageScaffold(title = stringResource(R.string.tk_focus_digest_title), onBack = onBack) {
        SegmentedControl(
            options = listOf(stringResource(R.string.tk_tab_screentime), stringResource(R.string.tk_tab_digest)),
            selected = tab,
            onSelect = { tab = it },
        )
        Spacer(Modifier.height(MikaSpace.S16))

        if (tab == 0) {
            GroupLabel(stringResource(R.string.tk_mod_screentime))
            GroupCard {
                if (!hasUsageAccess) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.tk_usage_need_perm), style = MikaType.Body, color = c.ink2)
                        MikaButton(
                            text = stringResource(R.string.tk_usage_open_settings),
                            onClick = { screenTime.openUsageAccessSettings(context) },
                            kind = ButtonKind.Primary,
                            size = ButtonSize.Small,
                        )
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        val totalMin = usageList.sumOf { it.minutesToday }
                        Text("${stringResource(R.string.tk_usage_total)}: ${totalMin}m", style = MikaType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                        MikaButton(
                            text = stringResource(R.string.tk_refresh),
                            onClick = { scope.launch { reloadUsage() } },
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Small,
                        )
                    }
                    if (usageList.isEmpty()) {
                        Text(stringResource(R.string.tk_usage_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                    } else {
                        usageList.forEach { entry ->
                            ListRow(
                                icon = MikaIcons.Phone,
                                tone = if (entry.overLimit) TileTone.Bad else TileTone.Neutral,
                                title = entry.appLabel,
                                subtitle = entry.limitMinutes?.let { "Limit: ${it}m / hari" } ?: stringResource(R.string.tk_usage_tap_limit),
                                onClick = { editingLimitApp = entry },
                            ) {
                                RowValue(
                                    text = "${entry.minutesToday}m",
                                    tone = if (entry.overLimit) ValueTone.Bad else ValueTone.Plain,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(
                    text = if (digestBusy) stringResource(R.string.tk_loading) else stringResource(R.string.tk_digest_summarize),
                    onClick = {
                        if (!digestBusy) {
                            digestBusy = true
                            scope.launch {
                                digestSummary = digestMgr.generateAiDigest().getOrElse { digestMgr.buildOfflineSummary() }
                                digestBusy = false
                            }
                        }
                    },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                    enabled = !digestBusy,
                    modifier = Modifier.weight(1f),
                )
                MikaButton(
                    text = stringResource(R.string.tk_notif_access),
                    onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    },
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                )
                MikaButton(
                    text = stringResource(R.string.tk_clear),
                    onClick = {
                        digestMgr.clearAll()
                        digestSummary = null
                    },
                    kind = ButtonKind.Text,
                    size = ButtonSize.Small,
                )
            }

            if (!digestSummary.isNullOrBlank()) {
                Spacer(Modifier.height(MikaSpace.S16))
                GroupLabel(stringResource(R.string.tk_digest_ai_result))
                GroupCard {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(digestSummary!!, style = MikaType.Body, color = c.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MikaButton(
                                text = stringResource(R.string.tk_copy),
                                onClick = {
                                    context.getSystemService(ClipboardManager::class.java)
                                        ?.setPrimaryClip(ClipData.newPlainText("Digest", digestSummary!!))
                                    Toast.makeText(context, context.getString(R.string.tk_copied), Toast.LENGTH_SHORT).show()
                                },
                                kind = ButtonKind.Secondary,
                                size = ButtonSize.Small,
                            )
                            MikaButton(
                                text = stringResource(R.string.tk_ask_mika),
                                onClick = { onAskMika("Tindak lanjuti ringkasan notifikasi ini:\n\n${digestSummary!!}") },
                                kind = ButtonKind.Tonal,
                                size = ButtonSize.Small,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(MikaSpace.S16))
            GroupLabel("${stringResource(R.string.tk_tab_digest)} (${notices.size})")
            GroupCard {
                if (notices.isEmpty()) {
                    Text(stringResource(R.string.tk_digest_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                } else {
                    val df = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                    notices.take(40).forEachIndexed { idx, item ->
                        ListRow(
                            icon = MikaIcons.Bell,
                            tone = TileTone.Neutral,
                            title = "${item.appLabel} • ${item.title}",
                            subtitle = "${df.format(Date(item.timestampMs))} — ${item.body}",
                            titleMaxLines = 1,
                            first = idx == 0,
                        )
                    }
                }
            }
        }
    }

    editingLimitApp?.let { entry ->
        var limitText by remember(entry) { mutableStateOf(entry.limitMinutes?.toString().orEmpty()) }
        ToolkitModalDialog(onDismissRequest = { editingLimitApp = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${entry.appLabel} (${entry.minutesToday}m)", style = MikaType.Body.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                ToolkitInputField(value = limitText, onValueChange = { limitText = it }, hint = stringResource(R.string.tk_usage_limit_hint), numeric = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MikaButton(text = stringResource(R.string.cancel), onClick = { editingLimitApp = null }, kind = ButtonKind.Text, size = ButtonSize.Small)
                    MikaButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            screenTime.setAppLimitMinutes(entry.packageName, limitText.trim().toLongOrNull())
                            editingLimitApp = null
                            scope.launch { reloadUsage() }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                    )
                }
            }
        }
    }
}
