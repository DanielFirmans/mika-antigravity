package com.wangzan101.mika.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenControlModeTest {
    @Test fun voiceInputModeDefaultsToHoldAndPersistsTap() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        assertEquals(VoiceInputMode.Hold, flags.voiceInputMode())

        flags.setVoiceInputMode(VoiceInputMode.Tap)
        assertEquals(VoiceInputMode.Tap, FeatureFlags(prefs).voiceInputMode())
    }

    @Test fun voiceInputModeParseFallsBackToHoldForUnknownValues() {
        assertEquals(VoiceInputMode.Hold, VoiceInputMode.parse(null))
        assertEquals(VoiceInputMode.Hold, VoiceInputMode.parse("unknown"))
        assertEquals(VoiceInputMode.Tap, VoiceInputMode.parse("Tap"))
    }

    @Test fun screenControlModeDefaultsToVirtualAndPersistsForeground() {
        val prefs = FeatureFlagsCapsuleTest.MemoryPrefs()
        val flags = FeatureFlags(prefs)
        assertEquals(ScreenControlMode.Virtual, flags.screenControlMode())

        flags.setScreenControlMode(ScreenControlMode.Foreground)
        assertEquals(ScreenControlMode.Foreground, FeatureFlags(prefs).screenControlMode())
    }

    @Test fun screenControlModeParseFallsBackToVirtualForUnknownValues() {
        assertEquals(ScreenControlMode.Virtual, ScreenControlMode.parse(null))
        assertEquals(ScreenControlMode.Virtual, ScreenControlMode.parse("unknown"))
        assertEquals(ScreenControlMode.Foreground, ScreenControlMode.parse("Foreground"))
    }
}
