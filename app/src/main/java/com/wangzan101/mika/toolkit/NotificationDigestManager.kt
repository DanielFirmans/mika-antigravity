package com.wangzan101.mika.toolkit

import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.model.Author
import com.wangzan101.mika.core.model.Message
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.model.Role
import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.settings.ProviderStore
import com.wangzan101.mika.settings.modelFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class DigestNoticeItem(
    val id: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val timestampMs: Long,
)

/**
 * Buffers recent notifications (when Notification Access is active) for 1-tap AI Digest
 * summaries and suggested quick replies without polluting main AI memory.
 */
class NotificationDigestManager(private val app: MikaApp) {
    private val file = File(File(app.filesDir, "toolkit"), "notif-digest.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<DigestNoticeItem>> = _items.asStateFlow()

    private fun load(): List<DigestNoticeItem> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(DigestNoticeItem.serializer()), file.readText())
        }.getOrDefault(emptyList())
    }

    fun recordNotification(packageName: String, title: String, body: String) {
        if (packageName == app.packageName) return
        val cleanTitle = title.trim()
        val cleanBody = body.trim()
        if (cleanTitle.isEmpty() && cleanBody.isEmpty()) return
        val appLabel = runCatching {
            val pm = app.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName.substringAfterLast('.'))

        val now = System.currentTimeMillis()
        val entry = DigestNoticeItem(
            id = "nd_${now}_${cleanTitle.hashCode()}",
            packageName = packageName,
            appLabel = appLabel,
            title = cleanTitle.take(100),
            body = cleanBody.take(300),
            timestampMs = now,
        )
        synchronized(lock) {
            val cutoff = now - KEEP_MS
            val deduped = _items.value
                .filter { it.timestampMs >= cutoff }
                .filterNot { it.packageName == entry.packageName && it.title == entry.title && it.body == entry.body }
            val next = (listOf(entry) + deduped).take(120)
            _items.value = next
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.write(file, json.encodeToString(ListSerializer(DigestNoticeItem.serializer()), next), durable = false)
            }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            _items.value = emptyList()
            runCatching { file.delete() }
        }
    }

    fun buildOfflineSummary(): String {
        val list = _items.value
        if (list.isEmpty()) return "Belum ada notifikasi baru yang tercatat."
        val grouped = list.groupBy { it.appLabel }
        val df = SimpleDateFormat("HH:mm", Locale.getDefault())
        return buildString {
            appendLine("Ringkasan ${list.size} notifikasi terbaru (${grouped.size} aplikasi):")
            grouped.entries.take(8).forEach { (appName, items) ->
                val latest = items.first()
                appendLine("- **$appName (${items.size})** [${df.format(Date(latest.timestampMs))}]: ${latest.title} — ${latest.body.take(90)}")
            }
        }
    }

    suspend fun generateAiDigest(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val list = _items.value.take(35)
            if (list.isEmpty()) return@runCatching "Belum ada notifikasi masuk untuk dirangkum."
            val model = ProviderStore.get(app).modelFor(ModelRole.Light)
                ?: ProviderStore.get(app).modelFor(ModelRole.Main)
                ?: app.localAi.buildOfflineFallbackModel()
                ?: return@runCatching buildOfflineSummary()

            val payload = list.joinToString("\n") { "[${it.appLabel}] ${it.title}: ${it.body}" }
            val sys = "You are Mika Personal Assistant. Summarize the notifications concisely into: 1) Urgent / Action Needed, 2) Chat & Personal Summary, 3) Suggested Short Replies. Reply in the user's primary language naturally."
            val reply = model.complete(sys, listOf(Message(Role.User, listOf(Part.Text(payload)), Author.User)), emptyList())
            reply.parts.filterIsInstance<Part.Text>().joinToString("\n") { it.text }.trim().ifEmpty { buildOfflineSummary() }
        }
    }

    companion object {
        private const val KEEP_MS = 24L * 60L * 60L * 1000L
    }
}
