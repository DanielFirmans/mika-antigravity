package com.wangzan101.mika.core.model.antigravity

import com.wangzan101.mika.core.miniapp.PageValues
import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ListedModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.model.StopReason
import com.wangzan101.mika.core.model.StreamingChatModel
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.model.Usage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

/** Metadata for a model exposed by the official Google Antigravity CLI (`agy`). */
data class AgyModelInfo(
    val id: String,
    val displayName: String,
    val reasoningEfforts: List<String> = DEFAULT_EFFORTS,
) {
    fun toListedModel(): ListedModel = ListedModel(
        id = id,
        displayName = displayName,
        toolCalls = true,
        vision = true,
        contextTokens = DEFAULT_CONTEXT_TOKENS,
        reasoning = reasoningEfforts.isNotEmpty(),
        reasoningEfforts = reasoningEfforts,
        chat = true,
    )

    companion object {
        const val DEFAULT_CONTEXT_TOKENS = 200_000
        val DEFAULT_EFFORTS = listOf("low", "medium", "high")
    }
}

/** Parses `agy models` stdout into deduplicated [AgyModelInfo] items. */
object AgyModelsParser {
    private val ANSI_ESCAPE = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
    private val MODEL_ID = Regex("""^[a-z0-9][a-z0-9._:-]{2,63}$""")
    private val JSON = Json { ignoreUnknownKeys = true }

    val DEFAULT_MODELS: List<AgyModelInfo> = listOf(
        AgyModelInfo("gemini-3-pro-high", "Gemini 3 Pro (High)"),
        AgyModelInfo("gemini-3-flash", "Gemini 3 Flash"),
        AgyModelInfo("claude-sonnet-4-6", "Claude Sonnet 4.6"),
    )

    fun parse(rawOutput: String, useFallbackWhenEmpty: Boolean = true): List<AgyModelInfo> {
        val clean = ANSI_ESCAPE.replace(rawOutput, "")
        val trimmed = clean.trim()
        if (trimmed.isEmpty()) return if (useFallbackWhenEmpty) DEFAULT_MODELS else emptyList()

        // Try JSON array or object output first if the CLI supports it.
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            val fromJson = parseJson(trimmed)
            if (fromJson.isNotEmpty()) return fromJson
        }

        val parsed = LinkedHashMap<String, AgyModelInfo>()
        for (rawLine in clean.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("─") || line.startsWith("=") || line.startsWith("-")) continue
            if (line.startsWith("id", ignoreCase = true) && line.contains("name", ignoreCase = true)) continue
            if (line.startsWith("model", ignoreCase = true) && line.contains("available", ignoreCase = true)) continue

            // Tab-separated or multi-space table columns, or `display name (model-id)` / `model-id  Display Name`.
            val tabCols = line.split('\t').map { it.trim() }.filter { it.isNotEmpty() }
            if (tabCols.size >= 2 && isLikelyModelId(tabCols[0])) {
                val id = tabCols[0]
                parsed.putIfAbsent(id, AgyModelInfo(id, tabCols[1].ifBlank { id }, effortsForId(id)))
                continue
            }

            val spaceCols = line.split(Regex("""\s{2,}|\s*\|\s*""")).map { it.trim() }.filter { it.isNotEmpty() }
            if (spaceCols.isNotEmpty()) {
                val id = spaceCols.firstOrNull { isLikelyModelId(it) }
                if (id != null) {
                    val label = spaceCols.firstOrNull { it != id && !it.equals("default", ignoreCase = true) } ?: id
                    parsed.putIfAbsent(id, AgyModelInfo(id, label, effortsForId(id)))
                    continue
                }
            }

