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

internal object ReadEmail : AgentTool {
    override val verb = Verb.EmailRead
    override val risk = Risk.Read
    override val offScreen = true
    override val def = ToolDef(
        "email_read",
        Prompts.tool("email_read"),
        mapOf(
            "op" to str("list_recent (default), search, or read.", listOf("list_recent", "search", "read")),
            "query" to str("Search keywords (subject, sender, invoice, ticket) for op=search."),
            "uid" to str("Email UID returned from list_recent/search for op=read."),
            "limit" to int("Maximum messages to return (default 10).", 1, 30),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.email != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.email ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "list_recent"
        return when (op) {
            "read" -> {
                val uid = a.str("uid") ?: return ToolExecution(okObj { put("ok", false); put("reason", "missing_uid") })
                val msg = port.readMessage(uid)
                ToolExecution(okObj {
                    put("ok", msg.ok)
                    put("uid", msg.uid)
                    put("subject", msg.subject)
                    put("from", msg.from)
                    put("date", msg.date)
                    put("body", msg.body)
                    msg.reason?.let { put("reason", it) }
                })
            }
            "search", "list_recent" -> {
                val limit = a.int("limit", 1, 30) ?: 10
                val res = if (op == "search") {
                    port.search(a.str("query").orEmpty(), limit)
                } else {
                    port.listRecent(limit)
                }
                ToolExecution(okObj {
                    put("ok", res.ok)
                    res.reason?.let { put("reason", it) }
                    put("emails", buildJsonArray {
                        res.items.forEach { item ->
                            add(buildJsonObject {
                                put("uid", item.uid)
                                put("subject", item.subject)
                                put("from", item.from)
                                put("date", item.date)
                            })
                        }
                    })
                })
            }
            else -> ToolExecution(okObj { put("ok", false); put("reason", "unknown_op") })
        }
    }
}
