package com.wangzan101.mika.core.general

/** Host bridge for Mika's Prism-inspired multi-connection universal download manager. */
interface DownloadPort {
    suspend fun enqueue(
        url: String,
        fileName: String? = null,
        folderOverride: String? = null,
        audioOnly: Boolean = false,
    ): DownloadEnqueueResult
    fun list(): List<DownloadTaskSummary>
    fun pause(id: String): Boolean
    suspend fun resume(id: String): Boolean
    fun cancel(id: String): Boolean
    fun currentFolderLabel(): String
}

data class DownloadEnqueueResult(
    val ok: Boolean,
    val id: String? = null,
    val title: String? = null,
    val sourceKind: String? = null,
    val folderLabel: String? = null,
    val reason: String? = null,
)

data class DownloadTaskSummary(
    val id: String,
    val url: String,
    val fileName: String,
    val status: String,
    val category: String,
    val sourceKind: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val segments: Int,
    val folderLabel: String,
    val savedPath: String? = null,
    val error: String? = null,
)
