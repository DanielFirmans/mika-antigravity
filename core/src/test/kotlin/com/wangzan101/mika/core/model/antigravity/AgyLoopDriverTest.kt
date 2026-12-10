package com.wangzan101.mika.core.model.antigravity

import com.wangzan101.mika.core.agent.AgentLoop
import com.wangzan101.mika.core.agent.TaskState
import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.miniapp.PageValues
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.model.StreamingChatModel
import com.wangzan101.mika.core.model.Usage
import com.wangzan101.mika.core.model.unwrap
import com.wangzan101.mika.core.model.usage.UsagePurpose
import com.wangzan101.mika.core.model.usage.UsageSink
import com.wangzan101.mika.core.model.usage.UsageSource
import com.wangzan101.mika.core.model.usage.metered
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class AgyLoopDriverTest {
    @Test
    fun wrappedAgyModelDrivesAgentLoopAndExecutesMcpTools() = runBlocking {
        var recordedUsage: Usage? = null
        var seenBinding: AgyMcpBinding? = null
        var mcpCallStatus = -1
        var mcpCallBody = ""

        val runner = object : AgyRunner {
            override suspend fun runTurn(
                request: AgyTurnRequest,
                onTextDelta: (String) -> Unit,
                onToolStep: (AgyStreamEvent.ToolStep) -> Unit,
            ): AgyTurnResult {
                val binding = request.mcp
                assertNotNull(binding)
                seenBinding = binding
                assertTrue(binding!!.toolSignatures.contains("phone_list_apps"))

                onToolStep(
                    AgyStreamEvent.ToolStep(
                        stepIndex = 1,
                        toolName = "call_mcp_tool",
                        state = "RUNNING",
                        mcpServer = AgyMcpServer.SERVER_NAME,
                        mcpTool = "phone_list_apps",
                    ),
                )

                val (status, body) = withContext(Dispatchers.IO) {
                    postJson(
                        binding.url,
                        binding.bearerToken,
                        """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"phone_list_apps","arguments":{}}}""",
                    )
                }
                mcpCallStatus = status
                mcpCallBody = body

                onTextDelta("Selesai menjalankan alat.")
                return AgyTurnResult(
                    conversationId = "conv-1",
                    text = "Selesai menjalankan alat.",
                    usage = Usage(50, 10),
                )
            }
        }

        val agyModel = AgyAgentModel(
            modelId = "gemini-2.5-pro",
            sessionKey = "test-session",
            runner = runner,
            onUsage = { recordedUsage = it },
        )
        val sink = object : UsageSink {
            override fun record(source: UsageSource, usage: Usage?) = Unit
            override fun record(source: UsageSource, usage: Usage?, httpAttempts: Int) = Unit
        }
        val wrapped = PageValues.rendering(agyModel).metered(
            UsageSource("agy", "Google Antigravity", "gemini-2.5-pro", UsagePurpose.of(ModelRole.Main)),
            sink,
        )
        assertSame(agyModel, wrapped.unwrap())

        val end = AgentLoop(wrapped, toolDispatcher(FakeScreen()), "BASE").run("Daftar app")
        assertTrue("Expected Succeeded but got $end", end is TaskState.Succeeded)
        assertEquals("Selesai menjalankan alat.", (end as TaskState.Succeeded).answer)
        assertEquals(200, mcpCallStatus)

        val rpcResult = Json.parseToJsonElement(mcpCallBody).jsonObject["result"]!!.jsonObject
        assertEquals(false, rpcResult["isError"]!!.jsonPrimitive.boolean)
        val text = rpcResult["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue("Expected app package in tool output: $text", text.contains("com.x"))
        assertEquals(Usage(50, 10), recordedUsage)

        val closed = withContext(Dispatchers.IO) {
            runCatching {
                postJson(
                    seenBinding!!.url,
                    seenBinding!!.bearerToken,
                    """{"jsonrpc":"2.0","id":2,"method":"ping"}""",
                )
            }
        }
        assertTrue("Expected loopback MCP server to be closed after run", closed.isFailure)
    }

    @Test
    fun wrappedAgyModelStreamsPlainConversationWithoutMcp() = runBlocking {
        var sawMcp: AgyMcpBinding? = AgyMcpBinding("http://127.0.0.1:1", "tok", emptyList(), "")
        val runner = object : AgyRunner {
            override suspend fun runTurn(
                request: AgyTurnRequest,
                onTextDelta: (String) -> Unit,
                onToolStep: (AgyStreamEvent.ToolStep) -> Unit,
            ): AgyTurnResult {
                sawMcp = request.mcp
                onTextDelta("Halo ")
                onTextDelta("Halo dunia")
                return AgyTurnResult(conversationId = null, text = "Halo dunia", usage = Usage(12, 4))
            }
        }
        val wrapped = PageValues.rendering(AgyAgentModel(modelId = "gemini-2.5-pro", runner = runner))
        val chunks = mutableListOf<String>()
        val reply = (wrapped as StreamingChatModel).completeStreaming(
            system = "System prompt",
            messages = listOf(Message(Role.User, listOf(Part.Text("Hai")), Author.User)),
            tools = emptyList(),
            onText = chunks::add,
        )
        assertNull(sawMcp)
        assertEquals(listOf("Halo ", "Halo dunia"), chunks)
        assertEquals("Halo dunia", (reply.parts.single() as Part.Text).text)
    }

    private fun postJson(url: String, token: String, body: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $token")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = conn.responseCode
        val text = runCatching {
            (if (status < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        }.getOrDefault("")
        return status to text
    }
}
