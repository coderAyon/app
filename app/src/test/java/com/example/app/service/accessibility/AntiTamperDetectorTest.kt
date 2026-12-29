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
    fun `protects the Samsung page of our service but not the lists before it`() {
        fun tamper(vararg texts: String) = AntiTamperDetector.isTamperAttempt(
            packageName = "com.samsung.accessibility",
            screenTexts = texts.toList(),
            isSetupComplete = true,
            isTamperBypassActive = false
        )
        val name = "ShieldGuard Reels & App Protection"
        val page = arrayOf("Navigate up", name, "$name, ", "On", "$name shortcut", "Off", "Settings",
            "Uses screen content in supported apps to count Reels and Shorts, enforce Personal Use or family limits")
        assertTrue(tamper(*page))
        assertEquals("accessibility protection", AntiTamperDetector.describeTamperAction(page.toList()))
        assertFalse(tamper("Navigate up", "Installed services", "ChatGPT screen help", "Off", "Link to Windows", "Off", name, "On"))
        assertFalse(tamper("Navigate up", "Accessibility", "Recommended for you", "TalkBack", "Installed services", "3 services"))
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

    @Test
    fun `a tap on our row in any Settings list asks for the PIN before App info opens`() {
        fun tap(text: String, pkg: String = "com.android.settings", bypass: Boolean = false, setup: Boolean = true) =
            AntiTamperDetector.isProtectedSettingsRowClick(pkg, listOf(text), setup, bypass)
        assertTrue(tap("ShieldGuard"))
        assertTrue(tap("ShieldGuard", pkg = "com.samsung.accessibility"))
        assertFalse(tap("YouTube"))
        assertFalse(tap("ShieldGuard", bypass = true))
        assertFalse(tap("ShieldGuard", setup = false))
        assertFalse(tap("ShieldGuard", pkg = "com.sec.android.app.launcher"))
    }

    @Test
    fun `App info and uninstall are known by layout when the phone is in Bangla`() {
        fun tamper(pkg: String, ids: List<String> = emptyList(), classes: List<String> = emptyList(), vararg texts: String) =
            AntiTamperDetector.isTamperAttempt(
                packageName = pkg,
                screenTexts = texts.toList(),
                isSetupComplete = true,
                isTamperBypassActive = false,
                viewIds = ids,
                classNames = classes
            )
        val header = listOf("com.android.settings:id/entity_header_title")
        assertTrue(tamper("com.android.settings", header, texts = arrayOf("ShieldGuard", "আনইনস্টল", "জোর করে থামান")))
        assertFalse(tamper("com.android.settings", header, texts = arrayOf("YouTube", "আনইনস্টল")))
        assertFalse(tamper("com.android.settings", texts = arrayOf("ShieldGuard", "YouTube", "সব অ্যাপ")))
        val uninstaller = listOf("com.android.packageinstaller.UninstallerActivity")
        assertTrue(tamper("com.google.android.packageinstaller", classes = uninstaller, texts = arrayOf("ShieldGuard", "ঠিক আছে")))
        assertFalse(tamper("com.google.android.packageinstaller", texts = arrayOf("ShieldGuard", "আপডেট")))
    }

    @Test
    fun `in another language only a page about our app alone asks for the PIN`() {
        fun tamper(pkg: String, otherApp: Boolean, english: Boolean = false, vararg texts: String) =
            AntiTamperDetector.isTamperAttempt(
                packageName = pkg,
                screenTexts = texts.toList(),
                isSetupComplete = true,
                isTamperBypassActive = false,
                isPhoneInEnglish = english,
                namesOtherApp = { otherApp }
            )
        assertTrue(tamper("com.miui.securitycenter", false, texts = arrayOf("ShieldGuard", "আনইনস্টল")))
        assertFalse(tamper("com.android.settings", true, texts = arrayOf("ShieldGuard", "YouTube")))
        assertFalse(tamper("com.miui.securitycenter", false, texts = arrayOf("YouTube", "আনইনস্টল")))
        assertFalse(tamper("com.google.android.permissioncontroller", false, texts = arrayOf("ShieldGuard", "অনুমতি দিন")))
        assertFalse(tamper("com.android.settings", false, english = true, texts = arrayOf("ShieldGuard", "Notifications")))
    }

    @Test
    fun `another app can be uninstalled without a PIN right after ShieldGuard was looked at`() {
        fun tamper(name: String, question: String) = AntiTamperDetector.isTamperAttempt(
            packageName = "com.google.android.packageinstaller",
            screenTexts = listOf(name, question, "Cancel", "OK"),
            isSetupComplete = true,
            isTamperBypassActive = false,
            lastShieldGuardContextElapsedMs = 10_000L,
            nowElapsedMs = 12_000L
        )
        assertFalse(tamper("Wallverse", "Do you want to uninstall this app?"))
        assertTrue(tamper("ShieldGuard", "Do you want to uninstall this app?"))
    }

    @Test
    fun `Settings and home apps named by the phone itself are known`() {
        val before = AntiTamperDetector.deviceApps
        try {
            AntiTamperDetector.deviceApps = DeviceSystemApps.Found(setOf("com.newbrand.config"), setOf("com.newbrand.desk"))
            assertTrue(AntiTamperDetector.isEscapeFromLock("com.newbrand.config"))
            assertTrue(AntiTamperDetector.isLauncherPackage("com.newbrand.desk"))
            assertFalse(AntiTamperDetector.isLockScreenCoveredBy("com.newbrand.desk", "com.example.app"))
        } finally {
            AntiTamperDetector.deviceApps = before
        }
    }

    @Test
    fun `only Settings, installers and the store are closed during a lock`() {
        assertTrue(AntiTamperDetector.isEscapeFromLock("com.android.settings"))
        assertTrue(AntiTamperDetector.isEscapeFromLock("com.google.android.packageinstaller"))
        assertTrue(AntiTamperDetector.isEscapeFromLock("com.android.vending"))
        assertFalse(AntiTamperDetector.isEscapeFromLock("com.sec.android.app.launcher"))
        assertFalse(AntiTamperDetector.isEscapeFromLock("com.samsung.android.incallui"))
        assertFalse(AntiTamperDetector.isEscapeFromLock(null))
    }

    @Test
    fun `any app that hides the lock screen is closed, but a phone call is not`() {
        fun covered(pkg: String?) = AntiTamperDetector.isLockScreenCoveredBy(pkg, "com.example.app")
        assertTrue(covered("android"))
        assertTrue(covered("com.some.bank"))
        assertFalse(covered("com.example.app"))
        assertFalse(covered("com.samsung.android.incallui"))
        assertFalse(covered("com.google.android.dialer"))
        assertFalse(covered("com.android.systemui"))
        assertFalse(covered("com.sec.android.app.launcher"))
        assertFalse(covered(null))
    }
}
