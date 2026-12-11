package com.wangzan101.mika.secretary

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class BriefingConfig(
    val morningEnabled: Boolean = false,
    val morningHour: Int = 7,
    val morningMinute: Int = 30,
    val eveningEnabled: Boolean = false,
    val eveningHour: Int = 21,
    val eveningMinute: Int = 0,
    val lastBriefingTitle: String = "",
    val lastBriefingBody: String = "",
    val lastBriefingAtMs: Long = 0L,
)

/** Plain JSON configuration & cache for Morning & Evening Secretary Briefings (`settings/briefings.json`). */
class BriefingSettings(
    private val settingsDir: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val file = File(settingsDir, FILE_NAME)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _config = MutableStateFlow(loadInitial())
    val config: StateFlow<BriefingConfig> = _config.asStateFlow()

    private fun loadInitial(): BriefingConfig {
        if (!file.isFile) return BriefingConfig()
        return runCatching {
            json.decodeFromString(BriefingConfig.serializer(), file.readText())
        }.getOrDefault(BriefingConfig())
    }

    fun current(): BriefingConfig = _config.value

    fun setMorning(enabled: Boolean, hour: Int = _config.value.morningHour, minute: Int = _config.value.morningMinute) =
        update { it.copy(morningEnabled = enabled, morningHour = hour.coerceIn(0, 23), morningMinute = minute.coerceIn(0, 59)) }

    fun setEvening(enabled: Boolean, hour: Int = _config.value.eveningHour, minute: Int = _config.value.eveningMinute) =
        update { it.copy(eveningEnabled = enabled, eveningHour = hour.coerceIn(0, 23), eveningMinute = minute.coerceIn(0, 59)) }

    fun saveLastBriefing(title: String, body: String) =
        update { it.copy(lastBriefingTitle = title, lastBriefingBody = body, lastBriefingAtMs = clock()) }

    private fun update(transform: (BriefingConfig) -> BriefingConfig) {
        synchronized(lock) {
            val next = transform(_config.value)
            if (next != _config.value) {
                settingsDir.mkdirs()
                AtomicFiles.write(file, json.encodeToString(BriefingConfig.serializer(), next), durable = false, move = AtomicFiles.Move.Rename, fallback = AtomicFiles.Fallback.WriteDirect)
                _config.value = next
            }
        }
    }

    companion object {
        const val FILE_NAME = "briefings.json"
    }
}
