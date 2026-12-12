package com.wangzan101.mika.deepwork.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.deepwork.DeepWorkPhase
import com.wangzan101.mika.deepwork.DeepWorkPresets
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DeepWorkScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.deepWork }
    val live by manager.live.collectAsState()
    val settings by manager.settings.collectAsState()
    val c = MikaTheme.colors

    PageScaffold(title = stringResource(R.string.dw_title), onBack = onBack) {
        GroupCard {
            Column(
                Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(188.dp), contentAlignment = Alignment.Center) {
                    val trackColor = c.fill
                    val ringColor = when (live.phase) {
                        DeepWorkPhase.Focus -> c.accent
                        DeepWorkPhase.Break -> c.ok
                        DeepWorkPhase.Idle -> c.ink3
                    }
                    Canvas(Modifier.size(180.dp)) {
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = (1f - live.progress) * 360f,
                            useCenter = false,
                            style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val mm = live.remainingSeconds / 60
                        val ss = live.remainingSeconds % 60
                        Text(
                            text = String.format(Locale.US, "%02d:%02d", mm, ss),
                            style = MikaType.Display,
                            color = c.ink,
                        )
                        Text(
                            text = when (live.phase) {
                                DeepWorkPhase.Focus -> stringResource(R.string.dw_phase_focus)
                                DeepWorkPhase.Break -> stringResource(R.string.dw_phase_break)
                                DeepWorkPhase.Idle -> live.presetLabel
                            },
                            style = MikaType.Caption,
                            color = c.ink3,
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeepWorkPresets.ALL.forEach { preset ->
                        val selected = live.focusMinutes == preset.focusMinutes && live.breakMinutes == preset.breakMinutes
                        Text(
                            text = preset.label,
                            style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                            color = if (selected) c.accent else c.ink2,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .weight(1f)
                                .mikaPressClickable(clipShape = MikaShapes.Chip) { manager.selectPreset(preset) }
                                .background(if (selected) c.accentSoft else c.fill)
                                .border(1.dp, if (selected) c.accent else c.hair, MikaShapes.Chip)
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MikaButton(
                        text = if (live.running) stringResource(R.string.dw_pause) else stringResource(R.string.dw_start),
                        onClick = { if (live.running) manager.pause() else manager.startOrResume() },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        modifier = Modifier.weight(1f),
                    )
                    MikaButton(
                        text = stringResource(R.string.dw_reset),
                        onClick = { manager.reset() },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                }
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel(stringResource(R.string.dw_automation_heading))
        GroupCard {
            ListRow(
                icon = MikaIcons.Moon,
                tone = if (settings.autoDnd) TileTone.Accent else TileTone.Neutral,
                title = stringResource(R.string.dw_auto_dnd),
                subtitle = if (app.deviceControl.hasDndPermission()) stringResource(R.string.dw_auto_dnd_sub) else stringResource(R.string.tk_dnd_need_perm),
                first = true,
                onClick = if (app.deviceControl.hasDndPermission()) null else { { app.deviceControl.openDndPermissionSettings() } },
            ) {
                MikaSwitch(checked = settings.autoDnd, onCheckedChange = manager::setAutoDnd)
            }
            ListRow(
                icon = MikaIcons.Shield,
                tone = if (settings.socialShield) TileTone.Ok else TileTone.Neutral,
                title = stringResource(R.string.dw_social_shield),
                subtitle = stringResource(R.string.dw_social_shield_sub),
            ) {
                MikaSwitch(checked = settings.socialShield, onCheckedChange = manager::setSocialShield)
            }
        }

        Spacer(Modifier.height(MikaSpace.S16))
        GroupLabel("${stringResource(R.string.dw_history_heading)} (${settings.sessions.size})")
        GroupCard {
            if (settings.sessions.isEmpty()) {
                Text(stringResource(R.string.dw_history_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
            } else {
                val df = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }
                settings.sessions.take(15).forEachIndexed { idx, s ->
                    ListRow(
                        icon = MikaIcons.Clock,
                        tone = TileTone.Ok,
                        title = "${s.label} (${s.focusMinutes}m)",
                        subtitle = df.format(Date(s.completedAtMs)),
                        first = idx == 0,
                    )
                }
            }
        }
    }
}
