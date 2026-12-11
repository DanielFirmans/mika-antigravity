package com.wangzan101.mika.habits

import kotlinx.serialization.Serializable

@Serializable
data class HabitItem(
    val id: String,
    val name: String,
    val targetPerWeek: Int = 7,
    val completedDays: List<String> = emptyList(), // yyyy-MM-dd
    val createdAtMs: Long = 0L,
)

@Serializable
data class NightlyJournalEntry(
    val dateKey: String, // yyyy-MM-dd
    val mood: String = "Calm",
    val wins: String = "",
    val notes: String = "",
    val completedHabitsSnapshot: List<String> = emptyList(),
    val updatedAtMs: Long = 0L,
)

@Serializable
data class HabitsPersistedState(
    val habits: List<HabitItem> = emptyList(),
    val journals: List<NightlyJournalEntry> = emptyList(),
)
