package com.example.app.service.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSilencerTest {
    @Test
    fun everyLockPopupIsSilentExceptTheTwoThatKeepTheAppOpen() {
        val open = setOf(LockOverlayMode.STUDY_CONTENT_PAUSED, LockOverlayMode.TAMPER_PIN_PROMPT)
        for (mode in LockOverlayMode.entries) {
            if (mode in open) assertFalse(mode.name, PlaybackSilencer.silences(mode))
            else assertTrue(mode.name, PlaybackSilencer.silences(mode))
        }
    }

    @Test
    fun watchesCloselyAtFirstAndWheneverSoundComesBack() {
        assertEquals(350L, PlaybackSilencer.nextDelayMs(checks = 0, failedChecks = 0))
        assertEquals(350L, PlaybackSilencer.nextDelayMs(checks = 9, failedChecks = 0))
        assertEquals(1_000L, PlaybackSilencer.nextDelayMs(checks = 10, failedChecks = 0))
        assertEquals(350L, PlaybackSilencer.nextDelayMs(checks = 500, failedChecks = 1))
    }
}