            // Fallback: token scan for hyphenated model slugs on the line.
            val tokens = line.split(Regex("""[\s()\[\],|]+""")).map { it.trim() }.filter { it.isNotEmpty() }
            val slug = tokens.firstOrNull { '-' in it && isLikelyModelId(it) }
            if (slug != null) {
                val label = line.replace(slug, "").trim(' ', '-', ':', '|', '(', ')').ifEmpty { slug }
                parsed.putIfAbsent(slug, AgyModelInfo(slug, label, effortsForId(slug)))
            }
        }
        return if (parsed.isNotEmpty()) parsed.values.toList()
        else if (useFallbackWhenEmpty) DEFAULT_MODELS else emptyList()
    }

    private fun parseJson(text: String): List<AgyModelInfo> = runCatching {
        val el = JSON.parseToJsonElement(text)
        val array = when (el) {
            is JsonArray -> el
            is JsonObject -> (el["models"] ?: el["data"] ?: el["items"]) as? JsonArray
            else -> null
        } ?: return emptyList()
        array.mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> item.contentOrNull?.takeIf(::isLikelyModelId)?.let { AgyModelInfo(it, it, effortsForId(it)) }
                is JsonObject -> {
                    val id = (item["id"] ?: item["model"] ?: item["name"])?.let { (it as? JsonPrimitive)?.contentOrNull }
                        ?.takeIf(::isLikelyModelId) ?: return@mapNotNull null
                    val name = (item["displayName"] ?: item["display_name"] ?: item["label"])
                        ?.let { (it as? JsonPrimitive)?.contentOrNull } ?: id
                    val efforts = ((item["efforts"] ?: item["reasoningEfforts"]) as? JsonArray)
                        ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                        ?.takeIf { it.isNotEmpty() } ?: effortsForId(id)
                    AgyModelInfo(id, name, efforts)
                }
                else -> null
            }
        }.distinctBy { it.id }
    }.getOrDefault(emptyList())

    private fun isLikelyModelId(token: String): Boolean {
        if (!MODEL_ID.matches(token)) return false
        if (token.startsWith("http")) return false
        return '-' in token || token.startsWith("gemini") || token.startsWith("claude") || token.startsWith("gpt")
    }

    private fun effortsForId(id: String): List<String> = when {
        id.endsWith("-low") || id.endsWith("-medium") || id.endsWith("-high") || id.endsWith("-xhigh") -> emptyList()
        else -> AgyModelInfo.DEFAULT_EFFORTS
    }
}

/** Quota snapshot returned on demand from `agy usage --json`. */
data class AgyQuotaEntry(
    val name: String,
    val remainingPercent: Int? = null,
    val resetAt: String? = null,
    val group: String? = null,
    val window: String? = null,
)

data class AgyQuotaInfo(
    val summary: String,
    val rawJson: String,
    val models: List<AgyQuotaEntry> = emptyList(),
)

object AgyQuotaParser {
    private val ANSI_ESCAPE = Regex("""\u001B\[[0-9;?]*[ -/]*[@-~]""")
    private val JSON = Json { ignoreUnknownKeys = true }

