package com.wangzan101.mika.secretary

import android.content.Intent
import android.provider.CalendarContract
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.diag.MikaLog
import com.wangzan101.mika.i18n.AppLanguage
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.obsidian.MeetingNoteInput
import com.wangzan101.mika.obsidian.ObsidianMarkdown
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.modelFor
import com.wangzan101.mika.voice.Wav
import com.wangzan101.mika.voice.model.VoiceModelEnvironment
import com.wangzan101.mika.voice.ondevice.OnDeviceEngines
import com.wangzan101.mika.voice.ondevice.OnDeviceLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Coordinates Personal Secretary meeting recording, offline chunked `sherpa-onnx` transcription,
 * structured AI minutes (cloud or offline Local AI), Obsidian sync, and 1-tap Calendar events.
 */
class MeetingManager(private val app: MikaApp) {
    val store = MeetingStore(File(app.filesDir, "meetings"))

    private val _busyMeetingId = MutableStateFlow<String?>(null)
    val busyMeetingId: StateFlow<String?> = _busyMeetingId.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun startRecording(title: String = ""): String {
        val id = UUID.randomUUID().toString().take(12)
        val cleanTitle = title.trim().ifEmpty {
            tr(R.string.meeting_default_title, ObsidianMarkdown.formatDateTime(System.currentTimeMillis()))
        }
        val audioFile = store.audioFileFor(id)
        MeetingRecorderService.start(app, id, cleanTitle, audioFile)
        return id
    }

    fun togglePause() {
        MeetingRecorderService.togglePause(app)
    }

    fun addBookmark(note: String = "") {
        val elapsed = MeetingRecorderService.state.value.elapsedMs
        val clean = note.trim().ifEmpty { formatDuration(elapsed) }
        MeetingRecorderService.addBookmark(app, clean)
    }

    suspend fun stopAndSave(): MeetingRecord? {
        val snap = MeetingRecorderService.state.value
        if (!snap.recording && snap.meetingId == null) return null
        val id = snap.meetingId ?: return null
        val audioPath = snap.outputPath ?: store.audioFileFor(id).absolutePath
        val started = snap.startedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        val elapsed = snap.elapsedMs
        val bookmarks = snap.bookmarks
        val title = snap.title.ifBlank { tr(R.string.meeting_default_title, ObsidianMarkdown.formatDateTime(started)) }

        MeetingRecorderService.stop(app)
        withContext(Dispatchers.IO) {
            var waited = 0L
            while (MeetingRecorderService.state.value.recording && waited < 2000L) {
                delay(100)
                waited += 100
            }
        }
        val record = MeetingRecord(
            id = id,
            title = title,
            startedAtMs = started,
            durationMs = elapsed,
            audioPath = audioPath,
            bookmarks = bookmarks,
        )
        store.upsert(record)
        return record
    }

    suspend fun transcribeOffline(meetingId: String): Result<String> = withContext(Dispatchers.IO) {
        val record = store.get(meetingId) ?: return@withContext Result.failure(IllegalStateException("Meeting not found"))
        val audioFile = File(record.audioPath)
        if (!audioFile.isFile || audioFile.length() <= 44L) {
            return@withContext Result.failure(IllegalStateException(tr(R.string.meeting_audio_empty)))
        }
        _busyMeetingId.value = meetingId
        _statusMessage.value = tr(R.string.meeting_transcribing)
        try {
            val env = VoiceModelEnvironment.get(app)
            val packs = env.voicePacks
            val catalog = env.voicePackCatalog?.invoke()
            val installedPack = if (packs != null && catalog != null) {
                catalog.packs.firstNotNullOfOrNull { entry -> packs.installedAny(entry) }
            } else null

            if (installedPack == null) {
                return@withContext Result.failure(IllegalStateException(tr(R.string.meeting_no_voice_pack)))
            }

            val pcm = Wav.decode(audioFile.readBytes())
            if (pcm.isEmpty()) {
                return@withContext Result.failure(IllegalStateException(tr(R.string.meeting_audio_empty)))
            }
            val appLang = AppLanguage.current(app).tag
            val langCode = OnDeviceLanguage.pick(appLang, installedPack.entry.languages)
            val engine = OnDeviceEngines.shared.engine(installedPack)
            val chunkSamples = Wav.RATE * CHUNK_SECONDS
            val parts = ArrayList<String>()
            var offset = 0
            while (offset < pcm.size) {
                val end = (offset + chunkSamples).coerceAtMost(pcm.size)
                val slice = pcm.copyOfRange(offset, end)
                val piece = engine.transcribe(slice, langCode).trim()
                if (piece.isNotEmpty()) parts += piece
                offset = end
            }
            val transcript = parts.joinToString(" ").trim()
            store.update(meetingId) { it.copy(transcript = transcript) }
            Result.success(transcript)
        } catch (e: Exception) {
            MikaLog.w(TAG, "Offline transcription failed", e)
            Result.failure(e)
        } finally {
            _busyMeetingId.value = null
            _statusMessage.value = null
        }
    }

