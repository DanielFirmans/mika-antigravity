package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.action.ActionRisk
import com.wangzan101.mika.core.action.Risk as ApprovalRisk
import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.bool
import com.wangzan101.mika.core.tool.int
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import com.wangzan101.mika.core.trigger.ReminderCreateRequest
import com.wangzan101.mika.core.trigger.ReminderRepeatKind
import com.wangzan101.mika.core.trigger.ReminderUrgency
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant

/**
 * Creates, lists, snoozes, or deletes zero-quota push notifications and persistent full-screen alarms.
 */
internal object ManageReminder : AgentTool {
    override val verb = Verb.ManageReminder
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "manage_reminder",
        Prompts.tool("manage_reminder"),
        mapOf(
            "op" to str("create (default), list, snooze, or delete.", listOf("create", "list", "snooze", "delete")),
            "id" to str("Reminder id from list/create; required for delete and snooze."),
            "title" to str("Short reminder title shown on the notification or alarm screen."),
            "note" to str("Optional extra details for the reminder."),
            "at" to str("Exact target time in ISO-8601 format with timezone offset (e.g. 2026-12-11T19:00:00+07:00)."),
            "delayMinutes" to int("Alternative to `at`: minutes from now before ringing.", 1, 525600),
            "urgent" to bool("If true, triggers a persistent full-screen lock-screen alarm with looping sound until dismissed or snoozed; false sends a push notification."),
            "repeat" to str("once (default), daily, weekdays, or weekly.", listOf("once", "daily", "weekdays", "weekly")),
            "snoozeMinutes" to int("For op=snooze: minutes to postpone (default 10).", 1, 180),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.reminders != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.reminders ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "create"
        return when (op) {
            "list" -> ToolExecution(okObj {
                put("reminders", buildJsonArray {
                    port.list().forEach { r ->
                        add(buildJsonObject {
                            put("id", r.id)
                            put("title", r.title)
                            put("note", r.note)
                            put("triggerAt", Instant.ofEpochMilli(r.triggerAtMs).toString())
                            put("urgent", r.urgency == ReminderUrgency.FullScreenAlarm)
                            put("repeat", r.repeat.name.lowercase())
                            put("enabled", r.enabled)
                            put("completed", r.completed)
                        })
                    }
                })
            })
            "delete" -> {
                val id = a.str("id") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val removed = port.delete(id)
                ToolExecution(committed = removed, content = okObj { put("ok", removed) })
            }
            "snooze" -> {
                val id = a.str("id") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val mins = a.int("snoozeMinutes", 1, 180) ?: 10
                val ok = port.snooze(id, mins)
                ToolExecution(committed = ok, content = okObj { put("ok", ok); put("snoozeMinutes", mins) })
            }
            "create" -> {
                val title = a.str("title", max = 160)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_title") })
                val note = a.str("note", max = 500).orEmpty()
                val delayMinutes = a.int("delayMinutes", 1, 525600)
                val atRaw = a.str("at")
                val triggerAtMs = when {
                    delayMinutes != null -> System.currentTimeMillis() + delayMinutes * 60_000L
                    atRaw != null -> runCatching { Instant.parse(atRaw).toEpochMilli() }.getOrNull()
                        ?: return ToolExecution(okObj { put("ok", false); put("reason", "invalid_time") })
                    else -> return ToolExecution(okObj { put("ok", false); put("reason", "missing_time") })
                }
                if (triggerAtMs <= System.currentTimeMillis() - 60_000L) {
                    return ToolExecution(okObj { put("ok", false); put("reason", "time_not_future") })
                }
                val urgent = a.bool("urgent", false)
                val repeat = when (a.str("repeat")?.lowercase()) {
                    "daily" -> ReminderRepeatKind.Daily
                    "weekdays" -> ReminderRepeatKind.Weekdays
                    "weekly" -> ReminderRepeatKind.Weekly
                    else -> ReminderRepeatKind.Once
                }
                val created = port.create(ReminderCreateRequest(
                    title = title,
                    note = note,
                    triggerAtMs = triggerAtMs,
                    urgency = if (urgent) ReminderUrgency.FullScreenAlarm else ReminderUrgency.Notification,
                    repeat = repeat,
                ))
                ToolExecution(committed = true, content = okObj {
                    put("ok", true)
                    put("id", created.id)
                    put("title", created.title)
                    put("triggerAt", Instant.ofEpochMilli(created.triggerAtMs).toString())
                    put("urgent", created.urgency == ReminderUrgency.FullScreenAlarm)
                    put("repeat", created.repeat.name.lowercase())
                })
            }
            else -> ToolExecution(okObj { put("ok", false); put("reason", "invalid_op") })
        }
    }
}
