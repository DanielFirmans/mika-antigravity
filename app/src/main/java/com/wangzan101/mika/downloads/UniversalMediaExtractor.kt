package com.wangzan101.mika.downloads

import android.net.Uri
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale

/**
 * Resolves any internet URL into a downloadable stream: supports direct files (APK, PDF, ZIP, GGUF,
 * MP4, images, etc.), TikTok links (watermark-free HD MP4 via TikWM or page extraction), and generic
 * HTML pages containing embedded <video>/<meta property="og:video"> media.
 */
object UniversalMediaExtractor {
    private val json = Json { ignoreUnknownKeys = true }
    private val tiktokHosts = setOf("tiktok.com", "www.tiktok.com", "vm.tiktok.com", "vt.tiktok.com", "m.tiktok.com")

    suspend fun resolve(
        client: OkHttpClient,
        rawUrl: String,
        preferredName: String? = null,
        extractSocialVideo: Boolean = true,
    ): ResolvedMediaSource = withContext(Dispatchers.IO) {
        val cleanUrl = rawUrl.trim()
        val httpUrl = cleanUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid HTTP/HTTPS URL")
        require(httpUrl.scheme == "http" || httpUrl.scheme == "https") {
            "Only http:// and https:// URLs are supported"
        }

        if (extractSocialVideo && isTikTokUrl(httpUrl)) {
            resolveTikTok(client, cleanUrl, preferredName)?.let { return@withContext it }
        }

        val probe = probeDirectUrl(client, cleanUrl)
        val lowerMime = probe.mimeType.lowercase(Locale.ROOT)
        val shouldInspectHtml = extractSocialVideo &&
            (lowerMime.startsWith("text/html") || lowerMime.startsWith("application/xhtml")) &&
            probe.totalBytes in -1L..2_500_000L

        if (shouldInspectHtml) {
            extractEmbeddedMediaFromHtml(client, probe.resolvedUrl, preferredName)?.let {
                return@withContext it
            }
        }

        val finalName = sanitizeFileName(preferredName ?: probe.fileName)
        probe.copy(fileName = finalName)
    }

    internal fun isTikTokUrl(url: HttpUrl): Boolean {
        val host = url.host.lowercase(Locale.ROOT)
        return host in tiktokHosts || host.endsWith(".tiktok.com")
    }

