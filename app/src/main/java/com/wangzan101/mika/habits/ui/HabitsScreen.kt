package com.wangzan101.mika.habits.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.habits.HabitStore
import com.wangzan101.mika.toolkit.ui.ToolkitInputField
import com.wangzan101.mika.toolkit.ui.ToolkitModalDialog
import com.wangzan101.mika.toolkit.ui.ToolkitPillChip
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.SegmentedControl
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.habits }
    val state by manager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var tab by remember { mutableIntStateOf(0) }
    var showAddHabit by remember { mutableStateOf(false) }

    val today = remember { LocalDate.now() }
    val todayKey = today.toString()
    val existingToday = state.journals.firstOrNull { it.dateKey == todayKey }

    var mood by remember(existingToday) { mutableStateOf(existingToday?.mood ?: "Productive") }
    var wins by remember(existingToday) { mutableStateOf(existingToday?.wins.orEmpty()) }
    var notes by remember(existingToday) { mutableStateOf(existingToday?.notes.orEmpty()) }
    var syncObsidian by remember { mutableStateOf(false) }

    PageScaffold(title = stringResource(R.string.hb_title), onBack = onBack) {
        SegmentedControl(
            options = listOf(stringResource(R.string.hb_tab_habits), stringResource(R.string.hb_tab_journal)),
            selected = tab,
            onSelect = { tab = it },
        )
        Spacer(Modifier.height(MikaSpace.S16))

        if (tab == 0) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GroupLabel("${stringResource(R.string.hb_tab_habits)} (${state.habits.size})")
                ToolkitPillChip(label = "+ ${stringResource(R.string.hb_add)}", selected = true, onClick = { showAddHabit = true })
            }
            GroupCard {
                if (state.habits.isEmpty()) {
                    Text(stringResource(R.string.hb_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                } else {
                    state.habits.forEachIndexed { idx, habit ->
                        val doneToday = todayKey in habit.completedDays
                        val streak = HabitStore.streakOf(habit, today)
                        val weekDots = HabitStore.last7DaysDone(habit, today)
                        Column(Modifier.fillMaxWidth()) {
                            ListRow(
                                icon = if (doneToday) MikaIcons.Check else MikaIcons.Star,
                                tone = if (doneToday) TileTone.Ok else TileTone.Neutral,
                                title = habit.name,
                                subtitle = "Streak: $streak hari • Target: ${habit.targetPerWeek}x/mg",
                                first = idx == 0,
                                onClick = { manager.store.setCheckin(habit.id, today, !doneToday) },
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    ToolkitPillChip(
                                        label = if (doneToday) stringResource(R.string.hb_done) else stringResource(R.string.hb_checkin),
                                        selected = doneToday,
                                        onClick = { manager.store.setCheckin(habit.id, today, !doneToday) },
                                    )
                                    Icon(
                                        imageVector = MikaIcons.Trash,
                                        contentDescription = stringResource(R.string.delete),
                                        tint = c.bad,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .mikaPressClickable(clipShape = CircleShape) { manager.store.deleteHabit(habit.id) }
                                            .padding(1.dp),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.padding(start = 58.dp, end = 16.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                weekDots.forEach { ok ->
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (ok) c.ok else c.fill),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            GroupLabel(stringResource(R.string.hb_journal_today))
            GroupCard {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("Productive", "Calm", "Grateful", "Tired").forEach { m ->
                            ToolkitPillChip(label = m, selected = mood == m, onClick = { mood = m })
                        }
                    }
                    ToolkitInputField(value = wins, onValueChange = { wins = it }, hint = stringResource(R.string.hb_wins_hint))
                    ToolkitInputField(
                        value = notes,
                        onValueChange = { notes = it },
                        hint = stringResource(R.string.hb_notes_hint),
                        singleLine = false,
                        minHeightDp = 120,
                    )
                    MikaButton(
                        text = stringResource(R.string.hb_compile_today),
                        onClick = {
                            val auto = manager.compileTodayReflectionMarkdown(today)
                            notes = if (notes.isBlank()) auto else "$notes\n\n$auto"
                        },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.hb_sync_obsidian), style = MikaType.Body, color = c.ink)
                        MikaSwitch(checked = syncObsidian, onCheckedChange = { syncObsidian = it })
                    }
                    MikaButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            scope.launch {
                                val res = manager.saveNightlyJournal(mood, wins, notes, syncObsidian, today)
                                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (state.journals.isNotEmpty()) {
                Spacer(Modifier.height(MikaSpace.S16))
                GroupLabel(stringResource(R.string.hb_journal_history))
                GroupCard {
                    state.journals.take(10).forEachIndexed { idx, entry ->
                        ListRow(
                            icon = MikaIcons.Book,
                            tone = TileTone.Accent,
                            title = "${entry.dateKey} • ${entry.mood}",
                            subtitle = entry.wins.ifBlank { entry.notes.take(80) },
                            first = idx == 0,
                        )
                    }
                }
            }
        }
    }

    if (showAddHabit) {
        var name by remember { mutableStateOf("") }
        var targetText by remember { mutableStateOf("7") }
        ToolkitModalDialog(onDismissRequest = { showAddHabit = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.hb_add), style = MikaType.Title.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                ToolkitInputField(value = name, onValueChange = { name = it }, hint = stringResource(R.string.hb_name_hint))
                ToolkitInputField(value = targetText, onValueChange = { targetText = it }, hint = stringResource(R.string.hb_target_hint), numeric = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MikaButton(text = stringResource(R.string.cancel), onClick = { showAddHabit = false }, kind = ButtonKind.Text, size = ButtonSize.Small)
                    MikaButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            val clean = name.trim()
                            if (clean.isNotEmpty()) {
                                manager.store.addHabit(clean, targetText.toIntOrNull()?.coerceIn(1, 7) ?: 7)
                                showAddHabit = false
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        enabled = name.trim().isNotEmpty(),
                    )
                }
            }
        }
    }
}
