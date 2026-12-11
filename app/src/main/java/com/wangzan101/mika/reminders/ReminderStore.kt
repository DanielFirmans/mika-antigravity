package com.wangzan101.mika.reminders

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.ZoneId
import java.util.UUID

/**
 * Thread-safe persistent JSON store for scheduled reminders & full-screen alarms (`reminders-v1.json`).
 */
class ReminderStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneProvider: () -> ZoneId = ZoneId::systemDefault,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<ReminderItem>> = _items.asStateFlow()

    fun list(): List<ReminderItem> = _items.value

    fun get(id: String): ReminderItem? = _items.value.firstOrNull { it.id == id }

    fun create(
        title: String,
        note: String = "",
        triggerAtMs: Long,
        priority: ReminderPriority = ReminderPriority.Notification,
        repeat: ReminderRepeat = ReminderRepeat.Once,
    ): ReminderItem {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Reminder title cannot be blank" }
        val item = ReminderItem(
            id = UUID.randomUUID().toString(),
            title = cleanTitle.take(160),
            note = note.trim().take(500),
            triggerAtMs = triggerAtMs,
            priority = priority,
            repeat = repeat,
            enabled = true,
            completed = false,
            createdAtMs = clock(),
        )
        synchronized(lock) {
            saveLocked((_items.value + item).sortedBy { it.triggerAtMs })
        }
        return item
    }

    fun update(id: String, transform: (ReminderItem) -> ReminderItem): ReminderItem? = synchronized(lock) {
        val current = _items.value
        val idx = current.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val updated = transform(current[idx])
        val next = current.toMutableList().apply { set(idx, updated) }.sortedBy { it.triggerAtMs }
        saveLocked(next)
        updated
    }

    fun setEnabled(id: String, enabled: Boolean): ReminderItem? = update(id) { item ->
        val now = clock()
        val nextTrigger = if (enabled) {
            if (item.repeat == ReminderRepeat.Once && item.triggerAtMs <= now) {
                now + 60 * 60_000L
            } else {
                ReminderScheduleMath.nextOccurrenceAfter(item, now - 1, zoneProvider()) ?: item.triggerAtMs
            }
        } else item.triggerAtMs
        item.copy(enabled = enabled, completed = if (enabled) false else item.completed, triggerAtMs = nextTrigger)
    }

    fun markCompleted(id: String): ReminderItem? = synchronized(lock) {
        val current = _items.value
        val existing = current.firstOrNull { it.id == id } ?: return null
        val updated = if (existing.repeat == ReminderRepeat.Once) {
            existing.copy(completed = true, enabled = false)
        } else {
            val nextAt = ReminderScheduleMath.nextOccurrenceAfter(existing, clock(), zoneProvider()) ?: existing.triggerAtMs
            existing.copy(triggerAtMs = nextAt, enabled = true, completed = false)
        }
        val next = current.map { if (it.id == id) updated else it }.sortedBy { it.triggerAtMs }
        saveLocked(next)
        updated
    }

    fun snooze(id: String, minutes: Int = 10): ReminderItem? = update(id) { item ->
        item.copy(
            triggerAtMs = ReminderScheduleMath.snoozeTime(clock(), minutes),
            enabled = true,
            completed = false,
        )
    }

    /**
     * Records a reminder firing and returns `(firedItem, nextScheduledItemOrNull)`.
     * Repeating reminders automatically advance to the next occurrence; one-shot reminders stay pending
     * until dismissed/completed or snoozed.
     */
    fun onTriggered(id: String): Pair<ReminderItem, ReminderItem?>? = synchronized(lock) {
        val current = _items.value
        val existing = current.firstOrNull { it.id == id } ?: return null
        val now = clock()
        val fired = existing.copy(lastTriggeredAtMs = now)
        val updated = if (existing.repeat == ReminderRepeat.Once) {
            fired.copy(enabled = false)
        } else {
            val nextAt = ReminderScheduleMath.nextOccurrenceAfter(existing, now, zoneProvider()) ?: existing.triggerAtMs
            fired.copy(triggerAtMs = nextAt, enabled = true)
        }
        val next = current.map { if (it.id == id) updated else it }.sortedBy { it.triggerAtMs }
        saveLocked(next)
        fired to (if (updated.enabled) updated else null)
    }

    fun delete(id: String): Boolean = synchronized(lock) {
        val current = _items.value
        val next = current.filterNot { it.id == id }
        if (next.size == current.size) return false
        saveLocked(next)
        true
    }

    private fun load(): List<ReminderItem> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ReminderItem.serializer()), file.readText())
                .sortedBy { it.triggerAtMs }
        }.getOrDefault(emptyList())
    }

    private fun saveLocked(list: List<ReminderItem>) {
        file.parentFile?.mkdirs()
        AtomicFiles.write(
            file,
            json.encodeToString(ListSerializer(ReminderItem.serializer()), list),
            durable = false,
        )
        _items.value = list
    }
}
