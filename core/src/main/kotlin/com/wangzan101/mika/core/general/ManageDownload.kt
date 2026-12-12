package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.action.ActionRisk
import com.wangzan101.mika.core.action.Risk as ApprovalRisk
import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.bool
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Starts, monitors, pauses, resumes, or cancels internet file/video/TikTok downloads via Mika's
 * multi-connection Prism-inspired download manager.
 */
internal object ManageDownload : AgentTool {
    override val verb = Verb.ManageDownload
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "manage_download",
        Prompts.tool("manage_download"),
        mapOf(
            "op" to str("enqueue (default), list, pause, resume, cancel, or folder_info.", listOf("enqueue", "list", "pause", "resume", "cancel", "folder_info")),
            "url" to str("Direct file URL or video/TikTok/social link to download (for op=enqueue)."),
            "fileName" to str("Optional custom output filename."),
            "folder" to str("Optional subfolder name under the configured download folder."),
            "audio_only" to bool("When true on op=enqueue, extract MP3 audio from YouTube/TikTok/video links."),
            "id" to str("Download task id from list/enqueue (for pause, resume, cancel)."),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.downloads != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.downloads ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "enqueue"
        return when (op) {
            "folder_info" -> ToolExecution(okObj {
                put("ok", true)
                put("folder", port.currentFolderLabel())
            })
            "list" -> ToolExecution(okObj {
                put("ok", true)
                put("folder", port.currentFolderLabel())
                put("downloads", buildJsonArray {
                    port.list().forEach { item ->
                        add(buildJsonObject {
                            put("id", item.id)
                            put("fileName", item.fileName)
                            put("status", item.status)
                            put("category", item.category)
                            put("sourceKind", item.sourceKind)
                            put("downloadedBytes", item.downloadedBytes)
                            put("totalBytes", item.totalBytes)
                            put("speedBytesPerSec", item.speedBytesPerSec)
                            put("segments", item.segments)
                            put("folder", item.folderLabel)
                            item.savedPath?.let { put("savedPath", it) }
                            item.error?.let { put("error", it) }
                        })
                    }
                })
            })
            "pause" -> {
                val id = a.str("id") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val paused = port.pause(id)
                ToolExecution(committed = paused, content = okObj { put("ok", paused); put("id", id) })
            }
            "resume" -> {
                val id = a.str("id") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val resumed = port.resume(id)
                ToolExecution(committed = resumed, content = okObj { put("ok", resumed); put("id", id) })
            }
            "cancel" -> {
                val id = a.str("id") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_id") })
                val cancelled = port.cancel(id)
                ToolExecution(committed = cancelled, content = okObj { put("ok", cancelled); put("id", id) })
            }
            "enqueue" -> {
                val url = a.str("url", max = 2048)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_url") })
                val res = port.enqueue(
                    url = url,
                    fileName = a.str("fileName", max = 200)?.trim()?.takeIf { it.isNotEmpty() },
                    folderOverride = a.str("folder", max = 120)?.trim()?.takeIf { it.isNotEmpty() },
                    audioOnly = a.bool("audio_only", false),
                )
                ToolExecution(committed = res.ok, content = okObj {
                    put("ok", res.ok)
                    res.id?.let { put("id", it) }
                    res.title?.let { put("fileName", it) }
                    res.sourceKind?.let { put("sourceKind", it) }
                    res.folderLabel?.let { put("folder", it) }
                    res.reason?.let { put("reason", it) }
                })
            }
            else -> ToolExecution(okObj { put("ok", false); put("reason", "unknown_op") })
        }
    }
}
