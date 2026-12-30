package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockedAppTamperDetectorTest {

    private val busSim = LockedAppTamperDetector.buildTarget(
        "game.lastgear.bussimulatorcoach",
        listOf("Bus Simulator : Coach Master")
    )!!

    private val facebookLite = LockedAppTamperDetector.buildTarget(
        "com.facebook.lite",
        listOf("Facebook Lite", "Facebook")
    )!!

    private val imo = LockedAppTamperDetector.buildTarget(
        "com.imo.android.imoim",
        listOf("IMO")
    )!!

    private val lockedTargets = listOf(busSim, facebookLite, imo)

    @Test
    fun `launcher long press then Uninstall or App info blocks locked app`() {
        val longPressed = LockedAppTamperDetector.isLauncherLongPress(
            packageName = "com.sec.android.app.launcher",
            clickedTexts = listOf("Bus Simulator : Coach Master"),
            targets = lockedTargets,
            isGuardActive = true
        )
        assertEquals(busSim.packageName, longPressed?.packageName)

        val uninstallHit = LockedAppTamperDetector.detectLauncherActionClick(
            packageName = "com.sec.android.app.launcher",
            clickedTexts = listOf("Uninstall"),
            targets = lockedTargets,
            isGuardActive = true,
            stickyTarget = longPressed,
            stickyElapsedMs = 1_000L,
            nowElapsedMs = 2_500L
        )
        assertNotNull(uninstallHit)
        assertEquals("uninstalling Bus Simulator : Coach Master", uninstallHit!!.actionLabel)
        assertFalse(uninstallHit.actionLabel.startsWith("app uninstall"))

        val appInfoHit = LockedAppTamperDetector.detectLauncherActionClick(
            packageName = "com.sec.android.app.launcher",
            clickedTexts = listOf("App info"),
            targets = lockedTargets,
            isGuardActive = true,
            stickyTarget = longPressed,
            stickyElapsedMs = 1_000L,
            nowElapsedMs = 2_500L
        )
        assertNotNull(appInfoHit)
        assertEquals("locked app Bus Simulator : Coach Master settings", appInfoHit!!.actionLabel)
    }

    @Test
    fun `launcher uninstall of unlocked app is allowed`() {
        assertNull(
            LockedAppTamperDetector.isLauncherLongPress(
                packageName = "com.sec.android.app.launcher",
                clickedTexts = listOf("Calculator"),
                targets = lockedTargets,
                isGuardActive = true
            )
        )
        assertNull(
            LockedAppTamperDetector.detectTamperAttempt(
                packageName = "com.sec.android.app.launcher",
                screenTexts = listOf("Do you want to uninstall Calculator?", "Cancel", "OK"),
                targets = lockedTargets,
                isGuardActive = true,
                stickyTarget = busSim,
                stickyElapsedMs = 1_000L,
                nowElapsedMs = 2_000L
            )
        )
    }

    @Test
    fun `settings app list overview is allowed while tapping locked app row is blocked`() {
        val overviewTexts = listOf("Apps", "Installed apps", "Facebook Lite", "Calculator", "YouTube")
        assertNull(
            LockedAppTamperDetector.detectTamperAttempt(
                packageName = "com.android.settings",
                screenTexts = overviewTexts,
                targets = lockedTargets,
                isGuardActive = true
            )
        )

        val rowHit = LockedAppTamperDetector.detectProtectedRowClick(
            packageName = "com.android.settings",
            clickedTexts = listOf("Facebook Lite"),
            screenTexts = overviewTexts,
            targets = lockedTargets,
            isGuardActive = true
        )
        assertNotNull(rowHit)
        assertEquals("locked app Facebook Lite settings", rowHit!!.actionLabel)

        assertNull(
            LockedAppTamperDetector.detectProtectedRowClick(
                packageName = "com.android.settings",
                clickedTexts = listOf("Calculator"),
                screenTexts = overviewTexts,
                targets = lockedTargets,
                isGuardActive = true
            )
        )
    }

    @Test
    fun `settings app info and clear data dialog block locked apps even without English markers`() {
        val banglaAppInfo = LockedAppTamperDetector.detectTamperAttempt(
            packageName = "com.android.settings",
            screenTexts = listOf("অ্যাপ তথ্য", "Facebook Lite", "আনইনস্টল"),
            targets = lockedTargets,
            isGuardActive = true,
            viewIds = listOf("com.android.settings:id/entity_header_title")
        )
        assertNotNull(banglaAppInfo)
        assertEquals(facebookLite.packageName, banglaAppInfo!!.target.packageName)

        val (action, target) = LockedAppTamperDetector.evaluateContextUpdate(
            packageName = "com.android.settings",
            screenTexts = listOf("App info", "Facebook Lite", "Force stop", "Uninstall", "Storage"),
            targets = lockedTargets
        )
        assertEquals(LockedAppContextAction.ARM, action)
        assertEquals(facebookLite.packageName, target?.packageName)

        val clearDataHit = LockedAppTamperDetector.detectTamperAttempt(
            packageName = "com.android.settings",
            screenTexts = listOf("Delete app data?", "All of this app's data will be deleted permanently.", "Cancel", "OK"),
            targets = lockedTargets,
            isGuardActive = true,
            stickyTarget = target,
            stickyElapsedMs = 1_000L,
            nowElapsedMs = 3_000L
        )
        assertNotNull(clearDataHit)
        assertEquals("clearing data of Facebook Lite", clearDataHit!!.actionLabel)
        assertFalse(clearDataHit.actionLabel.startsWith("app uninstall"))
    }

    @Test
    fun `unlocked app detail page clears sticky context and allows clear data or uninstall`() {
        val (action, target) = LockedAppTamperDetector.evaluateContextUpdate(
            packageName = "com.android.settings",
            screenTexts = listOf("App info", "Calculator", "Force stop", "Uninstall", "Storage"),
            targets = lockedTargets
        )
        assertEquals(LockedAppContextAction.CLEAR, action)
        assertNull(target)

        assertNull(
            LockedAppTamperDetector.detectTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Calculator", "Do you want to uninstall this app?", "Cancel", "OK"),
                targets = lockedTargets,
                isGuardActive = true,
                stickyTarget = busSim,
                stickyElapsedMs = 1_000L,
                nowElapsedMs = 2_000L
            )
        )
    }

    @Test
    fun `play store blocks uninstall click and dialog for locked apps only`() {
        val detailPage = listOf("Bus Simulator : Coach Master", "Uninstall", "Open", "About this app")
        assertNull(
            LockedAppTamperDetector.detectTamperAttempt(
                packageName = "com.android.vending",
                screenTexts = detailPage,
                targets = lockedTargets,
                isGuardActive = true
            )
        )
        val clickHit = LockedAppTamperDetector.detectProtectedRowClick(
            packageName = "com.android.vending",
            clickedTexts = listOf("Uninstall"),
            screenTexts = detailPage,
            targets = lockedTargets,
            isGuardActive = true
        )
        assertNotNull(clickHit)
        assertEquals("uninstalling Bus Simulator : Coach Master", clickHit!!.actionLabel)

        val confirmHit = LockedAppTamperDetector.detectTamperAttempt(
            packageName = "com.android.vending",
            screenTexts = listOf("Bus Simulator : Coach Master", "Do you want to uninstall this app?", "Cancel", "Uninstall"),
            targets = lockedTargets,
            isGuardActive = true
        )
        assertNotNull(confirmHit)
    }

    @Test
    fun `systemui uninstall confirmation blocks locked apps and ignores unlocked apps`() {
        val hit = LockedAppTamperDetector.detectSystemUninstallConfirmation(
            packageName = "com.android.systemui",
            screenTexts = listOf("Uninstall Bus Simulator : Coach Master?", "Cancel", "OK"),
            targets = lockedTargets,
            isGuardActive = true
        )
        assertNotNull(hit)
        assertEquals("uninstalling Bus Simulator : Coach Master", hit!!.actionLabel)

        assertNull(
            LockedAppTamperDetector.detectSystemUninstallConfirmation(
                packageName = "com.android.systemui",
                screenTexts = listOf("Uninstall Notepad?", "Cancel", "OK"),
                targets = lockedTargets,
                isGuardActive = true
            )
        )
    }

    @Test
    fun `short app label uses word boundaries and does not false match substrings`() {
        assertNull(
            LockedAppTamperDetector.findMatchingTarget(
                listOf("Maximum brightness", "Demo mode", "Timeline"),
                lockedTargets
            )
        )
        val matched = LockedAppTamperDetector.findMatchingTarget(
            listOf("Uninstall IMO?"),
            lockedTargets
        )
        assertEquals(imo.packageName, matched?.packageName)
    }

    @Test
    fun `guard stays inactive when bypassed or protection off`() {
        assertNull(
            LockedAppTamperDetector.detectTamperAttempt(
                packageName = "com.google.android.packageinstaller",
                screenTexts = listOf("Bus Simulator : Coach Master", "Do you want to uninstall this app?"),
                targets = lockedTargets,
                isGuardActive = false
            )
        )
        assertTrue(busSim.matchIdentifiers.contains("bus simulator : coach master"))
    }

    @Test
    fun `samsung dual messenger disable dialog blocks locked apps and allows unlocked apps`() {
        assertTrue(AntiTamperDetector.isSettingsOrInstallerPackage("com.samsung.android.da.daagent"))
        val facebook = LockedAppTamperDetector.buildTarget("com.facebook.katana", listOf("Facebook"))!!
        val targetsWithPrimaryFirst = listOf(facebook) + lockedTargets
        val hit = LockedAppTamperDetector.detectTamperAttempt(
            packageName = "com.samsung.android.da.daagent",
            screenTexts = listOf(
                "Facebook",
                "Facebook and all the functions related to it will be disabled. If you disable this app, you can enable it again later in Settings.",
                "Cancel",
                "Disable"
            ),
            targets = targetsWithPrimaryFirst,
            isGuardActive = true
        )
        assertNotNull(hit)
        assertEquals("disabling Facebook", hit!!.actionLabel)

        assertNull(
            LockedAppTamperDetector.detectTamperAttempt(
                packageName = "com.samsung.android.da.daagent",
                screenTexts = listOf(
                    "Daraz",
                    "Daraz and all the functions related to it will be disabled.",
                    "Cancel",
                    "Disable"
                ),
                targets = targetsWithPrimaryFirst,
                isGuardActive = true,
                stickyTarget = facebook,
                stickyElapsedMs = 1_000L,
                nowElapsedMs = 2_000L
            )
        )
    }

    @Test
    fun `play store uninstall dialog keeps sticky context and ignores recommendations carousel`() {
        val bottomSheet = listOf(
            "Close sheet", "Facebook Lite", "Meta Platforms, Inc.", "Contains ads",
            "Uninstall", "Update", "More apps to try", "Instagram", "Daraz"
        )
        val (action, armed) = LockedAppTamperDetector.evaluateContextUpdate(
            packageName = "com.android.vending",
            screenTexts = bottomSheet,
            targets = lockedTargets
        )
        assertEquals(LockedAppContextAction.ARM, action)
        assertEquals(facebookLite.packageName, armed?.packageName)

        // Dialog window ("Uninstall this app?" / "Cancel" / "Uninstall") must KEEP sticky context, not clear it!
        val dialogTexts = listOf("Uninstall this app?", "Cancel", "Uninstall")
        val (dlgAction, _) = LockedAppTamperDetector.evaluateContextUpdate(
            packageName = "com.android.vending",
            screenTexts = dialogTexts,
            targets = lockedTargets
        )
        assertEquals(LockedAppContextAction.KEEP, dlgAction)

        val hit = LockedAppTamperDetector.detectTamperAttempt(
            packageName = "com.android.vending",
            screenTexts = dialogTexts,
            targets = lockedTargets,
            isGuardActive = true,
            stickyTarget = armed,
            stickyElapsedMs = 1_000L,
            nowElapsedMs = 3_000L
        )
        assertNotNull(hit)
        assertEquals("uninstalling Facebook Lite", hit!!.actionLabel)

        // Opening an unlocked app whose "More apps to try" shows Facebook Lite must NOT arm or block.
        val unlockedSheet = listOf(
            "Close sheet", "Daraz", "Daraz Mobile", "Uninstall", "More apps to try", "Facebook Lite"
        )
        val (unlockedAction, _) = LockedAppTamperDetector.evaluateContextUpdate(
            packageName = "com.android.vending",
            screenTexts = unlockedSheet,
            targets = lockedTargets
        )
        assertEquals(LockedAppContextAction.CLEAR, unlockedAction)
    }
}
