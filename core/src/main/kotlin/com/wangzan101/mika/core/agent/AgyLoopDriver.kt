package com.wangzan101.mika.core.agent

import com.wangzan101.mika.core.action.ActionExecutor
import com.wangzan101.mika.core.action.ActionOutcome
import com.wangzan101.mika.core.action.ActionRecorder
import com.wangzan101.mika.core.action.FollowUp
import com.wangzan101.mika.core.action.Origin
import com.wangzan101.mika.core.action.Presented
import com.wangzan101.mika.core.action.Refusals
import com.wangzan101.mika.core.device.access.AppAccessDenied
import com.wangzan101.mika.core.miniapp.PageValues
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelError
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.model.ToolSpec
import com.wangzan101.mika.core.model.antigravity.AgyAgentModel
import com.wangzan101.mika.core.model.antigravity.AgyMcpImage
import com.wangzan101.mika.core.model.antigravity.AgyMcpServer
import com.wangzan101.mika.core.model.antigravity.AgyMcpToolResult
import com.wangzan101.mika.core.model.antigravity.AgyTurnRequest
import com.wangzan101.mika.core.prompt.Feedback
import com.wangzan101.mika.core.run.ManualControl
import com.wangzan101.mika.core.run.RunInbox
import com.wangzan101.mika.core.run.record.Redactor
import com.wangzan101.mika.core.run.record.RunEvent
import com.wangzan101.mika.core.safety.gate.ConfirmationRequest
import com.wangzan101.mika.core.safety.guard.GuardVerdict
import com.wangzan101.mika.core.safety.guard.OperationGuards
import com.wangzan101.mika.core.screen.observation.Place
import com.wangzan101.mika.core.tool.Outcome
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

/**
 * Drives an [AgentLoop] run when the active main model is [AgyAgentModel].
 * Bridges all Mika phone, browser, sandbox, memory, skill, mini-app, and takeover tools
 * over a loopback [AgyMcpServer] into [ActionExecutor], preserving Mika's full virtual-display
 * execution, guards, confirmations, takeovers, and live UI event stream.
 */
