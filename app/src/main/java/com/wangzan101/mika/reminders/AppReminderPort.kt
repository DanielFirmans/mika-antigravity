package com.wangzan101.mika.reminders

import com.wangzan101.mika.core.trigger.ReminderCreateRequest
import com.wangzan101.mika.core.trigger.ReminderPort
import com.wangzan101.mika.core.trigger.ReminderRepeatKind
import com.wangzan101.mika.core.trigger.ReminderSummary
import com.wangzan101.mika.core.trigger.ReminderUrgency

/** Bridges core agent tool [ReminderPort] calls to persistent Android [ReminderManager]. */
class AppReminderPort(private val manager: ReminderManager) : ReminderPort {
    override fun create(request: ReminderCreateRequest): ReminderSummary =
        manager.create(
            title = request.title,
            note = request.note,
            triggerAtMs = request.triggerAtMs,
            priority = when (request.urgency) {
                ReminderUrgency.Notification -> ReminderPriority.Notification
                ReminderUrgency.FullScreenAlarm -> ReminderPriority.FullScreenAlarm
            },
            repeat = when (request.repeat) {
                ReminderRepeatKind.Once -> ReminderRepeat.Once
                ReminderRepeatKind.Daily -> ReminderRepeat.Daily
                ReminderRepeatKind.Weekdays -> ReminderRepeat.Weekdays
                ReminderRepeatKind.Weekly -> ReminderRepeat.Weekly
            },
        ).toSummary()

    override fun list(): List<ReminderSummary> = manager.store.list().map { it.toSummary() }

    override fun delete(id: String): Boolean = manager.delete(id)

    override fun snooze(id: String, minutes: Int): Boolean = manager.snooze(id, minutes) != null

    private fun ReminderItem.toSummary() = ReminderSummary(
        id = id,
        title = title,
        note = note,
        triggerAtMs = triggerAtMs,
        urgency = when (priority) {
            ReminderPriority.Notification -> ReminderUrgency.Notification
            ReminderPriority.FullScreenAlarm -> ReminderUrgency.FullScreenAlarm
        },
        repeat = when (repeat) {
            ReminderRepeat.Once -> ReminderRepeatKind.Once
            ReminderRepeat.Daily -> ReminderRepeatKind.Daily
            ReminderRepeat.Weekdays -> ReminderRepeatKind.Weekdays
            ReminderRepeat.Weekly -> ReminderRepeatKind.Weekly
        },
        enabled = enabled,
        completed = completed,
    )
}
