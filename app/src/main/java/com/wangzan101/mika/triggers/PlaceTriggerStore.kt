package com.wangzan101.mika.triggers

import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

@Serializable
enum class PlaceTriggerKind { WifiSsid, Geofence }

@Serializable
data class PlaceTriggerRule(
    val id: String,
    val name: String,
    val kind: PlaceTriggerKind,
    val enabled: Boolean = true,
    val ssid: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val radiusMeters: Int = 150,
    val routineId: String? = null,
    val dndOn: Boolean? = null,
    val mediaVolumePct: Int? = null,
    val cooldownMinutes: Int = 30,
    val lastTriggeredAtMs: Long = 0L,
)

@Serializable
data class PlaceTriggersState(
    val monitoringEnabled: Boolean = true,
    val rules: List<PlaceTriggerRule> = emptyList(),
    val lastEventNote: String = "",
)

class PlaceTriggerStore(private val baseDir: File) {
    private val file = File(baseDir, "place-triggers.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<PlaceTriggersState> = _state.asStateFlow()

    private fun load(): PlaceTriggersState {
        if (!file.isFile) return PlaceTriggersState()
        return runCatching {
            json.decodeFromString(PlaceTriggersState.serializer(), file.readText())
        }.getOrDefault(PlaceTriggersState())
    }

    fun current(): PlaceTriggersState = _state.value

    fun update(transform: (PlaceTriggersState) -> PlaceTriggersState) {
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            runCatching {
                file.parentFile?.mkdirs()
                AtomicFiles.write(file, json.encodeToString(PlaceTriggersState.serializer(), next), durable = false)
            }
        }
    }

    companion object {
        fun cleanSsid(raw: String?): String = raw?.trim()?.removePrefix("\"")?.removeSuffix("\"")?.let {
            if (it.equals("<unknown ssid>", ignoreCase = true)) "" else it
        }.orEmpty()

        fun matchesWifi(currentSsid: String, rule: PlaceTriggerRule): Boolean {
            if (!rule.enabled || rule.kind != PlaceTriggerKind.WifiSsid) return false
            val target = cleanSsid(rule.ssid)
            val actual = cleanSsid(currentSsid)
            return target.isNotEmpty() && actual.lowercase(Locale.ROOT) == target.lowercase(Locale.ROOT)
        }

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return r * c
        }

        fun matchesGeofence(lat: Double, lon: Double, rule: PlaceTriggerRule): Boolean {
            if (!rule.enabled || rule.kind != PlaceTriggerKind.Geofence) return false
            return haversineMeters(lat, lon, rule.latitude, rule.longitude) <= rule.radiusMeters.coerceAtLeast(30)
        }

        fun isCooldownReady(rule: PlaceTriggerRule, nowMs: Long): Boolean =
            nowMs - rule.lastTriggeredAtMs >= rule.cooldownMinutes.coerceAtLeast(1) * 60_000L
    }
}
