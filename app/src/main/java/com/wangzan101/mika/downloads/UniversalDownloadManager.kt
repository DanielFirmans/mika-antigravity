package com.wangzan101.mika.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.wangzan101.mika.MikaApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Coordinates universal downloads (TikTok/social videos, direct web links, APKs, documents, archives, AI files)
 * using [UniversalMediaExtractor], [PrismDownloadEngine], and [DownloadDestination].
 */
class UniversalDownloadManager(private val app: MikaApp) {
    val store = DownloadStore(File(app.filesDir, "settings"))
    val state: StateFlow<DownloadPersistedState> = store.state

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
    private val engine by lazy { PrismDownloadEngine(client, app.cacheDir) }
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val pausedIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    fun enqueue(
        rawUrl: String,
        preferredName: String? = null,
        subfolder: String? = null,
    ): DownloadItem {
        val cfg = store.current().config
        val id = "dl_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val initialName = preferredName?.trim()?.takeIf { it.isNotEmpty() }
            ?: UniversalMediaExtractor.guessFileName(rawUrl, null, null)
        val item = DownloadItem(
            id = id,
            originalUrl = rawUrl.trim(),
            fileName = UniversalMediaExtractor.sanitizeFileName(initialName),
            status = DownloadStatus.Resolving,
            segments = cfg.parallelSegments,
            folderLabel = buildFolderLabel(cfg, subfolder),
            folderUri = cfg.customFolderUri,
        )
        store.upsertItem(item)
        startWorker(item, preferredName, subfolder, resuming = false)
        return item
    }

    fun pause(id: String): Boolean {
        val item = store.current().items.firstOrNull { it.id == id } ?: return false
        if (!item.isActive) return false
        pausedIds += id
        activeJobs.remove(id)?.cancel()
        store.updateItem(id) {
            it.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
        }
        return true
    }

    fun resume(id: String): Boolean {
        val item = store.current().items.firstOrNull { it.id == id } ?: return false
        if (item.status != DownloadStatus.Paused && item.status != DownloadStatus.Failed) return false
        pausedIds.remove(id)
        cancelledIds.remove(id)
        val canResumePartial = item.status == DownloadStatus.Paused && engine.partFileFor(id).let { it.isFile && it.length() > 0L }
        store.updateItem(id) { it.copy(status = DownloadStatus.Resolving, error = null) }
        startWorker(item, preferredName = item.fileName, subfolder = null, resuming = canResumePartial)
        return true
    }

    fun cancel(id: String): Boolean {
        val item = store.current().items.firstOrNull { it.id == id } ?: return false
        cancelledIds += id
        pausedIds.remove(id)
        activeJobs.remove(id)?.cancel()
        engine.deletePartFile(id)
        store.updateItem(id) {
            it.copy(status = DownloadStatus.Cancelled, speedBytesPerSec = 0L)
        }
        return true
    }

    fun remove(id: String) {
        cancel(id)
        store.removeItem(id)
    }

    private fun startWorker(
        seed: DownloadItem,
        preferredName: String?,
        subfolder: String?,
        resuming: Boolean,
    ) {
        val job = app.appScope.launch(Dispatchers.IO) {
            val id = seed.id
            try {
                val cfg = store.current().config
                if (cfg.wifiOnly && !isUnmeteredWifi()) {
                    throw IllegalStateException("Wi-Fi only mode is enabled")
                }
                val resolved = UniversalMediaExtractor.resolve(
                    client = client,
                    rawUrl = seed.originalUrl,
                    preferredName = preferredName,
                    extractSocialVideo = cfg.extractSocialVideo,
                )
                val cat = UniversalMediaExtractor.categoryOf(resolved.fileName, resolved.mimeType)
                store.updateItem(id) { cur ->
                    cur.copy(
                        resolvedUrl = resolved.resolvedUrl,
                        fileName = resolved.fileName,
                        mimeType = resolved.mimeType,
                        category = cat,
                        sourceKind = resolved.sourceKind,
                        totalBytes = resolved.totalBytes,
                        etag = resolved.etag,
                        status = DownloadStatus.Downloading,
                        error = null,
                    )
                }

                val partFile = engine.download(
                    id = id,
                    source = resolved,
                    parallelSegments = cfg.parallelSegments,
                    resuming = resuming,
                ) { bytes, total, speed, activeSegs ->
                    store.updateItem(id, persist = false) { cur ->
                        cur.copy(
                            downloadedBytes = bytes,
                            totalBytes = if (total > 0L) total else cur.totalBytes,
                            speedBytesPerSec = speed,
                            segments = activeSegs,
                        )
                    }
                }

                val committed = DownloadDestination.commitFile(
                    context = app,
                    partFile = partFile,
                    desiredName = resolved.fileName,
                    mimeType = resolved.mimeType,
                    customFolderUri = cfg.customFolderUri,
                    customFolderLabel = cfg.customFolderLabel,
                    subfolder = subfolder,
                )
                engine.deletePartFile(id)
                val finalSize = resolved.totalBytes.takeIf { it > 0L } ?: partFile.length()
                store.updateItem(id) { cur ->
                    cur.copy(
                        status = DownloadStatus.Completed,
                        downloadedBytes = finalSize,
                        totalBytes = finalSize,
                        speedBytesPerSec = 0L,
                        contentUri = committed.contentUri,
                        savedPath = committed.savedPath,
                        folderLabel = committed.folderLabel,
                        error = null,
                    )
                }
                store.current().items.firstOrNull { it.id == id }?.let {
                    DownloadNotifier.notifyCompleted(app, it)
                }
            } catch (ce: CancellationException) {
                when {
                    id in cancelledIds -> Unit
                    id in pausedIds -> store.updateItem(id) {
                        it.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
                    }
                    else -> store.updateItem(id) {
                        it.copy(status = DownloadStatus.Paused, speedBytesPerSec = 0L)
                    }
                }
                throw ce
            } catch (e: Exception) {
                val msg = e.message?.take(180) ?: "Download failed"
                store.updateItem(id) { cur ->
                    cur.copy(
                        status = DownloadStatus.Failed,
                        speedBytesPerSec = 0L,
                        error = msg,
                    )
                }
                store.current().items.firstOrNull { it.id == id }?.let {
                    DownloadNotifier.notifyFailed(app, it)
                }
            } finally {
                activeJobs.remove(id)
                pausedIds.remove(id)
                cancelledIds.remove(id)
            }
        }
        activeJobs[seed.id] = job
    }

    private fun buildFolderLabel(cfg: DownloadConfig, subfolder: String?): String {
        val base = cfg.activeFolderLabel
        val sub = subfolder?.trim()?.trim('/', '\\')?.takeIf { it.isNotEmpty() }
        return if (sub != null) "$base/$sub" else base
    }

    private fun isUnmeteredWifi(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun openFile(context: Context, item: DownloadItem): Boolean = DownloadDestination.openFile(context, item)

    fun shareFile(context: Context, item: DownloadItem): Boolean = DownloadDestination.shareFile(context, item)
}
