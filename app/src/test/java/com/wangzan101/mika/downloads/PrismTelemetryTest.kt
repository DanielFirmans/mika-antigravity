package com.wangzan101.mika.downloads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrismTelemetryTest {
    @Test
    fun segmentProgressClampsBetweenZeroAndOne() {
        val seg = SegmentTelemetry(
            index = 1,
            startByte = 0L,
            endByte = 999L,
            downloadedBytes = 250L,
            speedBytesPerSec = 50_000L,
            active = true,
            done = false,
        )
        assertEquals(1000L, seg.totalBytes)
        assertEquals(0.25f, seg.progress, 0.001f)
    }

    @Test
    fun speedHistoryTrimsTo60SamplesAndComputesEta() {
        var hist = emptyList<Long>()
        for (i in 1..75) {
            hist = DownloadTelemetryCalc.trimSpeedHistory(hist, i * 1024L)
        }
        assertEquals(60, hist.size)
        assertEquals(16L * 1024L, hist.first())
        assertEquals(75L * 1024L, hist.last())

        assertEquals(20L, DownloadTelemetryCalc.computeEtaSeconds(80_000L, 100_000L, 1_000L))
        assertEquals(0L, DownloadTelemetryCalc.computeEtaSeconds(100_000L, 100_000L, 1_000L))
        assertNull(DownloadTelemetryCalc.computeEtaSeconds(50_000L, 100_000L, 0L))
        assertEquals("2m 5s", DownloadTelemetryCalc.formatEta(125L))
        assertEquals("1.0 MB", DownloadTelemetryCalc.formatBytes(1024L * 1024L))
    }
}
