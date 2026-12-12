package com.wangzan101.mika.toolkit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SmartRoutinesManagerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun coldInitSeedsDefaultRoutinesWithoutNullPointerException() {
        val dir = temp.newFolder("toolkit")
        val mgr = SmartRoutinesManager(toolkitDir = dir)
        val initial = mgr.routines.value
        assertTrue("Expected default routines seeded on first launch", initial.size >= 4)
        assertTrue(java.io.File(dir, "smart-routines.json").isFile)

        // Reloading from disk preserves persisted routines cleanly.
        val added = mgr.addCustom(name = "Work Desk", dndOn = true, mediaVolumePct = 35, torchOn = false)
        val reloaded = SmartRoutinesManager(toolkitDir = dir)
        assertTrue(reloaded.routines.value.any { it.id == added.id && it.name == "Work Desk" })

        reloaded.delete(added.id)
        val afterDelete = SmartRoutinesManager(toolkitDir = dir)
        assertEquals(initial.size, afterDelete.routines.value.size)
    }
}
