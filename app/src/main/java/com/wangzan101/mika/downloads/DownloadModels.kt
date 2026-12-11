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
