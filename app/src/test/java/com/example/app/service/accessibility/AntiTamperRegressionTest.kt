package com.example.app.service.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiTamperRegressionTest {

    @Test
    fun android13To16QuickSettingsShadeIsIgnoredOnPowerMenuCheck() {
        val qsShadeTexts = listOf(
            "Internet, Wi-Fi",
            "Bluetooth, Off",
            "Flashlight, Off",
            "Do not disturb, Off",
            "Airplane mode, Off",
            "System update ready — Restart to finish installing"
        )
        assertFalse(
            "Quick Settings shade notification containing 'Restart' must not trigger Power Menu anti-tamper",
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = qsShadeTexts,
                viewIds = listOf("com.android.systemui:id/qs_footer_actions"),
                classNames = listOf("android.widget.FrameLayout"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )

        val realPowerDialogTexts = listOf("Power off", "Restart", "Emergency")
        assertTrue(
            "Real Power Menu dialog with Power off / Restart must still trigger anti-tamper",
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = realPowerDialogTexts,
                viewIds = listOf("com.android.systemui:id/global_actions_view"),
                classNames = listOf("com.android.internal.globalactions.ActionsDialog"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )
    }

    @Test
    fun parentPhoneBlocksClearDataAndUninstallWithoutBlockingClockOrDnsSettings() {
        assertTrue(
            "Settings App Info / Clear Data must trigger PIN lock on Parent phone",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("App info", "ShieldGuard", "Storage & cache", "Uninstall"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false
            )
        )
        assertTrue(
            "OEM App Manager Clear Data subscreen must trigger PIN lock via sticky context",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.oplus.appdetail",
                screenTexts = listOf("Storage usage", "Clear data", "Clear cache"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 15_000L,
                restrictDeviceSettings = false
            )
        )
        assertFalse(
            "Parent phone must NOT block Date & Time settings when restrictDeviceSettings = false",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Date & time", "Set time automatically"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false
            )
        )
        assertFalse(
            "Parent phone must NOT block Private DNS settings when restrictDeviceSettings = false",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Private DNS", "Select Private DNS mode", "Automatic"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false
            )
        )
    }

    @Test
    fun appListLauncherUninstallActionAndConfirmationTriggerAntiTamperLock() {
        assertTrue(
            "Clicking Uninstall in launcher popup with ShieldGuard sticky context triggers PIN lock",
            AntiTamperDetector.isLauncherTamperActionClick(
                packageName = "com.sec.android.app.launcher",
                clickedTexts = listOf("Uninstall"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 20_000L,
                nowElapsedMs = 21_500L
            )
        )
        assertTrue(
            "Launcher Uninstall confirmation dialog triggers PIN lock",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.miui.home",
                screenTexts = listOf("Uninstall ShieldGuard?", "Cancel", "Uninstall"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false
            )
        )
        assertFalse(
            "Unrelated launcher icon tap does not trigger tamper lock",
            AntiTamperDetector.isLauncherTamperActionClick(
                packageName = "com.google.android.apps.nexuslauncher",
                clickedTexts = listOf("YouTube"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 20_000L,
                nowElapsedMs = 21_500L
            )
        )
    }
}
