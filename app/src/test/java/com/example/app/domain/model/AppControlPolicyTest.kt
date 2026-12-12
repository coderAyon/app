package com.example.app.domain.model

import com.example.app.ui.parent.installedAppControlRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppControlPolicyTest {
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
}
