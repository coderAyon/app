package com.example.app.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PolicyStudyUnlockRegressionTest {

    @Test
    fun studyModeTempUnlockExcludesOnlyUnlockedAppDomainsUntilBlocked() {
        val now = 1_000_000L
        val policy = ChildDevicePolicy(
            dnsFilterEnabled = true,
            studyModeEnabled = true,
            blockAdultDomains = false,
            blockSocialWeb = false,
            cutAllSocialInternet = false,
            reelsLimit = 50,
            perAppReelsLimits = mapOf("com.google.android.youtube" to 20),
            perAppTempUnlockUntilMs = mapOf("com.google.android.youtube" to now + 60_000L)
        )

        val blocked = policy.effectiveBlockedDomains(
            dailyReelsCount = 10,
            scheduleStudyActive = false,
            perAppReelsCount = mapOf("com.google.android.youtube" to 5),
            nowMs = now
        )
        assertFalse("Temp-unlocked YouTube domains must be allowed", "youtube.com" in blocked)
        assertFalse("Temp-unlocked youtu.be must be allowed", "youtu.be" in blocked)
        assertTrue("Non-unlocked Instagram stays sinkholed in Study Mode", "instagram.com" in blocked)

        // When per-app reels limit is reached, Study Mode temp-unlock must not reopen YouTube
        val blockedByCustomLimit = policy.effectiveBlockedDomains(
            dailyReelsCount = 25,
            scheduleStudyActive = false,
            perAppReelsCount = mapOf("com.google.android.youtube" to 20),
            nowMs = now
        )
        assertTrue("Custom app limit reached must keep YouTube sinkholed", "youtube.com" in blockedByCustomLimit)

        // When global reels limit is reached, Study Mode temp-unlock must not reopen YouTube
        val blockedByGlobalLimit = policy.effectiveBlockedDomains(
            dailyReelsCount = 50,
            scheduleStudyActive = false,
            perAppReelsCount = mapOf("com.google.android.youtube" to 5),
            nowMs = now
        )
        assertTrue("Global reels limit reached must keep YouTube sinkholed", "youtube.com" in blockedByGlobalLimit)

        // When cutAllSocialInternet is active, temp-unlock must not bypass kill switch
        val blockedByKillSwitch = policy.copy(cutAllSocialInternet = true).effectiveBlockedDomains(
            dailyReelsCount = 0,
            scheduleStudyActive = false,
            perAppReelsCount = emptyMap(),
            nowMs = now
        )
        assertTrue("Cut All Social Internet overrides temp unlock", "youtube.com" in blockedByKillSwitch)

        // When temp unlock has expired, YouTube domains return to Study Mode block set
        val blockedWhenExpired = policy.effectiveBlockedDomains(
            dailyReelsCount = 0,
            scheduleStudyActive = false,
            perAppReelsCount = emptyMap(),
            nowMs = now + 120_000L
        )
        assertTrue("Expired temp unlock must restore Study Mode block", "youtube.com" in blockedWhenExpired)
    }

    @Test
    fun pendingChildSetupStatePreservedByPolicyEntityToDomain() {
        val entity = com.example.app.data.local.PolicyEntity(
            childDeviceId = "SG-TEST",
            parentId = "p1",
            deviceName = "Child",
            parentPinHash = "hash",
            reelsLimit = 100,
            isDeviceLocked = false,
            studyModeEnabled = false,
            cutAllSocialInternet = false,
            blockedPackagesCsv = "",
            internetBlockedPackagesCsv = "",
            emergencyUnlockedUntilMs = 0L,
            dnsFilterEnabled = true,
            blockSocialWeb = false,
            blockAdultDomains = true,
            protectionEnabled = false,
            childSetupComplete = false,
            updatedAt = 1_000L
        )
        val domain = entity.toDomain()
        assertFalse(domain.childSetupComplete)
        assertFalse(domain.protectionEnabled)
        assertFalse(domain.blockSocialWeb)

        val defaultPolicy = ChildDevicePolicy(childDeviceId = "SG-TEST", parentId = "p1")
        assertTrue(defaultPolicy.childSetupComplete)
        assertTrue(defaultPolicy.protectionEnabled)
        assertFalse(defaultPolicy.blockSocialWeb)
    }
}
