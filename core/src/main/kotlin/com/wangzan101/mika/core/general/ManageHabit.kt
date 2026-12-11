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
import kotlinx.serialization.json.put

internal object ManageHabit : AgentTool {
    override val verb = Verb.HabitManage
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "habit_manage",
        Prompts.tool("habit_manage"),
        mapOf(
            "op" to str(
                "list (default), create, checkin, journal, or delete.",
                listOf("list", "create", "checkin", "journal", "delete"),
            ),
            "name" to str("Habit name or ID for create/checkin/delete."),
            "done" to bool("For checkin: true (default) to mark done today, false to uncheck."),
            "targetPerWeek" to int("For create: target days per week (1..7, default 7).", 1, 7),
            "mood" to str("For journal: mood label e.g. Productive, Calm, Tired."),
            "wins" to str("For journal: key wins today."),
            "notes" to str("For journal: reflection notes or plans for tomorrow."),
            "syncObsidian" to bool("For journal: also save reflection note to Obsidian daily vault."),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.habits != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.habits ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "list"
        return when (op) {
            "list" -> {
                val summary = port.listHabits()
                ToolExecution(okObj { put("ok", true); put("habits", summary) })
            }
            "create" -> {
                val name = a.str("name", max = 100) ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_name") })
                val res = port.createHabit(name, a.int("targetPerWeek", 1, 7) ?: 7)
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "checkin" -> {
                val name = a.str("name", max = 100) ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_name") })
                val res = port.checkinHabit(name, a.bool("done", true))
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "delete" -> {
                val name = a.str("name", max = 100) ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_name") })
                val res = port.deleteHabit(name)
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            "journal" -> {
                val res = port.saveNightlyJournal(
                    mood = a.str("mood", max = 60) ?: "Calm",
                    wins = a.str("wins", max = 400).orEmpty(),
                    notes = a.str("notes", max = 1000).orEmpty(),
                    syncObsidian = a.bool("syncObsidian", false),
                )
                ToolExecution(committed = res.ok, content = okObj { put("ok", res.ok); put("message", res.message) })
            }
            else -> ToolExecution(okObj { put("ok", false); put("reason", "unknown_op") })
        }
    }
}
