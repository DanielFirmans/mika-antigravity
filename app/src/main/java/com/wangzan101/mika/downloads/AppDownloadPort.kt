package com.wangzan101.mika.downloads

import com.wangzan101.mika.core.general.DownloadEnqueueResult
import com.wangzan101.mika.core.general.DownloadPort
import com.wangzan101.mika.core.general.DownloadTaskSummary

/** Bridges `:core` [ManageDownload] tool calls into [UniversalDownloadManager]. */
class AppDownloadPort(private val manager: UniversalDownloadManager) : DownloadPort {
    override suspend fun enqueue(
        url: String,
        fileName: String?,
        folderOverride: String?,
        audioOnly: Boolean,
    ): DownloadEnqueueResult {
        return runCatching {
            val item = manager.enqueue(url, preferredName = fileName, subfolder = folderOverride, audioOnly = audioOnly)
            DownloadEnqueueResult(
                ok = true,
                id = item.id,
                title = item.fileName,
                sourceKind = item.sourceKind,
                folderLabel = item.folderLabel,
            )
        }.getOrElse { e ->
            DownloadEnqueueResult(ok = false, reason = e.message ?: "enqueue_failed")
        }
    }

    override fun list(): List<DownloadTaskSummary> =
        manager.state.value.items.map { item ->
            DownloadTaskSummary(
                id = item.id,
                url = item.originalUrl,
                fileName = item.fileName,
                status = item.status.name.lowercase(),
                category = item.category.name.lowercase(),
                sourceKind = item.sourceKind,
                downloadedBytes = item.downloadedBytes,
                totalBytes = item.totalBytes,
                speedBytesPerSec = item.speedBytesPerSec,
                segments = item.segments,
                folderLabel = item.folderLabel,
                savedPath = item.savedPath,
                error = item.error,
            )
        }

    override fun pause(id: String): Boolean = manager.pause(id)

    override suspend fun resume(id: String): Boolean = manager.resume(id)

    override fun cancel(id: String): Boolean = manager.cancel(id)

    override fun currentFolderLabel(): String = manager.store.current().config.activeFolderLabel
}
