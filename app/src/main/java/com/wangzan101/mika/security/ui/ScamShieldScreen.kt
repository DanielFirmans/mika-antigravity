package com.wangzan101.mika.security.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.security.ScamRiskLevel
import com.wangzan101.mika.security.ScamShieldAnalyzer
import com.wangzan101.mika.toolkit.ui.ToolkitInputField
import com.wangzan101.mika.toolkit.ui.ToolkitPillChip
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScamShieldScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.scamShield }
    val state by manager.state.collectAsState()
    val c = MikaTheme.colors

    var testText by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<Pair<ScamRiskLevel, String>?>(null) }

    PageScaffold(title = stringResource(R.string.sc_title), onBack = onBack) {
        GroupCard {
            ListRow(
                icon = MikaIcons.Shield,
                tone = if (state.enabled) TileTone.Ok else TileTone.Neutral,
                title = stringResource(R.string.sc_master_title),
                subtitle = stringResource(R.string.sc_master_sub),
                first = true,
            ) {
                MikaSwitch(checked = state.enabled, onCheckedChange = manager::setEnabled)
            }
            ListRow(
                icon = MikaIcons.Copy,
                tone = if (state.scanClipboard) TileTone.Accent else TileTone.Neutral,
                title = stringResource(R.string.sc_clip_title),
                subtitle = stringResource(R.string.sc_clip_sub),
            ) {
                MikaSwitch(checked = state.scanClipboard, onCheckedChange = manager::setScanClipboard)
            }
            ListRow(
                icon = MikaIcons.Bell,
                tone = if (state.scanNotifications) TileTone.Accent else TileTone.Neutral,
                title = stringResource(R.string.sc_notif_title),
                subtitle = stringResource(R.string.sc_notif_sub),
            ) {
                MikaSwitch(checked = state.scanNotifications, onCheckedChange = manager::setScanNotifications)
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.sc_manual_heading))
        GroupCard {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToolkitInputField(
                    value = testText,
                    onValueChange = { testText = it },
                    hint = stringResource(R.string.sc_manual_hint),
                    singleLine = false,
                    minHeightDp = 76,
                )
                MikaButton(
                    text = stringResource(R.string.sc_manual_btn),
                    onClick = {
                        val hit = ScamShieldAnalyzer.inspect(testText)
                        testResult = hit ?: (ScamRiskLevel.Safe to context.getString(R.string.sc_result_safe))
                    },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                    enabled = testText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
                testResult?.let { (level, msg) ->
                    val col = when (level) {
                        ScamRiskLevel.High -> c.bad
                        ScamRiskLevel.Suspicious -> c.warn
                        ScamRiskLevel.Safe -> c.ok
                    }
                    Text("${level.name.uppercase(Locale.ROOT)}: $msg", style = MikaType.Caption, color = col)
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupLabel("${stringResource(R.string.sc_alerts_heading)} (${state.alerts.size})")
            if (state.alerts.isNotEmpty()) {
                ToolkitPillChip(label = stringResource(R.string.tk_clear), onClick = { manager.clearAlerts() })
            }
        }
        GroupCard {
            if (state.alerts.isEmpty()) {
                Text(stringResource(R.string.sc_alerts_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
            } else {
                val df = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }
                state.alerts.take(30).forEachIndexed { idx, a ->
                    ListRow(
                        icon = MikaIcons.Exclaim,
                        tone = if (a.risk == ScamRiskLevel.High) TileTone.Bad else TileTone.Warn,
                        title = "${a.source} • ${a.reason}",
                        subtitle = "${df.format(Date(a.timestampMs))} — ${a.snippet}",
                        first = idx == 0,
                    )
                }
            }
        }
    }
}
