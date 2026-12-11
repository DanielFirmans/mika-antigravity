package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.AgentTool
import com.wangzan101.mika.core.tool.Args
import com.wangzan101.mika.core.tool.Risk
import com.wangzan101.mika.core.tool.ToolContext
import com.wangzan101.mika.core.tool.ToolDef
import com.wangzan101.mika.core.tool.ToolExecution
import com.wangzan101.mika.core.tool.Verb
import com.wangzan101.mika.core.tool.int
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Searches indexed documents, PDFs, Office files, APKs, archives, and media across device storage
 * folders quickly without spawning shell scans.
 */
internal object FindDocuments : AgentTool {
    override val verb = Verb.FindDocuments
    override val risk = Risk.Read
    override val offScreen = true
    override val def = ToolDef(
        "find_documents",
        Prompts.tool("find_documents"),
        mapOf(
            "query" to str("Filename, extension, or keyword substring to search (empty lists recent files)."),
            "category" to str("all (default), document, apk, archive, video, audio, or image.", listOf("all", "document", "apk", "archive", "video", "audio", "image")),
            "limit" to int("Maximum results to return (default 25).", 1, 100),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.docFinder != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.docFinder ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val res = port.search(
            DocSearchQuery(
                query = a.str("query", max = 200).orEmpty().trim(),
                category = a.str("category") ?: "all",
                limit = a.int("limit", 1, 100) ?: 25,
            )
        )
        return ToolExecution(okObj {
            put("ok", res.ok)
            put("scannedCount", res.scannedCount)
            res.reason?.let { put("reason", it) }
            put("items", buildJsonArray {
                res.items.forEach { item ->
                    add(buildJsonObject {
                        put("name", item.name)
                        put("path", item.path)
                        put("category", item.category)
                        put("extension", item.extension)
                        put("sizeBytes", item.sizeBytes)
                        put("modifiedAtMs", item.modifiedAtMs)
                        put("folder", item.folder)
                    })
                }
            })
        })
    }
}
