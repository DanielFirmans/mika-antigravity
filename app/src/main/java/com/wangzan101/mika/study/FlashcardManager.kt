package com.wangzan101.mika.study

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.phone.a11y.PhoneOcr
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.modelFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Flashcard & Spaced Repetition study coach: generates Q&A flashcards from study notes or OCR photos
 * using Mika's AI (or offline heuristic fallback) and schedules reviews via SM-2.
 */
class FlashcardManager(private val app: MikaApp) {
    val store = FlashcardStore(File(app.filesDir, "study"))
    val state: StateFlow<FlashcardsPersistedState> = store.state

    suspend fun ocrImageUri(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return@withContext ""
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext ""
        val lines = runCatching { PhoneOcr.read(bmp.copy(Bitmap.Config.ARGB_8888, false)) }.getOrDefault(emptyList())
        if (!bmp.isRecycled) bmp.recycle()
        lines.joinToString("\n") { it.text }
    }

    suspend fun generateDeckFromText(deckTitle: String, rawNotes: String): FlashcardDeck = withContext(Dispatchers.IO) {
        val text = rawNotes.trim()
        val pairs = generatePairs(text)
        store.createDeck(deckTitle.ifBlank { "AI Study Deck" }, pairs)
    }

    private suspend fun generatePairs(text: String): List<Pair<String, String>> {
        if (text.isBlank()) return emptyList()
        val model = runCatching {
            val ps = ProviderStore.get(app)
            ps.modelFor(ModelRole.Light) ?: ps.modelFor(ModelRole.Main)
        }.getOrNull() ?: app.localAi.buildOfflineFallbackModel()

        if (model != null) {
            val sys = """
Create 5-10 concise Q&A study flashcards from the text below.
Use exact lines format:
Q: <question>
A: <concise answer>
Reply in the same language as the input. No extra commentary.
            """.trimIndent()
            val reply = runCatching {
                model.complete(sys, listOf(Message(Role.User, listOf(Part.Text(text.take(4000))), Author.User)), emptyList())
                    .parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }
            }.getOrNull().orEmpty()
            val parsed = parseQaOutput(reply)
            if (parsed.isNotEmpty()) return parsed
        }
        return offlineSplitPairs(text)
    }

    companion object {
        fun parseQaOutput(raw: String): List<Pair<String, String>> {
            val out = mutableListOf<Pair<String, String>>()
            var curQ: String? = null
            for (line in raw.lines()) {
                val t = line.trim()
                when {
                    t.startsWith("Q:", ignoreCase = true) -> curQ = t.drop(2).trim()
                    t.startsWith("A:", ignoreCase = true) && !curQ.isNullOrBlank() -> {
                        val ans = t.drop(2).trim()
                        if (ans.isNotEmpty()) out += curQ!! to ans
                        curQ = null
                    }
                }
            }
            return out
        }

        fun offlineSplitPairs(raw: String): List<Pair<String, String>> =
            raw.lines()
                .map { it.trim().trimStart('-', '*', '•', ' ') }
                .filter { it.length >= 6 }
                .take(12)
                .map { line ->
                    val colon = line.indexOf(':')
                    if (colon in 2..60) {
                        line.substring(0, colon).trim() to line.substring(colon + 1).trim()
                    } else {
                        "Apa inti dari: ${line.take(48)}...?" to line
                    }
                }
    }
}
