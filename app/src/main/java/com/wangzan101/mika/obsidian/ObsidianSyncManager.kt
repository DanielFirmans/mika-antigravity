package com.wangzan101.mika.obsidian

import android.net.Uri
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.diag.MikaLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ObsidianSyncStatus(
    val syncing: Boolean = false,
    val lastResultCount: Int? = null,
    val lastError: String? = null,
)

/**
 * Mirrors selected conversations, encrypted long-term memories (decrypted on export only when
 * enabled, while `memory/memory.bin` stays encrypted), profile entries, skills, meetings, and
 * daily quick captures as plain `.md` files into an Obsidian Local Vault via SAF.
 * Also provides 0-AI-quota vault keyword search and unchecked task lookup for briefings.
 */
class ObsidianSyncManager(private val app: MikaApp) {
    val settings by lazy { ObsidianSettings(File(app.filesDir, "settings")) }
    private val fs by lazy { ObsidianVaultFs(app) }
    private val syncMutex = Mutex()
    private val lastConvSync = ConcurrentHashMap<String, Long>()
    private val localNotesDir by lazy { File(app.filesDir, "quick-notes") }

    private val _status = MutableStateFlow(ObsidianSyncStatus())
    val status: StateFlow<ObsidianSyncStatus> = _status.asStateFlow()

    fun canSearchVault(): Boolean {
        val cfg = settings.current()
        return cfg.enabled && cfg.treeUri != null && cfg.searchInPrompts
    }

    private fun assistantName(): String =
        runCatching { app.personas.active()?.nickname?.takeIf { it.isNotBlank() } }.getOrNull() ?: "Mika"

