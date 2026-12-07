package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleAndWellbeingTest {

    @Test
    fun `evaluates overnight bedtime and daytime study rules accurately`() {
        val bedtime = ScheduleRule(
            id = "bedtime",
            label = "Bedtime Lock",
            type = ScheduleType.BEDTIME_LOCK,
            startHour = 23,
            startMinute = 0,
            endHour = 6,
            endMinute = 0,
            enabled = true
        )
        val study = ScheduleRule(
            id = "study",
            label = "Study Hours",
            type = ScheduleType.STUDY_MODE,
            startHour = 16,
            startMinute = 0,
            endHour = 18,
            endMinute = 0,
            enabled = true
        )

        // Overnight checks
        assertTrue(ScheduleEvaluator.isRuleActiveAt(bedtime, hour = 23, minute = 0))
        assertTrue(ScheduleEvaluator.isRuleActiveAt(bedtime, hour = 2, minute = 15))
        assertFalse(ScheduleEvaluator.isRuleActiveAt(bedtime, hour = 6, minute = 0))
        assertFalse(ScheduleEvaluator.isRuleActiveAt(bedtime, hour = 14, minute = 0))

        // Daytime checks
        assertTrue(ScheduleEvaluator.isRuleActiveAt(study, hour = 16, minute = 0))
        assertTrue(ScheduleEvaluator.isRuleActiveAt(study, hour = 17, minute = 45))
        assertFalse(ScheduleEvaluator.isRuleActiveAt(study, hour = 18, minute = 0))
        assertFalse(ScheduleEvaluator.isRuleActiveAt(study, hour = 15, minute = 59))

        // Disabled rule must remain inactive even inside window
        val disabledStudy = study.copy(enabled = false)
        assertFalse(ScheduleEvaluator.isRuleActiveAt(disabledStudy, hour = 17, minute = 0))

        val combined = ScheduleEvaluator.evaluateAtTime(listOf(bedtime, study), hour = 23, minute = 30)
        assertTrue(combined.isBedtimeLocked)
        assertFalse(combined.isStudyModeActive)
        assertEquals(listOf("Bedtime Lock"), combined.activeLabels)
    }

    @Test
    fun `formats 12 hour clock strings cleanly`() {
        assertEquals("12:00 AM", ScheduleEvaluator.formatClock(0, 0))
        assertEquals("4:05 PM", ScheduleEvaluator.formatClock(16, 5))
        assertEquals("11:30 PM", ScheduleEvaluator.formatClock(23, 30))
        assertEquals("12:00 PM", ScheduleEvaluator.formatClock(12, 0))
    }

    @Test
    fun `computes wellbeing score and status tiers within 0 to 100`() {
        val freshScore = WellbeingScorer.computeScore(
            dailyReelsCount = 0,
            reelsLimit = 30,
            totalScreenTimeMs = 0L,
            doomscrollBurstsToday = 0
        )
        assertEquals(100, freshScore)
        assertEquals("Great", WellbeingScorer.statusLabel(freshScore))

        val heavyScore = WellbeingScorer.computeScore(
            dailyReelsCount = 30,
            reelsLimit = 30,
            totalScreenTimeMs = 210L * 60_000L, // 3.5 hours -> excess 2h = -16
            doomscrollBurstsToday = 2 // -20
        )
        // 100 - 40 - 16 - 20 = 24
        assertEquals(24, heavyScore)
        assertEquals("High Risk", WellbeingScorer.statusLabel(heavyScore))

        val clamped = WellbeingScorer.computeScore(
            dailyReelsCount = 500,
            reelsLimit = 10,
            totalScreenTimeMs = 24L * 3_600_000L,
            doomscrollBurstsToday = 10
        )
        assertTrue(clamped in 0..100)
    }

    @Test
    fun `normalizes blocked domains cleanly`() {
        assertEquals("facebook.com", BlockedDomainsCatalog.normalizeDomain("https://www.Facebook.com/reels/"))
        assertEquals("youtube.com", BlockedDomainsCatalog.normalizeDomain("http://m.youtube.com/shorts/abc?x=1"))
        assertEquals("", BlockedDomainsCatalog.normalizeDomain("invalid domain"))
        assertEquals("", BlockedDomainsCatalog.normalizeDomain("abc"))
    }
}
