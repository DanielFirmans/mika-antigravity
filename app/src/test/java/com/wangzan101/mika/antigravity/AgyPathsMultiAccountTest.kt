package com.wangzan101.mika.antigravity

import com.wangzan101.mika.cap.sandbox.JVM_GATE
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.core.workspace.SandboxTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AgyPathsMultiAccountTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun baseUrlRoundTripDefaultAndSecondary() {
        assertEquals("antigravity://cli", AgyPaths.baseUrlForAccount("default"))
        assertEquals("default", AgyPaths.accountIdFromBaseUrl("antigravity://cli"))
        assertEquals("default", AgyPaths.accountIdFromBaseUrl("antigravity://cli/"))

        val secondUrl = AgyPaths.baseUrlForAccount("acc-12345678")
        assertEquals("antigravity://cli/acc-12345678", secondUrl)
        assertEquals("acc-12345678", AgyPaths.accountIdFromBaseUrl(secondUrl))
    }

    @Test
    fun hostTokensAreIsolatedPerAccount() {
        val dirs = SandboxDirs(tmp.newFolder("sandbox"), tmp.newFolder("tmp"), tmp.newFolder("lib"), JVM_GATE, SandboxTree())
        val defToken = AgyPaths.hostToken(dirs, AgyPaths.DEFAULT_ACCOUNT_ID)
        val ultraToken = AgyPaths.hostToken(dirs, "ultra")

        assertFalse(defToken.canonicalPath == ultraToken.canonicalPath)
        assertTrue(defToken.path.endsWith(".gemini/antigravity-cli/antigravity-oauth-token"))
        assertTrue(ultraToken.path.contains(".mika-agy-accounts/ultra/.gemini/antigravity-cli"))
    }

    @Test
    fun accountStoreMigratesRenamesAndRemovesCleanly() {
        val dir = tmp.newFolder("settings")
        val store = AgyAccountStore(dir, clock = { 1000L })

        val migrated = store.migrateDefaultIfNeeded(hasDefaultToken = true)
        assertEquals(1, migrated.size)
        assertEquals("default", migrated[0].id)
        assertEquals("Google Pro", migrated[0].label)

        val secondId = store.nextAccountId()
        assertTrue(secondId.startsWith("acc-"))
        store.addOrUpdate(secondId, "Google Ultra")
        assertEquals(2, store.list().size)

        store.rename(secondId, "Ultra Main")
        assertEquals("Ultra Main", store.get(secondId)?.label)

        val reloaded = AgyAccountStore(dir)
        assertEquals(2, reloaded.list().size)
        assertEquals("Ultra Main", reloaded.get(secondId)?.label)

        reloaded.remove(secondId)
        assertEquals(1, reloaded.list().size)
    }
}
