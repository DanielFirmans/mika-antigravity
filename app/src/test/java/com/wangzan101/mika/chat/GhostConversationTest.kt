package com.wangzan101.mika.chat

import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.settings.ModelChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GhostConversationTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun ghostConversationStoresInRamWithZeroDiskWrites() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)

        val ghostId = store.newGhostConversation(GhostMode.WithMemory)
        assertTrue(store.isGhost(ghostId))
        assertEquals(GhostMode.WithMemory, store.ghostMode(ghostId))

        store.append(ghostId, Turn("secret prompt", "secret reply", "succeeded", runId = "r1", atMs = 100L))
        store.setTitle(ghostId, "Secret Topic")
        store.setSettings(ghostId, ConversationSettings(main = ModelChoice.Model("m1"), effort = "high"))
        store.setCurrent(CurrentChat.Open(ghostId))
        store.setDeskParent("child-1", ghostId)

        // All state is readable in RAM.
        assertEquals(1, store.turns(ghostId).size)
        assertEquals("secret prompt", store.turns(ghostId).single().userText)
        assertEquals("Secret Topic", store.title(ghostId))
        assertEquals("m1", (store.settings(ghostId).main as? ModelChoice.Model)?.configId)
        assertEquals("high", store.settings(ghostId).effort)
        assertTrue(store.isGhost("child-1"))
        assertEquals(GhostMode.WithMemory, store.ghostMode("child-1"))
        assertEquals(listOf("child-1"), store.deskChildren(ghostId))

        // Excluded from persistent sidebar list and current pointer.
        assertTrue(store.list(includeArchived = true).isEmpty())
        assertNull(store.currentChat())

        // Zero files or directories created on disk.
        assertEquals(emptyList<String>(), dir.list().orEmpty().toList())

        // Editing, updating, truncating, and clearing work purely in RAM.
        store.updateTurn(ghostId, "r1") { it.copy(result = "done") }
        assertEquals("done", store.turns(ghostId).single().result)
        assertTrue(store.editTurnUserText(ghostId, 0, "edited secret"))
        assertEquals("edited secret", store.turns(ghostId).single().userText)
        assertTrue(store.truncateFrom(ghostId, 0))
        assertTrue(store.turns(ghostId).isEmpty())

        store.clearGhostConversation(ghostId)
        assertFalse(store.isGhost(ghostId))
        assertEquals(GhostMode.Off, store.ghostMode(ghostId))
        assertNull(store.title(ghostId))
        assertEquals(emptyList<String>(), dir.list().orEmpty().toList())
    }

    @Test
    fun switchingEmptyGhostModeUpdatesInPlace() {
        val dir = tmp.newFolder()
        val store = ConversationStore(dir)
        val ghostId = store.newGhostConversation(GhostMode.WithMemory)

        assertTrue(store.setGhostMode(ghostId, GhostMode.Pure))
        assertEquals(GhostMode.Pure, store.ghostMode(ghostId))
        assertTrue(store.setGhostMode(ghostId, GhostMode.Off))
        assertEquals(GhostMode.Off, store.ghostMode(ghostId))
        assertEquals(emptyList<String>(), dir.list().orEmpty().toList())
    }
}
