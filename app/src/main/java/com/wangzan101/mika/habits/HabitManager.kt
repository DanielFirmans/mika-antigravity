package com.wangzan101.mika.habits

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.general.HabitOpResult
import com.wangzan101.mika.core.general.HabitPort
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDate

/**
 * Coordinates Daily Habits, streak tracking, and Nightly Reflection Journal (with optional Obsidian sync).
 */
class HabitManager(private val app: MikaApp) {
    val store = HabitStore(
        baseDir = File(app.filesDir, "habits"),
        onChanged = {
            com.wangzan101.mika.widget.WidgetThemeHelper.refreshFocusHabitWidgets(app)
            com.wangzan101.mika.widget.WidgetThemeHelper.refreshAgendaWidgets(app)
        },
    )
    val state: StateFlow<HabitsPersistedState> = store.state

    fun compileTodayReflectionMarkdown(today: LocalDate = LocalDate.now()): String {
        val cur = store.current()
        val key = today.toString()
        val doneHabits = cur.habits.filter { key in it.completedDays }
        val missedHabits = cur.habits.filterNot { key in it.completedDays }
        val deepWorkCount = app.deepWork.settings.value.sessions.count { s ->
            java.time.Instant.ofEpochMilli(s.completedAtMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == today
        }
        return buildString {
            appendLine("## Nightly Reflection ($key)")
            appendLine("- Habits selesai (${doneHabits.size}/${cur.habits.size}): ${doneHabits.joinToString(", ") { it.name }.ifEmpty { "-" }}")
            if (missedHabits.isNotEmpty()) {
                appendLine("- Belum dikerjakan: ${missedHabits.joinToString(", ") { it.name }}")
            }
            appendLine("- Sesi Deep Work selesai hari ini: $deepWorkCount")
        }.trim()
    }

    suspend fun saveNightlyJournal(
        mood: String,
        wins: String,
        notes: String,
        syncObsidian: Boolean,
        date: LocalDate = LocalDate.now(),
    ): HabitOpResult {
        val key = date.toString()
        val doneNames = store.current().habits.filter { key in it.completedDays }.map { it.name }
        val entry = NightlyJournalEntry(
            dateKey = key,
            mood = mood.trim().ifEmpty { "Calm" },
            wins = wins.trim(),
            notes = notes.trim(),
            completedHabitsSnapshot = doneNames,
            updatedAtMs = System.currentTimeMillis(),
        )
        store.saveJournal(entry)
        if (syncObsidian) {
            val md = buildString {
                appendLine("### Daily Journal — $key")
                appendLine("- **Mood:** ${entry.mood}")
                if (entry.wins.isNotEmpty()) appendLine("- **Wins:** ${entry.wins}")
                if (doneNames.isNotEmpty()) appendLine("- **Habits (${doneNames.size}):** ${doneNames.joinToString(", ")}")
                if (entry.notes.isNotEmpty()) {
                    appendLine()
                    appendLine(entry.notes)
                }
            }.trim()
            app.obsidian.quickCapture(md, tag = "Journal")
        }
        return HabitOpResult(true, "Journal saved for $key" + if (syncObsidian) " + Obsidian" else "")
    }
}

class AppHabitPort(private val manager: HabitManager) : HabitPort {
    override suspend fun listHabits(): String {
        val st = manager.store.current()
        if (st.habits.isEmpty()) return "No habits tracked yet."
        val today = LocalDate.now()
        return st.habits.joinToString("\n") { h ->
            val done = today.toString() in h.completedDays
            val streak = HabitStore.streakOf(h, today)
            "- ${h.name}: ${if (done) "DONE today" else "pending"} | streak $streak days | target ${h.targetPerWeek}/wk"
        }
    }

    override suspend fun createHabit(name: String, targetPerWeek: Int): HabitOpResult {
        val created = manager.store.addHabit(name, targetPerWeek)
        return HabitOpResult(true, "Created habit '${created.name}' (${created.targetPerWeek}/wk)")
    }

    override suspend fun checkinHabit(nameOrId: String, done: Boolean): HabitOpResult {
        val updated = manager.store.setCheckin(nameOrId, LocalDate.now(), done)
            ?: return HabitOpResult(false, "Habit '$nameOrId' not found")
        val streak = HabitStore.streakOf(updated)
        return HabitOpResult(true, "${updated.name} marked ${if (done) "done" else "pending"} (streak $streak)")
    }

    override suspend fun deleteHabit(nameOrId: String): HabitOpResult {
        val ok = manager.store.deleteHabit(nameOrId)
        return if (ok) HabitOpResult(true, "Deleted habit '$nameOrId'")
        else HabitOpResult(false, "Habit '$nameOrId' not found")
    }

    override suspend fun saveNightlyJournal(mood: String, wins: String, notes: String, syncObsidian: Boolean): HabitOpResult =
        manager.saveNightlyJournal(mood, wins, notes, syncObsidian)
}
