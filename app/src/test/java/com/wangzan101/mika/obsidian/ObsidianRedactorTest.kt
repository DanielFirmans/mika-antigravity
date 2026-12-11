package com.wangzan101.mika.obsidian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObsidianRedactorTest {
    @Test
    fun redactsKeysTokensCardsAndOtpsWhenEnabled() {
        val input = "Key sk-proj1234567890abcdef and OAuth 4/0AbCD1234567890xyz, OTP: 482910, card 4111-2222-3333-4444"
        val clean = ObsidianRedactor.redact(input, enabled = true)
        assertFalse(clean.contains("sk-proj1234567890abcdef"))
        assertFalse(clean.contains("4/0AbCD1234567890xyz"))
        assertFalse(clean.contains("482910"))
        assertFalse(clean.contains("4111-2222-3333-4444"))
        assertTrue(clean.contains("[REDACTED]"))
        assertTrue(clean.contains("[REDACTED-CARD]"))
    }

    @Test
    fun preservesRawTextWhenRedactionDisabled() {
        val input = "My code is sk-proj1234567890abcdef"
        assertEquals(input, ObsidianRedactor.redact(input, enabled = false))
    }
}
