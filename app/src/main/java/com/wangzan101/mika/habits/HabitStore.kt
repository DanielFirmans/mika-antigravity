package com.wangzan101.mika.habits

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.util.UUID

class HabitStore(
    private val baseDir: File,
    private val onChanged: (() -> Unit)? = null,
) {
    private val file = File(baseDir, "habits.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<HabitsPersistedState> = _state.asStateFlow()

    private fun load(): HabitsPersistedState {
        if (!file.isFile) return HabitsPersistedState()
        return runCatching {
            json.decodeFromString(HabitsPersistedState.serializer(), file.readText())
        }.getOrDefault(HabitsPersistedState())
    }

    fun current(): HabitsPersistedState = _state.value

    fun update(transform: (HabitsPersistedState) -> HabitsPersistedState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.write(file, json.encodeToString(HabitsPersistedState.serializer(), next), durable = false)
            }
        }
        onChanged?.invoke()
    }

    fun addHabit(name: String, targetPerWeek: Int = 7): HabitItem {
        val item = HabitItem(
            id = "hb_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            name = name.trim(),
            targetPerWeek = targetPerWeek.coerceIn(1, 7),
            createdAtMs = System.currentTimeMillis(),
        )
        update { it.copy(habits = it.habits + item) }
        return item
    }

    fun setCheckin(idOrName: String, date: LocalDate = LocalDate.now(), done: Boolean): HabitItem? {
        val key = date.toString()
        var target: HabitItem? = null
        update { st ->
            val next = st.habits.map { h ->
                if (h.id == idOrName || h.name.equals(idOrName.trim(), ignoreCase = true)) {
                    val days = if (done) (h.completedDays + key).distinct().sorted()
                    else h.completedDays.filterNot { it == key }
                    h.copy(completedDays = days).also { target = it }
                } else h
            }
            st.copy(habits = next)
        }
        return target
    }

    fun deleteHabit(idOrName: String): Boolean {
        var removed = false
        update { st ->
            val filtered = st.habits.filterNot {
                val m = it.id == idOrName || it.name.equals(idOrName.trim(), ignoreCase = true)
                if (m) removed = true
                m
            }
            st.copy(habits = filtered)
        }
        return removed
    }

    fun saveJournal(entry: NightlyJournalEntry) {
        update { st ->
            val without = st.journals.filterNot { it.dateKey == entry.dateKey }
            st.copy(journals = (listOf(entry) + without).sortedByDescending { it.dateKey }.take(60))
        }
    }

    companion object {
        fun streakOf(habit: HabitItem, today: LocalDate = LocalDate.now()): Int {
            val set = habit.completedDays.toSet()
            var cursor = if (today.toString() in set) today else today.minusDays(1)
            var count = 0
            while (cursor.toString() in set) {
                count++
                cursor = cursor.minusDays(1)
            }
            return count
        }

        fun last7DaysDone(habit: HabitItem, today: LocalDate = LocalDate.now()): List<Boolean> {
            val set = habit.completedDays.toSet()
            return (6 downTo 0).map { offset -> today.minusDays(offset.toLong()).toString() in set }
        }
    }
}
