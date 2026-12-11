package com.wangzan101.mika.toolkit

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

enum class ClipKind { Url, NumberOrPrice, Text }

@Serializable
data class ClipboardEntry(
    val id: String,
    val text: String,
    val pinned: Boolean = false,
    val capturedAtMs: Long = 0L,
) {
    fun kind(): ClipKind {
        val t = text.trim()
        return when {
            t.startsWith("http://", true) || t.startsWith("https://", true) -> ClipKind.Url
            Regex("""[0-9]{4,}""").containsMatchIn(t) && t.length <= 48 -> ClipKind.NumberOrPrice
            else -> ClipKind.Text
        }
    }
}

/**
 * Smart Clipboard Guardian: stores up to 60 local clips, preserves pinned entries, clears volatile items,
 * and suggests direct contextual actions (Download, Translate, Snap & Act, Ask Mika).
 */
class ClipboardGuardianManager(private val app: MikaApp) {
    private val file = File(File(app.filesDir, "toolkit"), "clipboard-history.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<ClipboardEntry>> = _entries.asStateFlow()

    private fun load(): List<ClipboardEntry> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(ClipboardEntry.serializer()), file.readText())
        }.getOrDefault(emptyList())
    }

    fun captureCurrentClipboard(context: Context = app): ClipboardEntry? {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
        if (txt.isEmpty()) return null
        return addText(txt)
    }

    fun addText(raw: String): ClipboardEntry? {
        val clean = raw.trim().take(2000)
        if (clean.isEmpty()) return null
        var created: ClipboardEntry? = null
        synchronized(lock) {
            val existing = _entries.value.firstOrNull { it.text == clean }
            val pinned = existing?.pinned ?: false
            val entry = ClipboardEntry(
                id = existing?.id ?: "clip_${UUID.randomUUID().toString().replace("-", "").take(8)}",
                text = clean,
                pinned = pinned,
                capturedAtMs = System.currentTimeMillis(),
            )
            created = entry
            val merged = (listOf(entry) + _entries.value.filterNot { it.text == clean })
                .sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.capturedAtMs })
                .take(60)
            saveLocked(merged)
        }
        runCatching { app.scamShield.inspectIncoming("Clipboard", clean) }
        return created
    }

    fun togglePin(id: String) = synchronized(lock) {
        val next = _entries.value
            .map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
            .sortedWith(compareByDescending<ClipboardEntry> { it.pinned }.thenByDescending { it.capturedAtMs })
        saveLocked(next)
    }

    fun deleteEntry(id: String) = synchronized(lock) {
        saveLocked(_entries.value.filterNot { it.id == id })
    }

    fun clearUnpinned() = synchronized(lock) {
        saveLocked(_entries.value.filter { it.pinned })
    }

    fun copyBack(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Mika", text))
    }

    private fun saveLocked(list: List<ClipboardEntry>) {
        _entries.value = list
        runCatching {
            file.parentFile?.mkdirs()
            AtomicFiles.write(file, json.encodeToString(ListSerializer(ClipboardEntry.serializer()), list), durable = false)
        }
    }
}
