package com.wangzan101.mika.obsidian

import com.wangzan101.mika.chat.ConversationSummary
import com.wangzan101.mika.core.agent.Turn
import com.wangzan101.mika.core.learn.memory.MemoryItem
import com.wangzan101.mika.core.learn.memory.MemoryKind
import com.wangzan101.mika.core.learn.memory.MemorySource
import com.wangzan101.mika.core.learn.memory.MemoryStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ObsidianMarkdownTest {
    @Test
    fun formatsChatAndDailyNotesWithFrontmatter() {
        val summary = ConversationSummary(id = "conv-1", title = "Project Plan", updatedAt = 1_700_000_000_000L)
        val turns = listOf(Turn(userText = "Hello Nicole", outcome = "Done", status = "done", note = "Hi!"))
        val (name, md) = ObsidianMarkdown.formatChat(summary, turns, assistantName = "Nicole", redact = true)
        assertTrue(name.endsWith("_project-plan.md"))
        assertTrue(md.contains("title: \"Project Plan\""))
        assertTrue(md.contains("**Nicole:**\nHi!"))

        val daily = ObsidianMarkdown.appendDailyCapture(null, "Buy coffee", "Task", 1_700_000_000_000L, redact = true)
        assertTrue(daily.contains("type: daily"))
        assertTrue(daily.contains("- [ ] "))
        assertTrue(daily.contains("#task Buy coffee"))
    }

    @Test
    fun formatsActiveMemories() {
        val items = listOf(
            MemoryItem("m1", MemoryKind.preference, "Likes concise replies", listOf("style"), MemorySource(type = "manual", atMs = 1L), MemoryStatus.active, pinned = true, createdAt = 1L, updatedAt = 1L),
        )
        val md = ObsidianMarkdown.formatMemories(items, redact = true)
        assertEquals(true, md.contains("- [preference] ★ Likes concise replies #style"))
    }
}