    fun parse(rawOutput: String): AgyQuotaInfo {
        val clean = ANSI_ESCAPE.replace(rawOutput, "").trim()
        val jsonStart = clean.indexOfFirst { it == '{' || it == '[' }
        val jsonSlice = if (jsonStart >= 0) clean.substring(jsonStart) else clean
        val parsed = runCatching { JSON.parseToJsonElement(jsonSlice) }.getOrNull()
        val entries = mutableListOf<AgyQuotaEntry>()
        if (parsed is JsonObject) {
            val commandData = (parsed["command"] as? JsonObject)?.get("data") as? JsonObject
            val groups = (commandData?.get("groups") ?: parsed["groups"]) as? JsonArray
            groups?.forEach { groupEl ->
                val g = groupEl as? JsonObject ?: return@forEach
                val groupName = g.str("name")?.takeIf { it.isNotBlank() }
                val buckets = g["buckets"] as? JsonArray ?: return@forEach
                buckets.forEach { bucketEl ->
                    val b = bucketEl as? JsonObject ?: return@forEach
                    val window = b.str("window") ?: b.str("id")
                    val bucketName = when (window?.lowercase()) {
                        "weekly" -> "Weekly limit"
                        "5h" -> "5h limit"
                        else -> (b.str("name") ?: window ?: "Limit")
                            .removeSuffix(" Remaining")
                            .removeSuffix(" remaining")
                    }
                    val fraction = b.numDouble("remaining_fraction") ?: b.numDouble("remainingFraction")
                    val pct = fraction?.let { (it * 100.0).roundToInt().coerceIn(0, 100) }
                        ?: b.numInt("remainingPercent")
                        ?: b.numInt("remaining_percent")
                        ?: b.numInt("remainingPercentage")
                        ?: b.numInt("remaining")
                    val reset = b.str("reset_time") ?: b.str("resetTime") ?: b.str("reset_at") ?: b.str("resetAt")
                    entries += AgyQuotaEntry(
                        name = bucketName,
                        remainingPercent = pct,
                        resetAt = reset,
                        group = groupName,
                        window = window,
                    )
                }
            }

            if (entries.isEmpty()) {
                val arr = (parsed["models"] ?: parsed["quotas"] ?: parsed["items"]) as? JsonArray
                arr?.forEach { item ->
                    val o = item as? JsonObject ?: return@forEach
                    val name = o.str("model") ?: o.str("name") ?: o.str("id") ?: return@forEach
                    val pct = o.numInt("remainingPercent")
                        ?: o.numInt("remaining_percent")
                        ?: o.numInt("remainingPercentage")
                        ?: o.numInt("remaining")
                    val reset = o.str("resetTime") ?: o.str("reset_at") ?: o.str("resetAt")
                    entries += AgyQuotaEntry(name, pct, reset)
                }
            }

            val plan = parsed.str("plan") ?: parsed.str("tier") ?: parsed.str("subscription")
            val summary = buildSummary(plan, entries, parsed)
            return AgyQuotaInfo(summary, clean, entries)
        }
        val firstLine = clean.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        return AgyQuotaInfo(firstLine.ifEmpty { "OK" }, clean, entries)
    }

