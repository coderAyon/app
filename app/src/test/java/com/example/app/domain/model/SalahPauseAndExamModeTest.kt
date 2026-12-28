package com.example.app.domain.model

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
    fun removedExamModeSavedByAnOlderVersionHasNoEffect() {
        val now = 1_790_000_000_000L
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            reelsLimit = 40,
            examModeEnabled = true,
            examDateMs = now + 2L * 86_400_000L
        )
        assertEquals(40, policy.effectiveReelsLimitForPackage(ChildDevicePolicy.YOUTUBE_PACKAGE, now))
        assertFalse(policy.isGlobalReelsLimitExceeded(10, now))
        assertFalse(policy.isYoutubeStudyFilterActive())
        assertFalse(policy.isBrowserStudyFilterActive())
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
}
