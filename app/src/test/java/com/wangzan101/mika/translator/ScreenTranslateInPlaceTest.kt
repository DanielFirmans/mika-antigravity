package com.wangzan101.mika.translator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScreenTranslateInPlaceTest {
    @get:Rule val tempDir = TemporaryFolder()

    @Test
    fun deduplicateMergesOverlappingOcrHitsPreferringLongerText() {
        val lines = listOf(
            "Hello" to listOf(100, 200, 320, 240),
            "Hello world" to listOf(102, 201, 330, 242),
            "Footer item" to listOf(100, 800, 400, 840),
        )
        val deduped = deduplicateOcrLines(lines)
        assertEquals(2, deduped.size)
        assertEquals("Hello world", deduped[0].first)
        assertEquals("Footer item", deduped[1].first)
    }

    @Test
    fun mergeComicBubblesCombinesStackedLinesAndSeparatesDistantBubbles() {
        val lines = listOf(
            "What are you" to listOf(200, 100, 420, 140),
            "doing here?!" to listOf(210, 148, 415, 188),
            "Meanwhile..." to listOf(620, 500, 860, 540),
        )
        val merged = mergeComicBubbles(lines)
        assertEquals(2, merged.size)
        assertEquals("What are you doing here?!", merged[0].first)
        assertEquals(listOf(200, 100, 420, 188), merged[0].second)
        assertEquals("Meanwhile...", merged[1].first)
    }

    @Test
    fun remapCroppedBoxProjectsSubRegionBackToFullScreen() {
        val region = NormalizedRect(left = 200, top = 400, right = 700, bottom = 800)
        // Inside cropped region: x from 0..999 maps to 200..700, y from 0..999 maps to 400..800
        val remapped = remapCroppedBox(listOf(0, 500, 999, 999), region)
        assertEquals(200, remapped[0])
        assertTrue(remapped[1] in 599..601)
        assertEquals(700, remapped[2])
        assertEquals(800, remapped[3])
    }

    @Test
    fun contrastTextSelectsDarkInkOnLightBackgroundAndLightInkOnDarkBackground() {
        val lightBg = 0xFFFAFAFAL
        val darkBg = 0xFF141418L
        assertEquals(0xFF111114L, pickContrastTextColor(lightBg))
        assertEquals(0xFFF7F7FAL, pickContrastTextColor(darkBg))
    }

    @Test
    fun translateStorePersistsDisplayModeRegionAndOpacity() {
        val dir = tempDir.newFolder("translate-settings")
        val store = TranslateStore(dir)
        val region = NormalizedRect(120, 220, 880, 620)
        store.setDisplayMode(TranslateDisplayMode.ComicManga)
        store.setFixedRegion(region)
        store.setOverlayOpacity(0.75f)
        store.setLiveDebounceMs(800L)

        val reloaded = TranslateStore(dir)
        assertEquals(TranslateDisplayMode.ComicManga, reloaded.current().displayMode)
        assertEquals(region, reloaded.current().fixedRegion)
        assertEquals(0.75f, reloaded.current().overlayOpacity, 0.001f)
        assertEquals(800L, reloaded.current().liveDebounceMs)
    }
}
