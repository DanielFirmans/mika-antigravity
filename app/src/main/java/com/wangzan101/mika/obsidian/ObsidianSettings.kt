package com.wangzan101.mika.obsidian

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ObsidianConfig(
    val treeUri: String? = null,
    val folderLabel: String? = null,
    val enabled: Boolean = false,
    val syncChats: Boolean = true,
    val syncMemory: Boolean = true,
    val syncProfile: Boolean = true,
    val syncSkills: Boolean = true,
    val syncMeetings: Boolean = true,
    val redactSensitive: Boolean = true,
    val searchInPrompts: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
)

/** Plain JSON configuration for Obsidian Local Vault SAF mirror (`settings/obsidian-vault.json`). */
class ObsidianSettings(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _config = MutableStateFlow(loadInitial())
    val config: StateFlow<ObsidianConfig> = _config.asStateFlow()

    private fun loadInitial(): ObsidianConfig {
        if (!file.isFile) return ObsidianConfig()
        return runCatching {
            json.decodeFromString(ObsidianConfig.serializer(), file.readText())
        }.getOrDefault(ObsidianConfig())
    }

    fun current(): ObsidianConfig = _config.value

    fun setTree(uri: String, label: String) = update {
        it.copy(treeUri = uri, folderLabel = label, enabled = true)
    }

    fun clearTree() = update {
        it.copy(treeUri = null, folderLabel = null, enabled = false)
    }

    fun setEnabled(v: Boolean) = update { it.copy(enabled = v) }
    fun setSyncChats(v: Boolean) = update { it.copy(syncChats = v) }
    fun setSyncMemory(v: Boolean) = update { it.copy(syncMemory = v) }
    fun setSyncProfile(v: Boolean) = update { it.copy(syncProfile = v) }
    fun setSyncSkills(v: Boolean) = update { it.copy(syncSkills = v) }
    fun setSyncMeetings(v: Boolean) = update { it.copy(syncMeetings = v) }
    fun setRedactSensitive(v: Boolean) = update { it.copy(redactSensitive = v) }
    fun setSearchInPrompts(v: Boolean) = update { it.copy(searchInPrompts = v) }
    fun markSynced() = update { it.copy(lastSyncedAtMs = clock()) }

    private fun update(transform: (ObsidianConfig) -> ObsidianConfig) {
        synchronized(lock) {
            val next = transform(_config.value)
            if (next != _config.value) {
                settingsDir.mkdirs()
                AtomicFiles.write(file, json.encodeToString(ObsidianConfig.serializer(), next), durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
                _config.value = next
            }
        }
    }

    companion object {
        const val FILE_NAME = "obsidian-vault.json"
    }
}
