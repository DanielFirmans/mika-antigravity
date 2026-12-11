package com.wangzan101.mika.study

import kotlinx.serialization.Serializable

@Serializable
data class Flashcard(
    val id: String,
    val front: String,
    val back: String,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val repetitions: Int = 0,
    val nextDueAtMs: Long = 0L,
)

@Serializable
data class FlashcardDeck(
    val id: String,
    val title: String,
    val cards: List<Flashcard> = emptyList(),
    val createdAtMs: Long = 0L,
)

@Serializable
data class FlashcardsPersistedState(
    val decks: List<FlashcardDeck> = emptyList(),
)
