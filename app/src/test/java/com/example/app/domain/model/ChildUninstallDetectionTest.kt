package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChildUninstallDetectionTest {

    @Test
    fun confirmedRemovalTriggersImmediatelyAndIgnoresStaleMarker() {
        val fresh = ChildPresence(
            online = true,
            lastSeen = 100_000L,
            removalStartedAt = 100_000L,
            removalConfirmedAt = 101_000L
        )
        assertTrue(fresh.hasConfirmedRemoval())
        assertTrue(fresh.wasUninstalled(nowMs = 101_000L))
        assertEquals(0L, fresh.msUntilOfflineUninstallConfirmed(nowMs = 101_000L))

        val stale = ChildPresence(
            online = true,
            lastSeen = 200_000L,
            removalStartedAt = 200_000L,
            removalConfirmedAt = 100_000L
        )
        assertFalse(stale.hasConfirmedRemoval())
        assertFalse(stale.wasUninstalled(nowMs = 230_000L))
        assertNull(stale.msUntilOfflineUninstallConfirmed(nowMs = 230_000L))
    }

    @Test
    fun offlineRemovalConfirmsAt12SecondsInsteadOf60() {
        val presence = ChildPresence(
            online = false,
            lastSeen = 105_000L,
            removalStartedAt = 100_000L
        )
        assertFalse(presence.wasUninstalled(nowMs = 116_999L))
        assertEquals(1L, presence.msUntilOfflineUninstallConfirmed(nowMs = 116_999L))
        assertTrue(presence.wasUninstalled(nowMs = 117_000L))
        assertEquals(0L, presence.msUntilOfflineUninstallConfirmed(nowMs = 117_000L))
    }

    @Test
    fun offlineWithoutRemovalStartedNeverTriggersAutoRemoval() {
        val presence = ChildPresence(
            online = false,
            lastSeen = 100_000L,
            removalStartedAt = 0L
        )
        assertFalse(presence.wasUninstalled(nowMs = 500_000L))
        assertNull(presence.msUntilOfflineUninstallConfirmed(nowMs = 500_000L))
    }

    @Test
    fun offlineOutsideRemovalWindowNeverTriggersAutoRemoval() {
        val presence = ChildPresence(
            online = false,
            lastSeen = 100_000L + ChildPresence.REMOVAL_WINDOW_MS + 1L,
            removalStartedAt = 100_000L
        )
        assertFalse(presence.wasUninstalled(nowMs = 1_000_000L))
        assertNull(presence.msUntilOfflineUninstallConfirmed(nowMs = 1_000_000L))
    }

    @Test
    fun parentRemovalBeforePairingIsIgnoredAndAfterPairingUnlinksImmediately() {
        val staleParentRemoval = ChildPresence(
            online = false,
            lastSeen = 100_000L,
            removalStartedAt = 95_000L,
            removalConfirmedAt = 100_000L
        )
        val pairedAt = 200_000L
        assertFalse(staleParentRemoval.hasConfirmedRemoval(minValidAtMs = pairedAt))
        assertFalse(staleParentRemoval.wasUninstalled(nowMs = 250_000L, minValidAtMs = pairedAt))
        assertNull(staleParentRemoval.msUntilOfflineUninstallConfirmed(nowMs = 250_000L, minValidAtMs = pairedAt))

        val freshParentRemoval = ChildPresence(
            online = false,
            lastSeen = 250_000L,
            removalStartedAt = 0L,
            removalConfirmedAt = 250_000L
        )
        assertTrue(freshParentRemoval.hasConfirmedRemoval(minValidAtMs = pairedAt))
        assertTrue(freshParentRemoval.wasUninstalled(nowMs = 250_000L, minValidAtMs = pairedAt))
    }
}
