package com.wangzan101.mika.reminders.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.ClockFormat
import com.wangzan101.mika.i18n.uiLocale
import com.wangzan101.mika.reminders.ReminderItem
import com.wangzan101.mika.reminders.ReminderManager
import com.wangzan101.mika.reminders.ReminderPriority
import com.wangzan101.mika.reminders.ReminderRepeat
import com.wangzan101.mika.ui.components.ActionSheet
import com.wangzan101.mika.ui.components.BarIconButton
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.EmptyNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.SheetAction
import com.wangzan101.mika.ui.components.StateCard
import com.wangzan101.mika.ui.components.SubPage
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Reminders & Full-Screen ("Bandel") Alarm management screen built natively with Mika components.
 * Supports notification mode and persistent lock-screen full-screen alarm mode at zero AI quota.
 */
@Composable
fun RemindersScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = app.reminders
    val allItems by manager.store.items.collectAsState()

    var exactAlarm by remember { mutableStateOf(ReminderManager.canScheduleExactAlarms(context)) }
    var fullScreenGranted by remember { mutableStateOf(ReminderManager.canUseFullScreenIntent(context)) }
    var notificationsEnabled by remember { mutableStateOf(ReminderManager.areNotificationsEnabled(context)) }

    LifecycleResumeEffect(Unit) {
        exactAlarm = ReminderManager.canScheduleExactAlarms(context)
        fullScreenGranted = ReminderManager.canUseFullScreenIntent(context)
        notificationsEnabled = ReminderManager.areNotificationsEnabled(context)
        onPauseOrDispose {}
    }

    var segment by rememberSaveable { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ReminderItem?>(null) }
    var acting by remember { mutableStateOf<ReminderItem?>(null) }

    val activeList = remember(allItems) { allItems.filter { !it.completed }.sortedBy { it.triggerAtMs } }
    val completedList = remember(allItems) { allItems.filter { it.completed }.sortedByDescending { it.triggerAtMs } }
    val shown = if (segment == 0) activeList else completedList
    val use24h = android.text.format.DateFormat.is24HourFormat(context)

    SubPage(
        stringResource(R.string.reminders_title),
        onBack,
        right = {
            BarIconButton(MikaIcons.Plus, stringResource(R.string.reminders_add), { creating = true })
        },
    ) {
        if (!exactAlarm) {
            StateCard(
                MikaIcons.Alarm,
                stringResource(R.string.reminders_perm_exact_title),
                stringResource(R.string.reminders_perm_exact_body),
                tone = TileTone.Warn,
            ) {
                MikaButton(
                    stringResource(R.string.turn_on_go),
                    { runCatching { context.startActivity(ReminderManager.exactAlarmSettingsIntent(context)) } },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                )
            }
        }
        if (!fullScreenGranted || !notificationsEnabled) {
            StateCard(
                MikaIcons.Bell,
                stringResource(R.string.reminders_perm_fullscreen_title),
                stringResource(R.string.reminders_perm_fullscreen_body),
                tone = TileTone.Warn,
            ) {
                MikaButton(
                    stringResource(R.string.turn_on_go),
                    {
                        val target = if (!fullScreenGranted) {
                            ReminderManager.fullScreenIntentSettingsIntent(context)
                        } else {
                            ReminderManager.appDetailsSettingsIntent(context)
                        }
                        runCatching { context.startActivity(target) }
                    },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                )
            }
        }

        SegmentedControl(
            listOf(
                stringResource(R.string.reminders_active_n, activeList.size),
                stringResource(R.string.reminders_done_n, completedList.size),
            ),
            segment,
            { segment = it },
            tags = listOf("reminders-seg-active", "reminders-seg-done"),
        )

        if (shown.isEmpty()) {
            GroupLabel("")
            EmptyNote(
                stringResource(if (segment == 0) R.string.reminders_empty_active else R.string.reminders_empty_done),
            )
        } else {
            GroupLabel(stringResource(R.string.reminders_list_header, shown.size))
            GroupCard(note = stringResource(R.string.reminders_zero_quota_foot)) {
                shown.forEachIndexed { idx, item ->
                    val timeStr = formatReminderTime(item.triggerAtMs, use24h)
                    val modeTag = stringResource(
                        if (item.priority == ReminderPriority.FullScreenAlarm) R.string.reminders_mode_alarm_short
                        else R.string.reminders_mode_notif_short,
                    )
                    val repeatTag = stringResource(repeatLabelRes(item.repeat))
                    val subtitle = buildString {
                        append(timeStr)
                        append(" · ")
                        append(modeTag)
                        if (item.repeat != ReminderRepeat.Once) {
                            append(" · ")
                            append(repeatTag)
                        }
                        if (item.note.isNotBlank()) {
                            append("\n")
                            append(item.note)
                        }
                    }
                    ListRow(
                        icon = if (item.priority == ReminderPriority.FullScreenAlarm) MikaIcons.Alarm else MikaIcons.Bell,
                        title = item.title,
                        subtitle = subtitle,
                        first = idx == 0,
                        tone = if (item.priority == ReminderPriority.FullScreenAlarm && item.enabled) TileTone.Accent else TileTone.Neutral,
                        onClick = { acting = item },
                        modifier = Modifier.testTag("reminder-row-$idx"),
                    ) {
                        if (!item.completed) {
                            MikaSwitch(
                                checked = item.enabled,
                                onCheckedChange = { on -> manager.setEnabled(item.id, on) },
                            )
                        }
                    }
                }
            }
        }

        GroupLabel(stringResource(R.string.reminders_tools_header))
        GroupCard(note = stringResource(R.string.reminders_oem_lockscreen_foot)) {
            ListRow(
                MikaIcons.Alarm,
                stringResource(R.string.reminders_test_alarm),
                stringResource(R.string.reminders_test_alarm_sub),
                first = true,
                onClick = {
                    manager.triggerTestAlarm(
                        context.getString(R.string.reminders_test_title),
                        context.getString(R.string.reminders_test_note),
                    )
                },
                modifier = Modifier.testTag("reminder-test-alarm"),
            )
            ListRow(
                MikaIcons.Shield,
                stringResource(R.string.reminders_oem_lockscreen_title),
                stringResource(R.string.reminders_oem_lockscreen_sub),
                onClick = { runCatching { context.startActivity(ReminderManager.appDetailsSettingsIntent(context)) } },
                modifier = Modifier.testTag("reminder-oem-perms"),
            )
        }
    }

    acting?.let { item ->
        val actions = buildList {
            if (!item.completed) {
                add(SheetAction(stringResource(R.string.reminders_action_done), MikaIcons.Check) {
                    manager.markCompleted(item.id)
                })
                add(SheetAction(stringResource(R.string.reminders_action_snooze), MikaIcons.Clock) {
                    manager.snooze(item.id, 10)
                })
            }
            add(SheetAction(stringResource(R.string.reminders_action_edit), MikaIcons.Edit) {
                editing = item
            })
            add(SheetAction(stringResource(R.string.delete), MikaIcons.Trash, destructive = true) {
                manager.delete(item.id)
            })
        }
        ActionSheet(item.title, actions, onDismiss = { acting = null })
    }

    if (creating) {
        ReminderEditorDialog(
            initial = null,
            use24h = use24h,
            onSave = { title, note, triggerAtMs, priority, repeat ->
                manager.create(title, note, triggerAtMs, priority, repeat)
                creating = false
            },
            onDismiss = { creating = false },
        )
    }

    editing?.let { item ->
        ReminderEditorDialog(
            initial = item,
            use24h = use24h,
            onSave = { title, note, triggerAtMs, priority, repeat ->
                manager.update(item.id) {
                    it.copy(
                        title = title,
                        note = note,
                        triggerAtMs = triggerAtMs,
                        priority = priority,
                        repeat = repeat,
                        enabled = true,
                        completed = false,
                    )
                }
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderEditorDialog(
    initial: ReminderItem?,
    use24h: Boolean,
    onSave: (String, String, Long, ReminderPriority, ReminderRepeat) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var triggerAtMs by remember {
        mutableLongStateOf(initial?.triggerAtMs ?: (System.currentTimeMillis() + 15 * 60_000L))
    }
    var priority by remember { mutableStateOf(initial?.priority ?: ReminderPriority.Notification) }
    var repeat by remember { mutableStateOf(initial?.repeat ?: ReminderRepeat.Once) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (initial == null) R.string.reminders_add else R.string.reminders_edit))
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MikaTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.reminders_field_title)) },
                    placeholder = { Text(stringResource(R.string.reminders_field_title_hint)) },
                    singleLine = true,
                )
                MikaTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.reminders_field_note)) },
                    placeholder = { Text(stringResource(R.string.reminders_field_note_hint)) },
                    maxLines = 3,
                )

                Text(stringResource(R.string.reminders_when_label), style = MikaType.Label, color = c.ink3)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val zdt = Instant.ofEpochMilli(triggerAtMs).atZone(ZoneId.systemDefault())
                    val dateStr = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(uiLocale()).format(zdt)
                    val timeStr = ClockFormat.formatTime(zdt.toLocalTime(), use24h, uiLocale())

                    PickerChip(dateStr, MikaIcons.Calendar, Modifier.weight(1f)) {
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                val next = zdt.withYear(y).withMonth(m + 1).withDayOfMonth(d)
                                triggerAtMs = next.toInstant().toEpochMilli()
                            },
                            zdt.year,
                            zdt.monthValue - 1,
                            zdt.dayOfMonth,
                        ).show()
                    }
                    PickerChip(timeStr, MikaIcons.Clock, Modifier.weight(1f)) {
                        TimePickerDialog(
                            context,
                            { _, h, min ->
                                val next = zdt.withHour(h).withMinute(min).withSecond(0).withNano(0)
                                triggerAtMs = next.toInstant().toEpochMilli()
                            },
                            zdt.hour,
                            zdt.minute,
                            use24h,
                        ).show()
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickChip(stringResource(R.string.reminders_quick_10m)) {
                        triggerAtMs = System.currentTimeMillis() + 10 * 60_000L
                    }
                    QuickChip(stringResource(R.string.reminders_quick_1h)) {
                        triggerAtMs = System.currentTimeMillis() + 60 * 60_000L
                    }
                    QuickChip(stringResource(R.string.reminders_quick_tomorrow)) {
                        val tomorrow = ZonedDateTime.now().plusDays(1).withHour(8).withMinute(0).withSecond(0).withNano(0)
                        triggerAtMs = tomorrow.toInstant().toEpochMilli()
                    }
                }

                Text(stringResource(R.string.reminders_mode_label), style = MikaType.Label, color = c.ink3)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModeCard(
                        selected = priority == ReminderPriority.Notification,
                        icon = MikaIcons.Bell,
                        title = stringResource(R.string.reminders_mode_notif_short),
                        sub = stringResource(R.string.reminders_mode_notif_desc),
                        onClick = { priority = ReminderPriority.Notification },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    ModeCard(
                        selected = priority == ReminderPriority.FullScreenAlarm,
                        icon = MikaIcons.Alarm,
                        title = stringResource(R.string.reminders_mode_alarm_short),
                        sub = stringResource(R.string.reminders_mode_alarm_desc),
                        onClick = { priority = ReminderPriority.FullScreenAlarm },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }

                Text(stringResource(R.string.reminders_repeat_label), style = MikaType.Label, color = c.ink3)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReminderRepeat.entries.forEach { rep ->
                        val active = repeat == rep
                        Box(
                            Modifier
                                .mikaPressClickable(clipShape = RoundedCornerShape(10.dp)) { repeat = rep }
                                .background(if (active) c.accentSoft else c.fill)
                                .border(1.dp, if (active) c.accent else c.hair, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                stringResource(repeatLabelRes(rep)),
                                style = MikaType.Hint,
                                color = if (active) c.accent else c.ink2,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(title.trim(), note.trim(), triggerAtMs, priority, repeat) },
                enabled = title.trim().isNotEmpty(),
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun PickerChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Row(
        modifier
            .mikaPressClickable(clipShape = RoundedCornerShape(12.dp), onClick = onClick)
            .background(c.fill)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = c.ink2)
        Text(label, style = MikaType.Caption, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    val c = MikaTheme.colors
    Box(
        Modifier
            .mikaPressClickable(clipShape = RoundedCornerShape(10.dp), onClick = onClick)
            .background(c.fill)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, style = MikaType.Hint, color = c.ink2)
    }
}

@Composable
private fun ModeCard(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    sub: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MikaTheme.colors
    Column(
        modifier
            .mikaPressClickable(clipShape = RoundedCornerShape(12.dp), onClick = onClick)
            .background(if (selected) c.accentSoft else c.fill)
            .border(1.dp, if (selected) c.accent else c.hair, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = if (selected) c.accent else c.ink2)
        Text(title, style = MikaType.Caption.copy(fontWeight = FontWeight.SemiBold), color = if (selected) c.accent else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MikaType.Hint, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private fun repeatLabelRes(repeat: ReminderRepeat): Int = when (repeat) {
    ReminderRepeat.Once -> R.string.reminders_repeat_once
    ReminderRepeat.Daily -> R.string.reminders_repeat_daily
    ReminderRepeat.Weekdays -> R.string.reminders_repeat_weekdays
    ReminderRepeat.Weekly -> R.string.reminders_repeat_weekly
}

private fun formatReminderTime(ms: Long, use24h: Boolean): String {
    val zdt = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(uiLocale()).format(zdt)
    return "$date ${ClockFormat.formatTime(zdt.toLocalTime(), use24h, uiLocale())}"
}
