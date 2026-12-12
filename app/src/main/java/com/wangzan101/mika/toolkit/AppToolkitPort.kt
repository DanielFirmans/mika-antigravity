package com.wangzan101.mika.toolkit

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.general.ToolkitPort
import com.wangzan101.mika.secretary.BriefingManager
import com.wangzan101.mika.security.ScamShieldAnalyzer
import com.wangzan101.mika.translator.TranslateDisplayMode
import com.wangzan101.mika.translator.TranslateEngineMode
import com.wangzan101.mika.triggers.PlaceTriggerKind
import com.wangzan101.mika.triggers.PlaceTriggerRule
import com.wangzan101.mika.triggers.PlaceTriggerStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Android runtime bridge exposing Mika's built-in productivity tools to the core agent loop.
 * Note: Private Biometric Vault (`app.vault`) is deliberately NEVER exposed here (0% AI access).
 */
class AppToolkitPort(private val app: MikaApp) : ToolkitPort {

    override suspend fun deepWorkStatus(): JsonObject {
        val live = app.deepWork.live.value
        val cfg = app.deepWork.settings.value
        return buildJsonObject {
            put("ok", true)
            put("phase", live.phase.name)
            put("running", live.running)
            put("preset", live.presetLabel)
            put("focusMinutes", live.focusMinutes)
            put("breakMinutes", live.breakMinutes)
            put("remainingSeconds", live.remainingSeconds)
            put("completedSessions", cfg.sessions.size)
            put("totalFocusMinutes", cfg.sessions.sumOf { it.focusMinutes })
            put("autoDnd", cfg.autoDnd)
            put("socialShield", cfg.socialShield)
        }
    }

    override suspend fun deepWorkStart(focusMinutes: Int?, breakMinutes: Int?): JsonObject =
        withContext(Dispatchers.Main) {
            if (focusMinutes != null || breakMinutes != null) {
                val cur = app.deepWork.live.value
                app.deepWork.setCustomMinutes(
                    focusMin = (focusMinutes ?: cur.focusMinutes).coerceIn(5, 180),
                    breakMin = (breakMinutes ?: cur.breakMinutes).coerceIn(1, 60),
                )
            }
            app.deepWork.startOrResume()
            deepWorkStatus()
        }

    override suspend fun deepWorkPause(): JsonObject = withContext(Dispatchers.Main) {
        app.deepWork.pause()
        deepWorkStatus()
    }

    override suspend fun deepWorkReset(): JsonObject = withContext(Dispatchers.Main) {
        app.deepWork.reset()
        deepWorkStatus()
    }

    override suspend fun listRoutines(): JsonObject {
        val list = app.routines.routines.value
        return buildJsonObject {
            put("ok", true)
            put("count", list.size)
            put("routines", buildJsonArray {
                for (r in list) {
                    add(buildJsonObject {
                        put("id", r.id)
                        put("name", r.name)
                        put("subtitle", r.subtitle)
                        r.dndOn?.let { put("dndOn", it) }
                        r.mediaVolumePct?.let { put("mediaVolumePct", it) }
                        r.torchOn?.let { put("torchOn", it) }
                        put("openBriefing", r.openBriefing)
                        put("openFinance", r.openFinance)
                        put("syncObsidian", r.syncObsidian)
                    })
                }
            })
        }
    }

