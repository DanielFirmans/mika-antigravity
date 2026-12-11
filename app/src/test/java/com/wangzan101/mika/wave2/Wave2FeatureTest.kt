package com.wangzan101.mika.wave2

import com.wangzan101.mika.docfinder.DocCategory
import com.wangzan101.mika.docfinder.DocumentFinderManager
import com.wangzan101.mika.downloads.DownloadCategory
import com.wangzan101.mika.downloads.DownloadStatus
import com.wangzan101.mika.downloads.DownloadStore
import com.wangzan101.mika.downloads.UniversalMediaExtractor
import com.wangzan101.mika.translator.TranslateEngineMode
import com.wangzan101.mika.translator.TranslateStore
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class Wave2FeatureTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test fun downloadStorePersistsCustomFolderSegmentsAndRecovery() {
        val dir = tmp.newFolder("settings")
        val store = DownloadStore(dir) { 1000L }
        store.setCustomFolder("content://tree/primary:CustomDL", "CustomDL")
        store.setParallelSegments(12)
        store.upsertItem(
            com.wangzan101.mika.downloads.DownloadItem(
                id = "dl_a",
                originalUrl = "https://example.com/a.apk",
                fileName = "a.apk",
                status = DownloadStatus.Downloading,
            )
        )
        assertEquals("CustomDL", store.current().config.activeFolderLabel)
        assertEquals(12, store.current().config.parallelSegments)

        val reloaded = DownloadStore(dir) { 2000L }
        assertEquals("CustomDL", reloaded.current().config.activeFolderLabel)
        assertEquals(DownloadStatus.Paused, reloaded.current().items.first().status)
    }

    @Test fun mediaExtractorRecognizesTikTokAndCategories() {
        assertTrue(UniversalMediaExtractor.isTikTokUrl("https://vt.tiktok.com/ZS123/".toHttpUrl()))
        assertTrue(UniversalMediaExtractor.isTikTokUrl("https://www.tiktok.com/@user/video/123".toHttpUrl()))
        assertEquals(DownloadCategory.App, UniversalMediaExtractor.categoryOf("Mika-v1.apk", "application/octet-stream"))
        assertEquals(DownloadCategory.Video, UniversalMediaExtractor.categoryOf("clip_tiktok.mp4", "video/mp4"))
        assertEquals(DownloadCategory.Document, UniversalMediaExtractor.categoryOf("report.pdf", "application/pdf"))
        assertEquals("invoice 2026.pdf", UniversalMediaExtractor.guessFileName("https://a.com/x", "attachment; filename=\"invoice 2026.pdf\"", "application/pdf"))
        assertEquals(5242880L, UniversalMediaExtractor.parseContentLength("bytes 0-0/5242880", "1"))
    }

    @Test fun translateStoreSwitchesModesAndLanguages() {
        val dir = tmp.newFolder("tsettings")
        val store = TranslateStore(dir)
        assertEquals(TranslateEngineMode.CloudFast, store.current().engineMode)
        store.setEngineMode(TranslateEngineMode.LocalAi)
        store.setTargetLanguage("English")
        val reloaded = TranslateStore(dir)
        assertEquals(TranslateEngineMode.LocalAi, reloaded.current().engineMode)
        assertEquals("English", reloaded.current().targetLanguage)
    }

    @Test fun docFinderCategoryMappingMatchesExtensions() {
        assertEquals(DocCategory.Apk, DocumentFinderManager.categoryForExtension("apk", ""))
        assertEquals(DocCategory.Archive, DocumentFinderManager.categoryForExtension("zip", ""))
        assertEquals(DocCategory.Document, DocumentFinderManager.categoryForExtension("pdf", "application/pdf"))
        assertEquals(DocCategory.Video, DocumentFinderManager.categoryForExtension("mp4", "video/mp4"))
    }
}
