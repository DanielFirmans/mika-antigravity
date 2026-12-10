package com.wangzan101.mika.core.model.antigravity

import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.remote.HttpRequest
import com.wangzan101.mika.core.remote.HttpResponse
import com.wangzan101.mika.core.remote.MiniHttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.SecureRandom

data class AgyMcpImage(val base64: String, val mimeType: String = "image/png")

data class AgyMcpToolResult(
    val text: String,
    val images: List<AgyMcpImage> = emptyList(),
    val isError: Boolean = false,
)

/**
 * Ephemeral loopback-only Streamable HTTP MCP server exposing Mika's [tools] to a running
 * Antigravity CLI process. Secured via random Bearer token and loopback address binding.
 */
class AgyMcpServer(
    private val tools: List<ToolSpec>,
    private val serverName: String = SERVER_NAME,
    private val callTool: suspend (name: String, arguments: JsonObject) -> AgyMcpToolResult,
) : AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val token: String = randomToken()
    private val server = MiniHttpServer(
        bind = InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0),
        handler = ::handle,
        accept = { _, remote -> remote.isLoopbackAddress },
        readTimeoutMs = 600_000,
    )

    val port: Int get() = server.port

    fun start(): AgyMcpBinding {
        server.start()
        return AgyMcpBinding(
            url = "http://127.0.0.1:${server.port}/mcp",
            bearerToken = token,
            toolNames = tools.map { it.name },
            toolSignatures = formatToolSignatures(tools),
        )
    }

    override fun close() {
        server.stop()
        scope.cancel()
    }

    private fun handle(req: HttpRequest): HttpResponse {
        if (!authorized(req.header("authorization"))) return HttpResponse.empty(401)
        if (req.path != "/mcp" && req.path != "/") return HttpResponse.empty(404)
        return when (req.method.uppercase()) {
            "POST" -> handlePost(req)
            "DELETE" -> HttpResponse.empty(200)
            "GET" -> HttpResponse.empty(405)
            else -> HttpResponse.empty(405)
        }
    }

    private fun authorized(header: String?): Boolean {
        val presented = header?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim() ?: return false
        return MessageDigest.isEqual(presented.toByteArray(Charsets.UTF_8), token.toByteArray(Charsets.UTF_8))
    }

    private fun handlePost(req: HttpRequest): HttpResponse {
        val body = String(req.body, Charsets.UTF_8)
        val rpc = runCatching { JSON.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return rpcError(null, -32700, "Parse error")
        val id = rpc["id"]
        val method = (rpc["method"] as? JsonPrimitive)?.contentOrNull
            ?: return rpcError(id, -32600, "Invalid Request")
        val params = rpc["params"] as? JsonObject ?: JsonObject(emptyMap())

        if (id == null || method.startsWith("notifications/")) {
            return HttpResponse.empty(202)
        }

        val result: JsonElement = when (method) {
            "initialize" -> buildJsonObject {
                put("protocolVersion", PROTOCOL_VERSION)
                put("capabilities", buildJsonObject { put("tools", JsonObject(emptyMap())) })
                put("serverInfo", buildJsonObject {
                    put("name", serverName)
                    put("version", "1.0.0")
                })
            }
            "ping" -> JsonObject(emptyMap())
            "tools/list" -> buildJsonObject {
                put("tools", buildJsonArray {
                    for (spec in tools) {
                        add(buildJsonObject {
                            put("name", spec.name)
                            put("description", spec.description)
                            put("inputSchema", schemaElement(spec.parametersJsonSchema))
                        })
                    }
                })
            }
            "tools/call" -> {
                val toolName = (params["name"] as? JsonPrimitive)?.contentOrNull
                    ?: return rpcError(id, -32602, "Missing tool name")
                val args = (params["arguments"] as? JsonObject) ?: JsonObject(emptyMap())
                val outcome = try {
                    runBlocking(scope.coroutineContext + Job(scope.coroutineContext[Job])) {
                        callTool(toolName, args)
                    }
                } catch (e: CancellationException) {
                    return HttpResponse.json(503, rpcErrorBody(id, -32000, "Server closed"))
                } catch (e: Exception) {
                    AgyMcpToolResult(
                        text = """{"ok":false,"error":"internal_error","message":${JsonPrimitive(e.message ?: "error")}}""",
                        isError = true,
                    )
                }
                buildJsonObject {
                    put("content", buildJsonArray {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", outcome.text)
                        })
                        for (img in outcome.images) {
                            if (img.base64.isNotEmpty()) {
                                add(buildJsonObject {
                                    put("type", "image")
                                    put("mimeType", img.mimeType)
                                    put("data", img.base64)
                                })
                            }
                        }
                    })
                    put("isError", outcome.isError)
                }
            }
            else -> return rpcError(id, -32601, "Method not found: $method")
        }

        val response = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", result)
        }
        return HttpResponse.json(200, response.toString())
    }

    private fun schemaElement(raw: String): JsonElement =
        runCatching { JSON.parseToJsonElement(raw) }.getOrElse {
            buildJsonObject {
                put("type", "object")
                put("properties", JsonObject(emptyMap()))
            }
        }

    private fun rpcError(id: JsonElement?, code: Int, message: String): HttpResponse =
        HttpResponse.json(200, rpcErrorBody(id, code, message))

    private fun rpcErrorBody(id: JsonElement?, code: Int, message: String): String = buildJsonObject {
        put("jsonrpc", "2.0")
        id?.let { put("id", it) } ?: put("id", kotlinx.serialization.json.JsonNull)
        put("error", buildJsonObject {
            put("code", code)
            put("message", message)
        })
    }.toString()

    companion object {
        const val SERVER_NAME = "mika"
        private const val PROTOCOL_VERSION = "2025-03-26"
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Produces compact `tool(req, opt?)` signatures so `agy` calls Mika MCP tools directly without schema probing. */
        fun formatToolSignatures(specs: List<ToolSpec>): String = specs.joinToString(", ") { spec ->
            val schema = runCatching { JSON.parseToJsonElement(spec.parametersJsonSchema) as? JsonObject }.getOrNull()
            val props = schema?.get("properties") as? JsonObject
            val required = (schema?.get("required") as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.toSet().orEmpty()
            val argList = props?.keys?.joinToString(", ") { k -> if (k in required) k else "$k?" }.orEmpty()
            "${spec.name}($argList)"
        }

        private fun randomToken(): String {
            val bytes = ByteArray(24)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
