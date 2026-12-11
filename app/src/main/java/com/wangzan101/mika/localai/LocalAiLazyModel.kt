package com.wangzan101.mika.localai

import com.wangzan101.mika.core.model.Capabilities
import com.wangzan101.mika.core.model.ChatModel
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelReply
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.StreamingChatModel
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.model.WrappedChatModel

/**
 * Lazily ensures the offline `llama-server` process is booted and healthy before dispatching
 * a chat completion or stream request to localhost.
 */
class LocalAiLazyModel(
    private val inner: ChatModel,
    private val ensureReady: suspend () -> Unit,
) : StreamingChatModel, WrappedChatModel {
    override val wrappedModel: ChatModel get() = inner
    override val capabilities: Capabilities get() = inner.capabilities
    override val name: String get() = inner.name

    override suspend fun complete(system: String, messages: List<Message>, tools: List<ToolSpec>): ModelReply {
        ensureReady()
        return inner.complete(system, messages, tools)
    }

    override suspend fun completeStreaming(
        system: String,
        messages: List<Message>,
        tools: List<ToolSpec>,
        onText: (String) -> Unit,
    ): ModelReply {
        ensureReady()
        return if (inner is StreamingChatModel) {
            inner.completeStreaming(system, messages, tools, onText)
        } else {
            val reply = inner.complete(system, messages, tools)
            val txt = reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }
            if (txt.isNotEmpty()) onText(txt)
            reply
        }
    }
}
