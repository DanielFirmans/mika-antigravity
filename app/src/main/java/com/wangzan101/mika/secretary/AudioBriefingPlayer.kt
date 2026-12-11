package com.wangzan101.mika.secretary

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Offline zero-quota TextToSpeech player for reading Morning/Evening Briefings
 * and meeting minutes aloud.
 */
class AudioBriefingPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingText: String? = null

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (tts == null) {
            pendingText = clean
            initTts()
            return
        }
        if (!ready) {
            pendingText = clean
            return
        }
        playInternal(clean)
    }

    fun stop() {
        pendingText = null
        runCatching { tts?.stop() }
        _speaking.value = false
    }

    fun release() {
        pendingText = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        ready = false
        _speaking.value = false
    }

    private fun initTts() {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ready = true
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _speaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _speaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _speaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _speaking.value = false
                    }
                })
                pendingText?.let { queued ->
                    pendingText = null
                    playInternal(queued)
                }
            } else {
                ready = false
                _speaking.value = false
            }
        }
    }

    private fun playInternal(text: String) {
        val engine = tts ?: return
        _speaking.value = true
        // Android TTS has a per-utterance limit (~4000 chars); chunk by paragraphs cleanly.
        val chunks = text.chunked(3200)
        chunks.forEachIndexed { idx, chunk ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            engine.speak(chunk, mode, null, "brief-${UUID.randomUUID()}")
        }
    }
}
