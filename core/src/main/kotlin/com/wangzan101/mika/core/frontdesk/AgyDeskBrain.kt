package com.wangzan101.mika.core.frontdesk

import com.wangzan101.mika.core.agent.DeskTurn
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.miniapp.PageValues
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.model.antigravity.AgyAgentModel
import com.wangzan101.mika.core.model.antigravity.AgyMcpServer
import com.wangzan101.mika.core.model.antigravity.AgyMcpToolResult
import com.wangzan101.mika.core.model.antigravity.AgyTurnRequest
import com.wangzan101.mika.core.model.takeWhole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/**
 * Conversational frontdesk brain backed by [AgyAgentModel].
 * Bridges frontdesk tools ([tools]) over a loopback [AgyMcpServer] so chatting while
 * tasks run in background works identically to [LlmBrain].
 */
class AgyDeskBrain(
    private val model: AgyAgentModel,
    private val system: String,
    private val tools: List<ToolSpec>,
    private val maxMessages: Int = 30,
    private val background: DeskBackground? = null,
    private val log: (String) -> Unit = { System.err.println(it) },
) : DeskBrain {
    private val lock = Any()
    private val lines = mutableListOf<String>()
    private val opening = StringBuilder()
    @Volatile private var agyConversationId: String? = null
    private var seeded = false

    override suspend fun reply(userText: String, ctx: ReplyContext) {
        addLine("User: $userText")
        runTurn("User: $userText", ctx)
    }

    override suspend fun lateResult(name: String, result: JsonObject, ctx: ReplyContext) {
        val note = LlmBrain.lateResultNote(name, result.toString())
        addLine("System: $note")
        runTurn(note, ctx)
    }

    override suspend fun notice(text: String, ctx: ReplyContext) {
        val note = LlmBrain.UPDATE_PREFIX + text
        addLine("System: $note")
        runTurn(note, ctx)
    }

    override fun remember(assistantText: String) {
        synchronized(lock) {
            if (!seeded && lines.isEmpty()) opening.append(assistantText).append('\n')
            else addLine("Assistant: $assistantText")
        }
    }

    override fun heard(userText: String) {
        addLine("User: $userText")
    }

    override fun seed(prior: List<Turn>) {
        synchronized(lock) {
            if (seeded || lines.isNotEmpty()) return
            seeded = true
            val latest = prior.indexOfLast { it.outcome.isNotBlank() }
            for ((i, turn) in prior.withIndex()) {
                if (turn.userText.isNotBlank()) addLine("User: ${turn.userText}")
                val cap = if (i == latest) DESK_SEED_LATEST_MAX_CHARS else DESK_RESULT_MAX_CHARS
                val resultOf = turn.deskTasks.singleOrNull()?.takeIf { turn.status == DeskTurn.REPORT_STATUS }
                if (turn.outcome.isNotBlank() && lines.isNotEmpty()) {
                    addLine("Assistant: ${clipForDesk(turn.outcome, cap, resultOf)}")
                }
            }
        }
    }

    private suspend fun runTurn(latestInput: String, ctx: ReplyContext) {
        val bg = background?.let { source ->
            try {
                source.render(latestInput)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("desk background dropped: ${e::class.simpleName}: ${e.message}")
                null
            }
        }

        val mcpServer = AgyMcpServer(tools) { name, args ->
            val result = ctx.callTool(name, args)
            AgyMcpToolResult(result?.toString() ?: """{"status":"no_result"}""")
        }
        val binding = mcpServer.start()
        try {
            val prompt = buildPrompt(latestInput, bg, binding.toolSignatures, continued = agyConversationId != null)
            val res = coroutineScope {
                val texts = Channel<String>(Channel.CONFLATED)
                var spoken = 0
                val speaker = launch {
                    for (full in texts) {
                        if (full.length < spoken) spoken = 0
                        if (full.length > spoken) {
                            val delta = full.substring(spoken)
                            spoken = full.length
                            ctx.say(delta)
                        }
                    }
                }
                val result = try {
                    model.runner.runTurn(
                        request = AgyTurnRequest(
                            sessionKey = "${model.sessionKey}:desk",
                            conversationId = agyConversationId,
                            prompt = prompt,
                            modelId = model.modelId,
                            reasoningEffort = model.reasoningEffort,
                            mcp = binding,
                            accountId = model.accountId,
                        ),
                        onTextDelta = { full -> texts.trySend(full) },
                    ).also { r ->
                        if (r.text.isNotBlank()) texts.send(r.text)
                    }
                } finally {
                    texts.close()
                }
                speaker.join()
                result
            }
            if (!res.conversationId.isNullOrBlank()) {
                agyConversationId = res.conversationId
            }
            model.onUsage?.invoke(res.usage)
            if (res.text.isNotBlank()) addLine("Assistant: ${res.text}")
        } finally {
            mcpServer.close()
        }
    }

    private fun buildPrompt(
        latestInput: String,
        bg: String?,
        signatures: String,
        continued: Boolean,
    ): String {
        val (past, openingNote) = synchronized(lock) { lines.toList() to opening.toString() }
        return buildString {
            if (!continued) {
                append(PageValues.forModel(system))
                if (openingNote.isNotBlank()) {
                    append("\n\nYou opened the conversation by saying:\n").append(openingNote.trim())
                }
                append("\n\nUse `call_mcp_tool` with ServerName \"${AgyMcpServer.SERVER_NAME}\" for: $signatures")
                if (past.isNotEmpty()) {
                    append("\n\nConversation history:\n").append(past.joinToString("\n"))
                }
                append("\n\n---\n\n")
            }
            if (!bg.isNullOrBlank()) {
                append(LlmBrain.BACKGROUND_PREFIX).append(PageValues.forModel(bg)).append("\n\n")
            }
            append(PageValues.forModel(latestInput))
        }.trim()
    }

    private fun addLine(line: String) {
        synchronized(lock) {
            lines += line.takeWhole(2_000)
            while (lines.size > maxMessages) lines.removeAt(0)
        }
    }
}
