package com.wangzan101.mika.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class DrawerShortcutsTest {
    @Test
    fun parseDefaultsWhenEmptyOrInvalid() {
        assertEquals(DrawerShortcutsCatalog.DEFAULT, DrawerShortcutsCatalog.parse(null))
        assertEquals(DrawerShortcutsCatalog.DEFAULT, DrawerShortcutsCatalog.parse(""))
        assertEquals(DrawerShortcutsCatalog.DEFAULT, DrawerShortcutsCatalog.parse("InvalidOne,UnknownTwo"))
    }

    @Test
    fun parsePreservesCustomOrderAndDeduplicatesUpToSix() {
        val raw = "Reminders,GhostMemory,Browser,Teach,Browser,Calls,Briefing,Memory"
        val parsed = DrawerShortcutsCatalog.parse(raw)
        assertEquals(
            listOf(
                DrawerShortcutId.Reminders,
                DrawerShortcutId.GhostMemory,
                DrawerShortcutId.Browser,
                DrawerShortcutId.Teach,
                DrawerShortcutId.Calls,
                DrawerShortcutId.Briefing,
            ),
            parsed,
        )
        assertEquals("Reminders,GhostMemory,Browser,Teach,Calls,Briefing", DrawerShortcutsCatalog.format(parsed))
    }

    @Test
    fun toggleRespectsMinAndMaxBounds() {
        val single = listOf(DrawerShortcutId.Browser)
        assertEquals(single, DrawerShortcutsCatalog.toggle(single, DrawerShortcutId.Browser))

        val added = DrawerShortcutsCatalog.toggle(single, DrawerShortcutId.Reminders)
        assertEquals(listOf(DrawerShortcutId.Browser, DrawerShortcutId.Reminders), added)

        val full = DrawerShortcutsCatalog.DEFAULT // 6 items
        assertEquals(full, DrawerShortcutsCatalog.toggle(full, DrawerShortcutId.Reminders))
    }

    @Test
    fun moveSwapsCleanlyWithinBounds() {
        val items = listOf(DrawerShortcutId.Browser, DrawerShortcutId.Teach, DrawerShortcutId.Calls)
        assertEquals(listOf(DrawerShortcutId.Teach, DrawerShortcutId.Browser, DrawerShortcutId.Calls), DrawerShortcutsCatalog.move(items, 1, -1))
        assertEquals(items, DrawerShortcutsCatalog.move(items, 0, -1))
        assertEquals(items, DrawerShortcutsCatalog.move(items, 2, 1))
    }
}