    suspend fun syncAll(): Result<Int> = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val cfg = settings.current()
            val treeStr = cfg.treeUri ?: return@withContext Result.failure(IllegalStateException("Vault folder not selected"))
            val treeUri = Uri.parse(treeStr)
            _status.value = ObsidianSyncStatus(syncing = true)
            try {
                var written = 0
                val redact = cfg.redactSensitive

                if (cfg.syncChats) {
                    val store = ConversationStore.shared(app)
                    val assistant = assistantName()
                    for (summary in store.list(includeArchived = true).take(100)) {
                        val turns = store.turns(summary.id)
                        if (turns.isEmpty()) continue
                        val (name, md) = ObsidianMarkdown.formatChat(summary, turns, assistant, redact)
                        if (fs.writeMarkdown(treeUri, listOf(ROOT_DIR, CHATS_DIR), name, md)) written++
                    }
                }

                if (cfg.syncMemory) {
                    val items = runCatching {
                        app.memory.store().let { it.reloadIfNeeded(); it.items.value }
                    }.getOrDefault(emptyList())
                    val md = ObsidianMarkdown.formatMemories(items, redact)
                    if (fs.writeMarkdown(treeUri, listOf(ROOT_DIR, MEMORY_DIR), "Memories.md", md)) written++
                }

                if (cfg.syncProfile) {
                    val profile = runCatching { app.memory.profile().snapshot() }.getOrDefault(emptyList())
                    val md = ObsidianMarkdown.formatProfile(profile, redact)
                    if (fs.writeMarkdown(treeUri, listOf(ROOT_DIR, MEMORY_DIR), "Profile.md", md)) written++
                }

                if (cfg.syncSkills) {
                    val skills = runCatching { app.memory.skills().list() }.getOrDefault(emptyList())
                    for (skill in skills) {
                        val (name, md) = ObsidianMarkdown.formatSkill(skill, redact)
                        if (fs.writeMarkdown(treeUri, listOf(ROOT_DIR, SKILLS_DIR), name, md)) written++
                    }
                }

                settings.markSynced()
                _status.value = ObsidianSyncStatus(syncing = false, lastResultCount = written)
                Result.success(written)
            } catch (e: Exception) {
                MikaLog.w(TAG, "Obsidian syncAll failed", e)
                _status.value = ObsidianSyncStatus(syncing = false, lastError = e.message ?: "Sync failed")
                Result.failure(e)
            }
        }
    }

    fun syncConversationAsync(conversationId: String) {
        val cfg = settings.current()
        if (!cfg.enabled || !cfg.syncChats || cfg.treeUri == null) return
        val now = System.currentTimeMillis()
        val prev = lastConvSync[conversationId] ?: 0L
        if (now - prev < CONV_THROTTLE_MS) return
        lastConvSync[conversationId] = now
        app.appScope.launch(Dispatchers.IO) {
            runCatching {
                val treeUri = Uri.parse(cfg.treeUri)
                val store = ConversationStore.shared(app)
                val summary = store.list(includeArchived = true).firstOrNull { it.id == conversationId } ?: return@runCatching
                val turns = store.turns(conversationId)
                if (turns.isEmpty()) return@runCatching
                val (name, md) = ObsidianMarkdown.formatChat(summary, turns, assistantName(), cfg.redactSensitive)
                fs.writeMarkdown(treeUri, listOf(ROOT_DIR, CHATS_DIR), name, md)
            }
        }
    }

    suspend fun syncMeeting(input: MeetingNoteInput): Boolean = withContext(Dispatchers.IO) {
        val cfg = settings.current()
        val treeStr = cfg.treeUri ?: return@withContext false
        if (!cfg.enabled || !cfg.syncMeetings) return@withContext false
        val (name, md) = ObsidianMarkdown.formatMeeting(input, cfg.redactSensitive)
        fs.writeMarkdown(Uri.parse(treeStr), listOf(ROOT_DIR, MEETINGS_DIR), name, md)
    }

    /** Appends a quick note/task directly to today's Daily Note with ZERO AI quota cost. */
    suspend fun quickCapture(text: String, tag: String = "Note"): Result<String> = withContext(Dispatchers.IO) {
        val clean = text.trim()
        if (clean.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Empty note"))
        val now = System.currentTimeMillis()
        val fileName = "${ObsidianMarkdown.formatDate(now)}.md"
        val cfg = settings.current()
        val treeStr = cfg.treeUri

        if (treeStr != null) {
            val treeUri = Uri.parse(treeStr)
            val existing = fs.readMarkdown(treeUri, listOf(ROOT_DIR, DAILY_DIR), fileName)
            val updated = ObsidianMarkdown.appendDailyCapture(existing, clean, tag, now, cfg.redactSensitive)
            if (fs.writeMarkdown(treeUri, listOf(ROOT_DIR, DAILY_DIR), fileName, updated)) {
                return@withContext Result.success("$ROOT_DIR/$DAILY_DIR/$fileName")
            }
        }

        // Local fallback if Obsidian vault folder is not connected yet
        localNotesDir.mkdirs()
        val localFile = File(localNotesDir, fileName)
        val existingLocal = if (localFile.isFile) localFile.readText() else null
        val updatedLocal = ObsidianMarkdown.appendDailyCapture(existingLocal, clean, tag, now, cfg.redactSensitive)
        AtomicFiles.write(localFile, updatedLocal, durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
        Result.success(fileName)
    }

    /** Zero-AI-quota local keyword search across vault Markdown files & local quick notes. */
    fun searchVault(query: String, maxChars: Int = 1200): String? {
        val terms = query.lowercase()
            .split(Regex("""\W+"""))
            .map { it.trim() }
            .filter { it.length >= 3 }
            .distinct()
        if (terms.isEmpty()) return null

        val docs = ArrayList<Pair<String, String>>()
        val cfg = settings.current()
        if (cfg.enabled && cfg.treeUri != null && cfg.searchInPrompts) {
            val treeUri = Uri.parse(cfg.treeUri)
            for (dir in listOf(MEMORY_DIR, DAILY_DIR, MEETINGS_DIR, CHATS_DIR, SKILLS_DIR)) {
                if (docs.size >= MAX_SEARCH_FILES) break
                val files = fs.listMarkdownFiles(treeUri, listOf(ROOT_DIR, dir))
                for ((name, uri) in files.takeLast(8)) {
                    fs.readText(uri)?.let { docs += "$dir/$name" to it }
                }
            }
        }
        if (localNotesDir.isDirectory) {
            localNotesDir.listFiles { f -> f.isFile && f.name.endsWith(".md") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(5)
                ?.forEach { f -> runCatching { docs += "Daily/${f.name}" to f.readText() } }
        }
        if (docs.isEmpty()) return null

        data class Hit(val label: String, val line: String, val score: Int)
        val hits = ArrayList<Hit>()
        for ((label, content) in docs) {
            for (rawLine in content.lineSequence()) {
                val line = rawLine.trim()
                if (line.length < 6 || line.startsWith("---")) continue
                val lower = line.lowercase()
                var score = 0
                for (t in terms) {
                    if (t in lower) score++
                }
                if (score > 0) hits += Hit(label, line.take(180), score)
            }
        }
        if (hits.isEmpty()) return null

        val sorted = hits.sortedByDescending { it.score }
        val sb = StringBuilder()
        for (h in sorted) {
            val entry = "- [${h.label}] ${h.line}"
            val nextLen = if (sb.isEmpty()) entry.length else sb.length + 1 + entry.length
            if (nextLen > maxChars) break
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(entry)
        }
        return sb.toString().ifBlank { null }
    }

    /** Collects unchecked `- [ ] ...` action items from Daily & Meeting notes (0 AI quota). */
    fun readUncheckedTasks(limit: Int = 15): List<String> {
        val out = LinkedHashSet<String>()
        val cfg = settings.current()
        if (cfg.treeUri != null) {
            val treeUri = Uri.parse(cfg.treeUri)
            for (sub in listOf(DAILY_DIR, MEETINGS_DIR)) {
                for ((_, uri) in fs.listMarkdownFiles(treeUri, listOf(ROOT_DIR, sub)).takeLast(10)) {
                    val text = fs.readText(uri) ?: continue
                    collectTodos(text, out, limit)
                    if (out.size >= limit) return out.toList()
                }
            }
        }
        if (localNotesDir.isDirectory) {
            localNotesDir.listFiles { f -> f.isFile && f.name.endsWith(".md") }
                ?.sortedByDescending { it.lastModified() }
                ?.take(5)
                ?.forEach { f ->
                    runCatching { collectTodos(f.readText(), out, limit) }
                    if (out.size >= limit) return out.toList()
                }
        }
        return out.toList()
    }

    private fun collectTodos(text: String, out: MutableSet<String>, limit: Int) {
        for (raw in text.lineSequence()) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("- [ ] ")) {
                val clean = trimmed.removePrefix("- [ ] ").trim()
                if (clean.isNotEmpty()) {
                    out += clean
                    if (out.size >= limit) return
                }
            }
        }
    }

    companion object {
        private const val TAG = "MikaObsidian"
        private const val ROOT_DIR = "Mika"
        private const val CHATS_DIR = "Chats"
        private const val MEMORY_DIR = "Memory"
        private const val SKILLS_DIR = "Skills"
        private const val DAILY_DIR = "Daily"
        private const val MEETINGS_DIR = "Meetings"
        private const val MAX_SEARCH_FILES = 32
        private const val CONV_THROTTLE_MS = 10_000L
    }
}
