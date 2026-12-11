package com.wangzan101.mika.core.trigger

/** Host bridge for creating and managing zero-quota push notification / full-screen alarm reminders. */
interface ReminderPort {
    fun create(request: ReminderCreateRequest): ReminderSummary
    fun list(): List<ReminderSummary>
    fun delete(id: String): Boolean
    fun snooze(id: String, minutes: Int = 10): Boolean
}

enum class ReminderUrgency { Notification, FullScreenAlarm }
enum class ReminderRepeatKind { Once, Daily, Weekdays, Weekly }

data class ReminderCreateRequest(
    val title: String,
    val note: String = "",
    val triggerAtMs: Long,
    val urgency: ReminderUrgency = ReminderUrgency.Notification,
    val repeat: ReminderRepeatKind = ReminderRepeatKind.Once,
)

data class ReminderSummary(
    val id: String,
    val title: String,
    val note: String,
    val triggerAtMs: Long,
    val urgency: ReminderUrgency,
    val repeat: ReminderRepeatKind,
    val enabled: Boolean,
    val completed: Boolean,
)
