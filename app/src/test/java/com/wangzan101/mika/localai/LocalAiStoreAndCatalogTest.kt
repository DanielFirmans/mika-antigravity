package com.wangzan101.mika.localai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalAiStoreAndCatalogTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun ggufMagicValidationChecksHeaderBytes() {
        assertTrue(LocalAiCatalog.isValidGgufHeader(byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 3)))
        assertFalse(LocalAiCatalog.isValidGgufHeader(byteArrayOf('H'.code.toByte(), 'T'.code.toByte(), 'M'.code.toByte(), 'L'.code.toByte())))
        assertFalse(LocalAiCatalog.isValidGgufHeader(byteArrayOf(0x47, 0x47)))
    }

    @Test
    fun catalogModelsHaveUniqueIdsAndHttpsUrls() {
        val models = LocalAiCatalog.models
        assertTrue(models.size >= 4)
        assertEquals(models.size, models.map { it.id }.toSet().size)
        assertTrue(models.all { it.url.startsWith("https://") && it.fileName.endsWith(".gguf") })
    }

    @Test
    fun storePersistsSettingsAndModels() {
        val dir = tmp.newFolder("settings")
        val store = LocalAiStore(dir, clock = { 5000L })

        val qwen = LocalInstalledModel(
            id = "qwen2.5-3b-q4",
            name = "Qwen 2.5 3B",
            fileName = "qwen.gguf",
            sizeBytes = 2000L,
            sandboxFileName = "qwen.gguf",
        )
        store.upsertModel(qwen)
        store.setAutoOffline(false)
        store.setSmartFallback(true)
        store.setCustomFolder("content://tree/primary%3AAI", "AI Models")

        val reloaded = LocalAiStore(dir)
        assertEquals(1, reloaded.current().models.size)
        assertEquals("qwen2.5-3b-q4", reloaded.activeModel()?.id)
        assertFalse(reloaded.current().autoOffline)
        assertTrue(reloaded.current().smartFallback)
        assertEquals("AI Models", reloaded.current().customFolderLabel)

        reloaded.removeModel("qwen2.5-3b-q4")
        assertTrue(reloaded.current().models.isEmpty())
    }
}