internal class AgyLoopDriver(
    private val loop: AgentLoop,
    private val model: AgyAgentModel,
    private val opening: AgentLoop.LoopOpening,
    private val guards: OperationGuards,
    private val recorder: ActionRecorder,
    private val executor: ActionExecutor,
    private val history: MutableList<Message>,
    private val labels: Map<String, String>,
    private val inbox: RunInbox?,
) {
    private val stepCounter = AtomicInteger(0)
    private val visitedSites = mutableSetOf<String>()
    @Volatile private var place: Place? = null
    @Volatile private var acted = false
    @Volatile private var paymentHandedOver = false
    @Volatile private var note = ""
    @Volatile private var terminalState: TaskState? = null
    @Volatile private var activeJob: Job? = null

    private fun keepTool(spec: ToolSpec): Boolean {
        val verb = loop.tools.verb(spec.name)
        val hasConfirm = loop.confirmations != null || verb != Verb.RequestConfirmation
        val hasMemory = loop.memory != null || verb !in MEMORY_VERBS
        return hasConfirm && hasMemory
    }

    suspend fun run(): TaskState {
        val specs = loop.tools.offeredNow(emptyList(), all = true).filter(::keepTool)
        val baseAssembled = SystemPrompt.assemble(loop.basePrompt, loop.tools.promptSections(specs, all = true))
        val transformed = loop.promptTransform?.invoke(baseAssembled) ?: baseAssembled
        val systemText = PageValues.forModel(transformed)

        val initialStep = 1
        loop.appendSteers(history, inbox)
        loop.appendRuntimeState(history, place, labels, initialStep, null)
        loop._state.value = TaskState.Running(initialStep, note)
        loop.reportOpening()

        val initialImagesNote = collectInitialAttachmentHint()
        val mcpServer = AgyMcpServer(specs) { name, args -> executeMikaTool(name, args) }
        val binding = mcpServer.start()
        var agyConversationId: String? = null

        val instructions = """
            |Tool bridge instructions:
            |- In this app, all Mika tools are hosted on MCP server "${AgyMcpServer.SERVER_NAME}".
            |- Call them directly using `call_mcp_tool` with ServerName "${AgyMcpServer.SERVER_NAME}", ToolName, and JSON Arguments.
            |- Available tools: ${binding.toolSignatures}
            |- Do NOT use built-in CLI shell/file editing tools to run phone or workspace actions; always use Mika's MCP tools instead.
        """.trimMargin()

        var nextPrompt = buildString {
            append(systemText).append("\n\n").append(instructions)
            if (initialImagesNote.isNotEmpty()) append("\n\n").append(initialImagesNote)
            append("\n\n---\n\n")
            append(AgyAgentModel.formatMessages("", history))
        }

        try {
            activeJob = currentCoroutineContext()[Job]
            while (true) {
                val askedAt = loop.now()
                val currentStep = stepCounter.get().coerceAtLeast(1)
                val turnResult = try {
                    model.runner.runTurn(
                        request = AgyTurnRequest(
                            sessionKey = "${model.sessionKey}:task",
                            conversationId = agyConversationId,
                            prompt = nextPrompt,
                            modelId = model.modelId,
                            reasoningEffort = model.reasoningEffort,
                            mcp = binding,
                            accountId = model.accountId,
                        ),
                        onTextDelta = { full ->
                            val clean = CompletionPlanBlock.visible(full)
                            note = clean.ifEmpty { note }
                            if (clean.isNotEmpty() && loop.streamReplies) {
                                loop._state.value = TaskState.Running(
                                    stepCounter.get().coerceAtLeast(1),
                                    note,
                                    preview = clean,
                                )
                            }
                        },
                        onToolStep = { toolStep ->
                            val label = toolStep.mcpTool ?: toolStep.toolName
                            if (label.isNotBlank() && toolStep.state != "ERROR") {
                                loop._state.value = TaskState.Running(stepCounter.get().coerceAtLeast(1), label, label)
                            }
                        },
                    )
                } catch (e: CancellationException) {
                    val term = terminalState
                    if (term != null && !loop.cancelRequested) return term
                    throw e
                } catch (e: Exception) {
                    val term = terminalState
                    if (term != null) return term
                    return StopRules.modelFailed(e)
                }

                if (!turnResult.conversationId.isNullOrBlank()) {
                    agyConversationId = turnResult.conversationId
                }
                model.onUsage?.invoke(turnResult.usage)

                val finishedStep = stepCounter.get().coerceAtLeast(1)
                val parsed = CompletionPlanBlock.extract(turnResult.text.trim())
                val finalText = parsed.text
                loop.emit(
                    RunEvent.ModelReply(
                        loop.now(), finishedStep, RunEvent.clip(Redactor.text(finalText)),
                        null, null,
                        turnResult.usage?.inputTokens, turnResult.usage?.outputTokens,
                        turnResult.usage?.cachedInputTokens, loop.now() - askedAt,
                        model.modelId, null,
                    ),
                )

                terminalState?.let { return it }

                if (inbox?.closeUnlessSteered() == false) {
                    val steers = inbox.takeSteers()
                    if (steers.isNotEmpty()) {
                        nextPrompt = steers.joinToString("\n\n") { "${AgentLoop.STEER_MARKER}\n${it.text}" }
                        continue
                    }
                }

                if (finalText.isEmpty()) {
                    return StopRules.noAnswer()
                }
                val facts = ReviewFacts(
                    acted = acted,
                    outward = paymentHandedOver || recorder.outwardActs > 0,
                    unreadChange = recorder.lastChangeMark?.let { !loop.tools.readSince(it) } == true,
                )
                return loop.conclude(opening.task, finalText, finishedStep, facts, null)
                    ?: TaskState.Succeeded(finalText, verified = false, reviewed = false)
            }
        } finally {
            mcpServer.close()
        }
        @Suppress("UNREACHABLE_CODE")
        return StopRules.noAnswer()
    }

    private fun collectInitialAttachmentHint(): String {
        val count = opening.screen?.images?.size ?: 0
        return if (count > 0) "Note: User attached $count screenshot(s); refer to view_user_screen if needed." else ""
    }

    private suspend fun executeMikaTool(name: String, args: JsonObject): AgyMcpToolResult {
        val step = stepCounter.incrementAndGet()
        if (loop.maxSteps != Int.MAX_VALUE && step > loop.maxSteps) {
            val limit = StopRules.stepLimit(loop.maxSteps)
            terminalState = limit
            return AgyMcpToolResult("""{"ok":false,"error":"step_limit","message":"Maximum step limit reached."}""", isError = true)
        }

        acted = true
        val verb = loop.tools.verb(name)
        if (verb !in LOOKUP_ONLY_VERBS) loop.handsOn = true

        loop.tools.manualControl?.awaitAutomatic()
        val reason = loop.tools.callReason(name, args)
        val running = TaskState.Running(step, name, name, reason = reason)
        loop.gateState = running
        loop._state.value = running

        val callId = "agy-$step"
        val argsJson = args.toString()
        val call = Part.ToolCall(callId, name, argsJson)
        var presentedContent: JsonObject = JsonObject(emptyMap())
        var verdictsOut: List<GuardVerdict> = emptyList()
        var waitsForUser = false
        var refusedContent: JsonObject? = null

        val action = executor.run(call, Origin.Model(step), object : FollowUp {
            override suspend fun resolve(exec: ToolExecution): ToolExecution? {
                var e = exec
                (e.outcome as? Outcome.Confirm)?.let { e = loop.user.confirm(it, step, running) }
                waitsForUser = e.outcome is Outcome.Input || e.outcome is Outcome.Takeover
                if (waitsForUser) {
                    loop.emit(RunEvent.ModelReply(loop.now(), step, "", name, Redactor.args(verb, argsJson, secretField = true), null, null, null, 0L))
                }
                (e.outcome as? Outcome.Input)?.let { o -> e = loop.user.input(o, running) }
                (e.outcome as? Outcome.Takeover)?.let { o -> e = loop.user.takeover(o, running) ?: return null }
                return e
            }

            override suspend fun present(exec: ToolExecution, verdicts: List<GuardVerdict>): Presented {
                verdictsOut = verdicts
                val content = if (verdicts.isEmpty()) exec.content
                else JsonObject(exec.content + ("guard" to JsonArray(verdicts.map { it.toJson() })))
                presentedContent = content
                val secret = (exec.content["secret"] as? JsonPrimitive)?.booleanOrNull != false
                if (!waitsForUser) {
                    loop.emit(RunEvent.ModelReply(loop.now(), step, "", name, Redactor.args(verb, argsJson, secret), null, null, null, 0L))
                }
                return Presented(exec, content)
            }

            override fun refused(content: JsonObject) {
                refusedContent = content
                loop.emit(RunEvent.ModelReply(loop.now(), step, "", name, Redactor.args(verb, argsJson, secretField = true), null, null, null, 0L))
            }

            override suspend fun approve(request: ConfirmationRequest, taskWide: Boolean): ToolExecution =
                loop.user.confirm(Outcome.Confirm(request, request.app, taskWide), step, running)
        })

        when (action) {
            is ActionOutcome.Cancelled -> {
                terminalState = TaskState.Cancelled
                activeJob?.cancel(CancellationException("cancelled"))
                return AgyMcpToolResult("""{"ok":false,"error":"cancelled"}""", isError = true)
            }
            is ActionOutcome.Refused -> {
                guards.stop?.let { stop ->
                    terminalState = StopRules.guard(stop)
                    activeJob?.cancel(CancellationException("guard_stopped"))
                }
                val errObj = refusedContent ?: JsonObject(mapOf("ok" to JsonPrimitive(false), "error" to JsonPrimitive(action.code)))
                return AgyMcpToolResult(errObj.toString(), isError = true)
            }
            is ActionOutcome.Ran -> {
                val exec = action.exec
                if (verb == Verb.HandToUser && (args["reason"] as? JsonPrimitive)?.contentOrNull == AgentLoop.PAYMENT) {
                    paymentHandedOver = true
                }
                val isError = (exec.content["ok"] as? JsonPrimitive)?.booleanOrNull == false
                exec.place?.let { place = it }
                val picture = action.picture
                val shotId = action.shotId
                if (picture != null && shotId != null) {
                    loop.record { loop.sink.media(shotId, picture) }
                    loop.media.getOrPut(step) { mutableListOf() } += shotId
                    loop.emit(RunEvent.Media(loop.now(), shotId, step, RunEvent.placeLabel(place)))
                }

                val stopNow = guards.stop ?: executor.offScreenStop
                val stopEnd = StopRules.afterAction(exec.outcome, stopNow)
                if (stopEnd != null) {
                    terminalState = stopEnd
                    activeJob?.cancel(CancellationException("terminal"))
                }

                val offScreen = loop.tools.offScreen(name)
                val images = exec.images.mapIndexed { idx, bytes ->
                    val part = loop.tools.modelImage(bytes, if (offScreen) null else exec.imageIds.getOrNull(idx))
                    AgyMcpImage(part.pngBase64, part.mime)
                }

                val extraNotes = buildList {
                    for (lookup in NoticePolicy.knowledgeAfter(verb, exec.place, !isError)) when (lookup) {
                        is KnowledgeLookup.App -> loop.knowledge?.byPackage(lookup.pkg)?.body?.takeIf { it.isNotBlank() }?.let { add("App guide (${lookup.pkg}):\n$it") }
                        is KnowledgeLookup.Site -> if (visitedSites.add(lookup.host)) loop.knowledge?.byDomain(lookup.host)?.body?.takeIf { it.isNotBlank() }?.let { add("Site guide (${lookup.host}):\n$it") }
                    }
                    val steers = inbox?.takeSteers().orEmpty()
                    if (steers.isNotEmpty()) {
                        steers.forEach { add("${AgentLoop.STEER_MARKER}\n${it.text}") }
                    }
                }

                val baseJson = PageValues.plain(presentedContent.toString())
                val textPayload = if (extraNotes.isEmpty()) baseJson else "$baseJson\n\n${extraNotes.joinToString("\n\n")}"
                return AgyMcpToolResult(textPayload, images = images, isError = isError)
            }
        }
    }

    private companion object {
        val MEMORY_VERBS = setOf(Verb.MemorySearch, Verb.MemorySave, Verb.MemoryEdit)
        val LOOKUP_ONLY_VERBS = setOf(
            Verb.MemorySearch, Verb.KnowledgeSearch, Verb.KnowledgeRead,
            Verb.SkillSearch, Verb.SkillRead, Verb.HistoryRead, Verb.NoticesRead,
        )
    }
}
