package com.wangzan101.mika.secretary

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.MainActivity
import com.wangzan101.mika.voice.Wav
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.sqrt

data class MeetingRecState(
    val recording: Boolean = false,
    val paused: Boolean = false,
    val meetingId: String? = null,
    val title: String = "",
    val startedAtMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val level: Float = 0f,
    val bookmarks: List<MeetingBookmark> = emptyList(),
    val outputPath: String? = null,
)

/**
 * Microphone foreground service that continuously streams 16kHz mono PCM to a WAV file
 * while supporting live important-point bookmarks and background recording.
 */
class MeetingRecorderService : Service() {
    @Volatile private var running = false
    @Volatile private var paused = false
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_MEETING_ID) ?: return START_NOT_STICKY
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val outPath = intent.getStringExtra(EXTRA_OUTPUT_PATH) ?: return START_NOT_STICKY
                startForegroundCompat()
                startCapture(id, title, File(outPath))
            }
            ACTION_PAUSE_RESUME -> {
                paused = !paused
                _state.update { it.copy(paused = paused) }
            }
            ACTION_BOOKMARK -> {
                val label = intent.getStringExtra(EXTRA_BOOKMARK_NOTE).orEmpty()
                val offset = _state.value.elapsedMs
                _state.update { cur ->
                    cur.copy(bookmarks = cur.bookmarks + MeetingBookmark(offset, label))
                }
            }
            ACTION_STOP -> {
                stopCapture()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm?.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.meeting_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            )
            nm?.createNotificationChannel(channel)
        }
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_MEETING, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 4201, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif: Notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.meeting_notif_title))
            .setContentText(getString(R.string.meeting_notif_body))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startCapture(id: String, title: String, outFile: File) {
        if (running) return
        running = true
        paused = false
        val started = System.currentTimeMillis()
        _state.value = MeetingRecState(
            recording = true,
            paused = false,
            meetingId = id,
            title = title,
            startedAtMs = started,
            elapsedMs = 0L,
            level = 0f,
            bookmarks = emptyList(),
            outputPath = outFile.absolutePath,
        )

        worker = thread(isDaemon = true, name = "meeting-recorder") {
            outFile.parentFile?.mkdirs()
            val minBuf = AudioRecord.getMinBufferSize(Wav.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(3200)
            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    Wav.RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 4,
                )
            }.getOrNull()
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { recorder?.release() }
                running = false
                _state.update { it.copy(recording = false, level = 0f) }
                stopSelf()
                return@thread
            }

            var totalPcmBytes = 0L
            try {
                FileOutputStream(outFile).use { out ->
                    out.write(ByteArray(44))
                    recorder.startRecording()
                    val shortBuf = ShortArray(Wav.RATE / 20) // 50ms chunks
                    val byteBuf = ByteArray(shortBuf.size * 2)
                    while (running) {
                        val n = recorder.read(shortBuf, 0, shortBuf.size)
                        if (n <= 0) break
                        if (paused) {
                            _state.update { it.copy(level = 0f) }
                            continue
                        }
                        var sumSq = 0.0
                        for (i in 0 until n) {
                            val s = shortBuf[i].toInt()
                            sumSq += (s * s).toDouble()
                            byteBuf[i * 2] = (s and 0xFF).toByte()
                            byteBuf[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                        }
                        out.write(byteBuf, 0, n * 2)
                        totalPcmBytes += n * 2L
                        val rms = sqrt(sumSq / n) / 32768.0
                        val level = (rms * 4.0).toFloat().coerceIn(0f, 1f)
                        val elapsedMs = (totalPcmBytes / 2L) * 1000L / Wav.RATE
                        _state.update { it.copy(elapsedMs = elapsedMs, level = level) }
                    }
                }
                writeWavHeader(outFile, totalPcmBytes)
            } catch (_: Exception) {
                runCatching { writeWavHeader(outFile, totalPcmBytes) }
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                _state.update { it.copy(recording = false, paused = false, level = 0f) }
            }
        }
    }

    private fun stopCapture() {
        running = false
        runCatching { worker?.join(1500) }
        worker = null
    }

    private fun writeWavHeader(file: File, pcmBytes: Long) {
        if (!file.isFile) return
        val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
        hdr.putInt((36L + pcmBytes).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
        hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
        hdr.putInt(16) // PCM chunk size
        hdr.putShort(1) // PCM format
        hdr.putShort(1) // Mono
        hdr.putInt(Wav.RATE)
        hdr.putInt(Wav.RATE * 2) // Byte rate
        hdr.putShort(2) // Block align
        hdr.putShort(16) // Bits per sample
        hdr.put("data".toByteArray(Charsets.US_ASCII))
        hdr.putInt(pcmBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(hdr.array())
        }
    }

    companion object {
        private const val CHANNEL_ID = "mika_meeting_rec"
        private const val NOTIF_ID = 4201
        private const val ACTION_START = "com.wangzan101.mika.secretary.START"
        private const val ACTION_PAUSE_RESUME = "com.wangzan101.mika.secretary.PAUSE_RESUME"
        private const val ACTION_BOOKMARK = "com.wangzan101.mika.secretary.BOOKMARK"
        private const val ACTION_STOP = "com.wangzan101.mika.secretary.STOP"
        private const val EXTRA_MEETING_ID = "meeting_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_OUTPUT_PATH = "output_path"
        private const val EXTRA_BOOKMARK_NOTE = "bookmark_note"

        private val _state = MutableStateFlow(MeetingRecState())
        val state: StateFlow<MeetingRecState> = _state.asStateFlow()

        fun start(context: Context, meetingId: String, title: String, outFile: File) {
            val intent = Intent(context, MeetingRecorderService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_MEETING_ID, meetingId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_OUTPUT_PATH, outFile.absolutePath)
            }
            context.startForegroundService(intent)
        }

        fun togglePause(context: Context) {
            context.startService(Intent(context, MeetingRecorderService::class.java).apply { action = ACTION_PAUSE_RESUME })
        }

        fun addBookmark(context: Context, note: String = "") {
            context.startService(Intent(context, MeetingRecorderService::class.java).apply {
                action = ACTION_BOOKMARK
                putExtra(EXTRA_BOOKMARK_NOTE, note)
            })
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MeetingRecorderService::class.java).apply { action = ACTION_STOP })
        }
    }
}