    suspend fun generateMinutes(meetingId: String): Result<String> = withContext(Dispatchers.IO) {
        val record = store.get(meetingId) ?: return@withContext Result.failure(IllegalStateException("Meeting not found"))
        if (record.transcript.isBlank() && record.bookmarks.isEmpty()) {
            return@withContext Result.failure(IllegalStateException(tr(R.string.meeting_need_transcript)))
        }
        val model = ProviderStore.get(app).modelFor(ModelRole.Main)
            ?: return@withContext Result.failure(IllegalStateException(tr(R.string.meeting_no_model)))

        _busyMeetingId.value = meetingId
        _statusMessage.value = tr(R.string.meeting_generating_minutes)
        try {
            val bookmarksText = if (record.bookmarks.isEmpty()) "None"
            else record.bookmarks.joinToString("\n") { "- [${formatDuration(it.offsetMs)}] ${it.note}" }
            val system = """
                You are an expert executive secretary. Summarize the meeting cleanly in clear Markdown matching the language of the transcript (Indonesian or English if unclear).
                Required sections:
                ## Executive Summary
                ## Key Decisions
                ## Action Items
                (list every concrete action item using Markdown task checkboxes `- [ ] Owner / Task`)
                ## Follow-Up
            """.trimIndent()
            val prompt = buildString {
                append("Title: ").append(record.title).append('\n')
                append("Duration: ").append(formatDuration(record.durationMs)).append('\n')
                append("Highlighted Bookmarks:\n").append(bookmarksText).append("\n\n")
                append("Transcript:\n").append(record.transcript.ifBlank { "(No speech transcript; rely on highlighted bookmarks)" })
            }
            val reply = model.complete(system, listOf(Message(Role.User, listOf(Part.Text(prompt)), Author.User)), emptyList())
            val md = reply.parts.filterIsInstance<Part.Text>().joinToString("") { it.text }.trim()
            val actions = md.lineSequence()
                .map { it.trim() }
                .filter { it.startsWith("- [ ] ") }
                .map { it.removePrefix("- [ ] ").trim() }
                .filter { it.isNotEmpty() }
                .toList()
            val updated = store.update(meetingId) {
                it.copy(minutesMarkdown = md, actionItems = actions)
            }
            if (updated != null && app.obsidian.settings.current().let { it.enabled && it.syncMeetings }) {
                val synced = syncRecordToObsidian(updated)
                if (synced) store.update(meetingId) { it.copy(syncedToObsidian = true) }
            }
            Result.success(md)
        } catch (e: Exception) {
            MikaLog.w(TAG, "Minutes generation failed", e)
            Result.failure(e)
        } finally {
            _busyMeetingId.value = null
            _statusMessage.value = null
        }
    }

    suspend fun syncToObsidian(meetingId: String): Boolean {
        val record = store.get(meetingId) ?: return false
        val ok = syncRecordToObsidian(record)
        if (ok) store.update(meetingId) { it.copy(syncedToObsidian = true) }
        return ok
    }

    private suspend fun syncRecordToObsidian(record: MeetingRecord): Boolean {
        val input = MeetingNoteInput(
            id = record.id,
            title = record.title,
            startedAtMs = record.startedAtMs,
            durationMs = record.durationMs,
            bookmarks = record.bookmarks.map { "[${formatDuration(it.offsetMs)}] ${it.note}" },
            transcript = record.transcript,
            minutesMarkdown = record.minutesMarkdown,
        )
        return app.obsidian.syncMeeting(input)
    }

    fun calendarInsertIntent(record: MeetingRecord): Intent =
        Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Follow-up: ${record.title}")
            val desc = buildString {
                if (record.actionItems.isNotEmpty()) {
                    append("Action Items:\n")
                    record.actionItems.forEach { append("- ").append(it).append('\n') }
                    append('\n')
                }
                if (record.minutesMarkdown.isNotBlank()) {
                    append(record.minutesMarkdown.take(1500))
                }
            }
            putExtra(CalendarContract.Events.DESCRIPTION, desc)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

    fun deleteMeeting(id: String) {
        store.delete(id)
    }

    companion object {
        private const val TAG = "MikaMeeting"
        private const val CHUNK_SECONDS = 25

        fun formatDuration(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val m = totalSec / 60L
            val s = totalSec % 60L
            return String.format("%02d:%02d", m, s)
        }
    }
}