    private fun buildSummary(plan: String?, entries: List<AgyQuotaEntry>, root: JsonObject): String {
        val grouped = entries.filter { it.group != null }.groupBy { it.group!! }
        if (grouped.isNotEmpty()) {
            return grouped.entries.take(2).joinToString(" · ") { (group, list) ->
                val shortGroup = group.replace(" Models", "").replace(" models", "")
                val buckets = list.take(2).joinToString(", ") { e ->
                    val label = if (e.window == "5h") "5h" else if (e.window == "weekly") "Weekly" else e.name
                    val pct = e.remainingPercent?.let { "$it%" } ?: "?"
                    "$label $pct"
                }
                "$shortGroup: $buckets"
            }
        }
        val parts = buildList {
            if (!plan.isNullOrBlank()) add(plan)
            entries.take(4).forEach { e ->
                val pct = e.remainingPercent?.let { "$it%" } ?: "?"
                add("${e.name}: $pct")
            }
        }
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        val textResponse = root.str("response")?.trim()?.replace("\t", " ")
        if (!textResponse.isNullOrBlank()) {
            return textResponse.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(2).joinToString(" · ")
        }
        return root.str("status")?.takeIf { it.isNotBlank() } ?: "OK"
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.numInt(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
    private fun JsonObject.numDouble(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
}

/** Parsed NDJSON event emitted by `agy --output-format stream-json`. */
sealed interface AgyStreamEvent {
    data class Init(val conversationId: String) : AgyStreamEvent
    data class TextDelta(val stepIndex: Int, val textDelta: String, val done: Boolean) : AgyStreamEvent
    data class ToolStep(
        val stepIndex: Int,
        val toolName: String,
        val state: String,
        val errorMessage: String? = null,
        val mcpServer: String? = null,
        val mcpTool: String? = null,
    ) : AgyStreamEvent
    data class Result(
        val success: Boolean,
        val error: String? = null,
        val deniedActions: List<String> = emptyList(),
        val usage: Usage? = null,
    ) : AgyStreamEvent
}

object AgyStreamParser {
    private val JSON = Json { ignoreUnknownKeys = true }

    fun parseLine(rawLine: String): AgyStreamEvent? {
        val line = rawLine.trim()
        if (!line.startsWith("{")) return null
        val root = runCatching { JSON.parseToJsonElement(line).jsonObject }.getOrNull() ?: return null
        return when (root.str("event")) {
            "init" -> {
                val id = root.str("conversation_id") ?: root.obj("init")?.str("conversation_id") ?: return null
                if (id.isBlank()) null else AgyStreamEvent.Init(id)
            }
            "step_update" -> {
                val update = root.obj("step_update") ?: return null
                val index = update.int("step_index") ?: 0
                val state = update.str("state").orEmpty()
                when (update.str("step_type")) {
                    "user_input" -> null
                    "agent_response" -> AgyStreamEvent.TextDelta(
                        stepIndex = index,
                        textDelta = update.str("text_delta").orEmpty(),
                        done = state == "DONE",
                    )
                    else -> {
                        val info = update.obj("tool_info")
                        val params = info?.obj("parameters")
                        val toolName = update.str("tool_name") ?: info?.str("name") ?: return null
                        val errMsg = info?.obj("error")?.str("message")
                        AgyStreamEvent.ToolStep(
                            stepIndex = index,
                            toolName = toolName,
                            state = state,
                            errorMessage = errMsg,
                            mcpServer = params?.str("ServerName"),
                            mcpTool = params?.str("ToolName"),
                        )
                    }
                }
            }
            "result" -> {
                val result = root.obj("result") ?: return null
                val status = result.str("status").orEmpty()
                val denied = (result["denied_actions"] as? JsonArray)?.mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    o.str("display_name") ?: o.str("action")
                }.orEmpty().distinct()
                val usage = result.obj("usage")?.let { u ->
                    val input = u.int("input_tokens") ?: u.int("inputTokens") ?: 0
                    val output = u.int("output_tokens") ?: u.int("outputTokens") ?: 0
                    val cached = u.int("cached_input_tokens") ?: u.int("cachedTokens") ?: 0
                    if (input > 0 || output > 0) Usage(input, output, cached) else null
                }
                AgyStreamEvent.Result(
                    success = status == "SUCCESS",
                    error = result.str("error"),
                    deniedActions = denied,
                    usage = usage,
                )
            }
            else -> null
        }
    }

    private fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject
    private fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.intOrNull
}

/** Detects server capacity (503) lines in `agy --log-file` output so callers do not stall waiting on CLI backoff. */
object AgyCapacityWatcher {
    private val PATTERN = Regex("""attempt\s+\S+\s+failed.*No capacity available for model\s+([A-Za-z0-9._-]+)""", RegexOption.IGNORE_CASE)

    fun extractCapacityModel(logLine: String): String? = PATTERN.find(logLine)?.groupValues?.getOrNull(1)
}

/** Maps Antigravity CLI failures to standard Mika [ModelError] variants. */
object AgyErrorClassifier {
    fun classify(
        exitCode: Int,
        stderr: String,
        resultError: String? = null,
        capacityModel: String? = null,
    ): ModelError {
        if (capacityModel != null) {
            return ModelError.RateLimited(null)
        }
        val combined = listOfNotNull(resultError?.takeIf { it.isNotBlank() }, stderr.trim().takeIf { it.isNotBlank() })
            .joinToString("\n")
        val lower = combined.lowercase()
        return when {
            "no capacity available" in lower || " 503" in lower || "status: 503" in lower ->
                ModelError.RateLimited(null)
            "unauthenticated" in lower || "not logged in" in lower || "sign in" in lower ||
                "oauth" in lower || "invalid_grant" in lower || "401" in lower ->
                ModelError.SignInExpired("Google Antigravity")
            "quota" in lower || "resource_exhausted" in lower || "429" in lower || "rate limit" in lower ->
                ModelError.QuotaExceeded()
            "could not resolve" in lower || "connection refused" in lower || "network" in lower ||
                "timed out" in lower || "connection reset" in lower ->
                ModelError.Network()
            else -> ModelError.Server(if (exitCode > 0) 500 else 502, combined.ifEmpty { "Antigravity CLI exited with code $exitCode" })
        }
    }
}

/** Loopback MCP endpoint details passed to an Antigravity CLI turn. */
data class AgyMcpBinding(
    val url: String,
    val bearerToken: String,
    val toolNames: List<String>,
    val toolSignatures: String,
)

data class AgyTurnRequest(
    val sessionKey: String,
    val conversationId: String? = null,
    val prompt: String,
    val modelId: String,
    val reasoningEffort: String? = null,
    val mcp: AgyMcpBinding? = null,
    val accountId: String = "default",
)

data class AgyTurnResult(
    val conversationId: String?,
    val text: String,
    val usage: Usage? = null,
    val deniedActions: List<String> = emptyList(),
)

/** Executes one turn of the official Antigravity CLI inside the sandbox. */
interface AgyRunner {
    suspend fun runTurn(
        request: AgyTurnRequest,
        onTextDelta: (String) -> Unit = {},
        onToolStep: (AgyStreamEvent.ToolStep) -> Unit = {},
    ): AgyTurnResult
}

/**
 * [StreamingChatModel] backed by the official Antigravity CLI runner.
 * Handles plain text/conversational calls directly via [completeStreaming]; task loops needing
 * Mika's phone/browser/sandbox tools are driven by [com.wangzan101.mika.core.agent.AgyLoopDriver].
 */
class AgyAgentModel(
    val modelId: String,
    val reasoningEffort: String? = null,
    val sessionKey: String = modelId,
    val accountId: String = "default",
    val runner: AgyRunner,
    override val capabilities: Capabilities = Capabilities(
        toolCalls = true,
        vision = true,
        contextTokens = AgyModelInfo.DEFAULT_CONTEXT_TOKENS,
        reasoning = true,
    ),
    val onUsage: ((Usage?) -> Unit)? = null,
) : StreamingChatModel {
    override val name: String get() = modelId

    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply =
        runPlainTurn(system, messages, onText = null)

    override suspend fun completeStreaming(
        system: String,
        messages: List<Message>,
        tools: List<ToolSpec>,
        onText: (String) -> Unit,
    ): ModelReply = runPlainTurn(system, messages, onText = onText)

    private suspend fun runPlainTurn(system: String, messages: List<Message>, onText: ((String) -> Unit)?): ModelReply {
        val prompt = formatMessages(system, messages)
        val result = runner.runTurn(
            AgyTurnRequest(
                sessionKey = "$sessionKey:chat",
                conversationId = null,
                prompt = prompt,
                modelId = modelId,
                reasoningEffort = reasoningEffort,
                mcp = null,
                accountId = accountId,
            ),
            onTextDelta = { full -> onText?.invoke(full) },
        )
        onUsage?.invoke(result.usage)
        val parts = if (result.text.isNotEmpty()) listOf(Part.Text(result.text)) else emptyList()
        return ModelReply(parts, StopReason.EndTurn, result.usage)
    }

    companion object {
        fun formatMessages(system: String, messages: List<Message>): String = buildString {
            val sys = PageValues.forModel(system).trim()
            if (sys.isNotEmpty()) {
                append(sys)
                append("\n\n---\n\n")
            }
            for (raw in messages) {
                val m = PageValues.forModel(raw)
                val roleLabel = when (m.role) {
                    Role.System -> "System"
                    Role.User -> "User"
                    Role.Assistant -> "Assistant"
                    Role.Tool -> "Tool"
                }
                val texts = m.parts.mapNotNull { part ->
                    when (part) {
                        is Part.Text -> part.text.takeIf { it.isNotBlank() }
                        is Part.ToolCall -> "[ToolCall ${part.name}(${part.argsJson})]"
                        is Part.ToolResult -> "[ToolResult: ${part.content}]"
                        is Part.Image -> "[Image attached (${part.mime})]"
                        is Part.Thinking -> null
                    }
                }
                if (texts.isNotEmpty()) {
                    append(roleLabel).append(":\n")
                    append(texts.joinToString("\n"))
                    append("\n\n")
                }
            }
        }.trim()
    }
}
