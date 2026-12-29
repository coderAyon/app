package com.example.app.service.accessibility

import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildPolicySyncEvent
import com.example.app.domain.model.ChildRemoteSyncEvaluator
import com.example.app.ui.parent.filterCatalogDevices
import org.junit.Assert.assertEquals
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

    @Test
    fun postPinUninstallAndClearDataConfirmationsTriggerOnlyOnPositiveConfirm() {
        assertTrue(
            "PackageInstaller OK click during bypass must disconnect child devices",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.google.android.packageinstaller",
                clickedTexts = listOf("OK"),
                screenTexts = listOf("ShieldGuard", "Do you want to uninstall this app?", "Cancel", "OK"),
                isTamperBypassActive = true,
                lastShieldGuardContextElapsedMs = 0L,
                nowElapsedMs = 30_000L
            )
        )
        assertTrue(
            "Settings Delete app data confirmation click via sticky context triggers disconnect",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.android.settings",
                clickedTexts = listOf("Delete"),
                screenTexts = listOf(
                    "Delete app data?",
                    "All of this app's data will be deleted permanently.",
                    "Cancel",
                    "Delete"
                ),
                isTamperBypassActive = true,
                lastShieldGuardContextElapsedMs = 25_000L,
                nowElapsedMs = 30_000L
            )
        )
        assertTrue(
            "Launcher Uninstall dialog confirmation triggers disconnect",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.sec.android.app.launcher",
                clickedTexts = listOf("Uninstall"),
                screenTexts = listOf("Uninstall ShieldGuard?", "Cancel", "Uninstall"),
                isTamperBypassActive = true
            )
        )
        assertFalse(
            "Clicking Cancel on uninstall dialog must NEVER disconnect child devices",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.google.android.packageinstaller",
                clickedTexts = listOf("Cancel"),
                screenTexts = listOf("ShieldGuard", "Do you want to uninstall this app?", "Cancel", "OK"),
                isTamperBypassActive = true
            )
        )
        assertFalse(
            "Must NOT disconnect before Parent PIN bypass is verified",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.google.android.packageinstaller",
                clickedTexts = listOf("OK"),
                screenTexts = listOf("ShieldGuard", "Do you want to uninstall this app?", "Cancel", "OK"),
                isTamperBypassActive = false
            )
        )
        assertFalse(
            "Tapping Storage & cache row in App info does not prematurely disconnect kids",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.android.settings",
                clickedTexts = listOf("Storage & cache"),
                screenTexts = listOf("App info", "ShieldGuard", "Storage & cache", "Uninstall"),
                isTamperBypassActive = true,
                lastShieldGuardContextElapsedMs = 25_000L,
                nowElapsedMs = 30_000L
            )
        )
        assertFalse(
            "Uninstalling unrelated app must NEVER disconnect child devices",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.google.android.packageinstaller",
                clickedTexts = listOf("OK"),
                screenTexts = listOf("YouTube", "Do you want to uninstall this app?", "Cancel", "OK"),
                isTamperBypassActive = true,
                lastShieldGuardContextElapsedMs = 5_000L,
                nowElapsedMs = 60_000L
            )
        )
        assertTrue(
            "OEM Settings bottom sheet 'Uninstall app' confirmation triggers removal unlink",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.oplus.appdetail",
                clickedTexts = listOf("Uninstall app"),
                screenTexts = listOf("ShieldGuard", "Uninstall app", "Cancel"),
                isTamperBypassActive = true
            )
        )
    }

    @Test
    fun archivedDeviceUnlinksChildAndFiltersCatalogCleanly() {
        val syncEvent = ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
            exists = true,
            isFromCache = false,
            hasParentId = false,
            parsedPolicy = null
        )
        assertEquals(ChildPolicySyncEvent.UnlinkedByParent, syncEvent)

        val entries = listOf(
            ChildDeviceCatalogEntry(
                childDeviceId = "dev_1",
                parentId = "p1",
                deviceName = "Rafi's Galaxy A52",
                productName = "Galaxy A52",
                deviceManufacturer = "Samsung"
            ),
            ChildDeviceCatalogEntry(
                childDeviceId = "dev_2",
                parentId = "p1",
                deviceName = "Mina's Pixel",
                productName = "Pixel 7",
                deviceManufacturer = "Google"
            )
        )
        assertEquals(listOf("dev_1"), filterCatalogDevices(entries, "galaxy").map { it.childDeviceId })
        assertEquals(2, filterCatalogDevices(entries, "").size)
    }

    @Test
    fun launcherLongPressAndPackageInstallerTriggerPinLockWithoutOverlayDependency() {
        assertTrue(
            "Long-pressing ShieldGuard icon in App Drawer marks sticky context for Uninstall popup",
            AntiTamperDetector.isLauncherProtectedIconLongPress(
                packageName = "com.sec.android.app.launcher",
                clickedTexts = listOf("ShieldGuard"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
        assertTrue(
            "Space-separated 'Shield Guard' label also matches protected app identifiers",
            AntiTamperDetector.mentionsProtectedApp(listOf("Uninstall Shield Guard?"))
        )
        assertTrue(
            "PackageInstaller prompt after long-press sticky context triggers PIN lock even if dialog omits app title",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Do you want to uninstall this app?", "Cancel", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 25_000L,
                restrictDeviceSettings = false
            )
        )
        assertFalse(
            "Long-pressing unrelated app in Launcher does NOT arm sticky tamper context",
            AntiTamperDetector.isLauncherProtectedIconLongPress(
                packageName = "com.google.android.apps.nexuslauncher",
                clickedTexts = listOf("WhatsApp"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )
    }

    @Test
    fun postPinPackageInstallerRequiresOurAppMentionAndRecognizesStealthAlias() {
        assertFalse(
            "Uninstalling unrelated app in PackageInstaller during 20s sticky window must NOT trigger unlink",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.google.android.packageinstaller",
                clickedTexts = listOf("OK"),
                screenTexts = listOf("WhatsApp", "Do you want to uninstall this app?", "Cancel", "OK"),
                isTamperBypassActive = true,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 15_000L,
                includeStealthAlias = true
            )
        )
        assertTrue(
            "Uninstalling ShieldGuard in PackageInstaller triggers post-PIN removal confirmation",
            AntiTamperDetector.isPostPinRemovalConfirmation(
                packageName = "com.google.android.packageinstaller",
                clickedTexts = listOf("OK"),
                screenTexts = listOf("ShieldGuard", "Do you want to uninstall this app?", "Cancel", "OK"),
                isTamperBypassActive = true,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 15_000L
            )
        )
        assertTrue(
            "Stealth Calculator alias is recognized when stealth mode is active",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("App info", "Calculator", "Uninstall", "Force stop"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                includeStealthAlias = true
            )
        )
        assertFalse(
            "Calculator word does NOT false-trigger when stealth mode is inactive",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("App info", "Calculator", "Uninstall", "Force stop"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                includeStealthAlias = false
            )
        )
    }

    @Test
    fun uninstallingOtherAppsNeverTriggersPinEvenWithinStickyWindow() {
        // 1. Settings Apps list showing ShieldGuard alongside other apps must CLEAR sticky context, never arm it.
        assertEquals(
            AntiTamperDetector.ProtectedContextUpdate.CLEAR,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.android.settings",
                screenTexts = listOf("Apps", "See all 52 apps", "ShieldGuard", "WhatsApp", "YouTube")
            )
        )
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("Apps", "See all 52 apps", "ShieldGuard", "WhatsApp", "Uninstall"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 12_000L
            )
        )

        // 2. Play Store Manage Apps list showing ShieldGuard must NOT trigger PIN.
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.vending",
                screenTexts = listOf("Manage apps", "Installed apps", "ShieldGuard", "WhatsApp", "Uninstall"),
                isSetupComplete = true,
                isTamperBypassActive = false
            )
        )

        // 3. Visiting another app's App Info clears sticky context (both with and without 'App info' header).
        assertEquals(
            AntiTamperDetector.ProtectedContextUpdate.CLEAR,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.android.settings",
                screenTexts = listOf("App info", "WhatsApp", "Uninstall", "Force stop", "Storage & cache")
            )
        )
        assertEquals(
            AntiTamperDetector.ProtectedContextUpdate.CLEAR,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.samsung.android.lool",
                screenTexts = listOf("WhatsApp", "Force stop", "Storage usage", "Uninstall")
            )
        )

        // 4. PackageInstaller uninstall prompt naming another app must NEVER trigger PIN even during 20s sticky window.
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("WhatsApp", "Do you want to uninstall this app?", "Cancel", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 12_000L,
                restrictDeviceSettings = false
            )
        )
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.miui.packageinstaller",
                screenTexts = listOf("Uninstall Telegram?", "Cancel", "Uninstall"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 12_000L
            )
        )
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.miui.home",
                screenTexts = listOf("Free Fire MAX", "Do you want to uninstall this app?", "Keep 25 MB of app data", "Cancel", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 12_000L
            )
        )
        assertEquals(
            AntiTamperDetector.ProtectedContextUpdate.CLEAR,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Chrome", "Do you want to uninstall this app?", "Cancel", "OK")
            )
        )

        // 5. Uninstalling ShieldGuard itself STILL triggers PIN and arms sticky context.
        assertEquals(
            AntiTamperDetector.ProtectedContextUpdate.ARM,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.android.settings",
                screenTexts = listOf("App info", "ShieldGuard", "Uninstall", "Force stop", "Storage & cache")
            )
        )
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("ShieldGuard", "Do you want to uninstall this app?", "Cancel", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false
            )
        )
        assertTrue(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.vending",
                screenTexts = listOf("ShieldGuard", "Uninstall", "Open"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false
            )
        )
        // Generic 'Remove active admin' must NOT be mistaken for uninstalling another app.
        assertEquals(
            AntiTamperDetector.ProtectedContextUpdate.KEEP,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.android.settings",
                screenTexts = listOf("Remove active admin", "Cancel", "OK")
            )
        )
        // Uninstalling stock Calculator when stealth mode is OFF must NOT trigger PIN.
        assertFalse(
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Calculator", "Do you want to uninstall this app?", "Cancel", "OK"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                lastShieldGuardContextElapsedMs = 10_000L,
                nowElapsedMs = 12_000L,
                includeStealthAlias = false
            )
        )
    }

    @Test
    fun settingsSearchBarTypingShieldGuardDoesNotTriggerPinLock() {
        assertFalse(
            "Searching 'ShieldGuard' inside com.android.settings.intelligence must NOT pop PIN",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings.intelligence",
                screenTexts = listOf(
                    "ShieldGuard",
                    "Recent searches",
                    "Delete search",
                    "App info",
                    "Display over other apps",
                    "Device admin",
                    "Battery usage"
                ),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = true
            )
        )
        assertEquals(
            "Settings Search must clear sticky context rather than arming it",
            AntiTamperDetector.ProtectedContextUpdate.CLEAR,
            AntiTamperDetector.evaluateProtectedContextUpdate(
                packageName = "com.android.settings.intelligence",
                screenTexts = listOf("ShieldGuard", "App info", "Uninstall")
            )
        )
        assertFalse(
            "Samsung Settings search results with 'Looking for something else?' must NOT pop PIN",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("ShieldGuard", "Looking for something else?", "Battery", "App info"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = true
            )
        )
        assertTrue(
            "Opening actual ShieldGuard App Info after searching MUST still trigger PIN",
            AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = listOf("App info", "ShieldGuard", "Uninstall", "Force stop", "Storage & cache"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = true
            )
        )
    }

    @Test
    fun `personal use guards the date page but not private dns`() {
        fun attempt(vararg texts: String, bypass: Boolean = false) = AntiTamperDetector.isTamperAttempt(
            packageName = "com.android.settings",
            screenTexts = texts.toList(),
            isSetupComplete = true,
            isTamperBypassActive = bypass,
            restrictDeviceSettings = false,
            restrictDateTime = true
        )
        // Texts of the page on a Samsung A50, Android 11.
        val page = arrayOf("Date and time", "Automatic date and time", "Use the date and time provided by your network.", "Use 24-hour format")
        assertTrue(attempt(*page))
        assertFalse(attempt(*page, bypass = true))
        assertFalse(attempt("Private DNS", "Off", "Automatic", "Private DNS provider hostname"))
        assertFalse(attempt("General management", "Language and input", "Date and time", "Reset"))
    }

    @Test
    fun `knows the date page in the language of the phone`() {
        val before = AntiTamperDetector.deviceApps
        try {
            AntiTamperDetector.deviceApps = DeviceSystemApps.Found(
                setOf("com.android.settings"), emptySet(), setOf("তারিখ ও সময়"), setOf("স্বয়ংক্রিয় তারিখ ও সময়", "তারিখ সেট করুন")
            )
            fun attempt(vararg texts: String) = AntiTamperDetector.isTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = texts.toList(),
                isSetupComplete = true,
                isTamperBypassActive = false,
                restrictDeviceSettings = false,
                restrictDateTime = true
            )
            assertTrue(attempt("তারিখ ও সময়", "স্বয়ংক্রিয় তারিখ ও সময়", "তারিখ সেট করুন"))
            assertEquals(
                "date & time settings",
                AntiTamperDetector.describeTamperAction(listOf("তারিখ ও সময়", "স্বয়ংক্রিয় তারিখ ও সময়", "তারিখ সেট করুন"))
            )
            assertFalse(attempt("সাধারণ ব্যবস্থাপনা", "ভাষা ও ইনপুট", "তারিখ ও সময়", "রিসেট"))
        } finally {
            AntiTamperDetector.deviceApps = before
        }
    }
}
