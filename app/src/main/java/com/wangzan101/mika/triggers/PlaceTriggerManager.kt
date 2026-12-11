package com.wangzan101.mika.triggers

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import androidx.core.content.ContextCompat
import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Location & Wi-Fi Place Triggers: automatically activates DND, media volume, or 1-Click Smart Routines
 * when joining a configured Wi-Fi SSID or entering a GPS geofence radius, protected by cooldown throttling.
 */
class PlaceTriggerManager(private val app: MikaApp) {
    val store = PlaceTriggerStore(File(app.filesDir, "triggers"))
    val state: StateFlow<PlaceTriggersState> = store.state

    private var callbackRegistered = false
    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            app.appScope.launch { evaluateNow() }
        }
    }

    fun startMonitoring() {
        if (callbackRegistered || !store.current().monitoringEnabled) return
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            cm.registerNetworkCallback(req, netCallback)
            callbackRegistered = true
        }
    }

    fun stopMonitoring() {
        if (!callbackRegistered) return
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(netCallback) }
        callbackRegistered = false
    }

    fun setMonitoring(enabled: Boolean) {
        store.update { it.copy(monitoringEnabled = enabled) }
        if (enabled) startMonitoring() else stopMonitoring()
    }

    fun hasLocationPermission(context: Context = app): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun currentWifiSsid(): String {
        val wm = app.applicationContext.getSystemService(WifiManager::class.java) ?: return ""
        return runCatching {
            PlaceTriggerStore.cleanSsid(wm.connectionInfo?.ssid)
        }.getOrDefault("")
    }

    @SuppressLint("MissingPermission")
    fun currentLocation(): Pair<Double, Double>? {
        if (!hasLocationPermission()) return null
        val lm = app.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        val best: Location? = providers.mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
        return best?.let { it.latitude to it.longitude }
    }

    fun addRule(rule: PlaceTriggerRule) {
        val withId = if (rule.id.isBlank()) {
            rule.copy(id = "pt_${UUID.randomUUID().toString().replace("-", "").take(8)}")
        } else rule
        store.update { it.copy(rules = it.rules + withId) }
    }

    fun toggleRule(id: String, enabled: Boolean) =
        store.update { st -> st.copy(rules = st.rules.map { if (it.id == id) it.copy(enabled = enabled) else it }) }

    fun deleteRule(id: String) =
        store.update { st -> st.copy(rules = st.rules.filterNot { it.id == id }) }

    suspend fun evaluateNow(): List<String> {
        val cur = store.current()
        if (!cur.monitoringEnabled) return emptyList()
        val now = System.currentTimeMillis()
        val ssid = currentWifiSsid()
        val loc = currentLocation()
        val logs = mutableListOf<String>()

        for (rule in cur.rules) {
            if (!PlaceTriggerStore.isCooldownReady(rule, now)) continue
            val hit = when (rule.kind) {
                PlaceTriggerKind.WifiSsid -> PlaceTriggerStore.matchesWifi(ssid, rule)
                PlaceTriggerKind.Geofence -> loc != null && PlaceTriggerStore.matchesGeofence(loc.first, loc.second, rule)
            }
            if (hit) {
                logs += runRuleActions(rule)
                store.update { st ->
                    st.copy(
                        rules = st.rules.map { if (it.id == rule.id) it.copy(lastTriggeredAtMs = now) else it },
                        lastEventNote = "Triggered: ${rule.name}",
                    )
                }
            }
        }
        return logs
    }

    suspend fun runRuleActions(rule: PlaceTriggerRule): String {
        val parts = mutableListOf<String>()
        rule.dndOn?.let { parts += app.deviceControl.setDnd(it).detail }
        rule.mediaVolumePct?.let { parts += app.deviceControl.setVolumePercent("media", it).detail }
        if (!rule.routineId.isNullOrBlank()) {
            val rt = app.routines.routines.value.firstOrNull { it.id == rule.routineId }
            if (rt != null) parts += app.routines.execute(rt)
        }
        val msg = "${rule.name}: ${parts.joinToString(" • ").ifEmpty { "Executed" }}"
        store.update { it.copy(lastEventNote = msg) }
        return msg
    }
}
