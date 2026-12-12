package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.agent.AgentLoop
import com.wangzan101.mika.core.agent.SystemPrompt
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.self.SelfScreen
import com.wangzan101.mika.core.testing.answerReply
import com.wangzan101.mika.core.tool.ActionPass
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MikaFeaturesAwarenessTest {

    private class CaptureModel : ChatModel {
        override val capabilities = Capabilities(toolCalls = true, vision = false, contextTokens = 128_000, reasoning = false)
        var system: String? = null
        override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
            if (this.system == null) this.system = system
            return answerReply("ok")
        }
    }

    @Test
    fun mikaToolkitDispatchesCoreOpsAndExcludesBiometricVault() = runTest {
        val fake = object : ToolkitPort {
            override suspend fun deepWorkStatus() = buildJsonObject { put("ok", true); put("phase", "Focus"); put("remainingSeconds", 1500) }
            override suspend fun checkScam(text: String, source: String) = buildJsonObject { put("ok", true); put("risk", "High") }
            override suspend fun obsidianQuickCapture(text: String, tag: String) = buildJsonObject { put("ok", true); put("savedTo", "Mika/Daily/2026-12-12.md") }
            override suspend fun generateBriefing(kind: String) = buildJsonObject { put("ok", true); put("title", "Morning Briefing") }
        }
        val d = toolDispatcher(FakeScreen(), toolkit = fake)
        assertTrue(d.offeredNow().any { it.name == "mika_toolkit" })

        val dw = d.execute(Part.ToolCall("t1", "mika_toolkit", """{"op":"deep_work_status"}"""), ActionPass()).content
        assertEquals("Focus", dw["phase"]?.jsonPrimitive?.content)

        val scam = d.execute(Part.ToolCall("t2", "mika_toolkit", """{"op":"scam_check","text":"undangan.apk","source":"WA"}"""), ActionPass()).content
        assertEquals("High", scam["risk"]?.jsonPrimitive?.content)

        val obs = d.execute(Part.ToolCall("t3", "mika_toolkit", """{"op":"obsidian_quick_capture","text":"Review PR"}"""), ActionPass()).content
        assertEquals("true", obs["ok"]?.jsonPrimitive?.content)

        val br = d.execute(Part.ToolCall("t4", "mika_toolkit", """{"op":"briefing_now","kind":"morning"}"""), ActionPass()).content
        assertEquals("Morning Briefing", br["title"]?.jsonPrimitive?.content)

        // Biometric Vault must NEVER be accessible via mika_toolkit schema or ops
        val opSchema = MikaToolkit.def.props["op"].toString().lowercase()
        assertFalse("vault must stay zero-AI", opSchema.contains("vault"))
        assertFalse("biometric must stay zero-AI", opSchema.contains("biometric"))
    }

    @Test
    fun mikaFeaturesPromptSectionIsGatedByOfferedTools() = runTest {
        val mPlain = CaptureModel()
        AgentLoop(mPlain, toolDispatcher(FakeScreen()), SystemPrompt.identity()).run("hi", emptyList())
        assertFalse(mPlain.system!!.contains("Built-in Mika features"))

        val mFin = CaptureModel()
        val finPort = object : FinancePort {
            override suspend fun summary() = "0 IDR"
            override suspend fun listCards() = "empty"
            override suspend fun portfolio() = "empty"
            override suspend fun logTx(req: FinanceTxRequest) = FinanceOpResult(true, "ok")
            override suspend fun transfer(fromCard: String, toCard: String, amount: Double, adminFee: Double, note: String) = FinanceOpResult(true, "ok")
            override suspend fun addAssetLot(symbol: String, side: String, quantity: Double, pricePerUnit: Double, currencyCode: String) = FinanceOpResult(true, "ok")
            override suspend fun addRecurring(title: String, type: String, amount: Double, cardNameOrId: String, frequency: String, category: String) = FinanceOpResult(true, "ok")
        }
        val tkPort = object : ToolkitPort {}
        AgentLoop(mFin, toolDispatcher(FakeScreen(), finance = finPort, toolkit = tkPort), SystemPrompt.identity()).run("cek", emptyList())
        val prompt = mFin.system!!
        assertTrue(prompt.contains("Built-in Mika features"))
        assertTrue(prompt.contains("finance_manage"))
        assertTrue(prompt.contains("mika_toolkit"))
        // Unoffered tools stay gated out cleanly
        assertFalse(prompt.contains("manage_download"))
    }

    @Test
    fun allThirtyOneSelfScreensAreExposed() {
        assertEquals(31, SelfScreen.entries.size)
        for (req in listOf(
            SelfScreen.Finance,
            SelfScreen.Downloads,
            SelfScreen.ScreenTranslate,
            SelfScreen.Reminders,
            SelfScreen.DeepWork,
            SelfScreen.Habits,
            SelfScreen.PlaceTriggers,
            SelfScreen.ScamShield,
            SelfScreen.Flashcards,
            SelfScreen.Toolkit,
            SelfScreen.Vault,
        )) {
            assertEquals(req, SelfScreen.of(req.wire))
        }
    }
}
