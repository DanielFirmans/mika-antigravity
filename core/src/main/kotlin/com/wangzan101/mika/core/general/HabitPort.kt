package com.wangzan101.mika.core.general

data class HabitOpResult(
    val ok: Boolean,
    val message: String,
)

interface HabitPort {
    suspend fun listHabits(): String
    suspend fun createHabit(name: String, targetPerWeek: Int = 7): HabitOpResult
    suspend fun checkinHabit(nameOrId: String, done: Boolean = true): HabitOpResult
    suspend fun deleteHabit(nameOrId: String): HabitOpResult
    suspend fun saveNightlyJournal(mood: String, wins: String, notes: String, syncObsidian: Boolean = false): HabitOpResult
}
