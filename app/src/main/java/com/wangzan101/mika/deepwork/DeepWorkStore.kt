package com.wangzan101.mika.deepwork

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class DeepWorkPhase { Idle, Focus, Break }

@Serializable
data class DeepWorkSessionLog(
    val id: String,
    val label: String,
    val focusMinutes: Int,
    val completedAtMs: Long,
    val dndUsed: Boolean = false,
)

@Serializable
data class DeepWorkPersistedState(
    val autoDnd: Boolean = true,
    val socialShield: Boolean = true,
    val customFocusMinutes: Int = 25,
    val customBreakMinutes: Int = 5,
    val blockedPackages: List<String> = DEFAULT_BLOCKED_PACKAGES,
    val sessions: List<DeepWorkSessionLog> = emptyList(),
) {
    companion object {
        val DEFAULT_BLOCKED_PACKAGES = listOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "com.instagram.android",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.twitter.android",
            "com.facebook.katana",
            "com.discord",
        )
    }
}

data class DeepWorkPreset(
    val id: String,
    val label: String,
    val focusMinutes: Int,
    val breakMinutes: Int,
)

object DeepWorkPresets {
    val ALL = listOf(
        DeepWorkPreset("p25", "Pomodoro 25/5", 25, 5),
        DeepWorkPreset("p50", "Deep Work 50/10", 50, 10),
        DeepWorkPreset("p90", "Ultra Sprint 90/15", 90, 15),
    )
}

class DeepWorkStore(private val baseDir: File) {
    private val file = File(baseDir, "deepwork.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<DeepWorkPersistedState> = _state.asStateFlow()

    private fun load(): DeepWorkPersistedState {
        if (!file.isFile) return DeepWorkPersistedState()
        return runCatching {
            json.decodeFromString(DeepWorkPersistedState.serializer(), file.readText())
        }.getOrDefault(DeepWorkPersistedState())
    }

    fun current(): DeepWorkPersistedState = _state.value

    fun update(transform: (DeepWorkPersistedState) -> DeepWorkPersistedState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.write(file, json.encodeToString(DeepWorkPersistedState.serializer(), next), durable = false)
            }
        }
    }

    companion object {
        fun isSocialPackageBlocked(
            phase: DeepWorkPhase,
            running: Boolean,
            shieldEnabled: Boolean,
            blockedPackages: List<String>,
            packageName: String,
        ): Boolean = phase == DeepWorkPhase.Focus && running && shieldEnabled && packageName in blockedPackages
    }
}
