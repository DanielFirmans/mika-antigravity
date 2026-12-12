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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Multi-connection ("rays") segmented HTTP downloader inspired by Prism Download Manager,
 * with automatic single-stream Range resume fallback, live per-segment telemetry, and optional bandwidth throttling.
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
        speedLimitProvider: () -> Long = { 0L },
        onTelemetry: (DownloadLiveTelemetry) -> Unit = {},
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long, activeSegments: Int) -> Unit,
    ): File = coroutineScope {
        val partFile = partFileFor(id)
        val total = source.totalBytes
        val canMultiSegment = !resuming &&
            source.acceptsRanges &&
            total >= MULTI_SEGMENT_THRESHOLD_BYTES &&
            parallelSegments > 1

        val segments = if (canMultiSegment) parallelSegments.coerceIn(2, 16) else 1
        val initialBytes = if (resuming && !canMultiSegment && partFile.isFile) partFile.length() else 0L
        val downloaded = AtomicLong(initialBytes)

        val segStart = LongArray(segments)
        val segEnd = LongArray(segments)
        if (canMultiSegment) {
            val chunkSize = total / segments
            for (i in 0 until segments) {
                segStart[i] = i * chunkSize
                segEnd[i] = if (i == segments - 1) total - 1L else ((i + 1) * chunkSize) - 1L
            }
        } else {
            segStart[0] = 0L
            segEnd[0] = if (total > 0L) total - 1L else Long.MAX_VALUE
        }

        val segDownloaded = Array(segments) { AtomicLong(if (!canMultiSegment && it == 0) initialBytes else 0L) }
        val segActive = Array(segments) { AtomicBoolean(false) }
        val segDone = Array(segments) { AtomicBoolean(false) }
        val activeCount = AtomicInteger(segments)

        val meterJob = launch(Dispatchers.IO) {
            var lastBytes = downloaded.get()
            val lastSegBytes = LongArray(segments) { segDownloaded[it].get() }
            val startTs = System.currentTimeMillis()
            var lastTs = startTs
            var smoothedSpeed = 0L
            var peakSpeed = 0L
            var history = emptyList<Long>()
            while (isActive) {
                delay(500L)
                val now = System.currentTimeMillis()
                val cur = downloaded.get()
                val dt = (now - lastTs).coerceAtLeast(1L)
                val instant = ((cur - lastBytes).coerceAtLeast(0L) * 1000L) / dt
                smoothedSpeed = if (smoothedSpeed == 0L) instant else ((smoothedSpeed * 6 + instant * 4) / 10)
                if (smoothedSpeed > peakSpeed) peakSpeed = smoothedSpeed
                val elapsedSecMs = (now - startTs).coerceAtLeast(1L)
                val avgSpeed = ((cur - initialBytes).coerceAtLeast(0L) * 1000L) / elapsedSecMs
                history = DownloadTelemetryCalc.trimSpeedHistory(history, smoothedSpeed)

                var activeSegs = 0
                val segList = (0 until segments).map { idx ->
                    val sCur = segDownloaded[idx].get()
                    val sSpeed = ((sCur - lastSegBytes[idx]).coerceAtLeast(0L) * 1000L) / dt
                    lastSegBytes[idx] = sCur
                    val isAct = segActive[idx].get()
                    if (isAct) activeSegs++
                    SegmentTelemetry(
                        index = idx + 1,
                        startByte = segStart[idx],
                        endByte = if (segEnd[idx] == Long.MAX_VALUE) maxOf(sCur - 1L, 0L) else segEnd[idx],
                        downloadedBytes = sCur,
                        speedBytesPerSec = sSpeed,
                        active = isAct,
                        done = segDone[idx].get(),
                    )
                }
                activeCount.set(activeSegs.coerceAtLeast(1))
                lastBytes = cur
                lastTs = now
                onProgress(cur, total, smoothedSpeed, segments)
                onTelemetry(
                    DownloadLiveTelemetry(
                        itemId = id,
                        resumable = source.acceptsRanges,
                        activeConnections = activeSegs,
                        totalConnections = segments,
                        currentSpeedBytesPerSec = smoothedSpeed,
                        avgSpeedBytesPerSec = avgSpeed,
                        peakSpeedBytesPerSec = peakSpeed,
                        etaSeconds = DownloadTelemetryCalc.computeEtaSeconds(cur, total, smoothedSpeed),
                        segments = segList,
                        speedHistory = history,
                    ),
                )
            }
        }

        try {
            if (canMultiSegment) {
                runMultiSegment(
                    partFile, source, total, segments, downloaded, segStart, segEnd,
                    segDownloaded, segActive, segDone, activeCount, speedLimitProvider, this,
                )
            } else {
                runSingleStream(
                    partFile, source, total, resuming, downloaded,
                    segDownloaded[0], segActive[0], segDone[0], speedLimitProvider,
                )
            }
            val finalBytes = downloaded.get()
            val finalTotal = if (total > 0L) total else finalBytes
            onProgress(finalBytes, finalTotal, 0L, segments)
            onTelemetry(
                DownloadLiveTelemetry(
                    itemId = id,
                    resumable = source.acceptsRanges,
                    activeConnections = 0,
                    totalConnections = segments,
                    currentSpeedBytesPerSec = 0L,
                    avgSpeedBytesPerSec = 0L,
                    peakSpeedBytesPerSec = 0L,
                    etaSeconds = 0L,
                    segments = (0 until segments).map { idx ->
                        val sCur = segDownloaded[idx].get()
                        SegmentTelemetry(
                            index = idx + 1,
                            startByte = segStart[idx],
                            endByte = if (segEnd[idx] == Long.MAX_VALUE) maxOf(sCur - 1L, 0L) else segEnd[idx],
                            downloadedBytes = sCur,
                            speedBytesPerSec = 0L,
                            active = false,
                            done = true,
                        )
                    },
                    speedHistory = emptyList(),
                ),
            )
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
        segStart: LongArray,
        segEnd: LongArray,
        segDownloaded: Array<AtomicLong>,
        segActive: Array<AtomicBoolean>,
        segDone: Array<AtomicBoolean>,
        activeCount: AtomicInteger,
        speedLimitProvider: () -> Long,
        scope: CoroutineScope,
    ) {
        RandomAccessFile(partFile, "rw").use { raf ->
            raf.setLength(totalBytes)
        }
        val jobs = (0 until segments).map { index ->
            scope.async(Dispatchers.IO) {
                downloadRangeWithRetry(
                    partFile, source, segStart[index], segEnd[index], downloaded,
                    segDownloaded[index], segActive[index], segDone[index], activeCount, speedLimitProvider,
                )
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
        segCounter: AtomicLong,
        segActive: AtomicBoolean,
        segDone: AtomicBoolean,
        activeCount: AtomicInteger,
        speedLimitProvider: () -> Long,
    ) {
        var cursor = start
        var attempt = 0
        segActive.set(true)
        try {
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
                                var winStartNs = System.nanoTime()
                                var winBytes = 0L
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
                                        segCounter.addAndGet(read.toLong())
                                        winBytes += read.toLong()
                                        val limit = speedLimitProvider()
                                        if (limit > 0L) {
                                            val perConn = (limit / activeCount.get().coerceAtLeast(1)).coerceAtLeast(8L * 1024L)
                                            val expectedNs = (winBytes * 1_000_000_000L) / perConn
                                            val elapsedNs = System.nanoTime() - winStartNs
                                            val sleepMs = (expectedNs - elapsedNs) / 1_000_000L
                                            if (sleepMs > 2L) {
                                                try {
                                                    Thread.sleep(sleepMs.coerceAtMost(400L))
                                                } catch (_: InterruptedException) {
                                                    throw CancellationException("Interrupted")
                                                }
                                            }
                                            if (System.nanoTime() - winStartNs > 1_000_000_000L) {
                                                winStartNs = System.nanoTime()
                                                winBytes = 0L
                                            }
                                        }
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
                        try {
                            Thread.sleep(450L * attempt)
                        } catch (_: InterruptedException) {
                            throw CancellationException("Interrupted")
                        }
                    }
                }
            }
            segDone.set(true)
        } finally {
            segActive.set(false)
        }
    }

    private fun runSingleStream(
        partFile: File,
        source: ResolvedMediaSource,
        totalBytes: Long,
        resuming: Boolean,
        downloaded: AtomicLong,
        segCounter: AtomicLong,
        segActive: AtomicBoolean,
        segDone: AtomicBoolean,
        speedLimitProvider: () -> Long,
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
            segCounter.set(0L)
        }

        segActive.set(true)
        try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
                val append = resp.code == 206 && existing > 0L
                if (!append) {
                    downloaded.set(0L)
                    segCounter.set(0L)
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
                    var winStartNs = System.nanoTime()
                    var winBytes = 0L
                    body.byteStream().use { input ->
                        while (true) {
                            if (Thread.currentThread().isInterrupted) throw CancellationException("Interrupted")
                            val read = input.read(buf)
                            if (read < 0) break
                            if (read > 0) {
                                raf.write(buf, 0, read)
                                downloaded.addAndGet(read.toLong())
                                segCounter.addAndGet(read.toLong())
                                winBytes += read.toLong()
                                val limit = speedLimitProvider()
                                if (limit > 0L) {
                                    val expectedNs = (winBytes * 1_000_000_000L) / limit.coerceAtLeast(8L * 1024L)
                                    val elapsedNs = System.nanoTime() - winStartNs
                                    val sleepMs = (expectedNs - elapsedNs) / 1_000_000L
                                    if (sleepMs > 2L) {
                                        try {
                                            Thread.sleep(sleepMs.coerceAtMost(400L))
                                        } catch (_: InterruptedException) {
                                            throw CancellationException("Interrupted")
                                        }
                                    }
                                    if (System.nanoTime() - winStartNs > 1_000_000_000L) {
                                        winStartNs = System.nanoTime()
                                        winBytes = 0L
                                    }
                                }
                            }
                        }
                    }
                }
            }
            segDone.set(true)
        } finally {
            segActive.set(false)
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
