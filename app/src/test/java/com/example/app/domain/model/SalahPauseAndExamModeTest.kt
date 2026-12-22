package com.example.app.domain.model

import com.example.app.ui.parent.shouldPersistExamModeChange
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SalahPauseAndExamModeTest {

    @Test
    fun prayerSettingsRemainBackwardCompatibleAndRoundTripFocusPause() {
        val legacy = PrayerReminderSettings.decode("DHAKA,31,7")
        assertEquals(PrayerCity.DHAKA, legacy.city)
        assertEquals(31, legacy.enabledMask)
        assertEquals(7, legacy.leadMinutes)
        assertFalse(legacy.autoFocusPauseEnabled)
        assertEquals(15, legacy.pauseMinutes)

        val modern = PrayerReminderSettings(
            city = PrayerCity.SYLHET,
            enabledMask = Prayer.FAJR.flag or Prayer.MAGHRIB.flag,
            leadMinutes = 10,
            autoFocusPauseEnabled = true,
            pauseMinutes = 20
        )
        assertEquals(modern, PrayerReminderSettings.decode(modern.encode()))
    }

    @Test
    fun salahFocusPauseActivatesInsideWindowAndHonorsSelection() {
        val day = Calendar.getInstance(PrayerTimetable.timeZone()).apply {
            clear()
            set(2026, Calendar.SEPTEMBER, 15)
        }
        val prayers = PrayerTimetable.forDay(PrayerCity.DHAKA, day)
        val dhuhr = prayers.first { it.prayer == Prayer.DHUHR }
        val asr = prayers.first { it.prayer == Prayer.ASR }

        // With enabledMask = 0 and autoFocusPauseEnabled = true, all 5 prayers trigger focus pause.
        val allPause = PrayerReminderSettings(autoFocusPauseEnabled = true, pauseMinutes = 15)
        assertNull(PrayerTimetable.activePrayerPauseWindow(allPause, dhuhr.atMillis - 1L))
        assertEquals(Prayer.DHUHR, PrayerTimetable.activePrayerPauseWindow(allPause, dhuhr.atMillis)?.prayer)
        assertEquals(Prayer.DHUHR, PrayerTimetable.activePrayerPauseWindow(allPause, dhuhr.atMillis + 14 * 60_000L)?.prayer)
        assertNull(PrayerTimetable.activePrayerPauseWindow(allPause, dhuhr.atMillis + 15 * 60_000L))

        // With selective mask, only enabled prayers trigger focus pause.
        val onlyDhuhr = allPause.withPrayer(Prayer.DHUHR, true)
        assertNotNull(PrayerTimetable.activePrayerPauseWindow(onlyDhuhr, dhuhr.atMillis + 60_000L))
        assertNull(PrayerTimetable.activePrayerPauseWindow(onlyDhuhr, asr.atMillis + 60_000L))
    }

    @Test
    fun examModeProgressivelyTightensReelsLimitsAndEnablesYoutubeStudyFilter() {
        val now = 1_790_000_000_000L
        val base = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            reelsLimit = 40,
            studyModeEnabled = true,
            examModeEnabled = true
        )

        val twentyDays = base.copy(examDateMs = now + 20L * 86_400_000L)
        assertEquals(40, twentyDays.effectiveReelsLimitForPackage(ChildDevicePolicy.YOUTUBE_PACKAGE, now))
        assertTrue(twentyDays.isYoutubeStudyFilterActive(now))
        assertFalse(ChildDevicePolicy.YOUTUBE_PACKAGE in twentyDays.effectiveBlockedPackages(nowMs = now))

        val tenDays = base.copy(examDateMs = now + 10L * 86_400_000L)
        assertEquals(30, tenDays.effectiveReelsLimitForPackage(ChildDevicePolicy.YOUTUBE_PACKAGE, now))

        val fiveDays = base.copy(examDateMs = now + 5L * 86_400_000L)
        assertEquals(20, fiveDays.effectiveReelsLimitForPackage(ChildDevicePolicy.YOUTUBE_PACKAGE, now))

        val twoDays = base.copy(examDateMs = now + 2L * 86_400_000L)
        assertEquals(10, twoDays.effectiveReelsLimitForPackage(ChildDevicePolicy.YOUTUBE_PACKAGE, now))
        assertTrue(twoDays.isGlobalReelsLimitExceeded(10, now))
        assertFalse(twoDays.isGlobalReelsLimitExceeded(9, now))
    }

    @Test
    fun explicitYoutubeLockStillBlocksEvenWhenYoutubeStudyModeEnabled() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            studyModeEnabled = true,
            youtubeStudyModeEnabled = true,
            blockedPackages = setOf(ChildDevicePolicy.YOUTUBE_PACKAGE)
        )
        assertTrue(ChildDevicePolicy.YOUTUBE_PACKAGE in policy.effectiveBlockedPackages())
    }

    @Test
    fun scheduleSaveOnlyPersistsExamModeWhenExamSettingsChanged() {
        assertFalse(shouldPersistExamModeChange(false, 0L, false, 0L))
        assertFalse(shouldPersistExamModeChange(false, 1_790_000_000_000L, false, 0L))
        assertFalse(shouldPersistExamModeChange(true, 1_790_000_000_000L, true, 1_790_000_000_000L))
        assertTrue(shouldPersistExamModeChange(true, 1_790_000_000_000L, false, 0L))
        assertTrue(shouldPersistExamModeChange(false, 1_790_000_000_000L, true, 1_790_000_000_000L))
        assertTrue(shouldPersistExamModeChange(true, 1_790_500_000_000L, true, 1_790_000_000_000L))
    }
}
