package com.wangzan101.mika.downloads

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/** Persistent JSON store for Prism-style universal download queue, history, and custom folder preferences. */
class DownloadStore(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<DownloadPersistedState> = _state.asStateFlow()

    private fun loadInitial(): DownloadPersistedState {
        if (!file.isFile) return DownloadPersistedState()
        val loaded = runCatching {
            json.decodeFromString(DownloadPersistedState.serializer(), file.readText())
        }.getOrDefault(DownloadPersistedState())
        // Interrupted in-flight downloads become Paused across app restarts so users can resume reliably.
        val recovered = loaded.items.map { item ->
            if (item.isActive) item.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
            else item
        }
        return loaded.copy(items = recovered)
    }

    fun current(): DownloadPersistedState = _state.value

    fun setCustomFolder(treeUri: String, label: String) = update { cur ->
        cur.copy(config = cur.config.copy(customFolderUri = treeUri, customFolderLabel = label))
    }

    fun clearCustomFolder() = update { cur ->
        cur.copy(config = cur.config.copy(customFolderUri = null, customFolderLabel = null))
    }

    fun setParallelSegments(segments: Int) = update { cur ->
        cur.copy(config = cur.config.copy(parallelSegments = segments.coerceIn(1, 16)))
    }

    fun setClipboardMonitor(enabled: Boolean) = update { cur ->
        cur.copy(config = cur.config.copy(clipboardMonitor = enabled))
    }

    fun setWifiOnly(enabled: Boolean) = update { cur ->
        cur.copy(config = cur.config.copy(wifiOnly = enabled))
    }

    fun setExtractSocialVideo(enabled: Boolean) = update { cur ->
        cur.copy(config = cur.config.copy(extractSocialVideo = enabled))
    }

    fun setSpeedLimit(enabled: Boolean, bytesPerSec: Long? = null) = update { cur ->
        cur.copy(
            config = cur.config.copy(
                speedLimitEnabled = enabled,
                speedLimitBytesPerSec = (bytesPerSec ?: cur.config.speedLimitBytesPerSec).coerceIn(64L * 1024L, 100L * 1024L * 1024L),
            ),
        )
    }

    fun upsertItem(item: DownloadItem) = update { cur ->
        val stamped = item.copy(
            createdAtMs = if (item.createdAtMs > 0L) item.createdAtMs else clock(),
            updatedAtMs = clock(),
        )
        val rest = cur.items.filterNot { it.id == item.id }
        val next = (listOf(stamped) + rest).take(MAX_HISTORY_ITEMS)
        cur.copy(items = next)
    }

    fun updateItem(id: String, persist: Boolean = true, transform: (DownloadItem) -> DownloadItem) {
        synchronized(lock) {
            val cur = _state.value
            var changed = false
            val nextItems = cur.items.map { item ->
                if (item.id == id) {
                    changed = true
                    transform(item).copy(updatedAtMs = clock())
                } else item
            }
            if (!changed) return
            val next = cur.copy(items = nextItems)
            _state.value = next
            if (persist) writeState(next)
        }
    }

    fun removeItem(id: String) = update { cur ->
        cur.copy(items = cur.items.filterNot { it.id == id })
    }

    fun clearFinished() = update { cur ->
        cur.copy(items = cur.items.filter { it.isActive || it.status == DownloadStatus.Paused })
    }

    private fun update(transform: (DownloadPersistedState) -> DownloadPersistedState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            writeState(next)
        }
    }

    private fun writeState(state: DownloadPersistedState) {
        runCatching {
            settingsDir.mkdirs()
            AtomicFiles.write(file, json.encodeToString(DownloadPersistedState.serializer(), state), durable = false)
        }
    }

    companion object {
        private const val FILE_NAME = "universal-downloads.json"
        private const val MAX_HISTORY_ITEMS = 120
    }
}
