package com.wangzan101.mika.antigravity

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class AgyAccountRecord(
    val id: String,
    val label: String,
    val addedAtMs: Long = 0L,
)

/**
 * Plain JSON metadata store for multi-account Antigravity CLI profiles (e.g., Google Pro + Ultra).
 * Stores only display labels and opaque account IDs; OAuth tokens live inside isolated sandbox homes.
 */
class AgyAccountStore(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val listSer = ListSerializer(AgyAccountRecord.serializer())
    private val lock = Any()
    private var records: List<AgyAccountRecord> = loadInitial()

    private fun loadInitial(): List<AgyAccountRecord> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(listSer, file.readText())
        }.getOrDefault(emptyList())
    }

    /** Ensures legacy single-account default tokens appear as an editable Pro profile on first load. */
    fun migrateDefaultIfNeeded(hasDefaultToken: Boolean): List<AgyAccountRecord> = synchronized(lock) {
        if (records.isEmpty() && hasDefaultToken) {
            records = listOf(AgyAccountRecord(AgyPaths.DEFAULT_ACCOUNT_ID, "Google Pro", clock()))
            persist()
        }
        records
    }

    fun list(): List<AgyAccountRecord> = synchronized(lock) { records }

    fun get(id: String): AgyAccountRecord? = synchronized(lock) {
        records.firstOrNull { it.id == id }
    }

    fun addOrUpdate(id: String, label: String): AgyAccountRecord = synchronized(lock) {
        val cleanId = id.trim().ifEmpty { AgyPaths.DEFAULT_ACCOUNT_ID }
        val cleanLabel = label.trim().ifEmpty { "Antigravity" }
        val existing = records.firstOrNull { it.id == cleanId }
        val rec = existing?.copy(label = cleanLabel) ?: AgyAccountRecord(cleanId, cleanLabel, clock())
        records = if (existing != null) {
            records.map { if (it.id == cleanId) rec else it }
        } else {
            records + rec
        }
        persist()
        rec
    }

    fun rename(id: String, label: String): AgyAccountRecord? = synchronized(lock) {
        val cleanLabel = label.trim().ifEmpty { return null }
        val existing = records.firstOrNull { it.id == id } ?: return null
        val updated = existing.copy(label = cleanLabel)
        records = records.map { if (it.id == id) updated else it }
        persist()
        updated
    }

    fun remove(id: String) = synchronized(lock) {
        val next = records.filterNot { it.id == id }
        if (next.size != records.size) {
            records = next
            persist()
        }
    }

    fun nextAccountId(): String = synchronized(lock) {
        if (records.none { it.id == AgyPaths.DEFAULT_ACCOUNT_ID }) {
            AgyPaths.DEFAULT_ACCOUNT_ID
        } else {
            "acc-" + UUID.randomUUID().toString().take(8)
        }
    }

    private fun persist() {
        settingsDir.mkdirs()
        AtomicFiles.write(file, json.encodeToString(listSer, records), durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
    }

    companion object {
        const val FILE_NAME = "agy-accounts.json"
    }
}
