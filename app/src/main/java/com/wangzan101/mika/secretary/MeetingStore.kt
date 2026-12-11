package com.wangzan101.mika.secretary

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class MeetingBookmark(
    val offsetMs: Long,
    val note: String = "",
)

@Serializable
data class MeetingRecord(
    val id: String,
    val title: String,
    val startedAtMs: Long,
    val durationMs: Long = 0L,
    val audioPath: String,
    val bookmarks: List<MeetingBookmark> = emptyList(),
    val transcript: String = "",
    val minutesMarkdown: String = "",
    val actionItems: List<String> = emptyList(),
    val syncedToObsidian: Boolean = false,
)

/** Plain JSON repository for personal-secretary meeting recordings & notes (`meetings/meetings.json`). */
class MeetingStore(private val rootDir: File) {
    private val file = File(rootDir, FILE_NAME)
    val audioDir: File = File(rootDir, AUDIO_DIR_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ser = ListSerializer(MeetingRecord.serializer())
    private val lock = Any()
    private val _meetings = MutableStateFlow(loadInitial())
    val meetings: StateFlow<List<MeetingRecord>> = _meetings.asStateFlow()

    private fun loadInitial(): List<MeetingRecord> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(ser, file.readText()).sortedByDescending { it.startedAtMs }
        }.getOrDefault(emptyList())
    }

    fun get(id: String): MeetingRecord? = _meetings.value.firstOrNull { it.id == id }

    fun audioFileFor(id: String): File {
        audioDir.mkdirs()
        return File(audioDir, "$id.wav")
    }

    fun upsert(record: MeetingRecord) = synchronized(lock) {
        val next = (_meetings.value.filterNot { it.id == record.id } + record).sortedByDescending { it.startedAtMs }
        persist(next)
    }

    fun update(id: String, transform: (MeetingRecord) -> MeetingRecord): MeetingRecord? = synchronized(lock) {
        val cur = _meetings.value.firstOrNull { it.id == id } ?: return null
        val updated = transform(cur)
        persist(_meetings.value.map { if (it.id == id) updated else it })
        updated
    }

    fun delete(id: String) = synchronized(lock) {
        val existing = _meetings.value.firstOrNull { it.id == id }
        if (existing != null) {
            runCatching { File(existing.audioPath).delete() }
        }
        persist(_meetings.value.filterNot { it.id == id })
    }

    private fun persist(next: List<MeetingRecord>) {
        rootDir.mkdirs()
        AtomicFiles.write(file, json.encodeToString(ser, next), durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
        _meetings.value = next
    }

    companion object {
        const val FILE_NAME = "meetings.json"
        const val AUDIO_DIR_NAME = "audio"
    }
}
