package com.wangzan101.mika.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FocusProfileStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun seedsDefaultWorkAndPrivateAndPersistsChanges() {
        val dir = tmp.newFolder("settings")
        val store = FocusProfileStore(dir)
        val initial = store.profiles.value
        assertEquals(2, initial.size)
        assertEquals("Work", initial[0].name)
        assertEquals("Private", initial[1].name)
        assertEquals(FocusProfileStore.DEFAULT_WORK_ID, store.activeId.value)

        assertTrue(store.setActive(FocusProfileStore.DEFAULT_PRIVATE_ID))
        assertEquals(FocusProfileStore.DEFAULT_PRIVATE_ID, store.activeId.value)

        val study = store.add("Study", AnswerStylePreset.StepByStep, "Use analogies", activate = true)
        assertNotNull(study)
        assertEquals(study!!.id, store.activeId.value)
        assertTrue(study.promptBlock().contains("Use analogies"))

        assertTrue(store.rename(study.id, "Kuliah"))
        assertTrue(store.updateStyle(study.id, AnswerStylePreset.LongDetailed, "Detailed examples"))

        // Reload from disk
        val reloaded = FocusProfileStore(dir)
        assertEquals(3, reloaded.profiles.value.size)
        val reloadedStudy = reloaded.active()!!
        assertEquals("Kuliah", reloadedStudy.name)
        assertEquals(AnswerStylePreset.LongDetailed, reloadedStudy.stylePreset)

        // Delete down to one profile, then refuse deleting the last remaining profile
        assertTrue(reloaded.delete(study.id))
        assertTrue(reloaded.delete(FocusProfileStore.DEFAULT_PRIVATE_ID))
        assertFalse(reloaded.delete(FocusProfileStore.DEFAULT_WORK_ID))
        assertEquals(1, reloaded.profiles.value.size)
    }
}
