package com.wangzan101.mika.core.general

import com.wangzan101.mika.core.assembly.toolDispatcher
import com.wangzan101.mika.core.model.Part
import com.wangzan101.mika.core.tool.ActionPass
import com.wangzan101.mika.core.tool.FakeScreen
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadAndDocToolTest {
    @Test fun manageDownloadEnqueuesListsAndControls() = runTest {
        val items = mutableListOf(
            DownloadTaskSummary(
                id = "dl_1",
                url = "https://example.com/a.pdf",
                fileName = "a.pdf",
                status = "downloading",
                category = "document",
                sourceKind = "Direct",
                downloadedBytes = 100L,
                totalBytes = 1000L,
                speedBytesPerSec = 500L,
                segments = 4,
                folderLabel = "Download/MikaDownloads",
            ),
        )
        val port = object : DownloadPort {
            override suspend fun enqueue(url: String, fileName: String?, folderOverride: String?, audioOnly: Boolean) =
                DownloadEnqueueResult(ok = true, id = "dl_2", title = fileName ?: if (audioOnly) "audio.mp3" else "video.mp4", sourceKind = "TikTok HD", folderLabel = folderOverride ?: "Download/MikaDownloads")
            override fun list() = items.toList()
            override fun pause(id: String) = id == "dl_1"
            override suspend fun resume(id: String) = id == "dl_1"
            override fun cancel(id: String) = id == "dl_1"
            override fun currentFolderLabel() = "Download/MikaDownloads"
        }

        val d = toolDispatcher(FakeScreen(), downloads = port)
        assertTrue(d.offeredNow().any { it.name == "manage_download" })

        val enq = d.execute(Part.ToolCall("c1", "manage_download", """{"op":"enqueue","url":"https://www.tiktok.com/@a/video/1"}"""), ActionPass()).content
        assertEquals("true", enq["ok"]?.jsonPrimitive?.content)
        assertEquals("TikTok HD", enq["sourceKind"]?.jsonPrimitive?.content)

        val listed = d.execute(Part.ToolCall("c2", "manage_download", """{"op":"list"}"""), ActionPass()).content
        assertEquals(1, listed["downloads"]?.jsonArray?.size)

        val paused = d.execute(Part.ToolCall("c3", "manage_download", """{"op":"pause","id":"dl_1"}"""), ActionPass()).content
        assertEquals("true", paused["ok"]?.jsonPrimitive?.content)

        val missingUrl = d.execute(Part.ToolCall("c4", "manage_download", """{"op":"enqueue"}"""), ActionPass()).content
        assertEquals("false", missingUrl["ok"]?.jsonPrimitive?.content)
    }
}