    override suspend fun runRoutine(idOrTitle: String): JsonObject {
        val q = idOrTitle.trim()
        val match = app.routines.routines.value.firstOrNull {
            it.id == q || it.name.equals(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true)
        } ?: return err("Routine not found: $idOrTitle")
        val log = withContext(Dispatchers.Main.immediate) { app.routines.execute(match) }
        return buildJsonObject {
            put("ok", true)
            put("id", match.id)
            put("name", match.name)
            put("steps", buildJsonArray {
                log.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
        }
    }

    override suspend fun checkScam(text: String, source: String): JsonObject {
        val hit = ScamShieldAnalyzer.inspect(text)
        return buildJsonObject {
            put("ok", true)
            put("source", source)
            put("risk", hit?.first?.name ?: "Safe")
            put("reason", hit?.second ?: "No known Indonesian phishing, APK bait, or urgent credential scam pattern detected.")
        }
    }

    override suspend fun listFlashcards(): JsonObject {
        val now = System.currentTimeMillis()
        val decks = app.flashcards.state.value.decks
        return buildJsonObject {
            put("ok", true)
            put("count", decks.size)
            put("decks", buildJsonArray {
                for (d in decks) {
                    val due = d.cards.count { it.nextDueAtMs <= now }
                    add(buildJsonObject {
                        put("id", d.id)
                        put("title", d.title)
                        put("totalCards", d.cards.size)
                        put("dueCount", due)
                        put("cardsPreview", buildJsonArray {
                            d.cards.take(10).forEach { c ->
                                add(buildJsonObject {
                                    put("id", c.id)
                                    put("front", c.front.take(160))
                                    put("back", c.back.take(160))
                                    put("due", c.nextDueAtMs <= now)
                                })
                            }
                        })
                    })
                }
            })
        }
    }

    override suspend fun createFlashcardDeck(title: String, front: String?, back: String?): JsonObject {
        val init = if (!front.isNullOrBlank() && !back.isNullOrBlank()) {
            listOf(front.trim() to back.trim())
        } else emptyList()
        val deck = app.flashcards.store.createDeck(title.trim(), init)
        return buildJsonObject {
            put("ok", true)
            put("id", deck.id)
            put("title", deck.title)
            put("cardCount", deck.cards.size)
        }
    }

    override suspend fun addFlashcard(deckIdOrTitle: String, front: String, back: String): JsonObject {
        val q = deckIdOrTitle.trim()
        val deck = app.flashcards.state.value.decks.firstOrNull {
            it.id == q || it.title.equals(q, ignoreCase = true) || it.title.contains(q, ignoreCase = true)
        } ?: return err("Flashcard deck not found: $deckIdOrTitle")
        app.flashcards.store.addCard(deck.id, front.trim(), back.trim())
        return buildJsonObject {
            put("ok", true)
            put("deckId", deck.id)
            put("deckTitle", deck.title)
        }
    }

    override suspend fun reviewFlashcard(deckIdOrTitle: String, cardId: String, quality: Int): JsonObject {
        val q = deckIdOrTitle.trim()
        val deck = app.flashcards.state.value.decks.firstOrNull {
            it.id == q || it.title.equals(q, ignoreCase = true)
        } ?: return err("Flashcard deck not found: $deckIdOrTitle")
        val card = deck.cards.firstOrNull { it.id == cardId }
            ?: return err("Card not found in deck '${deck.title}': $cardId")
        app.flashcards.store.reviewCard(deck.id, card.id, quality.coerceIn(1, 4))
        return buildJsonObject {
            put("ok", true)
            put("deckId", deck.id)
            put("cardId", card.id)
            put("quality", quality.coerceIn(1, 4))
        }
    }

    override suspend fun listPlaceTriggers(): JsonObject {
        val st = app.placeTriggers.state.value
        val currentSsid = runCatching { app.placeTriggers.currentWifiSsid() }.getOrDefault("")
        return buildJsonObject {
            put("ok", true)
            put("currentWifiSsid", currentSsid)
            put("count", st.rules.size)
            put("rules", buildJsonArray {
                for (r in st.rules) {
                    add(buildJsonObject {
                        put("id", r.id)
                        put("name", r.name)
                        put("kind", r.kind.name)
                        put("enabled", r.enabled)
                        if (r.ssid.isNotBlank()) put("ssid", r.ssid)
                        r.dndOn?.let { put("dndOn", it) }
                        r.mediaVolumePct?.let { put("mediaVolumePct", it) }
                    })
                }
            })
        }
    }

    override suspend fun addPlaceTrigger(
        name: String,
        ssid: String,
        dndOn: Boolean,
        mediaVolumePct: Int?,
    ): JsonObject {
        val cleanSsid = PlaceTriggerStore.cleanSsid(ssid)
        if (cleanSsid.isBlank()) return err("Invalid Wi-Fi SSID")
        val rule = PlaceTriggerRule(
            id = "",
            name = name.trim().ifBlank { cleanSsid },
            kind = PlaceTriggerKind.WifiSsid,
            enabled = true,
            ssid = cleanSsid,
            dndOn = if (dndOn) true else null,
            mediaVolumePct = mediaVolumePct?.coerceIn(0, 100),
        )
        app.placeTriggers.addRule(rule)
        return buildJsonObject {
            put("ok", true)
            put("name", rule.name)
            put("ssid", cleanSsid)
            put("dndOn", dndOn)
        }
    }

    override suspend fun togglePlaceTrigger(idOrName: String, enabled: Boolean): JsonObject {
        val q = idOrName.trim()
        val match = app.placeTriggers.state.value.rules.firstOrNull {
            it.id == q || it.name.equals(q, ignoreCase = true) || it.ssid.equals(q, ignoreCase = true)
        } ?: return err("Place trigger not found: $idOrName")
        app.placeTriggers.toggleRule(match.id, enabled)
        return buildJsonObject {
            put("ok", true)
            put("id", match.id)
            put("name", match.name)
            put("enabled", enabled)
        }
    }

    override suspend fun listClipboard(): JsonObject {
        val items = app.clipboard.entries.value.take(20)
        return buildJsonObject {
            put("ok", true)
            put("count", items.size)
            put("entries", buildJsonArray {
                for (e in items) {
                    add(buildJsonObject {
                        put("id", e.id)
                        put("pinned", e.pinned)
                        put("kind", e.kind().name)
                        put("text", e.text.take(400))
                    })
                }
            })
        }
    }

    override suspend fun addClipboard(text: String): JsonObject {
        val created = app.clipboard.addText(text) ?: return err("Empty text")
        return buildJsonObject {
            put("ok", true)
            put("id", created.id)
            put("kind", created.kind().name)
        }
    }

    override suspend fun toggleClipboardPin(idOrText: String): JsonObject {
        val q = idOrText.trim()
        val match = app.clipboard.entries.value.firstOrNull {
            it.id == q || it.text.equals(q, ignoreCase = true) || it.text.contains(q, ignoreCase = true)
        } ?: return err("Clipboard entry not found")
        app.clipboard.togglePin(match.id)
        return buildJsonObject {
            put("ok", true)
            put("id", match.id)
            put("pinned", !match.pinned)
        }
    }

    override suspend fun notificationDigest(): JsonObject {
        val items = app.notifDigest.items.value
        val summary = app.notifDigest.buildOfflineSummary()
        return buildJsonObject {
            put("ok", true)
            put("count", items.size)
            put("summary", summary)
        }
    }

    override suspend fun screenTimeSummary(): JsonObject {
        val (hasPermission, list) = app.screenTime.queryTodayUsage()
        if (!hasPermission) {
            return buildJsonObject {
                put("ok", false)
                put("needsPermission", true)
                put("error", "Usage Access permission is required to read Screen Time statistics.")
            }
        }
        return buildJsonObject {
            put("ok", true)
            put("totalMinutesToday", list.sumOf { it.minutesToday })
            put("apps", buildJsonArray {
                for (entry in list.take(20)) {
                    add(buildJsonObject {
                        put("appLabel", entry.appLabel)
                        put("packageName", entry.packageName)
                        put("minutesToday", entry.minutesToday)
                        entry.limitMinutes?.let { put("limitMinutes", it) }
                    })
                }
            })
        }
    }

    override suspend fun startScreenTranslate(engineMode: String?, displayMode: String?): JsonObject =
        withContext(Dispatchers.Main) {
            parseEngine(engineMode)?.let { app.translator.setMode(it) }
            parseDisplay(displayMode)?.let { app.translator.setDisplayMode(it) }
            app.translator.showFloatingOverlay(scanImmediately = true)
            val s = app.translator.session.value
            val cfg = app.translator.config.value
            buildJsonObject {
                put("ok", s.error == null)
                put("overlayVisible", s.overlayVisible)
                put("engineMode", cfg.engineMode.name)
                put("displayMode", cfg.displayMode.name)
                s.error?.let { put("error", it) }
            }
        }

    override suspend fun stopScreenTranslate(): JsonObject = withContext(Dispatchers.Main) {
        app.translator.hideFloatingOverlay()
        buildJsonObject {
            put("ok", true)
            put("overlayVisible", false)
        }
    }

    override suspend fun setScreenTranslateMode(engineMode: String?, displayMode: String?): JsonObject =
        withContext(Dispatchers.Main) {
            parseEngine(engineMode)?.let { app.translator.setMode(it) }
            parseDisplay(displayMode)?.let { app.translator.setDisplayMode(it) }
            val cfg = app.translator.config.value
            buildJsonObject {
                put("ok", true)
                put("engineMode", cfg.engineMode.name)
                put("displayMode", cfg.displayMode.name)
            }
        }

    override suspend fun obsidianSearch(query: String, maxChars: Int): JsonObject =
        withContext(Dispatchers.IO) {
            val hits = app.obsidian.searchVault(query, maxChars.coerceIn(200, 4000))
            buildJsonObject {
                put("ok", true)
                put("vaultConnected", app.obsidian.canSearchVault())
                put("hits", hits ?: "")
            }
        }

    override suspend fun obsidianQuickCapture(text: String, tag: String): JsonObject {
        val res = app.obsidian.quickCapture(text, tag)
        return res.fold(
            onSuccess = { path ->
                buildJsonObject {
                    put("ok", true)
                    put("savedTo", path)
                }
            },
            onFailure = { e -> err(e.message ?: "Quick capture failed") },
        )
    }

    override suspend fun obsidianSync(): JsonObject {
        val res = app.obsidian.syncAll()
        return res.fold(
            onSuccess = { count ->
                buildJsonObject {
                    put("ok", true)
                    put("filesWritten", count)
                }
            },
            onFailure = { e -> err(e.message ?: "Obsidian sync failed") },
        )
    }

    override suspend fun obsidianTasks(limit: Int): JsonObject = withContext(Dispatchers.IO) {
        val tasks = app.obsidian.readUncheckedTasks(limit.coerceIn(1, 50))
        buildJsonObject {
            put("ok", true)
            put("count", tasks.size)
            put("tasks", buildJsonArray {
                tasks.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            })
        }
    }

    override suspend fun generateBriefing(kind: String): JsonObject {
        val resolved = when (kind.lowercase()) {
            "morning" -> BriefingManager.KIND_MORNING
            "evening" -> BriefingManager.KIND_EVENING
            else -> BriefingManager.KIND_AUTO
        }
        val (title, body) = app.briefings.generateBriefing(kind = resolved, polishWithAi = false)
        return buildJsonObject {
            put("ok", true)
            put("title", title)
            put("summary", body)
        }
    }

    private fun parseEngine(raw: String?): TranslateEngineMode? = when (raw?.trim()?.lowercase()) {
        "mlkit", "mlkitoffline", "fast", "offline" -> TranslateEngineMode.MlKitOffline
        "cloud", "cloudfast" -> TranslateEngineMode.CloudFast
        "local", "local_ai", "localai" -> TranslateEngineMode.LocalAi
        else -> null
    }

    private fun parseDisplay(raw: String?): TranslateDisplayMode? = when (raw?.trim()?.lowercase()) {
        "live", "live_auto", "liveauto" -> TranslateDisplayMode.LiveAuto
        "full", "full_in_place", "fullscreeninplace", "in_place" -> TranslateDisplayMode.FullScreenInPlace
        "area", "area_select", "areaselect" -> TranslateDisplayMode.AreaSelect
        "fixed", "fixed_region", "fixedregionlive" -> TranslateDisplayMode.FixedRegionLive
        "comic", "comic_manga", "comicmanga" -> TranslateDisplayMode.ComicManga
        "panel", "floating", "floating_panel", "floatingpanel" -> TranslateDisplayMode.FloatingPanel
        else -> null
    }

    private fun err(msg: String): JsonObject = buildJsonObject {
        put("ok", false)
        put("error", msg)
    }
}
