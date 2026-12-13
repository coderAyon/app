package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiTamperDetectorTest {

    @Test
    fun `Android and SystemUI uninstall prompts must identify ShieldGuard`() {
        assertTrue(AntiTamperDetector.isSystemUninstallConfirmation(
            "android", listOf("ShieldGuard", "Do you want to uninstall this app?", "Cancel", "OK")
        ))
        assertTrue(AntiTamperDetector.isSystemUninstallConfirmation(
            "com.android.systemui", listOf("ShieldGuard", "Deactivate and uninstall")
        ))
        assertFalse(AntiTamperDetector.isSystemUninstallConfirmation(
            "android", listOf("Another App", "Do you want to uninstall this app?")
        ))
        assertFalse(AntiTamperDetector.isSystemUninstallConfirmation(
            "com.android.systemui", listOf("ShieldGuard", "Power off", "Restart")
        ))
    }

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

    @Test
    fun `blocks sticky uninstall and clear data confirmation dialogs without app title repeated`() {
        val clearDataModal = listOf("Delete app data?", "All of this app's data will be deleted permanently.", "Cancel", "Delete")
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = clearDataModal,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 14_000L
            )
        )

        val oemUninstallModal = listOf("Do you want to uninstall this app?", "Cancel", "OK")
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.samsung.android.packageinstaller",
                screenTexts = oemUninstallModal,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 18_500L
            )
        )

        // Expired context (> 20s) for another unrelated app must NOT falsely trigger
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = oemUninstallModal,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 35_000L
            )
        )

        assertEquals("app uninstall", AntiTamperDetector.describeTamperAction(listOf("Do you want to uninstall this app?")))
        assertEquals("clearing app data", AntiTamperDetector.describeTamperAction(listOf("Delete app data?", "Clear storage")))
    }

    @Test
    fun `does not falsely block top-level Accessibility settings list`() {
        val accessibilityOverview = listOf("Accessibility", "Downloaded apps", "ShieldGuard Reels & App Protection", "On")
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = accessibilityOverview,
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
    }

    @Test
    fun `detects software power and restart menu in systemui while ignoring notification shade`() {
        assertTrue(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("Emergency", "Lockdown", "Power off", "Restart"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )

        assertTrue(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("Reboot to safe mode", "Tap OK to reboot in safe mode", "Cancel", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )

        assertTrue(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("Power off", "Reboot"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )

        // Notification shade & Quick Settings must never falsely lock
        assertFalse(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("19:55", "Internet", "Bluetooth", "Flashlight", "No notifications", "Emergency calls only"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )

        // Disabled by parent toggle or active parent PIN bypass permits power menu
        assertFalse(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("Power off", "Restart"),
                isSetupComplete = true,
                isTamperBypassActive = true,
                blockPowerMenuEnabled = true
            )
        )
        assertFalse(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("Power off", "Restart"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = false
            )
        )

        assertEquals("power off / restart menu", AntiTamperDetector.describeTamperAction(listOf("Power off", "Restart")))
    }

    @Test
    fun `blocks date-time manipulation, VPN forget, and battery restriction tampering`() {
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Date & time", "Set time automatically", "Set time"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("ShieldGuard VPN", "Disconnect", "Forget"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("ShieldGuard", "App battery usage", "Restricted"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
    }

    @Test
    fun `requires GlobalActions metadata for legacy android power menu package`() {
        assertTrue(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "android",
                screenTexts = listOf("Power off", "Restart"),
                classNames = listOf("com.android.server.policy.GlobalActions\$GlobalActionsDialog"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )
        assertFalse(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "android",
                screenTexts = listOf("Choose an action", "Power off", "Restart"),
                classNames = listOf("android.app.AlertDialog"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )
    }

    @Test
    fun `blocks Private DNS settings screen and Samsung Appear on top without app title gaps`() {
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Private DNS", "Select Private DNS mode", "Private DNS provider hostname", "Automatic"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Appear on top", "ShieldGuard", "Allow permission"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
    }

    @Test
    fun `does not falsely lock on OTA notification inside shade or generic Turn off dialogs`() {
        assertFalse(
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = listOf("Internet", "Bluetooth", "Software update ready", "Tap to restart your phone"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Turn off Wi-Fi hotspot?", "Cancel", "Turn off"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 15_000L
            )
        )
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Turn off ShieldGuard?", "Stop service", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 15_000L
            )
        )
    }
}
