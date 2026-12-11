package com.wangzan101.mika.study

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

class FlashcardStore(private val baseDir: File) {
    private val file = File(baseDir, "flashcards.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<FlashcardsPersistedState> = _state.asStateFlow()

    private fun load(): FlashcardsPersistedState {
        if (!file.isFile) return FlashcardsPersistedState()
        return runCatching {
            json.decodeFromString(FlashcardsPersistedState.serializer(), file.readText())
        }.getOrDefault(FlashcardsPersistedState())
    }

    fun current(): FlashcardsPersistedState = _state.value

    fun update(transform: (FlashcardsPersistedState) -> FlashcardsPersistedState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.write(file, json.encodeToString(FlashcardsPersistedState.serializer(), next), durable = false)
            }
        }
    }

    fun createDeck(title: String, initialCards: List<Pair<String, String>> = emptyList()): FlashcardDeck {
        val now = System.currentTimeMillis()
        val deck = FlashcardDeck(
            id = "dk_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            title = title.trim().ifEmpty { "Study Deck" },
            cards = initialCards.map { (f, b) ->
                Flashcard(
                    id = "fc_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                    front = f.trim(),
                    back = b.trim(),
                    nextDueAtMs = now,
                )
            },
            createdAtMs = now,
        )
        update { it.copy(decks = listOf(deck) + it.decks) }
        return deck
    }

    fun addCard(deckId: String, front: String, back: String) {
        val now = System.currentTimeMillis()
        val card = Flashcard(
            id = "fc_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            front = front.trim(),
            back = back.trim(),
            nextDueAtMs = now,
        )
        update { st ->
            st.copy(decks = st.decks.map { d -> if (d.id == deckId) d.copy(cards = d.cards + card) else d })
        }
    }

    fun reviewCard(deckId: String, cardId: String, quality: Int, nowMs: Long = System.currentTimeMillis()) {
        update { st ->
            st.copy(
                decks = st.decks.map { d ->
                    if (d.id != deckId) d
                    else d.copy(cards = d.cards.map { c -> if (c.id == cardId) applySm2(c, quality, nowMs) else c })
                },
            )
        }
    }

    fun deleteDeck(deckId: String) = update { st ->
        st.copy(decks = st.decks.filterNot { it.id == deckId })
    }

    companion object {
        private const val DAY_MS = 24L * 60L * 60L * 1000L

        /**
         * SM-2 spaced repetition update (`quality`: 1=Again, 2=Hard, 3=Good, 4=Easy).
         */
        fun applySm2(card: Flashcard, quality: Int, nowMs: Long = System.currentTimeMillis()): Flashcard {
            val q = quality.coerceIn(1, 4)
            return if (q <= 1) {
                card.copy(
                    repetitions = 0,
                    intervalDays = 0,
                    easeFactor = max(1.3, card.easeFactor - 0.2),
                    nextDueAtMs = nowMs + 60_000L, // re-ask in 1 minute
                )
            } else {
                val nextRep = card.repetitions + 1
                val baseInterval = when (nextRep) {
                    1 -> 1
                    2 -> 3
                    else -> max(1, (card.intervalDays * card.easeFactor).roundToInt())
                }
                val bonus = when (q) {
                    2 -> max(1, (baseInterval * 0.7).roundToInt())
                    4 -> max(baseInterval + 1, (baseInterval * 1.35).roundToInt())
                    else -> baseInterval
                }
                val nextEase = max(1.3, card.easeFactor + (0.08 * (q - 3)))
                card.copy(
                    repetitions = nextRep,
                    intervalDays = bonus,
                    easeFactor = nextEase,
                    nextDueAtMs = nowMs + (bonus * DAY_MS),
                )
            }
        }
    }
}
