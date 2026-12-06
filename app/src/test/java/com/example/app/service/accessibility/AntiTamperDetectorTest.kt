package com.example.app.service.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiTamperDetectorTest {

    @Test
    fun `detects App Info uninstall and accessibility disable attempts after setup`() {
        val appInfoTexts = listOf("App info", "ShieldGuard", "Uninstall", "Force stop", "Storage & cache")
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = appInfoTexts,
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )

        val accessibilityTexts = listOf("Accessibility", "ShieldGuard Reels & App Protection", "Use service", "Stop")
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = accessibilityTexts,
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
    }

    @Test
    fun `permits settings access during initial setup or active parent PIN bypass`() {
        val restrictedSettings = listOf("App info", "ShieldGuard", "Allow restricted settings")
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = restrictedSettings,
                isSetupComplete = false,
                isTamperBypassActive = false
            )
        )

        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = restrictedSettings,
                isSetupComplete = true,
                isTamperBypassActive = true
            )
        )
    }

    @Test
    fun `ignores unrelated system settings screens`() {
        val wifiTexts = listOf("Network & internet", "Wi-Fi", "Connected")
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = wifiTexts,
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
    }
}
