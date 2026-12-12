package com.wangzan101.mika.downloads

import kotlinx.serialization.Serializable

@Serializable
enum class DownloadStatus {
    Queued,
    Resolving,
    Downloading,
    Paused,
    Completed,
    Failed,
    Cancelled,
}

@Serializable
enum class DownloadCategory {
    All,
    Video,
    Audio,
    Document,
    App,
    Archive,
    Image,
    Other,
}

@Serializable
data class DownloadItem(
    val id: String,
    val originalUrl: String,
    val resolvedUrl: String = originalUrl,
    val fileName: String,
    val mimeType: String = "application/octet-stream",
    val category: DownloadCategory = DownloadCategory.Other,
    val sourceKind: String = "Direct",
    val status: DownloadStatus = DownloadStatus.Queued,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val segments: Int = 1,
    val folderLabel: String = DEFAULT_FOLDER_LABEL,
    val folderUri: String? = null,
    val savedPath: String? = null,
    val contentUri: String? = null,
    val etag: String? = null,
    val acceptsRanges: Boolean = false,
    val error: String? = null,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
) {
    val isActive: Boolean
        get() = status == DownloadStatus.Queued || status == DownloadStatus.Resolving || status == DownloadStatus.Downloading

    val progressFraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null

    companion object {
        const val DEFAULT_FOLDER_LABEL = "Download/MikaDownloads"
    }
}

@Serializable
data class DownloadConfig(
    val customFolderUri: String? = null,
    val customFolderLabel: String? = null,
    val parallelSegments: Int = 4,
    val clipboardMonitor: Boolean = true,
    val wifiOnly: Boolean = false,
    val extractSocialVideo: Boolean = true,
    val speedLimitEnabled: Boolean = false,
    val speedLimitBytesPerSec: Long = 1_048_576L,
) {
    val activeFolderLabel: String
        get() = customFolderLabel?.takeIf { it.isNotBlank() } ?: DownloadItem.DEFAULT_FOLDER_LABEL
}

@Serializable
data class DownloadPersistedState(
    val config: DownloadConfig = DownloadConfig(),
    val items: List<DownloadItem> = emptyList(),
)

data class ResolvedMediaSource(
    val resolvedUrl: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val acceptsRanges: Boolean,
    val etag: String?,
    val sourceKind: String,
    val referer: String? = null,
)

/** Runtime per-connection ("ray") telemetry for the Prism Download Inspector. */
data class SegmentTelemetry(
    val index: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long,
    val speedBytesPerSec: Long,
    val active: Boolean,
    val done: Boolean,
) {
    val totalBytes: Long get() = (endByte - startByte + 1L).coerceAtLeast(1L)
    val progress: Float get() = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

/** Live aggregate telemetry (file map, per-ray state, 60-sample speed history) for a download task. */
data class DownloadLiveTelemetry(
    val itemId: String,
    val resumable: Boolean,
    val activeConnections: Int,
    val totalConnections: Int,
    val currentSpeedBytesPerSec: Long,
    val avgSpeedBytesPerSec: Long,
    val peakSpeedBytesPerSec: Long,
    val etaSeconds: Long?,
    val segments: List<SegmentTelemetry>,
    val speedHistory: List<Long>,
)

object DownloadTelemetryCalc {
    const val MAX_SPEED_SAMPLES = 60

    fun trimSpeedHistory(history: List<Long>, nextSample: Long): List<Long> {
        val next = history + nextSample.coerceAtLeast(0L)
        return if (next.size > MAX_SPEED_SAMPLES) next.takeLast(MAX_SPEED_SAMPLES) else next
    }

    fun computeEtaSeconds(downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long): Long? {
        if (totalBytes <= 0L || speedBytesPerSec <= 0L) return null
        val remaining = (totalBytes - downloadedBytes).coerceAtLeast(0L)
        return if (remaining == 0L) 0L else remaining / speedBytesPerSec
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
        return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun formatEta(seconds: Long?): String {
        if (seconds == null) return "—"
        if (seconds <= 0L) return "0s"
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return when {
            h > 0L -> "${h}h ${m}m"
            m > 0L -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }
}
