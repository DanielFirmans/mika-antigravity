package com.wangzan101.mika.localai

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class LocalInstalledModel(
    val id: String,
    val name: String,
    val fileName: String,
    val sizeBytes: Long,
    val customUri: String? = null,
    val sandboxFileName: String,
    val addedAtMs: Long = 0L,
)

@Serializable
data class LocalAiConfig(
    val autoOffline: Boolean = true,
    val smartFallback: Boolean = true,
    val activeModelId: String? = null,
    val customFolderUri: String? = null,
    val customFolderLabel: String? = null,
    val threads: Int = 4,
    val contextSize: Int = 4096,
    val models: List<LocalInstalledModel> = emptyList(),
)

/**
 * Plain JSON configuration store for offline local GGUF models (`settings/local-ai.json`).
 */
class LocalAiStore(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _config = MutableStateFlow(loadInitial())
    val config: StateFlow<LocalAiConfig> = _config.asStateFlow()

    private fun loadInitial(): LocalAiConfig {
        if (!file.isFile) return LocalAiConfig()
        return runCatching {
            json.decodeFromString(LocalAiConfig.serializer(), file.readText())
        }.getOrDefault(LocalAiConfig())
    }

    fun current(): LocalAiConfig = _config.value

    fun activeModel(): LocalInstalledModel? {
        val cfg = _config.value
        return cfg.models.firstOrNull { it.id == cfg.activeModelId } ?: cfg.models.firstOrNull()
    }

    fun upsertModel(model: LocalInstalledModel) = update { cur ->
        val filtered = cur.models.filterNot { it.id == model.id }
        val nextModels = filtered + model.copy(addedAtMs = if (model.addedAtMs > 0L) model.addedAtMs else clock())
        cur.copy(
            models = nextModels,
            activeModelId = cur.activeModelId ?: model.id,
        )
    }

    fun removeModel(id: String) = update { cur ->
        val nextModels = cur.models.filterNot { it.id == id }
        val nextActive = if (cur.activeModelId == id) nextModels.firstOrNull()?.id else cur.activeModelId
        cur.copy(models = nextModels, activeModelId = nextActive)
    }

    fun setActiveModel(id: String) = update { cur ->
        if (cur.models.any { it.id == id }) cur.copy(activeModelId = id) else cur
    }

    fun setAutoOffline(enabled: Boolean) = update { it.copy(autoOffline = enabled) }

    fun setSmartFallback(enabled: Boolean) = update { it.copy(smartFallback = enabled) }

    fun setCustomFolder(treeUri: String, label: String) = update {
        it.copy(customFolderUri = treeUri, customFolderLabel = label)
    }

    fun clearCustomFolder() = update {
        it.copy(customFolderUri = null, customFolderLabel = null)
    }

    fun setThreads(threads: Int) = update {
        it.copy(threads = threads.coerceIn(1, 8))
    }

    fun setContextSize(ctx: Int) = update {
        it.copy(contextSize = ctx.coerceIn(1024, 16384))
    }

    private fun update(transform: (LocalAiConfig) -> LocalAiConfig) {
        synchronized(lock) {
            val next = transform(_config.value)
            if (next != _config.value) {
                settingsDir.mkdirs()
                AtomicFiles.write(file, json.encodeToString(LocalAiConfig.serializer(), next), durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
                _config.value = next
            }
        }
    }

    companion object {
        const val FILE_NAME = "local-ai.json"
    }
}
