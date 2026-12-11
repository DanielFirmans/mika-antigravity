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
import com.wangzan101.mika.core.tool.int
import com.wangzan101.mika.core.tool.okObj
import com.wangzan101.mika.core.tool.str
import kotlinx.serialization.json.put

internal object QuickControl : AgentTool {
    override val verb = Verb.QuickControl
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "quick_control",
        Prompts.tool("quick_control"),
        mapOf(
            "op" to str("status (default), torch, dnd, volume, brightness, or media.", listOf("status", "torch", "dnd", "volume", "brightness", "media")),
            "enabled" to bool("Target boolean state for op=torch or op=dnd."),
            "stream" to str("For op=volume: media (default), ring, or alarm.", listOf("media", "ring", "alarm")),
            "percent" to int("For op=volume or op=brightness: percentage 0..100.", 0, 100),
            "mediaAction" to str("For op=media: play_pause, next, or previous.", listOf("play_pause", "next", "previous")),
        ),
        emptyList(),
    )

    override fun available(ctx: ToolContext) = ctx.config.quickControl != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.quickControl ?: return ToolExecution(okObj { put("ok", false); put("reason", "unavailable") })
        val op = a.str("op") ?: "status"
        val res = when (op) {
            "torch" -> port.setTorch(a.bool("enabled", true))
            "dnd" -> port.setDnd(a.bool("enabled", true))
            "volume" -> port.setVolumePercent(
                stream = a.str("stream") ?: "media",
                percent = a.int("percent", 0, 100) ?: 50,
            )
            "brightness" -> port.setBrightnessPercent(a.int("percent", 0, 100) ?: 60)
            "media" -> port.mediaAction(a.str("mediaAction") ?: "play_pause")
            "status" -> port.status()
            else -> QuickControlResult(false, "unknown_op")
        }
        return ToolExecution(committed = res.ok && op != "status", content = okObj {
            put("ok", res.ok)
            put("detail", res.detail)
        })
    }
}
