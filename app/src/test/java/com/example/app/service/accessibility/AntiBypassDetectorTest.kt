package com.example.app.service.accessibility

import com.example.app.data.local.PolicyEntity
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.HideAppMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiBypassDetectorTest {

    @Test
    fun `blocks third party VPN proxy Tor and App Cloner apps when guard is enabled`() {
        val bypassPackages = listOf(
            "com.nordvpn.android" to "NordVPN",
            "free.vpn.unblock.proxy.turbovpn" to "Turbo VPN",
            "org.torproject.android" to "Orbot",
            "org.torproject.torbrowser" to "Tor Browser",
            "com.lbe.parallel.intl" to "Parallel Space",
            "com.ludashi.dualspace" to "Dual Space",
            "com.applisto.appcloner" to "App Cloner",
            "oasisfeng.island" to "Island",
            "com.custom.proxygate" to "Free Proxy Tunnel",
            "com.github.kr328.clash" to "Clash"
        )

        for ((pkg, label) in bypassPackages) {
            val decision = AntiBypassDetector.evaluate(
                packageName = pkg,
                uiContext = ScreenUiContext(emptyList(), emptyList(), emptyList()),
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false,
                appLabel = label
            )
            assertTrue("Expected bypass package to be blocked: $pkg", decision.blocked)
        }
    }

    @Test
    fun `never blocks ShieldGuard core system apps or standard browsers`() {
        val safePackages = listOf(
            "com.example.app" to "ShieldGuard",
            "com.android.chrome" to "Chrome",
            "org.mozilla.firefox" to "Firefox",
            "com.brave.browser" to "Brave",
            "com.android.proxyhandler" to "ProxyHandler",
            "com.android.vpndialogs" to "VpnDialogs",
            "org.khanacademy.android" to "Khan Academy",
            "com.supercell.clashofclans" to "Clash of Clans",
            "com.supercell.clashroyale" to "Clash Royale"
        )

        for ((pkg, label) in safePackages) {
            val decision = AntiBypassDetector.evaluate(
                packageName = pkg,
                uiContext = ScreenUiContext(emptyList(), emptyList(), emptyList()),
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false,
                appLabel = label
            )
            assertFalse("Expected safe package to stay allowed: $pkg", decision.blocked)
        }
    }

    @Test
    fun `blocks Play Store searches and install pages for VPN or cloner tools only`() {
        val vpnSearch = ScreenUiContext(
            viewIds = listOf("com.android.vending:id/search_box_text_input"),
            textsAndDescriptions = listOf("Turbo VPN - Unlimited Proxy", "Install"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("turbo vpn")
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = vpnSearch,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val samsungPlayResults = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf(
                "VPN security badging",
                "See apps",
                "Turbo VPN - Secure VPN Proxy\nInnovative Connecting\nTools\nStar rating: 4.5\n41 MB\nVerified"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = samsungPlayResults,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val clonerDetail = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Parallel Space - Multi Accounts", "LBE Tech", "Install", "About this app"),
            classNames = emptyList(),
            inputOrUrlTexts = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = clonerDetail,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val khanSearch = ScreenUiContext(
            viewIds = listOf("com.android.vending:id/search_box_text_input"),
            textsAndDescriptions = listOf("Khan Academy", "Install", "About this app"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("khan academy")
        )
        assertFalse(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = khanSearch,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )
    }

    @Test
    fun `blocks sideloaded VPN APK install and Settings VPN or Multiple Users screens`() {
        val sideloadVpn = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("SuperVPN", "Do you want to install this app?", "Cancel", "Install"),
            classNames = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.google.android.packageinstaller",
                uiContext = sideloadVpn,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val settingsVpn = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("VPN", "Add VPN profile", "Always-on VPN", "None connected"),
            classNames = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.settings",
                uiContext = settingsVpn,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val samsungOneUiVpn = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Navigate up", "VPN", "More options", "ShieldGuard Selective Internet Control", "Settings"),
            classNames = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.settings",
                uiContext = samsungOneUiVpn,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val settingsUsers = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Multiple users", "Admin", "Add guest", "Add user"),
            classNames = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.settings",
                uiContext = settingsUsers,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )

        val networkMenu = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Network & internet", "Internet", "Calls & SMS", "SIMs", "VPN", "Private DNS"),
            classNames = emptyList()
        )
        assertFalse(
            AntiBypassDetector.evaluate(
                packageName = "com.android.settings",
                uiContext = networkMenu,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )
    }

    @Test
    fun `respects toggle off PIN bypass window and Room PolicyEntity round trip`() {
        val vpnContext = ScreenUiContext(emptyList(), emptyList(), emptyList())
        assertFalse(
            AntiBypassDetector.evaluate(
                packageName = "com.nordvpn.android",
                uiContext = vpnContext,
                antiBypassGuardEnabled = false,
                isSetupComplete = true,
                isTamperBypassActive = false
            ).blocked
        )
        assertFalse(
            AntiBypassDetector.evaluate(
                packageName = "com.nordvpn.android",
                uiContext = vpnContext,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = true
            ).blocked
        )

        val entity = PolicyEntity(
            childDeviceId = "c_test",
            parentId = "p_test",
            deviceName = "Test Phone",
            parentPinHash = "",
            reelsLimit = 10,
            isDeviceLocked = false,
            studyModeEnabled = false,
            youtubeStudyModeEnabled = false,
            browserStudyModeEnabled = true,
            cutAllSocialInternet = false,
            blockedPackagesCsv = "",
            internetBlockedPackagesCsv = "",
            emergencyUnlockedUntilMs = 0L,
            hideAppMode = HideAppMode.VISIBLE.name,
            antiBypassGuardEnabled = false,
            schedulesJson = "",
            updatedAt = 0L
        )
        val domain = entity.toDomain()
        assertEquals(true, domain.browserStudyModeEnabled)
        assertEquals(false, domain.antiBypassGuardEnabled)
        assertTrue(domain.isBrowserStudyFilterActive())

        val defaultPolicy = ChildDevicePolicy(childDeviceId = "c2", parentId = "p2")
        assertFalse(defaultPolicy.browserStudyModeEnabled)
        assertTrue(defaultPolicy.antiBypassGuardEnabled)
    }

    private fun playStoreBlocked(vararg texts: String) = AntiBypassDetector.evaluate(
        packageName = "com.android.vending",
        uiContext = ScreenUiContext(emptyList(), texts.toList(), emptyList()),
        antiBypassGuardEnabled = true,
        isSetupComplete = true,
        isTamperBypassActive = false
    ).blocked

    @Test
    fun `ordinary Play Store search is not blocked by one result that mentions a VPN`() {
        assertFalse(
            playStoreBlocked(
                "Search", "browser", "Filters", "Sponsored", "Chrome", "Install",
                "Opera browser with free VPN", "Star rating: 4.5", "Firefox"
            )
        )
        assertTrue(playStoreBlocked("Search", "fast vpn", "Filters", "Something else", "Install"))
        assertTrue(
            playStoreBlocked(
                "a", "b", "c", "d", "Install", "Turbo VPN - Fast", "Super VPN Master", "Proton VPN: Private"
            )
        )
    }

    @Test
    fun `blocks Play Store searches and store pages for locked games and apps when guard enabled`() {
        val busSim = LockedAppTamperDetector.buildTarget(
            "com.maleo.bussimulatorid",
            listOf("Bus Simulator Indonesia")
        )!!
        val freeFire = LockedAppTamperDetector.buildTarget(
            "com.dts.freefiremax",
            listOf("Free Fire MAX")
        )!!
        val locked = listOf(busSim, freeFire)

        // Exact Compose search results layout observed on SM-A505F (top bar at bottom of hierarchy)
        val searchResults = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf(
                "Sponsored",
                "Bus Simulator India\nMaleo\nStar rating: 4.0",
                "Install",
                "Bus Simulator Indonesia\nInstalled",
                "Play",
                "Navigate up",
                "bus simulator indonesia",
                "Search Google Play",
                "Voice Search",
                "Games",
                "Apps"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = searchResults,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lockedTargets = locked
            ).blocked
        )

        // Partial multi-word typing in Play Store search bar
        val partialTyping = ScreenUiContext(
            viewIds = listOf("com.android.vending:id/search_box_text_input"),
            textsAndDescriptions = listOf("Top charts", "Children"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("free fire")
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = partialTyping,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lockedTargets = locked
            ).blocked
        )

        // Half-sheet details page over Play Store Home ("Top charts" behind) must still catch locked app
        val lockedHalfSheet = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf(
                "Close sheet",
                "Bus Simulator Indonesia",
                "Maleo",
                "Contains ads",
                "Uninstall",
                "Play",
                "More apps to try",
                "Top charts",
                "Children"
            ),
            classNames = emptyList()
        )
        assertTrue(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = lockedHalfSheet,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lockedTargets = locked
            ).blocked
        )

        // Unlocked game search/details must remain allowed even when Recommendations mention locked games
        val unlockedHalfSheet = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf(
                "Close sheet",
                "Subway Surfers",
                "SYBO Games",
                "Uninstall",
                "Play",
                "More apps to try",
                "Bus Simulator Indonesia",
                "Free Fire MAX"
            ),
            classNames = emptyList()
        )
        assertFalse(
            AntiBypassDetector.evaluate(
                packageName = "com.android.vending",
                uiContext = unlockedHalfSheet,
                antiBypassGuardEnabled = true,
                isSetupComplete = true,
                isTamperBypassActive = false,
                lockedTargets = locked
            ).blocked
        )
    }
}
