package com.wangzan101.mika.core.general

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private fun unsupported(op: String): JsonObject = buildJsonObject {
    put("ok", false)
    put("error", "Toolkit operation '$op' is unavailable")
}

/**
 * Unified runtime port for Mika's built-in productivity, utility, knowledge, and briefing tools.
 * Strictly excludes the Private Biometric Vault (`app.vault`), which is zero-AI by design.
 */
interface ToolkitPort {
    suspend fun deepWorkStatus(): JsonObject = unsupported("deep_work_status")
    suspend fun deepWorkStart(focusMinutes: Int? = null, breakMinutes: Int? = null): JsonObject = unsupported("deep_work_start")
    suspend fun deepWorkPause(): JsonObject = unsupported("deep_work_pause")
    suspend fun deepWorkReset(): JsonObject = unsupported("deep_work_reset")

    suspend fun listRoutines(): JsonObject = unsupported("routines_list")
    suspend fun runRoutine(idOrTitle: String): JsonObject = unsupported("routine_run")

    suspend fun checkScam(text: String, source: String = "Agent check"): JsonObject = unsupported("scam_check")

    suspend fun listFlashcards(): JsonObject = unsupported("flashcards_list")
    suspend fun createFlashcardDeck(title: String, front: String? = null, back: String? = null): JsonObject = unsupported("flashcards_create_deck")
    suspend fun addFlashcard(deckIdOrTitle: String, front: String, back: String): JsonObject = unsupported("flashcards_add_card")
    suspend fun reviewFlashcard(deckIdOrTitle: String, cardId: String, quality: Int): JsonObject = unsupported("flashcards_review")

    suspend fun listPlaceTriggers(): JsonObject = unsupported("place_triggers_list")
    suspend fun addPlaceTrigger(
        name: String,
        ssid: String,
        dndOn: Boolean = false,
        mediaVolumePct: Int? = null,
    ): JsonObject = unsupported("place_trigger_add")
    suspend fun togglePlaceTrigger(idOrName: String, enabled: Boolean): JsonObject = unsupported("place_trigger_toggle")

    suspend fun listClipboard(): JsonObject = unsupported("clipboard_list")
    suspend fun addClipboard(text: String): JsonObject = unsupported("clipboard_add")
    suspend fun toggleClipboardPin(idOrText: String): JsonObject = unsupported("clipboard_pin")

    suspend fun notificationDigest(): JsonObject = unsupported("notif_digest")
    suspend fun screenTimeSummary(): JsonObject = unsupported("screen_time_summary")

    suspend fun startScreenTranslate(engineMode: String? = null, displayMode: String? = null): JsonObject = unsupported("screen_translate_start")
    suspend fun stopScreenTranslate(): JsonObject = unsupported("screen_translate_stop")
    suspend fun setScreenTranslateMode(engineMode: String? = null, displayMode: String? = null): JsonObject = unsupported("screen_translate_mode")

    suspend fun obsidianSearch(query: String, maxChars: Int = 1200): JsonObject = unsupported("obsidian_search")
    suspend fun obsidianQuickCapture(text: String, tag: String = "Note"): JsonObject = unsupported("obsidian_quick_capture")
    suspend fun obsidianSync(): JsonObject = unsupported("obsidian_sync")
    suspend fun obsidianTasks(limit: Int = 15): JsonObject = unsupported("obsidian_tasks")

    suspend fun generateBriefing(kind: String = "auto"): JsonObject = unsupported("briefing_now")
}
