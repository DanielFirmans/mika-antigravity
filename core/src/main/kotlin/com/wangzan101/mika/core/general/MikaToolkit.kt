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

internal object MikaToolkit : AgentTool {
    override val verb = Verb.MikaToolkit
    override val risk = Risk.External
    override val approvalRisk = ApprovalRisk(ActionRisk.External)
    override val offScreen = true
    override val logged = true
    override val def = ToolDef(
        "mika_toolkit",
        Prompts.tool("mika_toolkit"),
        mapOf(
            "op" to str(
                "Operation to execute.",
                listOf(
                    "deep_work_status",
                    "deep_work_start",
                    "deep_work_pause",
                    "deep_work_reset",
                    "routines_list",
                    "routine_run",
                    "scam_check",
                    "flashcards_list",
                    "flashcards_create_deck",
                    "flashcards_add_card",
                    "flashcards_review",
                    "place_triggers_list",
                    "place_trigger_add",
                    "place_trigger_toggle",
                    "clipboard_list",
                    "clipboard_add",
                    "clipboard_pin",
                    "notif_digest",
                    "screen_time_summary",
                    "screen_translate_start",
                    "screen_translate_stop",
                    "screen_translate_mode",
                    "obsidian_search",
                    "obsidian_quick_capture",
                    "obsidian_sync",
                    "obsidian_tasks",
                    "briefing_now",
                ),
            ),
            "focusMinutes" to int("Deep Work focus duration in minutes (5..180).", 5, 180),
            "breakMinutes" to int("Deep Work break duration in minutes (1..60).", 1, 60),
            "id" to str("Target routine, deck, card, place trigger rule, or clipboard entry id/name.", max = 160),
            "title" to str("Deck title, rule name, or item title.", max = 120),
            "text" to str("Text to analyze (scam_check), save (clipboard_add/obsidian_quick_capture), or search.", max = 4000),
            "source" to str("Optional source label for scam_check (e.g. WhatsApp, SMS).", max = 80),
            "front" to str("Flashcard front/question text.", max = 1000),
            "back" to str("Flashcard back/answer text.", max = 1000),
            "cardId" to str("Flashcard card ID for flashcards_review.", max = 80),
            "quality" to int("Flashcard recall rating: 1=Again, 2=Hard, 3=Good, 4=Easy.", 1, 4),
            "ssid" to str("Wi-Fi SSID for place_trigger_add.", max = 120),
            "dndOn" to bool("Enable Do Not Disturb when Wi-Fi trigger fires."),
            "mediaVolumePct" to int("Media volume percentage (0..100) for place_trigger_add.", 0, 100),
            "enabled" to bool("Enable or disable place trigger in place_trigger_toggle."),
            "engineMode" to str("Translator engine: mlkit (fast offline), cloud, or local_ai.", listOf("mlkit", "cloud", "local_ai")),
            "displayMode" to str(
                "Translator overlay layout mode.",
                listOf("live_auto", "full_in_place", "area_select", "fixed_region", "comic_manga", "floating_panel"),
            ),
            "query" to str("Search query for obsidian_search.", max = 400),
            "tag" to str("Daily note tag for obsidian_quick_capture (default: Note).", max = 60),
            "kind" to str("Briefing kind for briefing_now: auto, morning, evening.", listOf("auto", "morning", "evening")),
            "limit" to int("Max results/tasks to return (1..50).", 1, 50),
        ),
        listOf("op"),
    )

    override fun available(ctx: ToolContext) = ctx.config.toolkit != null

    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val port = ctx.config.toolkit ?: return fail("unavailable")
        val op = a.str("op") ?: return fail("missing op")
        val res = when (op) {
            "deep_work_status" -> port.deepWorkStatus()
            "deep_work_start" -> port.deepWorkStart(
                focusMinutes = a.int("focusMinutes", 5, 180),
                breakMinutes = a.int("breakMinutes", 1, 60),
            )
            "deep_work_pause" -> port.deepWorkPause()
            "deep_work_reset" -> port.deepWorkReset()
            "routines_list" -> port.listRoutines()
            "routine_run" -> {
                val id = a.str("id") ?: a.str("title") ?: return fail("missing routine id or title")
                port.runRoutine(id)
            }
            "scam_check" -> {
                val text = a.str("text") ?: return fail("missing text to inspect")
                port.checkScam(text, a.str("source") ?: "Agent check")
            }
            "flashcards_list" -> port.listFlashcards()
            "flashcards_create_deck" -> {
                val title = a.str("title") ?: return fail("missing deck title")
                port.createFlashcardDeck(title, a.str("front"), a.str("back"))
            }
            "flashcards_add_card" -> {
                val deck = a.str("id") ?: a.str("title") ?: return fail("missing deck id or title")
                val front = a.str("front") ?: return fail("missing front")
                val back = a.str("back") ?: return fail("missing back")
                port.addFlashcard(deck, front, back)
            }
            "flashcards_review" -> {
                val deck = a.str("id") ?: a.str("title") ?: return fail("missing deck id or title")
                val cardId = a.str("cardId") ?: return fail("missing cardId")
                val quality = a.int("quality", 1, 4) ?: return fail("missing quality (1..4)")
                port.reviewFlashcard(deck, cardId, quality)
            }
            "place_triggers_list" -> port.listPlaceTriggers()
            "place_trigger_add" -> {
                val ssid = a.str("ssid") ?: return fail("missing wifi ssid")
                val name = a.str("title") ?: ssid
                port.addPlaceTrigger(
                    name = name,
                    ssid = ssid,
                    dndOn = a.bool("dndOn", false),
                    mediaVolumePct = a.int("mediaVolumePct", 0, 100),
                )
            }
            "place_trigger_toggle" -> {
                val target = a.str("id") ?: a.str("title") ?: return fail("missing rule id or name")
                port.togglePlaceTrigger(target, a.bool("enabled", true))
            }
            "clipboard_list" -> port.listClipboard()
            "clipboard_add" -> {
                val text = a.str("text") ?: return fail("missing text")
                port.addClipboard(text)
            }
            "clipboard_pin" -> {
                val target = a.str("id") ?: a.str("text") ?: return fail("missing clipboard id or text")
                port.toggleClipboardPin(target)
            }
            "notif_digest" -> port.notificationDigest()
            "screen_time_summary" -> port.screenTimeSummary()
            "screen_translate_start" -> port.startScreenTranslate(a.str("engineMode"), a.str("displayMode"))
            "screen_translate_stop" -> port.stopScreenTranslate()
            "screen_translate_mode" -> port.setScreenTranslateMode(a.str("engineMode"), a.str("displayMode"))
            "obsidian_search" -> {
                val query = a.str("query") ?: a.str("text") ?: return fail("missing search query")
                port.obsidianSearch(query)
            }
            "obsidian_quick_capture" -> {
                val text = a.str("text") ?: return fail("missing note text")
                port.obsidianQuickCapture(text, a.str("tag") ?: "Note")
            }
            "obsidian_sync" -> port.obsidianSync()
            "obsidian_tasks" -> port.obsidianTasks(a.int("limit", 1, 50) ?: 15)
            "briefing_now" -> port.generateBriefing(a.str("kind") ?: "auto")
            else -> return fail("unknown op: $op")
        }
        return ToolExecution(res)
    }

    private fun fail(reason: String) = ToolExecution(okObj {
        put("ok", false)
        put("error", reason)
    })
}
