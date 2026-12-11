package com.wangzan101.mika.toolkit

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.core.workspace.AtomicFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar

data class AppUsageEntry(
    val packageName: String,
    val appLabel: String,
    val minutesToday: Long,
    val limitMinutes: Long?,
) {
    val overLimit: Boolean get() = limitMinutes != null && minutesToday >= limitMinutes
}

@Serializable
data class ScreenTimeReport(
    val permissionGranted: Boolean = false,
    val totalMinutesToday: Long = 0L,
    val apps: List<String> = emptyList(),
)

/**
 * Screen Time & Focus Shield using Android `UsageStatsManager` with optional daily app limits.
 */
class ScreenTimeManager(private val app: MikaApp) {
    private val limitsFile = File(File(app.filesDir, "toolkit"), "screen-time-limits.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()
    private val _limits = MutableStateFlow(loadLimits())
    val limits: StateFlow<Map<String, Long>> = _limits.asStateFlow()

    private fun loadLimits(): Map<String, Long> {
        if (!limitsFile.isFile) return emptyMap()
        return runCatching {
            json.decodeFromString(MapSerializer(String.serializer(), Long.serializer()), limitsFile.readText())
        }.getOrDefault(emptyMap())
    }

    fun hasUsageAccess(): Boolean {
        val aom = app.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = aom.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings(context: Context = app) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun setAppLimitMinutes(packageName: String, minutes: Long?) = synchronized(lock) {
        val next = _limits.value.toMutableMap()
        if (minutes == null || minutes <= 0L) next.remove(packageName) else next[packageName] = minutes
        _limits.value = next
        runCatching {
            limitsFile.parentFile?.mkdirs()
            AtomicFiles.write(limitsFile, json.encodeToString(MapSerializer(String.serializer(), Long.serializer()), next), durable = false)
        }
    }

    suspend fun queryTodayUsage(): Pair<Boolean, List<AppUsageEntry>> = withContext(Dispatchers.IO) {
        if (!hasUsageAccess()) return@withContext false to emptyList()
        val usm = app.getSystemService(UsageStatsManager::class.java) ?: return@withContext false to emptyList()
        val startCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startCal.timeInMillis, System.currentTimeMillis())
        }.getOrDefault(emptyList())

        val limitsMap = _limits.value
        val pm = app.packageManager
        val grouped = HashMap<String, Long>()
        for (u in stats) {
            val fg = u.totalTimeInForeground
            if (fg >= 30_000L && u.packageName != app.packageName) {
                grouped[u.packageName] = maxOf(grouped[u.packageName] ?: 0L, fg)
            }
        }
        val list = grouped.entries
            .sortedByDescending { it.value }
            .take(20)
            .map { (pkg, ms) ->
                val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
                    .getOrDefault(pkg.substringAfterLast('.'))
                AppUsageEntry(
                    packageName = pkg,
                    appLabel = label,
                    minutesToday = (ms / 60_000L).coerceAtLeast(1L),
                    limitMinutes = limitsMap[pkg],
                )
            }
        true to list
    }
}
