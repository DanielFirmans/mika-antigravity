package com.wangzan101.mika.reminders

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Delivery mode when a scheduled reminder fires. */
@Serializable
enum class ReminderPriority {
    /** Standard heads-up push notification with Complete / Snooze actions. */
    Notification,

    /** Persistent full-screen "bandel" alarm with looping ringtone + lock-screen overlay until dismissed or snoozed. */
    FullScreenAlarm,
}

/** Recurrence pattern for reminders. */
@Serializable
enum class ReminderRepeat {
    Once,
    Daily,
    Weekdays,
    Weekly,
}

@Serializable
data class ReminderItem(
    val id: String,
    val title: String,
    val note: String = "",
    val triggerAtMs: Long,
    val priority: ReminderPriority = ReminderPriority.Notification,
    val repeat: ReminderRepeat = ReminderRepeat.Once,
    val enabled: Boolean = true,
    val completed: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastTriggeredAtMs: Long? = null,
)

/**
 * Pure scheduling calculations for one-shot, daily, weekday, and weekly reminders.
 * Preserves local wall-clock hour/minute across daylight-saving changes.
 */
object ReminderScheduleMath {
    private val WEEKDAYS = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    fun nextOccurrenceAfter(
        item: ReminderItem,
        afterMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (item.repeat == ReminderRepeat.Once) {
            return if (item.triggerAtMs > afterMs) item.triggerAtMs else null
        }
        val anchor = Instant.ofEpochMilli(item.triggerAtMs).atZone(zone)
        var candidate: ZonedDateTime = anchor
        // Fast-forward whole days or weeks so stale old timestamps don't spin millions of iterations.
        if (candidate.toInstant().toEpochMilli() <= afterMs) {
            val baseDate = Instant.ofEpochMilli(afterMs).atZone(zone).toLocalDate()
            candidate = ZonedDateTime.of(baseDate, anchor.toLocalTime(), zone)
            if (item.repeat == ReminderRepeat.Weekly) {
                while (candidate.dayOfWeek != anchor.dayOfWeek || candidate.toInstant().toEpochMilli() <= afterMs) {
                    candidate = candidate.plusDays(1)
                }
                return candidate.toInstant().toEpochMilli()
            }
        }
        var guard = 0
        while (guard++ < 400) {
            val millis = candidate.toInstant().toEpochMilli()
            val dayMatch = when (item.repeat) {
                ReminderRepeat.Once -> true
                ReminderRepeat.Daily -> true
                ReminderRepeat.Weekdays -> candidate.dayOfWeek in WEEKDAYS
                ReminderRepeat.Weekly -> candidate.dayOfWeek == anchor.dayOfWeek
            }
            if (millis > afterMs && dayMatch) return millis
            candidate = candidate.plusDays(if (item.repeat == ReminderRepeat.Weekly && dayMatch) 7 else 1)
        }
        return null
    }

    fun snoozeTime(nowMs: Long, minutes: Int = 10): Long =
        nowMs + minutes.coerceIn(1, 180) * 60_000L
}
