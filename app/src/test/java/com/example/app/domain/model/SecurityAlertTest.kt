package com.example.app.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAlertTest {
    private val limit = SecurityAlert(type = SecurityAlertType.REELS_LIMIT_REACHED, title = "Reels limit reached", timestamp = 1_000L)

    @Test
    fun `alerts without an id are not taken for the same one`() {
        val site = SecurityAlert(type = SecurityAlertType.WEBSITE_BLOCKED, title = "Restricted Website Blocked", timestamp = 2_000L)
        assertFalse(site.repeats(limit))
        assertFalse(limit.copy(timestamp = 60_000L).repeats(limit))
    }

    @Test
    fun `the same alert twice in a row counts once`() {
        assertTrue(limit.copy(timestamp = 5_000L).repeats(limit))
        assertTrue(limit.copy(id = "a", timestamp = 90_000L).repeats(limit.copy(id = "a")))
    }
}
