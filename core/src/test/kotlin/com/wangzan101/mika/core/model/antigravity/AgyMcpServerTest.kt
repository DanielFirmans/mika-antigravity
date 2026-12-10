package com.wangzan101.mika.core.model.antigravity

import com.wangzan101.mika.core.model.ToolSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class AgyMcpServerTest {
    @Test
    fun rejectsUnauthenticatedAndHandlesToolsAndImages() {
        val spec = ToolSpec(
            name = "ping_phone",
            description = "Returns ok and a screenshot",
            parametersJsonSchema = """{"type":"object","properties":{"target":{"type":"string"}},"required":["target"]}""",
        )
        assertEquals("ping_phone(target)", AgyMcpServer.formatToolSignatures(listOf(spec)))

        val server = AgyMcpServer(listOf(spec)) { name, args ->
            assertEquals("ping_phone", name)
            assertEquals("home", args["target"]?.jsonPrimitive?.content)
            AgyMcpToolResult(
                text = """{"ok":true}""",
                images = listOf(AgyMcpImage("AQID", "image/png")),
            )
        }
        val binding = server.start()
        try {
            val unauth = postJson(binding.url, null, """{"jsonrpc":"2.0","id":1,"method":"ping"}""")
            assertEquals(401, unauth.first)

            val init = postJson(binding.url, binding.bearerToken, """{"jsonrpc":"2.0","id":1,"method":"initialize"}""")
            assertEquals(200, init.first)
            val initObj = Json.parseToJsonElement(init.second).jsonObject["result"]!!.jsonObject
            assertEquals("mika", initObj["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)

            val list = postJson(binding.url, binding.bearerToken, """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
            assertEquals(200, list.first)
            val listed = Json.parseToJsonElement(list.second).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
            assertEquals("ping_phone", listed[0].jsonObject["name"]!!.jsonPrimitive.content)

            val call = postJson(
                binding.url,
                binding.bearerToken,
                """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"ping_phone","arguments":{"target":"home"}}}""",
            )
            assertEquals(200, call.first)
            val resultObj = Json.parseToJsonElement(call.second).jsonObject["result"]!!.jsonObject
            val content = resultObj["content"]!!.jsonArray
            assertEquals(2, content.size)
            assertEquals("text", content[0].jsonObject["type"]!!.jsonPrimitive.content)
            assertEquals("image", content[1].jsonObject["type"]!!.jsonPrimitive.content)
            assertEquals("AQID", content[1].jsonObject["data"]!!.jsonPrimitive.content)
            assertEquals(false, resultObj["isError"]!!.jsonPrimitive.boolean)
        } finally {
            server.close()
        }
    }

    private fun postJson(url: String, token: String?, body: String): Pair<Int, String> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val status = conn.responseCode
        val text = runCatching {
            (if (status < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
        }.getOrDefault("")
        return status to text
    }
}