    private fun resolveTikTok(
        client: OkHttpClient,
        url: String,
        preferredName: String?,
    ): ResolvedMediaSource? {
        val encoded = URLEncoder.encode(url, "UTF-8")
        val apiUrl = "https://www.tikwm.com/api/?url=$encoded&hd=1"
        val req = Request.Builder()
            .url(apiUrl)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept", "application/json")
            .build()
        val bodyText = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull() ?: return null

        val root = runCatching { json.parseToJsonElement(bodyText).jsonObject }.getOrNull() ?: return null
        val code = root["code"]?.jsonPrimitive?.content?.toIntOrNull() ?: -1
        if (code != 0) return null
        val data = root["data"]?.jsonObject ?: return null
        val hdUrl = data["hdplay"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
        val playUrl = data["play"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
        val mediaUrl = hdUrl ?: playUrl ?: return null
        val title = data["title"]?.jsonPrimitive?.content?.trim().orEmpty()
        val idPart = data["id"]?.jsonPrimitive?.content?.trim().orEmpty()
        val baseTitle = sanitizeBaseName(title.ifEmpty { "tiktok_${idPart.ifEmpty { "video" }}" }).take(72)
        val finalName = sanitizeFileName(preferredName ?: "${baseTitle}_tiktok.mp4")

        val headProbe = runCatching { probeDirectUrl(client, mediaUrl) }.getOrNull()
        return ResolvedMediaSource(
            resolvedUrl = headProbe?.resolvedUrl ?: mediaUrl,
            fileName = finalName,
            mimeType = "video/mp4",
            totalBytes = headProbe?.totalBytes ?: -1L,
            acceptsRanges = headProbe?.acceptsRanges ?: true,
            etag = headProbe?.etag,
            sourceKind = if (hdUrl != null) "TikTok HD" else "TikTok",
            referer = "https://www.tikwm.com/",
        )
    }

    private fun extractEmbeddedMediaFromHtml(
        client: OkHttpClient,
        pageUrl: String,
        preferredName: String?,
    ): ResolvedMediaSource? {
        val req = Request.Builder()
            .url(pageUrl)
            .header("User-Agent", MOBILE_UA)
            .build()
        val html = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.charStream()?.use { reader ->
                    val buf = CharArray(256 * 1024)
                    val read = reader.read(buf)
                    if (read > 0) String(buf, 0, read) else null
                }
            }
        }.getOrNull() ?: return null

        val patterns = listOf(
            Regex("""<meta[^>]+property=["']og:video:secure_url["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+property=["']og:video(?::url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+name=["']twitter:player:stream["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<video[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<source[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
        )
        val rawCandidate = patterns.firstNotNullOfOrNull { rx ->
            rx.find(html)?.groupValues?.getOrNull(1)?.trim()
                ?.replace("&amp;", "&")
                ?.takeIf { it.isNotBlank() && !it.startsWith("blob:") }
        } ?: return null

        val base = pageUrl.toHttpUrlOrNull() ?: return null
        val resolved = base.resolve(rawCandidate)?.toString() ?: return null
        val probe = runCatching { probeDirectUrl(client, resolved, referer = pageUrl) }.getOrNull() ?: return null
        return probe.copy(
            fileName = sanitizeFileName(preferredName ?: probe.fileName),
            sourceKind = "Web Video",
            referer = pageUrl,
        )
    }

    fun probeDirectUrl(
        client: OkHttpClient,
        url: String,
        referer: String? = null,
    ): ResolvedMediaSource {
        fun executeProbe(methodHead: Boolean): ResolvedMediaSource? {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", DESKTOP_UA)
            if (referer != null) builder.header("Referer", referer)
            if (methodHead) builder.head() else builder.get().header("Range", "bytes=0-0")
            return runCatching {
                client.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) return@use null
                    val finalUrl = resp.request.url.toString()
                    val disposition = resp.header("Content-Disposition")
                    val contentType = resp.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                    val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true ||
                        resp.code == 206 ||
                        resp.header("Content-Range") != null
                    val totalLength = parseContentLength(resp.header("Content-Range"), resp.header("Content-Length"))
                    val fileName = guessFileName(finalUrl, disposition, contentType)
                    val mime = contentType.ifEmpty { guessMimeFromName(fileName) }
                    ResolvedMediaSource(
                        resolvedUrl = finalUrl,
                        fileName = sanitizeFileName(fileName),
                        mimeType = mime,
                        totalBytes = totalLength,
                        acceptsRanges = acceptRanges,
                        etag = resp.header("ETag"),
                        sourceKind = "Direct",
                        referer = referer,
                    )
                }
            }.getOrNull()
        }

        return executeProbe(methodHead = true)
            ?: executeProbe(methodHead = false)
            ?: ResolvedMediaSource(
                resolvedUrl = url,
                fileName = sanitizeFileName(guessFileName(url, null, null)),
                mimeType = guessMimeFromName(guessFileName(url, null, null)),
                totalBytes = -1L,
                acceptsRanges = false,
                etag = null,
                sourceKind = "Direct",
                referer = referer,
            )
    }

    internal fun parseContentLength(contentRange: String?, contentLength: String?): Long {
        contentRange?.let { cr ->
            val slash = cr.substringAfter('/', "").trim()
            slash.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
        }
        return contentLength?.trim()?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
    }

    internal fun guessFileName(url: String, contentDisposition: String?, mimeType: String?): String {
        if (!contentDisposition.isNullOrBlank()) {
            val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;\r\n]+)""").find(contentDisposition)
            if (utf8Match != null) {
                val decoded = runCatching { Uri.decode(utf8Match.groupValues[1].trim().trim('"')) }.getOrNull()
                if (!decoded.isNullOrBlank()) return decoded
            }
            val match = Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE).find(contentDisposition)
            if (match != null) {
                val candidate = match.groupValues[1].trim()
                if (candidate.isNotBlank()) return candidate
            }
        }
        val pathSegment = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull { it.isNotBlank() }?.let {
            runCatching { Uri.decode(it) }.getOrNull() ?: it
        }
        if (!pathSegment.isNullOrBlank() && pathSegment.contains('.')) {
            return pathSegment
        }
        val ext = mimeType?.substringBefore(';')?.trim()?.let {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(it.lowercase(Locale.ROOT))
        }
        val base = pathSegment?.takeIf { it.isNotBlank() } ?: "download_${System.currentTimeMillis() / 1000}"
        return if (!ext.isNullOrBlank() && !base.endsWith(".$ext", ignoreCase = true)) "$base.$ext" else base
    }

    internal fun guessMimeFromName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            "pdf" -> "application/pdf"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "zip" -> "application/zip"
            "gguf" -> "application/octet-stream"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    internal fun categoryOf(fileName: String, mimeType: String): DownloadCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = mimeType.lowercase(Locale.ROOT)
        return when {
            ext == "apk" || mime.contains("android.package-archive") -> DownloadCategory.App
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "ts") -> DownloadCategory.Video
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "ogg", "flac", "wav", "opus") -> DownloadCategory.Audio
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "svg") -> DownloadCategory.Image
            ext in setOf("zip", "rar", "7z", "tar", "gz", "xz", "bz2", "zst") -> DownloadCategory.Archive
            mime.startsWith("application/pdf") || mime.startsWith("text/") || ext in setOf(
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "epub", "json",
            ) -> DownloadCategory.Document
            else -> DownloadCategory.Other
        }
    }

    internal fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("""[\\/:*?"<>|\x00-\x1F]+"""), "_")
            .trim('.', ' ')
        return cleaned.ifEmpty { "download_${System.currentTimeMillis() / 1000}" }.take(120)
    }

    private fun sanitizeBaseName(raw: String): String =
        raw.trim().replace(Regex("""[\\/:*?"<>|\s\x00-\x1F]+"""), "_").trim('_', '.')

    private const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
}
