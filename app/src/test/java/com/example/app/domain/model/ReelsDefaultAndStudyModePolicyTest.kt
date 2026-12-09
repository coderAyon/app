package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsDefaultAndStudyModePolicyTest {

    @Test
    fun defaultPolicyHasNoForcedReelsLimitAndNoCustomPerAppRules() {
        val policy = ChildDevicePolicy(childDeviceId = "c1", parentId = "p1")
        assertEquals(0, policy.reelsLimit)
        assertTrue(policy.perAppReelsLimits.isEmpty())
        assertTrue(policy.studyModeBlockedPackages.isEmpty())
        assertFalse(policy.hasGlobalReelsLimit())

        assertFalse(policy.isGlobalReelsLimitExceeded(500))
        assertFalse(policy.isReelsLimitExceededForApp("com.google.android.youtube", 500))
        assertFalse(policy.isAnyReelsLimitExceeded(500))
        assertEquals(0, policy.effectiveReelsLimitForPackage("com.google.android.youtube"))
    }

    @Test
    fun customAppRuleEnforcedEvenWhenGlobalLimitIsOff() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            reelsLimit = 0,
            perAppReelsLimits = mapOf("com.google.android.youtube" to 25)
        )
        val perApp = mapOf(
            "com.google.android.youtube" to 25,
            "com.facebook.katana" to 50
        )
        assertTrue(policy.isReelsLimitExceededForApp("com.google.android.youtube", 75, perApp))
        assertFalse(policy.isReelsLimitExceededForApp("com.facebook.katana", 75, perApp))
        assertTrue(policy.isAnyReelsLimitExceeded(75, perApp))
        assertEquals(25, policy.effectiveReelsLimitForPackage("com.google.android.youtube"))
        assertEquals(0, policy.effectiveReelsLimitForPackage("com.facebook.katana"))
    }

    @Test
    fun customStudyModeBlocksOnlySelectedAppsAndAllowsExcludedApps() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            studyModeEnabled = true,
            studyModeBlockedPackages = setOf("com.instagram.android", "com.zhiliaoapp.musically"),
            dnsFilterEnabled = true,
            blockAdultDomains = false,
            blockSocialWeb = false
        )

        val blocked = policy.effectiveBlockedPackages()
        assertTrue("com.instagram.android" in blocked)
        assertTrue("com.zhiliaoapp.musically" in blocked)
        assertTrue("com.ss.android.ugc.trill" in blocked)
        assertFalse("com.google.android.youtube" in blocked)
        assertFalse("com.facebook.katana" in blocked)

        val domains = policy.effectiveBlockedDomains(dailyReelsCount = 0)
        assertTrue("instagram.com" in domains)
        assertTrue("tiktok.com" in domains)
        assertFalse("youtube.com" in domains)
        assertFalse("facebook.com" in domains)
    }

    @Test
    fun smartDetectorIncludesGamesAndStreamingWhileFilteringStudyAndUtilityApps() {
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.google.android.youtube", "YouTube"))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.tencent.ig", "PUBG Mobile", isEntertainmentOrGameCategory = true))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.netflix.mediaclient", "Netflix", isEntertainmentOrGameCategory = true))
        assertTrue(SocialAppCatalog.isRelevantMonitoredApp("com.dts.freefireth", "Free Fire"))

        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.google.android.apps.classroom", "Google Classroom"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("us.zoom.videomeetings", "Zoom"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.bKash.customerapp", "bKash"))
        assertFalse(SocialAppCatalog.isRelevantMonitoredApp("com.sec.android.app.popupcalculator", "Calculator"))
        assertTrue(SocialAppCatalog.isExcludedUtilityApp("com.google.android.apps.docs", "Docs"))
        assertFalse(SocialAppCatalog.isExcludedUtilityApp("com.google.android.youtube", "YouTube"))
    }

    @Test
    fun wellbeingScorerHandlesUnlimitedReelsGracefully() {
        val oneReelScore = WellbeingScorer.computeScore(
            dailyReelsCount = 1,
            reelsLimit = 0,
            totalScreenTimeMs = 0L,
            doomscrollBurstsToday = 0
        )
        assertTrue("Single reel with no limit must not collapse score", oneReelScore >= 95)

        val heavyUsageScore = WellbeingScorer.computeScore(
            dailyReelsCount = 120,
            reelsLimit = 0,
            totalScreenTimeMs = 0L,
            doomscrollBurstsToday = 0
        )
        assertEquals(75, heavyUsageScore)
    }
}
