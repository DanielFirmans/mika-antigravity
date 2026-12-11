package com.wangzan101.mika.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Multi-connection ("rays") segmented HTTP downloader inspired by Prism Download Manager,
 * with automatic single-stream Range resume fallback for non-ranged servers or partial resumes.
 */
internal class PrismDownloadEngine(
    private val client: OkHttpClient,
    private val cacheRoot: File,
) {
    fun partFileFor(id: String): File = File(File(cacheRoot, "prism_parts").apply { mkdirs() }, "$id.part")

    suspend fun download(
        id: String,
        source: ResolvedMediaSource,
        parallelSegments: Int,
        resuming: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long, activeSegments: Int) -> Unit,
    ): File = coroutineScope {
        val partFile = partFileFor(id)
        val total = source.totalBytes
        val canMultiSegment = !resuming &&
            source.acceptsRanges &&
            total >= MULTI_SEGMENT_THRESHOLD_BYTES &&
            parallelSegments > 1

        val segments = if (canMultiSegment) parallelSegments.coerceIn(2, 16) else 1
        val downloaded = AtomicLong(if (resuming && !canMultiSegment && partFile.isFile) partFile.length() else 0L)

        val meterJob = launch(Dispatchers.IO) {
            var lastBytes = downloaded.get()
            var lastTs = System.currentTimeMillis()
            var smoothedSpeed = 0L
            while (isActive) {
                delay(350L)
                val now = System.currentTimeMillis()
                val cur = downloaded.get()
                val dt = (now - lastTs).coerceAtLeast(1L)
                val instant = ((cur - lastBytes).coerceAtLeast(0L) * 1000L) / dt
                smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6 + instant * 4) / 10)
                lastBytes = cur
                lastTs = now
                onProgress(cur, total, smoothedSpeed, segments)
            }
        }

        try {
            if (canMultiSegment) {
                runMultiSegment(partFile, source, total, segments, downloaded, this)
            } else {
                runSingleStream(partFile, source, total, resuming, downloaded)
            }
            onProgress(downloaded.get(), if (total > 0L) total else downloaded.get(), 0L, segments)
            partFile
        } finally {
            meterJob.cancel()
        }
    }

    private suspend fun runMultiSegment(
        partFile: File,
        source: ResolvedMediaSource,
        totalBytes: Long,
        segments: Int,
        downloaded: AtomicLong,
        scope: CoroutineScope,
    ) {
        RandomAccessFile(partFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }
        val chunkSize = totalBytes / segments
        val jobs = (0 until segments).map { index ->
            val start = index * chunkSize
            val end = if (index == segments - 1) totalBytes - 1L else ((index + 1) * chunkSize) - 1L
            scope.async(Dispatchers.IO) {
                downloadRangeWithRetry(partFile, source, start, end, downloaded)
            }
        }
        jobs.awaitAll()
    }

    private fun downloadRangeWithRetry(
        partFile: File,
        source: ResolvedMediaSource,
        start: Long,
        end: Long,
        downloaded: AtomicLong,
    ) {
        var cursor = start
        var attempt = 0
        FileChannel.open(partFile.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE).use { ch ->
            while (cursor <= end) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(source.resolvedUrl)
                        .header("User-Agent", USER_AGENT)
                        .header("Range", "bytes=$cursor-$end")
                    source.referer?.let { reqBuilder.header("Referer", it) }

                    client.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful && resp.code != 206) {
                            throw IllegalStateException("HTTP ${resp.code}")
                        }
                        val body = resp.body ?: throw IllegalStateException("Empty body")
                        body.byteStream().use { input ->
                            val buf = ByteArray(64 * 1024)
                            while (cursor <= end) {
                                if (Thread.currentThread().isInterrupted) throw CancellationException("Interrupted")
                                val maxToRead = min(buf.size.toLong(), end - cursor + 1L).toInt()
                                val read = input.read(buf, 0, maxToRead)
                                if (read < 0) break
                                if (read > 0) {
                                    val bb = ByteBuffer.wrap(buf, 0, read)
                                    var writePos = cursor
                                    while (bb.hasRemaining()) {
                                        val written = ch.write(bb, writePos)
                                        writePos += written
                                    }
                                    cursor += read
                                    downloaded.addAndGet(read.toLong())
                                }
                            }
                        }
                    }
                    if (cursor <= end) throw IllegalStateException("Incomplete range transfer")
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    attempt++
                    if (attempt >= 3) throw e
                    Thread.sleep(450L * attempt)
                }
            }
        }
    }

    private fun runSingleStream(
        partFile: File,
        source: ResolvedMediaSource,
        totalBytes: Long,
        resuming: Boolean,
        downloaded: AtomicLong,
    ) {
        val existing = if (resuming && partFile.isFile) partFile.length() else 0L
        val reqBuilder = Request.Builder()
            .url(source.resolvedUrl)
            .header("User-Agent", USER_AGENT)
        source.referer?.let { reqBuilder.header("Referer", it) }
        if (existing > 0L && source.acceptsRanges) {
            reqBuilder.header("Range", "bytes=$existing-")
        } else {
            downloaded.set(0L)
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            val append = resp.code == 206 && existing > 0L
            if (!append) {
                downloaded.set(0L)
            }
            val body = resp.body ?: throw IllegalStateException("Empty response body")
            RandomAccessFile(partFile, "rw").use { raf ->
                if (append) {
                    raf.seek(existing)
                } else {
                    raf.setLength(0L)
                    if (totalBytes > 0L) raf.setLength(0L)
                }
                val buf = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw CancellationException("Interrupted")
                        val read = input.read(buf)
                        if (read < 0) break
                        if (read > 0) {
                            raf.write(buf, 0, read)
                            downloaded.addAndGet(read.toLong())
                        }
                    }
                }
            }
        }
    }

    fun deletePartFile(id: String) {
        runCatching { partFileFor(id).delete() }
    }

    companion object {
        private const val MULTI_SEGMENT_THRESHOLD_BYTES = 512L * 1024L
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
