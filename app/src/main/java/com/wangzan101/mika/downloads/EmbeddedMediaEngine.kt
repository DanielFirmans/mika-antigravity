package com.wangzan101.mika.downloads

import android.content.Context
import android.os.Build
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Embedded zero-Sandbox media & torrent download engine powered directly inside the APK by
 * `youtubedl-android` (`yt-dlp`), `FFmpeg`, and `aria2c`.
 */
object EmbeddedMediaEngine {
    @Volatile
    private var initialized = false
    private val initLock = Any()

    private val MEDIA_HOST_MARKERS = listOf(
        "youtube.com",
        "youtu.be",
        "music.youtube.com",
        "instagram.com",
        "tiktok.com",
        "vt.tiktok.com",
        "vm.tiktok.com",
        "x.com",
        "twitter.com",
        "facebook.com",
        "fb.watch",
        "reddit.com",
        "v.redd.it",
        "bilibili.com",
        "b23.tv",
        "vimeo.com",
        "twitch.tv",
        "soundcloud.com",
        "dailymotion.com",
        "threads.net",
        "pinterest.com",
        "douyin.com",
    )

    fun isMagnetOrTorrentOrFtp(rawUrl: String): Boolean {
        val u = rawUrl.trim().lowercase(Locale.ROOT)
        return u.startsWith("magnet:") ||
            u.startsWith("ftp://") ||
            u.startsWith("ftps://") ||
            u.endsWith(".torrent") ||
            ".torrent?" in u
    }

    fun isMediaSiteUrl(rawUrl: String): Boolean {
        val u = rawUrl.trim().lowercase(Locale.ROOT)
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        return MEDIA_HOST_MARKERS.any { marker -> marker in u }
    }

    fun supportsArm64OrLegacyNative(): Boolean =
        Build.SUPPORTED_ABIS.any { it.contains("arm", ignoreCase = true) || it.contains("x86", ignoreCase = true) }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            val appCtx = context.applicationContext
            YoutubeDL.getInstance().init(appCtx)
            runCatching { FFmpeg.getInstance().init(appCtx) }
            runCatching { Aria2c.getInstance().init(appCtx) }
            initialized = true
        }
    }

    suspend fun updateYoutubeDl(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized(context)
            val status = YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext)
            status?.name ?: "OK"
        }
    }

    suspend fun downloadWithYoutubeDl(
        context: Context,
        rawUrl: String,
        preferredName: String?,
        audioOnly: Boolean,
        processId: String,
        workDir: File,
        onProgress: (downloadedBytesApprox: Long, progressPct: Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        if (!workDir.exists()) workDir.mkdirs()
        workDir.listFiles()?.forEach { it.deleteRecursively() }

        val template = if (!preferredName.isNullOrBlank()) {
            val base = UniversalMediaExtractor.sanitizeFileName(preferredName).substringBeforeLast('.')
            File(workDir, "$base.%(ext)s").absolutePath
        } else {
            File(workDir, "%(title).90s.%(ext)s").absolutePath
        }

        val req = YoutubeDLRequest(rawUrl.trim()).apply {
            addOption("-o", template)
            addOption("--no-playlist")
            addOption("--no-mtime")
            if (audioOnly) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
            } else {
                addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                addOption("--merge-output-format", "mp4")
            }
        }

        YoutubeDL.getInstance().execute(req, processId) { progress, _, _ ->
            if (progress >= 0f) {
                onProgress((progress * 100_000f).toLong(), progress)
            }
        }

        val outFile = workDir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            .maxByOrNull { it.length() }
            ?: throw IllegalStateException("yt-dlp finished without output file")
        outFile
    }

    suspend fun downloadWithAria2(
        context: Context,
        rawUrl: String,
        workDir: File,
        onProgress: (progressPct: Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        if (!workDir.exists()) workDir.mkdirs()
        workDir.listFiles()?.forEach { it.deleteRecursively() }

        val appCtx = context.applicationContext
        val ariaBin = findAria2Binary(appCtx)
            ?: throw IllegalStateException("Embedded aria2c binary unavailable on this ABI")
        val libDir = File(appCtx.applicationInfo.nativeLibraryDir)

        val pb = ProcessBuilder(
            ariaBin.absolutePath,
            "--dir=${workDir.absolutePath}",
            "--allow-overwrite=true",
            "--seed-time=0",
            "--bt-stop-timeout=90",
            "--max-connection-per-server=8",
            "--split=8",
            "--summary-interval=1",
            "--check-certificate=false",
            rawUrl.trim(),
        ).apply {
            redirectErrorStream(true)
            val prevLd = environment()["LD_LIBRARY_PATH"].orEmpty()
            environment()["LD_LIBRARY_PATH"] = listOf(libDir.absolutePath, ariaBin.parentFile?.absolutePath.orEmpty(), prevLd)
                .filter { it.isNotBlank() }
                .joinToString(":")
        }

        val proc = pb.start()
        val pctRx = Regex("""\((\d{1,3})%\)""")
        proc.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                val m = pctRx.find(line)
                val pct = m?.groupValues?.get(1)?.toFloatOrNull()
                if (pct != null) onProgress(pct)
            }
        }
        val code = proc.waitFor()
        if (code != 0) throw IllegalStateException("aria2c exited with code $code")

        val files = workDir.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(".aria2") }
            .toList()
        when {
            files.isEmpty() -> throw IllegalStateException("aria2c produced no files")
            files.size == 1 -> files.first()
            else -> {
                val bundle = File(workDir, "torrent_bundle_${System.currentTimeMillis()}.zip")
                ZipOutputStream(bundle.outputStream().buffered()).use { zos ->
                    files.forEach { f ->
                        val rel = f.relativeTo(workDir).invariantSeparatorsPath
                        zos.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                bundle
            }
        }
    }

    fun cancelProcess(processId: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(processId) }
    }

    private fun findAria2Binary(appCtx: Context): File? {
        val candidates = listOf(
            File(appCtx.applicationInfo.nativeLibraryDir, "libaria2c.so"),
            File(appCtx.noBackupFilesDir, "youtubedl-android/packages/aria2c/libaria2c.so"),
            File(appCtx.noBackupFilesDir, "youtubedl-android"),
            File(appCtx.filesDir, "youtubedl-android"),
        )
        for (c in candidates) {
            if (c.isFile) return c
            if (c.isDirectory) {
                val hit = c.walkTopDown().firstOrNull { it.isFile && (it.name == "aria2c" || it.name == "libaria2c.so") }
                if (hit != null) return hit
            }
        }
        return null
    }
}
