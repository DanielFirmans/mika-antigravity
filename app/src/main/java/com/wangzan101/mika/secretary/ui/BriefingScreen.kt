package com.wangzan101.mika.secretary.ui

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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.wangzan101.mika.secretary.BriefingManager
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageBackground
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * Morning & Evening Secretary Briefing screen: daily alarm scheduling, zero-quota digest
 * from Calendar + Obsidian + Focus profile, optional AI polish, and Audio TTS playback.
 */
@Composable
fun BriefingScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = app.briefings
    val cfg by manager.settings.config.collectAsState()
    val speaking by app.audioBriefing.speaking.collectAsState()
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors
    var generating by remember { mutableStateOf(false) }

    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            TopBar(stringResource(R.string.briefing_title), MikaIcons.Back, onBack, stringResource(R.string.back))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                GroupLabel(stringResource(R.string.briefing_schedule_group))
                GroupCard {
                    ListRow(
                        MikaIcons.Clock,
                        stringResource(R.string.briefing_morning_label),
                        subtitle = String.format("%02d:%02d", cfg.morningHour, cfg.morningMinute),
                        first = true,
                        onClick = {
                            manager.settings.setMorning(!cfg.morningEnabled)
                            manager.scheduleAll()
                        },
                    ) {
                        MikaSwitch(
                            checked = cfg.morningEnabled,
                            onCheckedChange = {
                                manager.settings.setMorning(it)
                                manager.scheduleAll()
                            },
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            manager.settings.setMorning(cfg.morningEnabled, (cfg.morningHour + 23) % 24, cfg.morningMinute)
                            manager.scheduleAll()
                        }) { Text("-1h") }
                        TextButton(onClick = {
                            manager.settings.setMorning(cfg.morningEnabled, (cfg.morningHour + 1) % 24, cfg.morningMinute)
                            manager.scheduleAll()
                        }) { Text("+1h") }
                        TextButton(onClick = {
                            manager.settings.setMorning(cfg.morningEnabled, cfg.morningHour, (cfg.morningMinute + 15) % 60)
                            manager.scheduleAll()
                        }) { Text("+15m") }
                    }

                    ListRow(
                        MikaIcons.Moon,
                        stringResource(R.string.briefing_evening_label),
                        subtitle = String.format("%02d:%02d", cfg.eveningHour, cfg.eveningMinute),
                        onClick = {
                            manager.settings.setEvening(!cfg.eveningEnabled)
                            manager.scheduleAll()
                        },
                    ) {
                        MikaSwitch(
                            checked = cfg.eveningEnabled,
                            onCheckedChange = {
                                manager.settings.setEvening(it)
                                manager.scheduleAll()
                            },
                        )
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            manager.settings.setEvening(cfg.eveningEnabled, (cfg.eveningHour + 23) % 24, cfg.eveningMinute)
                            manager.scheduleAll()
                        }) { Text("-1h") }
                        TextButton(onClick = {
                            manager.settings.setEvening(cfg.eveningEnabled, (cfg.eveningHour + 1) % 24, cfg.eveningMinute)
                            manager.scheduleAll()
                        }) { Text("+1h") }
                        TextButton(onClick = {
                            manager.settings.setEvening(cfg.eveningEnabled, cfg.eveningHour, (cfg.eveningMinute + 15) % 60)
                            manager.scheduleAll()
                        }) { Text("+15m") }
                    }
                }

                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MikaButton(
                        stringResource(R.string.briefing_generate_now),
                        onClick = {
                            generating = true
                            scope.launch {
                                manager.generateBriefing(BriefingManager.KIND_AUTO, polishWithAi = false)
                                generating = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !generating,
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Medium,
                    )
                    MikaButton(
                        stringResource(R.string.briefing_polish_ai),
                        onClick = {
                            generating = true
                            scope.launch {
                                manager.generateBriefing(BriefingManager.KIND_AUTO, polishWithAi = true)
                                generating = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                        enabled = !generating,
                        size = ButtonSize.Medium,
                    )
                }

                if (cfg.lastBriefingBody.isNotBlank()) {
                    MikaButton(
                        stringResource(if (speaking) R.string.briefing_stop_audio else R.string.briefing_play_audio),
                        onClick = {
                            if (speaking) app.audioBriefing.stop()
                            else app.audioBriefing.speak("${cfg.lastBriefingTitle}\n\n${cfg.lastBriefingBody}")
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Medium,
                    )

                    GroupLabel(cfg.lastBriefingTitle.ifBlank { stringResource(R.string.briefing_latest_group) }, Modifier.padding(top = 12.dp))
                    GroupCard {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(cfg.lastBriefingBody, style = MikaType.Body, color = c.ink)
                        }
                    }
                }

                FooterNote(stringResource(R.string.briefing_footer_note))
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
