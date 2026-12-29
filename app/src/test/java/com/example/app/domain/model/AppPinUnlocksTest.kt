package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPinUnlocksTest {
    private val fiveMinutes = 300_000L
    private val youtube = "com.google.android.youtube"
    private val facebook = "com.facebook.katana"

    private fun open(stored: String, pkg: String, now: Long) =
        AppPinUnlocks.isUnlocked(stored, pkg, now, fiveMinutes)

    @Test
    fun `unlocking one app leaves the others limited`() {
        val stored = AppPinUnlocks.add("", facebook, 1_000L + fiveMinutes, 1_000L)
        assertTrue(open(stored, facebook, 2_000L))
        assertFalse(open(stored, youtube, 2_000L))
        assertFalse(open(stored, "com.android.chrome", 2_000L))
    }

    @Test
    fun `locking an app ends its unlock but not the others`() {
        var stored = AppPinUnlocks.add("", facebook, 1_000L + fiveMinutes, 1_000L)
        stored = AppPinUnlocks.add(stored, youtube, 1_000L + fiveMinutes, 1_000L)
        val after = AppPinUnlocks.removeNewlyLocked(stored, emptySet(), setOf(youtube))
        assertFalse(open(after, youtube, 2_000L))
        assertTrue(open(after, facebook, 2_000L))
        // A lock that was there before the unlock does not end it.
        assertEquals(stored, AppPinUnlocks.removeNewlyLocked(stored, setOf(youtube), setOf(youtube)))
    }

    @Test
    fun `two apps keep their own times`() {
        var stored = AppPinUnlocks.add("", facebook, 1_000L + fiveMinutes, 1_000L)
        stored = AppPinUnlocks.add(stored, youtube, 200_000L + fiveMinutes, 200_000L)
        assertTrue(open(stored, facebook, 250_000L))
        assertFalse(open(stored, facebook, 301_000L))
        assertTrue(open(stored, youtube, 301_000L))
        assertFalse(open(stored, youtube, 500_000L))
    }

    @Test
    fun `old entries are dropped and broken text is ignored`() {
        val stored = AppPinUnlocks.add("$facebook=500;junk;=9;x=y", youtube, 1_000L + fiveMinutes, 1_000L)
        assertEquals("$youtube=${1_000L + fiveMinutes}", stored)
        assertFalse(open("junk", youtube, 0L))
        assertFalse(open("", youtube, 0L))
        assertFalse(open(stored, "", 2_000L))
    }

    @Test
    fun `a time from before a restart does not count`() {
        assertFalse(open("$youtube=9000000", youtube, 5_000L))
    }
}
