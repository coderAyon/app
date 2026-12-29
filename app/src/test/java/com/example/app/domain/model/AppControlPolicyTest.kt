package com.example.app.domain.model

import com.example.app.ui.parent.installedAppControlRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppControlPolicyTest {
    @Test
    fun legacyInventoryFiltersSocialAppsWithoutRemovingNetworkOrGameEntries() {
        val installed = mapOf(
            "com.instagram.lite" to "Instagram Lite",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "org.telegram.messenger" to "Telegram",
            "com.unlisted.chat" to "Chat",
            "org.newcomer.android" to "Short Videos",
            "com.bybit.app" to "Bybit",
            "com.android.chrome" to "Chrome",
            "org.torproject.android" to "Orbot",
            "com.nordvpn.android" to "NordVPN",
            "com.editor.reels" to "Reels Editor",
            "com.game.social" to "Social Quest"
        )
        val child = ChildDeviceDashboardState(
            policy = ChildDevicePolicy(),
            installedApps = installed,
            installedGamePackages = setOf("com.game.social")
        )
        assertEquals(
            setOf("com.instagram.android", "com.whatsapp.w4b", "org.telegram.messenger",
                "com.unlisted.chat", "org.newcomer.android"),
            child.installedSocialPackages
        )
        assertEquals(installed.size, installedAppControlRows(child).size)
        assertTrue(installedAppControlRows(child).single { it.packageName == "com.game.social" }.isGame)
    }

    @Test
    fun socialDetectionUsesDeviceMetadataAndRejectsToolsWithMisleadingLabels() {
        val pkg = "org.vendor.opaque"
        assertFalse(SocialAppCatalog.belongsInSocialList(pkg, "Orbit"))
        assertTrue(SocialAppCatalog.belongsInSocialList(pkg, "Orbit", socialCategory = true))
        assertTrue(SocialAppCatalog.belongsInSocialList(pkg, "Orbit", sharesVideo = true))
        for (label in listOf("Social VPN", "Social Trading", "Reels Downloader", "AI Chat", "Video Player")) {
            assertFalse(label, SocialAppCatalog.belongsInSocialList(pkg, label, socialCategory = true))
        }
        assertFalse(SocialAppCatalog.belongsInSocialList("com.store.online", "Online shop"))
        assertFalse(SocialAppCatalog.belongsInSocialList("org.tools.shortcut", "Shortcuts"))
        assertFalse(SocialAppCatalog.belongsInSocialList("com.supervpn.proxy", "SuperVPN"))
        assertFalse(SocialAppCatalog.belongsInSocialList("com.mycryptowallet.app", "MyCryptoWallet"))
        assertFalse(SocialAppCatalog.belongsInSocialList("com.binance.dev", "Binance"))
        assertFalse(SocialAppCatalog.belongsInSocialList("com.google.android.apps.messaging", "Messages"))
        assertFalse(SocialAppCatalog.belongsInSocialList("com.capcut.editor", "CapCut"))
        assertFalse(SocialAppCatalog.belongsInSocialList("org.videolan.vlc", "VLC"))
        assertFalse(SocialAppCatalog.belongsInSocialList("org.productivity.app", "Finance Hub", excludedCategory = true))
        assertTrue(SocialAppCatalog.belongsInSocialList("com.streamvibe.app", "StreamVibe", videoCategory = true))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.psyonix.rl2d", "Rocket League", isEntertainmentOrGameCategory = true))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.bybit.app", "Bybit"))
    }

    @Test
    fun instagramRulesAndReelsBudgetDoNotEnableMessengerRules() {
        val instagram = "com.instagram.android"
        val messenger = "com.facebook.orca"
        val policy = ChildDevicePolicy(
            dnsFilterEnabled = true,
            blockAdultDomains = false,
            studyModeEnabled = true,
            studyModeBlockedPackages = setOf(instagram),
            internetBlockedPackages = setOf(instagram),
            perAppReelsLimits = mapOf(instagram to 2)
        )
        assertTrue(instagram in policy.effectiveBlockedPackages())
        assertFalse(messenger in policy.effectiveBlockedPackages())
        assertFalse(messenger in policy.effectiveInternetBlockedPackages())
        val instagramOnly = policy.effectiveBlockedDomains(2, perAppReelsCount = mapOf(instagram to 2))
        assertTrue("instagram.com" in instagramOnly)
        assertFalse("messenger.com" in instagramOnly)
        // A used-up reels limit closes the sites in the browser, but never the internet of the apps:
        // long videos and the feed keep working.
        val limitReached = policy.copy(studyModeEnabled = false, internetBlockedPackages = emptySet(), reelsLimit = 2)
        val counts = mapOf(instagram to 2)
        assertTrue(limitReached.effectiveBlockedDomains(2, perAppReelsCount = counts).isEmpty())
        val closedSites = limitReached.reelsBlockedWebDomains(2, counts)
        assertTrue("youtube.com" in closedSites)
        assertFalse("messenger.com" in closedSites)
    }

    @Test
    fun onlyRealSiteVisitsAreReported() {
        listOf("facebook.com", "www.facebook.com", "m.youtube.com", "example.com", "cdn.example.com").forEach {
            assertTrue(it, BlockedDomainsCatalog.isWebsiteVisit(it))
        }
        listOf("chat-e2ee-mini.facebook.com", "rr3---sn-jpgjax-q5jr.googlevideo.com", "graph.facebook.com.").forEach {
            assertFalse(it, BlockedDomainsCatalog.isWebsiteVisit(it))
        }
    }

    @Test
    fun inventoryUsesOnlyInstalledAppsAndSeparatesGamesFromReels() {
        val messenger = "com.facebook.orca"
        val telegram = "org.telegram.messenger"
        val google = "com.google.android.googlequicksearchbox"
        val browser = "com.android.chrome"
        val youtube = "com.google.android.youtube"
        val game = "com.vendor.indie"
        val rows = installedAppControlRows(
            ChildDeviceDashboardState(
                policy = ChildDevicePolicy(blockedPackages = setOf("com.deleted.game")),
                installedApps = mapOf(
                    messenger to "Messenger", telegram to "Telegram", google to "Google",
                    browser to "Chrome", youtube to "YouTube", game to "Indie Game"
                ),
                installedGamePackages = setOf(game, "com.deleted.game"),
                socialAppUsageMs = mapOf("com.deleted.game" to 12_000L)
            )
        )
        assertEquals(6, rows.size)
        assertEquals(listOf(game), rows.filter { it.isGame }.map { it.packageName })
        assertEquals(listOf(youtube), rows.filter { it.countsReels }.map { it.packageName })
    }

    @Test
    fun dailyMinuteLimitHonorsTemporaryAccessAndIgnoresOldMessagingReelsLimit() {
        val messenger = "com.facebook.orca"
        val policy = ChildDevicePolicy(
            reelsLimit = 10,
            perAppReelsLimits = mapOf(messenger to 5),
            perAppTimeLimitsMinutes = mapOf(messenger to 15),
            perAppTempUnlockUntilMs = mapOf(messenger to 10_000L)
        )
        val perAppReels = mapOf(messenger to 99)
        assertNull(policy.customReelsLimitForPackage(messenger))
        assertFalse(policy.isReelsLimitExceededForApp(messenger, 99, perAppReels))
        assertFalse(policy.isAnyReelsLimitExceeded(0, perAppReels))
        val limit = requireNotNull(policy.dailyAppTimeLimit("com.facebook.mlite"))
        assertEquals(15, limit.minutes)
        assertEquals(1L, limit.remainingMs(15 * 60_000L - 1))
        assertEquals(0L, limit.remainingMs(15 * 60_000L))
        assertFalse(limit.appliesAt(9_999L))
        assertTrue(limit.appliesAt(10_000L))
    }

    @Test
    fun customCutSocialInternetOnlyCutsSelectedAppsWhenSpecified() {
        val fb = "com.facebook.katana"
        val ig = "com.instagram.android"
        val customPolicy = ChildDevicePolicy(
            dnsFilterEnabled = true,
            cutAllSocialInternet = true,
            cutSocialInternetPackages = setOf(fb)
        )
        val blockedPackages = customPolicy.effectiveInternetBlockedPackages()
        assertTrue(fb in blockedPackages)
        assertTrue("com.facebook.lite" in blockedPackages)
        assertFalse(ig in blockedPackages)

        val domains = customPolicy.effectiveBlockedDomains()
        assertTrue("facebook.com" in domains)
        assertFalse("instagram.com" in domains)

        val allSocialPolicy = customPolicy.copy(cutSocialInternetPackages = emptySet())
        assertTrue(ig in allSocialPolicy.effectiveInternetBlockedPackages())
        assertTrue("instagram.com" in allSocialPolicy.effectiveBlockedDomains())
    }

    @Test
    fun personalAndRemoteAppLimitsEnforceReelsAndMinuteCapsOnAliases() {
        val ig = "com.instagram.android"
        val fb = "com.facebook.katana"
        val messenger = "com.facebook.orca"
        val policy = ChildDevicePolicy(
            parentId = "personal",
            childSetupComplete = true,
            protectionEnabled = true,
            reelsLimit = 30,
            perAppReelsLimits = mapOf(ig to 10),
            perAppTimeLimitsMinutes = mapOf(messenger to 5)
        )

        assertTrue(policy.isReelsLimitExceededForApp("com.instagram.lite", 10, mapOf(ig to 10)))
        assertFalse(policy.isReelsLimitExceededForApp("com.facebook.lite", 10, mapOf(ig to 10, fb to 6)))
        assertTrue(policy.isReelsLimitExceededForApp("com.facebook.lite", 30, mapOf(fb to 12)))

        val timeLimit = requireNotNull(policy.dailyAppTimeLimit("com.facebook.mlite"))
        assertEquals(0L, timeLimit.remainingMs(5 * 60_000L))
        assertEquals(-60_000L, timeLimit.remainingMs(6 * 60_000L))
        assertTrue(timeLimit.remainingMs(6 * 60_000L) <= 0L)
        assertTrue(timeLimit.appliesAt(System.currentTimeMillis()))
    }

    @Test
    fun globalReelsLimitAndLongVideoTimeLimitBothEnforceAlongsideCustomReelsCaps() {
        val yt = "com.google.android.youtube"
        val fb = "com.facebook.katana"
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            reelsLimit = 10,
            perAppReelsLimits = mapOf(yt to 5),
            perAppTimeLimitsMinutes = mapOf(yt to 15, fb to 20)
        )

        // Custom YouTube cap exceeded even though global total is still below 10
        val countsCustomHit = mapOf(yt to 5, fb to 2)
        assertTrue(policy.isReelsLimitExceededForApp(yt, 7, countsCustomHit))
        assertEquals(5 to 5, policy.resolvedReelsLimitAndCount(yt, 7, countsCustomHit))
        assertFalse(policy.isReelsLimitExceededForApp(fb, 7, countsCustomHit))

        // Global cap 10 exceeded must lock YouTube even when YouTube's custom count is only 2/5
        val countsGlobalHit = mapOf(yt to 2, fb to 8)
        assertTrue(policy.isReelsLimitExceededForApp(yt, 10, countsGlobalHit))
        assertEquals(10 to 10, policy.resolvedReelsLimitAndCount(yt, 10, countsGlobalHit))
        assertTrue(policy.isReelsLimitExceededForApp(fb, 10, countsGlobalHit))
        assertEquals(10 to 10, policy.resolvedReelsLimitAndCount(fb, 10, countsGlobalHit))

        // Long Video / daily watch time limits work independently on YouTube and Facebook
        val ytTime = requireNotNull(policy.dailyAppTimeLimit(yt))
        val fbTime = requireNotNull(policy.dailyAppTimeLimit(fb))
        assertEquals(15, ytTime.minutes)
        assertEquals(20, fbTime.minutes)
        assertTrue(ytTime.remainingMs(15 * 60_000L) <= 0L)
        assertTrue(fbTime.remainingMs(19 * 60_000L) > 0L)
    }
}
