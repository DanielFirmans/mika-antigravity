package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.tool.ActionPass
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitToolTest {
    @Test fun habitToolCreatesChecksInAndSavesJournal() = runTest {
        val port = object : HabitPort {
            override suspend fun listHabits() = "Read 20m (streak 4)"
            override suspend fun createHabit(name: String, targetPerWeek: Int) =
                HabitOpResult(true, "created $name ($targetPerWeek/wk)")
            override suspend fun checkinHabit(nameOrId: String, done: Boolean) =
                HabitOpResult(true, "checkin $nameOrId=$done")
            override suspend fun deleteHabit(nameOrId: String) =
                HabitOpResult(true, "deleted $nameOrId")
            override suspend fun saveNightlyJournal(mood: String, wins: String, notes: String, syncObsidian: Boolean) =
                HabitOpResult(true, "journal $mood obsidian=$syncObsidian")
        }
        val d = toolDispatcher(FakeScreen(), habits = port)
        assertTrue(d.offeredNow().any { it.name == "habit_manage" })

        val lst = d.execute(Part.ToolCall("h1", "habit_manage", """{"op":"list"}"""), ActionPass()).content
        assertTrue(lst["habits"]?.jsonPrimitive?.content?.contains("Read 20m") == true)

        val chk = d.execute(Part.ToolCall("h2", "habit_manage", """{"op":"checkin","name":"Read 20m","done":true}"""), ActionPass()).content
        assertEquals("true", chk["ok"]?.jsonPrimitive?.content)

        val jnl = d.execute(Part.ToolCall("h3", "habit_manage", """{"op":"journal","mood":"Productive","wins":"Shipped Wave 4","syncObsidian":true}"""), ActionPass()).content
        assertEquals("true", jnl["ok"]?.jsonPrimitive?.content)
    }
}
