package com.example.app.domain.model

import com.example.app.service.monitor.AppIconManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinAndPolicyDomainTest {

    @Test
    fun `pin hasher validates matching 4-digit pin and rejects mismatch`() {
        val parentId = "parent_abc123"
        val hash = PinHasher.hashPin("4829", parentId)

        assertTrue(PinHasher.verifyPin("4829", parentId, hash))
        assertFalse(PinHasher.verifyPin("4828", parentId, hash))
        assertFalse(PinHasher.verifyPin("4829", "other_parent", hash))
        assertFalse(PinHasher.isValidPinFormat("123"))
        assertFalse(PinHasher.isValidPinFormat("12ab"))
    }

    @Test
    fun `pairing payload parser extracts 6-digit code from QR URI and raw text`() {
        val qr = PairingPayloadParser.buildQrPayload("904215", "uid_xyz")
        assertEquals("904215", PairingPayloadParser.extractPairingCode(qr))
        assertEquals("uid_xyz", PairingPayloadParser.extractParentId(qr))
        assertEquals("123456", PairingPayloadParser.extractPairingCode("123456"))
        assertNull(PairingPayloadParser.extractPairingCode("invalid"))
    }

    @Test
    fun `study mode and cut internet expand across all social app aliases`() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            studyModeEnabled = true,
            cutAllSocialInternet = true,
            isDeviceLocked = true,
            emergencyUnlockedUntilMs = 2_000L
        )

        val blocked = policy.effectiveBlockedPackages()
        assertTrue("com.facebook.katana" in blocked)
        assertTrue("com.instagram.android" in blocked)
        assertTrue("com.google.android.youtube" in blocked)
        assertTrue("com.zhiliaoapp.musically" in blocked)
        assertTrue("com.ss.android.ugc.trill" in blocked)

        val netBlocked = policy.effectiveInternetBlockedPackages()
        assertTrue("com.instagram.android" in netBlocked)

        assertFalse(policy.isRemoteLockActive(nowMs = 1_500L))
        assertTrue(policy.isRemoteLockActive(nowMs = 3_000L))
    }

    @Test
    fun `dns shield off pauses both VPN modes and keeps their rules for reactivation`() {
        val disabledPolicy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            dnsFilterEnabled = false,
            cutAllSocialInternet = true,
            internetBlockedPackages = setOf("com.instagram.android"),
            blockedDomains = setOf("reddit.com")
        )
        assertTrue(disabledPolicy.effectiveBlockedDomains().isEmpty())
        assertTrue(disabledPolicy.effectiveInternetBlockedPackages().isEmpty())
        assertTrue("com.google.android.youtube" in disabledPolicy.copy(dnsFilterEnabled = true).effectiveInternetBlockedPackages())

        val dnsActivePolicy = disabledPolicy.copy(
            dnsFilterEnabled = true,
            blockSocialWeb = false,
            blockAdultDomains = true,
            cutAllSocialInternet = false
        )
        val domains = dnsActivePolicy.effectiveBlockedDomains()
        assertTrue("com.instagram.android" in dnsActivePolicy.effectiveInternetBlockedPackages())
        assertTrue("reddit.com" in domains)
        assertTrue("instagram.com" in domains)
        assertTrue("pornhub.com" in domains)
        assertFalse("youtube.com" in domains)
    }

    @Test
    fun `remote sync evaluator unlinks only on server confirmation not offline cache miss`() {
        val samplePolicy = ChildDevicePolicy(childDeviceId = "c1", parentId = "p1")

        // Cached miss while offline must wait for server instead of falsely unlinking
        assertNull(
            ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
                exists = false,
                isFromCache = true,
                hasParentId = false,
                parsedPolicy = null
            )
        )

        // Server confirming deleted device document triggers UnlinkedByParent
        assertEquals(
            ChildPolicySyncEvent.UnlinkedByParent,
            ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
                exists = false,
                isFromCache = false,
                hasParentId = false,
                parsedPolicy = null
            )
        )

        // Server confirming orphan document missing parentId also triggers UnlinkedByParent
        assertEquals(
            ChildPolicySyncEvent.UnlinkedByParent,
            ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
                exists = true,
                isFromCache = false,
                hasParentId = false,
                parsedPolicy = null
            )
        )

        // Cached partial doc missing parentId while offline must wait for server
        assertNull(
            ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
                exists = true,
                isFromCache = true,
                hasParentId = false,
                parsedPolicy = null
            )
        )

        // Valid policy document emits Updated
        assertEquals(
            ChildPolicySyncEvent.Updated(samplePolicy),
            ChildRemoteSyncEvaluator.evaluateDocumentSnapshot(
                exists = true,
                isFromCache = false,
                hasParentId = true,
                parsedPolicy = samplePolicy
            )
        )
    }

    @Test
    fun `default policy enables DNS adult guard including DoH bypass domains`() {
        val defaultPolicy = ChildDevicePolicy(childDeviceId = "c1", parentId = "p1")
        assertTrue(defaultPolicy.dnsFilterEnabled)
        val blockedDomains = defaultPolicy.effectiveBlockedDomains()
        assertTrue("dns.google" in blockedDomains)
        assertTrue("cloudflare-dns.com" in blockedDomains)
        assertTrue("pornhub.com" in blockedDomains)
    }

    @Test
    fun `expanded social catalog tracks snapchat x reddit likee and generic short-video apps`() {
        assertTrue(SocialAppCatalog.isSocialPackage("com.snapchat.android"))
        assertTrue(SocialAppCatalog.isShortFormCapablePackage("com.snapchat.android"))
        assertTrue(SocialAppCatalog.isShortFormCapablePackage("video.like"))
        assertTrue(SocialAppCatalog.isShortFormCapablePackage("com.josh.shortreels.app"))
        assertFalse(SocialAppCatalog.isShortFormCapablePackage("org.telegram.messenger"))
    }

    @Test
    fun `hide app icon only applies to paired child role when hideAppIcon is true`() {
        assertTrue(AppIconManager.shouldHideLauncherIcon(hideAppIcon = true, role = AppRole.CHILD, isChildPaired = true))
        assertFalse(AppIconManager.shouldHideLauncherIcon(hideAppIcon = false, role = AppRole.CHILD, isChildPaired = true))
        assertFalse(AppIconManager.shouldHideLauncherIcon(hideAppIcon = true, role = AppRole.CHILD, isChildPaired = false))
        assertFalse(AppIconManager.shouldHideLauncherIcon(hideAppIcon = true, role = AppRole.PARENT, isChildPaired = true))
        assertFalse(AppIconManager.shouldHideLauncherIcon(hideAppIcon = true, role = AppRole.UNASSIGNED, isChildPaired = true))

        assertEquals(
            HideAppMode.STEALTH_CALCULATOR,
            AppIconManager.resolveEffectiveMode(
                hideAppMode = HideAppMode.VISIBLE,
                hideAppIcon = true,
                role = AppRole.CHILD,
                isChildPaired = true
            )
        )
        assertEquals(
            HideAppMode.HIDDEN_NO_ICON,
            AppIconManager.resolveEffectiveMode(
                hideAppMode = HideAppMode.HIDDEN_NO_ICON,
                hideAppIcon = true,
                role = AppRole.CHILD,
                isChildPaired = true
            )
        )
        assertEquals(
            HideAppMode.VISIBLE,
            AppIconManager.resolveEffectiveMode(
                hideAppMode = HideAppMode.STEALTH_CALCULATOR,
                hideAppIcon = true,
                role = AppRole.PARENT,
                isChildPaired = true
            )
        )
        assertEquals(HideAppMode.STEALTH_CALCULATOR, HideAppMode.fromRaw(null, fallbackHidden = true))
        assertEquals(HideAppMode.VISIBLE, HideAppMode.fromRaw("UNKNOWN", fallbackHidden = false))
    }

    @Test
    fun `effectiveBlockedDomains respects scheduled study mode`() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            dnsFilterEnabled = true,
            blockSocialWeb = false,
            studyModeEnabled = false
        )
        assertFalse("youtube.com" in policy.effectiveBlockedDomains(dailyReelsCount = 0, scheduleStudyActive = false))
        assertTrue("youtube.com" in policy.effectiveBlockedDomains(dailyReelsCount = 0, scheduleStudyActive = true))
    }

    @Test
    fun `pin hasher enforces ASCII digits and non-blank salt`() {
        assertFalse(PinHasher.isValidPinFormat("١٢٣٤"))
        assertFalse(PinHasher.verifyPin("4829", "", PinHasher.hashPin("4829", "salt")))
    }

    @Test
    fun `pairing parser validates full code query boundaries and rejects wrong query keys`() {
        assertNull(PairingPayloadParser.extractPairingCode("guardian://pair?code=1234567"))
        assertNull(PairingPayloadParser.extractPairingCode("guardian://pair?pid=123456"))
        assertEquals("654321", PairingPayloadParser.extractPairingCode("guardian://pair?pid=abc&code=654321"))
    }

    @Test
    fun `domain catalog and social catalog preserve boundaries and package casing`() {
        assertEquals("m.com", BlockedDomainsCatalog.normalizeDomain("m.com"))
        assertEquals("facebook.com", BlockedDomainsCatalog.normalizeDomain("m.facebook.com"))
        assertEquals("instagram.com", BlockedDomainsCatalog.normalizeDomain("WWW.INSTAGRAM.COM"))
        assertEquals("com.MyCustom.App", SocialAppCatalog.canonicalPackageFor("com.MyCustom.App"))
        assertEquals(SocialApp.INSTAGRAM, SocialAppCatalog.findByPackage("COM.INSTAGRAM.ANDROID"))
    }

    @Test
    fun `effectiveBlockedDomains mirrors blocked social apps when DNS filter enabled`() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            dnsFilterEnabled = true,
            blockAdultDomains = false,
            blockSocialWeb = false,
            blockedPackages = setOf("com.instagram.android")
        )
        assertTrue("instagram.com" in policy.effectiveBlockedDomains())
    }

    @Test
    fun `wellbeing scorer clamps negative daily reels count`() {
        val score = WellbeingScorer.computeScore(
            dailyReelsCount = -10,
            reelsLimit = 50,
            totalScreenTimeMs = 0L,
            doomscrollBurstsToday = 0
        )
        assertEquals(100, score)
    }

    @Test
    fun `monitored app classifier keeps social, dating, adult, and browsers while filtering unrelated utilities`() {
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.instagram.android", "Instagram"))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.tinder", "Tinder"))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.brave.browser", "Brave"))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("sg.bigo.live", "Bigo Live"))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("org.torproject.android", "Orbot"))

        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.sec.android.app.popupcalculator", "Calculator"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.bdjobs.app", "Bdjobs"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.alljobs.bd", "All Jobs"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.maleo.bussimulatorid", "Bus Simulator Indonesia"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.google.android.apps.bard", "Gemini"))
    }

    @Test
    fun `network stats stable sort preserves order without jumping when kill-switches change`() {
        val sample = listOf(
            AppNetworkStats("com.zhiliaoapp.musically", "TikTok", wifiBytes = 0L, mobileBytes = 0L, isSocialApp = true),
            AppNetworkStats("com.instagram.android", "Instagram", wifiBytes = 1024L, mobileBytes = 512L, isSocialApp = true),
            AppNetworkStats("com.android.chrome", "Chrome", wifiBytes = 2048L, mobileBytes = 0L, isSocialApp = false),
            AppNetworkStats("com.alpha.app", "Alpha App", wifiBytes = 0L, mobileBytes = 0L, isSocialApp = false)
        )
        val sortedFirst = AppListSortOrder.sortNetworkStatsStably(sample)
        val sortedSecond = AppListSortOrder.sortNetworkStatsStably(sample.reversed())
        assertEquals(sortedFirst.map { it.packageName }, sortedSecond.map { it.packageName })
        assertEquals(
            listOf(
                "com.instagram.android",
                "com.android.chrome",
                "com.zhiliaoapp.musically",
                "com.alpha.app"
            ),
            sortedFirst.map { it.packageName }
        )
    }

    @Test
    fun `security alert types support device link and unlink events`() {
        assertTrue(SecurityAlertType.entries.contains(SecurityAlertType.DEVICE_LINKED))
        assertTrue(SecurityAlertType.entries.contains(SecurityAlertType.DEVICE_UNLINKED))
    }

    @Test
    fun `notification hider suppresses own package and Android overlay or background system notices`() {
        assertTrue(
            com.example.app.service.monitor.ShieldNotificationHiderService.shouldHidePosting(
                postingPackage = "com.example.app",
                ownPackage = "com.example.app",
                title = "System Network Service",
                body = "Connection optimization active"
            )
        )
        assertTrue(
            com.example.app.service.monitor.ShieldNotificationHiderService.shouldHidePosting(
                postingPackage = "android",
                ownPackage = "com.example.app",
                title = "ShieldGuard is displaying over other apps",
                body = "Tap to manage"
            )
        )
        assertFalse(
            com.example.app.service.monitor.ShieldNotificationHiderService.shouldHidePosting(
                postingPackage = "com.whatsapp",
                ownPackage = "com.example.app",
                title = "Message from Friend",
                body = "Hello!"
            )
        )
    }

    @Test
    fun `default policy does not sinkhole YouTube DNS globally when social apps are permitted`() {
        val defaultPolicy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            dnsFilterEnabled = true,
            blockSocialWeb = true,
            blockAdultDomains = true
        )
        val dnsBlocked = defaultPolicy.effectiveBlockedDomains(dailyReelsCount = 0, scheduleStudyActive = false)
        assertFalse("youtube.com" in dnsBlocked)
        assertFalse("googlevideo.com" in dnsBlocked)
        assertFalse("ytimg.com" in dnsBlocked)
        assertTrue("pornhub.com" in dnsBlocked)

        val youtubeBlockedPolicy = defaultPolicy.copy(internetBlockedPackages = setOf("com.google.android.youtube"))
        assertTrue("youtube.com" in youtubeBlockedPolicy.effectiveBlockedDomains())
        assertTrue("googlevideo.com" in youtubeBlockedPolicy.effectiveBlockedDomains())
    }

    @Test
    fun `per-app custom reels limits enforce individual caps and IntMapCodec preserves canonical aliases`() {
        val rawLimits = mapOf(
            "com.facebook.lite" to 50,
            "com.google.android.youtube" to 25
        )
        val encoded = IntMapCodec.encode(rawLimits)
        val decoded = IntMapCodec.decode(encoded)
        assertEquals(mapOf("com.facebook.katana" to 50, "com.google.android.youtube" to 25), decoded)

        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            reelsLimit = 100,
            perAppReelsLimits = decoded
        )
        assertEquals(25, policy.effectiveReelsLimitForPackage("com.google.android.youtube"))
        assertEquals(50, policy.effectiveReelsLimitForPackage("com.facebook.katana"))
        assertEquals(50, policy.effectiveReelsLimitForPackage("com.facebook.lite"))
        assertEquals(100, policy.effectiveReelsLimitForPackage("com.instagram.android"))

        val perAppCounts = mapOf(
            "com.google.android.youtube" to 25,
            "com.facebook.katana" to 12,
            "com.instagram.android" to 60
        )
        assertEquals(25, policy.currentReelsCountForApp("com.google.android.youtube", 97, perAppCounts))
        assertEquals(12, policy.currentReelsCountForApp("com.facebook.katana", 97, perAppCounts))
        assertEquals(97, policy.currentReelsCountForApp("com.instagram.android", 97, perAppCounts))

        assertTrue(policy.isReelsLimitExceededForApp("com.google.android.youtube", 97, perAppCounts))
        assertFalse(policy.isReelsLimitExceededForApp("com.facebook.katana", 97, perAppCounts))
        assertFalse(policy.isReelsLimitExceededForApp("com.instagram.android", 97, perAppCounts))
        assertTrue(policy.isAnyReelsLimitExceeded(12, perAppCounts))
        assertEquals("com.google.android.youtube", policy.firstExceededCustomPackage(perAppCounts))
        assertTrue("youtube.com" in policy.reelsBlockedWebDomains(12, perAppCounts))
        assertFalse("youtube.com" in policy.effectiveBlockedDomains(dailyReelsCount = 12, perAppReelsCount = perAppCounts))

        // Duplicate canonical keys must encode once cleanly without duplicate JSON keys
        val dedupEncoded = IntMapCodec.encode(mapOf("com.facebook.katana" to 10, "com.facebook.lite" to 50))
        assertEquals("{\"com.facebook.katana\":50}", dedupEncoded)
        assertEquals(mapOf("com.facebook.katana" to 50), IntMapCodec.decode(dedupEncoded))
    }

    @Test
    fun `pairing parser builds and extracts HTTPS invite URL and rejects invalid URL codes`() {
        val url = PairingPayloadParser.buildInviteUrl("482910", "parent_uid_99")
        assertTrue(url.startsWith("https://coderayon.github.io/app/pair?"))
        assertEquals("482910", PairingPayloadParser.extractPairingCode(url))
        assertEquals("parent_uid_99", PairingPayloadParser.extractParentId(url))
        assertEquals("482910", PairingPayloadParser.extractPairingCode("482 910"))
        assertEquals(
            "482910",
            PairingPayloadParser.extractPairingCode("https://shieldguard.app/pair?code=482910&pid=legacy_parent")
        )
        assertNull(PairingPayloadParser.extractPairingCode("https://coderayon.github.io/app/pair?code=1234567"))
        assertNull(PairingPayloadParser.extractPairingCode("https://coderayon.github.io/app/pair?pid=123456"))

        assertEquals(url, PairingPayloadParser.extractVerifiedInviteUrl("  $url  "))
        assertEquals(
            "guardian://pair?code=482910&pid=p1",
            PairingPayloadParser.extractVerifiedInviteUrl("guardian://pair?code=482910&pid=p1")
        )
        assertNull(PairingPayloadParser.extractVerifiedInviteUrl("482910"))
        assertNull(PairingPayloadParser.extractVerifiedInviteUrl("https://example.com/pair?code=482910"))
        assertEquals("05:00", com.example.app.ui.components.Formatters.formatCountdownMs(5 * 60_000L))
        assertEquals("1h 59m", com.example.app.ui.components.Formatters.formatCountdownMs(119 * 60_000L))
    }

    @Test
    fun `temporary app access unlock overrides blockedPackages only until expiration and round-trips LongMapCodec`() {
        val unlockMap = mapOf("com.facebook.lite" to 5_000L)
        val encoded = LongMapCodec.encode(unlockMap)
        val decoded = LongMapCodec.decode(encoded)
        assertEquals(mapOf("com.facebook.katana" to 5_000L), decoded)

        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            blockedPackages = setOf("com.facebook.katana", "com.instagram.android"),
            perAppTempUnlockUntilMs = decoded
        )

        val activeAt3s = policy.effectiveBlockedPackages(nowMs = 3_000L)
        assertFalse("com.facebook.katana" in activeAt3s)
        assertFalse("com.facebook.lite" in activeAt3s)
        assertTrue("com.instagram.android" in activeAt3s)

        val expiredAt6s = policy.effectiveBlockedPackages(nowMs = 6_000L)
        assertTrue("com.facebook.katana" in expiredAt6s)
        assertTrue("com.instagram.android" in expiredAt6s)
    }
}
