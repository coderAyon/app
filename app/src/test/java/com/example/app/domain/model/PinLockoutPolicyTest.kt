package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinLockoutPolicyTest {

    @Test
    fun escalatingLockoutEnforces1MinThen5MinThenBiometric() {
        var now = 1_000_000L
        var state = PinLockoutPolicy.reset()

        // First 3 wrong attempts warn without locking
        for (attempt in 1..3) {
            assertEquals(PinPreCheck.Allowed, PinLockoutPolicy.checkPreAttempt(state, now))
            val res = PinLockoutPolicy.recordWrongPin(state, now)
            assertEquals(0, res.triggeredLockStage)
            assertEquals(0, res.lockedSeconds)
            assertFalse(res.requiresBiometric)
            state = res.nextState
            assertEquals(attempt, state.wrongAttemptsInStage)
        }

        // Exceeding 3 wrong attempts (4th fail) -> 1-minute lockout
        val lock1 = PinLockoutPolicy.recordWrongPin(state, now)
        assertEquals(1, lock1.triggeredLockStage)
        assertEquals(60, lock1.lockedSeconds)
        assertFalse(lock1.requiresBiometric)
        assertTrue(lock1.message.contains("1 min"))
        state = lock1.nextState

        // Mid-lockout stays locked and counts down
        val mid1 = PinLockoutPolicy.checkPreAttempt(state, now + 15_000L)
        assertTrue(mid1 is PinPreCheck.Locked)
        assertEquals(45, (mid1 as PinPreCheck.Locked).remainingSeconds)

        // After 1 minute expires, wrong PIN again -> 5-minute lockout
        now += PinLockoutPolicy.FIRST_LOCKOUT_MS
        assertEquals(PinPreCheck.Allowed, PinLockoutPolicy.checkPreAttempt(state, now))
        val lock2 = PinLockoutPolicy.recordWrongPin(state, now)
        assertEquals(2, lock2.triggeredLockStage)
        assertEquals(300, lock2.lockedSeconds)
        assertFalse(lock2.requiresBiometric)
        assertTrue(lock2.message.contains("5 min"))
        state = lock2.nextState

        val mid2 = PinLockoutPolicy.checkPreAttempt(state, now + 60_000L)
        assertTrue(mid2 is PinPreCheck.Locked)
        assertEquals(240, (mid2 as PinPreCheck.Locked).remainingSeconds)

        // After 5 minutes expires, wrong PIN 3rd time -> requires device fingerprint verification
        now += PinLockoutPolicy.SECOND_LOCKOUT_MS
        assertEquals(PinPreCheck.Allowed, PinLockoutPolicy.checkPreAttempt(state, now))
        val lock3 = PinLockoutPolicy.recordWrongPin(state, now)
        assertEquals(3, lock3.triggeredLockStage)
        assertTrue(lock3.requiresBiometric)
        state = lock3.nextState

        val bioCheck = PinLockoutPolicy.checkPreAttempt(state, now + 999_999L)
        assertTrue(bioCheck is PinPreCheck.BiometricRequired)

        // Reset clears all stages and requirements
        val clean = PinLockoutPolicy.reset()
        assertEquals(PinPreCheck.Allowed, PinLockoutPolicy.checkPreAttempt(clean, now))
        assertEquals(0, clean.lockoutStage)
        assertFalse(clean.requiresBiometric)
    }

    @Test
    fun normalizeLoadedStateCapsBackwardsClockSkewAndFormatsClock() {
        val loaded = PinLockoutState(
            wrongAttemptsInStage = 0,
            lockoutStage = 2,
            lockedUntilEpochMs = 10_000_000L,
            requiresBiometric = false
        )
        val normalized = PinLockoutPolicy.normalizeLoadedState(loaded, nowEpochMs = 1_000_000L)
        assertEquals(300, PinLockoutPolicy.remainingLockSeconds(normalized, 1_000_000L))
        assertEquals("5:00", PinLockoutPolicy.formatDurationMmSs(300))
        assertEquals("0:59", PinLockoutPolicy.formatDurationMmSs(59))
    }
}
