package com.example.app.service.monitor

import com.example.app.domain.model.AppRole
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootPinGuardRegressionTest {

    @Test
    fun bootCountUnavailableDeduplicatesSameBootViaElapsedTime() {
        // Unlocked on the current boot (lastVerifiedElapsedMs = 50s); later QUICKBOOT_POWERON at 75s
        val shouldTriggerSameBoot = BootPinGuard.evaluateBootCompletedTrigger(
            role = AppRole.CHILD,
            isChildPaired = true,
            isSetupComplete = true,
            requirePinAfterBoot = true,
            currentBootCount = -1,
            lastVerifiedBootCount = -1,
            lastTriggeredBootCount = -1,
            protectionEnabled = true,
            currentElapsedMs = 75_000L,
            lastVerifiedElapsedMs = 50_000L
        )
        assertFalse(
            "Delayed QUICKBOOT_POWERON during the same boot must not re-arm Boot PIN",
            shouldTriggerSameBoot
        )

        // After an actual device reboot, elapsedRealtime resets below lastVerifiedElapsedMs
        val shouldTriggerAfterRealReboot = BootPinGuard.evaluateBootCompletedTrigger(
            role = AppRole.CHILD,
            isChildPaired = true,
            isSetupComplete = true,
            requirePinAfterBoot = true,
            currentBootCount = -1,
            lastVerifiedBootCount = -1,
            lastTriggeredBootCount = -1,
            protectionEnabled = true,
            currentElapsedMs = 8_000L,
            lastVerifiedElapsedMs = 50_000L
        )
        assertTrue(
            "Real reboot where elapsedRealtime reset below verified timestamp must arm Boot PIN",
            shouldTriggerAfterRealReboot
        )
    }
}
