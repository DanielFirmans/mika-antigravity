package com.wangzan101.mika.shizuku

import android.content.ContentValues
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Environment
import android.provider.MediaStore
import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val versionName: String,
    val sourceApkPath: String,
    val sizeMb: Double,
)

/**
 * Safe Power-User Shizuku / Shell Utilities (no destructive uninstall/freeze):
 * - Export any installed app's APK backup into `Download/MikaBackups/`
 * - Inspect top RAM/background processes read-only via `dumpsys meminfo`
 * - Quick-preset Screen Timeout & System Animation Scales
 */
class ShizukuToolsManager(private val app: MikaApp) {
    fun isShellConnected(): Boolean = app.phone.hub.shell.value != null

    suspend fun listUserApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = app.packageManager
        runCatching {
            pm.getInstalledApplications(0)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .mapNotNull { info ->
                    val src = info.publicSourceDir ?: info.sourceDir ?: return@mapNotNull null
                    val f = File(src)
                    val ver = runCatching { pm.getPackageInfo(info.packageName, 0).versionName.orEmpty() }.getOrDefault("")
                    val label = pm.getApplicationLabel(info).toString()
                    InstalledAppInfo(
                        packageName = info.packageName,
                        label = label,
                        versionName = ver.ifEmpty { "1.0" },
                        sourceApkPath = src,
                        sizeMb = if (f.isFile) f.length() / (1024.0 * 1024.0) else 0.0,
                    )
                }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    suspend fun exportApkToDownloads(context: Context, item: InstalledAppInfo): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val srcFile = File(item.sourceApkPath)
            if (!srcFile.isFile) throw IllegalStateException("APK source not readable")
            val clean = "${item.label}_${item.versionName}".replace(Regex("""[\\/:*?"<>|\s]+"""), "_") + ".apk"
            val relDir = "${Environment.DIRECTORY_DOWNLOADS}/MikaBackups"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, clean)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, relDir)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val cr = context.contentResolver
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Cannot create backup file in Downloads")
            srcFile.inputStream().use { inp ->
                cr.openOutputStream(uri)?.use { out -> inp.copyTo(out) }
            }
            cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            "/storage/emulated/0/$relDir/$clean"
        }
    }

    suspend fun setScreenTimeoutSeconds(seconds: Int): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val ms = seconds.coerceIn(15, 1800) * 1000L
            app.phone.shellManager.commandRunner.exec("settings put system screen_off_timeout $ms")
            "Screen timeout -> ${seconds}s"
        }
    }

    suspend fun setAnimationScale(scale: Float): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val s = scale.coerceIn(0f, 1.5f)
            val cmd = "settings put global window_animation_scale $s && settings put global transition_animation_scale $s && settings put global animator_duration_scale $s"
            app.phone.shellManager.commandRunner.exec(cmd)
            "Animation scale -> ${s}x"
        }
    }

    suspend fun inspectTopRamProcesses(): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val out = app.phone.shellManager.commandRunner.exec("dumpsys meminfo | grep -E \"Total RAM:|Free RAM:|Used RAM:|K: \" | head -n 18")
            out.lines().map { it.trim() }.filter { it.isNotEmpty() }
        }
    }
}
