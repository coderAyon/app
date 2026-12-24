package com.example.app.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalSessionPolicyTest {
    private val leftAt = 5_000_000L

    @Test
    fun `stays unlocked for forty seconds after leaving the app`() {
        val deadline = PersonalSessionPolicy.signOutAt(leftAt, sentToPermissionScreen = false)
        assertFalse(PersonalSessionPolicy.isExpired(deadline, leftAt + 1_000L))
        assertFalse(PersonalSessionPolicy.isExpired(deadline, leftAt + 39_999L))
        assertTrue(PersonalSessionPolicy.isExpired(deadline, leftAt + 40_000L))
    }

    @Test
    fun `permission screens get longer but not unlimited time`() {
        val deadline = PersonalSessionPolicy.signOutAt(leftAt, sentToPermissionScreen = true)
        assertFalse(PersonalSessionPolicy.isExpired(deadline, leftAt + 5 * 60_000L))
        assertTrue(PersonalSessionPolicy.isExpired(deadline, leftAt + 10 * 60_000L))
    }

    @Test
    fun `app in front never expires and a restarted phone always does`() {
        assertFalse(PersonalSessionPolicy.isExpired(0L, leftAt))
        val deadline = PersonalSessionPolicy.signOutAt(leftAt, sentToPermissionScreen = false)
        assertTrue(PersonalSessionPolicy.isExpired(deadline, 30_000L))
    }
}
