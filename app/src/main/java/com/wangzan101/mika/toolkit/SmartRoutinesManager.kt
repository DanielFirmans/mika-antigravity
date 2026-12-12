package com.wangzan101.mika.toolkit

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

@Serializable
data class SmartRoutine(
    val id: String,
    val name: String,
    val subtitle: String,
    val dndOn: Boolean? = null,
    val mediaVolumePct: Int? = null,
    val ringVolumePct: Int? = null,
    val torchOn: Boolean? = null,
    val openBriefing: Boolean = false,
    val openFinance: Boolean = false,
    val syncObsidian: Boolean = false,
)

/**
 * 1-Click Smart Routines combining hardware toggles (DND, volume, torch) and Mika productivity actions.
 */
class SmartRoutinesManager(
    toolkitDir: File,
    private val executor: suspend (SmartRoutine) -> List<String> = { emptyList() },
) {
    constructor(app: MikaApp) : this(
        toolkitDir = File(app.filesDir, "toolkit"),
        executor = { routine ->
            val logs = mutableListOf<String>()
            routine.dndOn?.let { logs += app.deviceControl.setDnd(it).detail }
            routine.mediaVolumePct?.let { logs += app.deviceControl.setVolumePercent("media", it).detail }
            routine.ringVolumePct?.let { logs += app.deviceControl.setVolumePercent("ring", it).detail }
            routine.torchOn?.let { logs += app.deviceControl.setTorch(it).detail }
            if (routine.syncObsidian) {
                app.obsidian.syncAll().onSuccess { count -> logs += "Obsidian synced ($count notes)" }
            }
            logs
        },
    )

    private val file = File(toolkitDir, "smart-routines.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _routines = MutableStateFlow(load())
    val routines: StateFlow<List<SmartRoutine>> = _routines.asStateFlow()

    private fun load(): List<SmartRoutine> {
        if (!file.isFile) {
            val defaults = defaultRoutines()
            writeFileLocked(defaults)
            return defaults
        }
        return runCatching {
            json.decodeFromString(ListSerializer(SmartRoutine.serializer()), file.readText())
        }.getOrDefault(defaultRoutines())
    }

    private fun defaultRoutines(): List<SmartRoutine> = listOf(
        SmartRoutine(
            id = "rt_morning",
            name = "Morning Start",
            subtitle = "DND Off • Ring 60% • Cek Ringkasan",
            dndOn = false,
            ringVolumePct = 60,
            mediaVolumePct = 50,
            openBriefing = true,
        ),
        SmartRoutine(
            id = "rt_focus",
            name = "Deep Focus Mode",
            subtitle = "DND On • Media Mute • Torch Off",
            dndOn = true,
            mediaVolumePct = 0,
            ringVolumePct = 0,
            torchOn = false,
        ),
        SmartRoutine(
            id = "rt_commute",
            name = "Commute / Pulang",
            subtitle = "Media 75% • Ring 80% • DND Off",
            dndOn = false,
            mediaVolumePct = 75,
            ringVolumePct = 80,
        ),
        SmartRoutine(
            id = "rt_night",
            name = "Night Wind-Down",
            subtitle = "DND On • Media 15% • Sync Obsidian",
            dndOn = true,
            mediaVolumePct = 15,
            syncObsidian = true,
        ),
    )

    fun upsert(routine: SmartRoutine) = synchronized(lock) {
        val list = _routines.value
        val exists = list.any { it.id == routine.id }
        val next = if (exists) list.map { if (it.id == routine.id) routine else it } else list + routine
        saveLocked(next)
    }

    fun delete(id: String) = synchronized(lock) {
        saveLocked(_routines.value.filterNot { it.id == id })
    }

    fun addCustom(
        name: String,
        dndOn: Boolean?,
        mediaVolumePct: Int?,
        torchOn: Boolean?,
    ): SmartRoutine {
        val rt = SmartRoutine(
            id = "custom_${UUID.randomUUID().toString().replace("-", "").take(8)}",
            name = name.trim(),
            subtitle = buildString {
                dndOn?.let { append(if (it) "DND On" else "DND Off").append(" • ") }
                mediaVolumePct?.let { append("Vol $it% • ") }
                torchOn?.let { append(if (it) "Torch On" else "Torch Off") }
            }.trimEnd(' ', '•').ifEmpty { "Custom Action" },
            dndOn = dndOn,
            mediaVolumePct = mediaVolumePct,
            torchOn = torchOn,
        )
        upsert(rt)
        return rt
    }

    suspend fun execute(routine: SmartRoutine): List<String> = executor(routine)

    private fun saveLocked(list: List<SmartRoutine>) {
        _routines.value = list
        writeFileLocked(list)
    }

    private fun writeFileLocked(list: List<SmartRoutine>) {
        runCatching {
            file.parentFile?.mkdirs()
            AtomicFiles.write(file, json.encodeToString(ListSerializer(SmartRoutine.serializer()), list), durable = false)
        }
    }
}
