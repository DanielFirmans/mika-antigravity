package com.wangzan101.mika.core.model.antigravity

import com.wangzan101.mika.core.model.ModelError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyTypesTest {
    @Test
    fun parsesTableAndAnsiModelsOutput() {
        val raw = """
            \u001B[1mAvailable models:\u001B[0m
            gemini-3-pro-high    Gemini 3 Pro (High)
            claude-sonnet-4-6    Claude Sonnet 4.6
        """.trimIndent().replace("\\u001B", "\u001B")

        val models = AgyModelsParser.parse(raw, useFallbackWhenEmpty = false)
        assertEquals(2, models.size)
        assertEquals("gemini-3-pro-high", models[0].id)
        assertEquals("Gemini 3 Pro (High)", models[0].displayName)
        assertEquals("claude-sonnet-4-6", models[1].id)
        assertEquals(AgyModelInfo.DEFAULT_EFFORTS, models[1].reasoningEfforts)
    }

    @Test
    fun parsesJsonModelsAndEmptyFallback() {
        val json = """[{"id":"gemini-3-flash","displayName":"Gemini 3 Flash","efforts":["low","high"]}]"""
        val parsed = AgyModelsParser.parse(json, useFallbackWhenEmpty = false)
        assertEquals(1, parsed.size)
        assertEquals("gemini-3-flash", parsed[0].id)
        assertEquals(listOf("low", "high"), parsed[0].reasoningEfforts)

        val fallback = AgyModelsParser.parse("   ", useFallbackWhenEmpty = true)
        assertTrue(fallback.isNotEmpty())
    }

    @Test
    fun parsesStreamJsonEvents() {
        val init = AgyStreamParser.parseLine("""{"event":"init","conversation_id":"conv-42"}""")
        assertEquals(AgyStreamEvent.Init("conv-42"), init)

        val delta = AgyStreamParser.parseLine(
            """{"event":"step_update","step_update":{"step_index":1,"step_type":"agent_response","state":"STREAMING","text_delta":"Halo "}}""",
        ) as AgyStreamEvent.TextDelta
        assertEquals("Halo ", delta.textDelta)
        assertFalse(delta.done)

        val tool = AgyStreamParser.parseLine(
            """{"event":"step_update","step_update":{"step_index":2,"step_type":"tool","tool_name":"call_mcp_tool","state":"RUNNING","tool_info":{"parameters":{"ServerName":"mika","ToolName":"read_screen"}}}}""",
        ) as AgyStreamEvent.ToolStep
        assertEquals("mika", tool.mcpServer)
        assertEquals("read_screen", tool.mcpTool)

        val result = AgyStreamParser.parseLine(
            """{"event":"result","result":{"status":"SUCCESS","usage":{"input_tokens":100,"output_tokens":20}}}""",
        ) as AgyStreamEvent.Result
        assertTrue(result.success)
        assertEquals(100, result.usage?.inputTokens)
        assertEquals(20, result.usage?.outputTokens)
    }

    @Test
    fun detectsCapacityAndClassifiesErrors() {
        val model = AgyCapacityWatcher.extractCapacityModel("ERROR: attempt 1 failed: HTTP 503 No capacity available for model gemini-3-pro-high")
        assertEquals("gemini-3-pro-high", model)
        assertNull(AgyCapacityWatcher.extractCapacityModel("INFO: completed turn normally"))

        assertTrue(AgyErrorClassifier.classify(1, "", null, "gemini-3-pro-high") is ModelError.RateLimited)
        assertTrue(AgyErrorClassifier.classify(1, "Error: user is not logged in", null, null) is ModelError.SignInExpired)
        assertTrue(AgyErrorClassifier.classify(1, "", "RESOURCE_EXHAUSTED 429", null) is ModelError.QuotaExceeded)
        assertTrue(AgyErrorClassifier.classify(1, "Could not resolve host", null, null) is ModelError.Network)

        val quota = AgyQuotaParser.parse("""{"plan":"Google AI Pro","models":[{"model":"gemini-3-pro","remainingPercent":85}]}""")
        assertNotNull(quota)
        assertTrue(quota.summary.contains("Google AI Pro"))
        assertTrue(quota.summary.contains("85%"))
    }
}
