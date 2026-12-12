package com.wangzan101.mika.translator

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/** Persistent JSON settings store for Live Screen Translation (Cloud Fast vs Local AI). */
class TranslateStore(private val settingsDir: File) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _config = MutableStateFlow(loadInitial())
    val config: StateFlow<TranslateConfig> = _config.asStateFlow()

    private fun loadInitial(): TranslateConfig {
        if (!file.isFile) return TranslateConfig()
        return runCatching {
            json.decodeFromString(TranslateConfig.serializer(), file.readText())
        }.getOrDefault(TranslateConfig())
    }

    fun current(): TranslateConfig = _config.value

    fun setEngineMode(mode: TranslateEngineMode) = update { it.copy(engineMode = mode) }

    fun setTargetLanguage(language: String) = update {
        val clean = language.trim().takeIf { l -> l.isNotEmpty() } ?: "Indonesian"
        it.copy(targetLanguage = clean)
    }

    fun setAutoFallbackToLocal(enabled: Boolean) = update {
        it.copy(autoFallbackToLocal = enabled)
    }

    fun setOverlayStyle(style: TranslateOverlayStyle) = update {
        it.copy(overlayStyle = style)
    }

    fun setDisplayMode(mode: TranslateDisplayMode) = update {
        it.copy(
            displayMode = mode,
            overlayStyle = if (mode == TranslateDisplayMode.FloatingPanel) {
                TranslateOverlayStyle.FloatingPanel
            } else {
                TranslateOverlayStyle.CompactBadges
            },
        )
    }

    fun setFixedRegion(region: NormalizedRect?) = update {
        it.copy(fixedRegion = region)
    }

    fun setOverlayOpacity(opacity: Float) = update {
        it.copy(overlayOpacity = opacity.coerceIn(0.45f, 1.0f))
    }

    fun setLiveDebounceMs(debounceMs: Long) = update {
        it.copy(liveDebounceMs = debounceMs.coerceIn(350L, 2500L))
    }

    private fun update(transform: (TranslateConfig) -> TranslateConfig) {
        synchronized(lock) {
            val next = transform(_config.value)
            _config.value = next
            runCatching {
                settingsDir.mkdirs()
                AtomicFiles.write(file, json.encodeToString(TranslateConfig.serializer(), next), durable = false)
            }
        }
    }

    companion object {
        private const val FILE_NAME = "screen-translate.json"
        val LANGUAGES = listOf(
            "Indonesian",
            "English",
            "Japanese",
            "Korean",
            "Chinese (Simplified)",
            "Arabic",
            "Spanish",
            "French",
            "German",
            "Malay",
        )
    }
}
