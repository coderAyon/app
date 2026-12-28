package com.example.app.domain.model

import com.example.app.service.reminders.PrayerReminderAlarm
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerTimetableTest {
    private val referenceDay = Calendar.getInstance(PrayerTimetable.timeZone()).apply {
        clear()
        set(2026, Calendar.SEPTEMBER, 15)
    }

    @Test
    fun dhakaTimesMatchKarachiHanafiReferenceWithinTwoMinutes() {
        // Dhaka, September 15, 2026, in the Sajda Karachi/Hanafi timetable.
        val referenceMinutes = listOf(269, 714, 979, 1082, 1158)
        val timetable = PrayerTimetable.forDay(PrayerCity.DHAKA, referenceDay)
        assertEquals(Prayer.entries.toList(), timetable.map { it.prayer })
        timetable.zip(referenceMinutes).forEach { (prayer, reference) ->
            val mins = (prayer.atMillis - referenceDay.timeInMillis) / 60_000L
            val format = SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = PrayerTimetable.timeZone() }
            assertTrue("${prayer.prayer}: ${format.format(Date(prayer.atMillis))}", abs(mins - reference) <= 2)
        }
        val sylhet = PrayerTimetable.forDay(PrayerCity.SYLHET, referenceDay)
        assertTrue(sylhet.zip(timetable).all { (east, central) -> east.atMillis < central.atMillis })
    }

    @Test
    fun nextReminderHonorsLeadTimeEnabledPrayerAndDayRollover() {
        val settings = PrayerReminderSettings(leadMinutes = 7).withPrayer(Prayer.FAJR, true)
        val today = PrayerTimetable.forDay(settings.city, referenceDay).first()
        val deadline = today.atMillis - 7 * 60_000L
        assertEquals(today, PrayerTimetable.next(settings, deadline - 1))
        assertEquals(today.reminderAt(settings.leadMinutes), deadline)
        val tomorrow = PrayerTimetable.day(referenceDay.timeInMillis, 1)
        assertEquals(PrayerTimetable.forDay(settings.city, tomorrow).first(), PrayerTimetable.next(settings, deadline))
        assertNull(PrayerTimetable.next(settings.withPrayer(Prayer.FAJR, false), deadline))
    }

    @Test
    fun settingsPersistAndOlderDevicesKeepRemindersOff() {
        val selective = PrayerReminderSettings(PrayerCity.KHULNA, Prayer.ALL, 10).withPrayer(Prayer.ISHA, false)
        assertEquals(selective, PrayerReminderSettings.decode(selective.encode()))
        assertEquals(PrayerReminderSettings(), PrayerReminderSettings.decode(""))
        assertEquals(20, DoomscrollLimit.fromStored(null))
        assertEquals(30, DoomscrollLimit.fromStored(30))
        assertEquals(50, DoomscrollLimit.fromStored(50))
        assertEquals(125, DoomscrollLimit.fromStored(125))
        assertEquals(20, DoomscrollLimit.fromStored(501))
    }

    @Test
    fun customTimeReplacesTheCalculatedOneAndTheNearestAlarmWins() {
        val dayStart = referenceDay.timeInMillis
        val settings = PrayerReminderSettings(enabledMask = Prayer.ALL)
            .withCustomTime(Prayer.DHUHR, 13 * 60 + 30)
            .withCustomTime(Prayer.ISHA, 5)
        val times = PrayerTimetable.forDay(settings, referenceDay).associate { it.prayer to it.atMillis }
        assertEquals(dayStart + 810 * 60_000L, times[Prayer.DHUHR])
        assertEquals(PrayerTimetable.forDay(settings.city, referenceDay)[2].atMillis, times[Prayer.ASR])
        // Isha moved to 00:05 comes before Fajr, and rings at that minute because the lead is 0.
        val next = PrayerTimetable.next(settings, dayStart)
        assertEquals(PrayerTime(Prayer.ISHA, dayStart + 5 * 60_000L), next)
        assertEquals(next?.atMillis, next?.reminderAt(settings.leadMinutes))
        assertEquals(Prayer.FAJR, PrayerTimetable.next(settings, dayStart + 5 * 60_000L)?.prayer)

        assertEquals(settings, PrayerReminderSettings.decode(settings.encode()))
        assertEquals(PrayerReminderSettings(enabledMask = Prayer.ALL), PrayerReminderSettings.decode("DHAKA,31,0,0,15,x;9999;;;"))
        assertEquals(emptyMap<Prayer, Int>(), settings.withCustomTime(Prayer.DHUHR, null).withCustomTime(Prayer.ISHA, null).customMinutes)
    }

    @Test
    fun ringLengthAndRepeatArePersistedAndDefaultToOneMinuteOnce() {
        val settings = PrayerReminderSettings(enabledMask = Prayer.ISHA.flag, ringSeconds = 300, repeatMinutes = 10)
        assertEquals(settings, PrayerReminderSettings.decode(settings.encode()))
        val older = PrayerReminderSettings.decode("DHAKA,16,5,0,15")
        assertEquals(60 to 0, older.ringSeconds to older.repeatMinutes)
        val broken = PrayerReminderSettings.decode("DHAKA,16,5,0,15,;;;;,9999,-3")
        assertEquals(60 to 0, broken.ringSeconds to broken.repeatMinutes)
    }

    @Test
    fun olderSettingsKeepAPickedLeadButNotTheOldDefault() {
        assertEquals(5, PrayerReminderSettings.decode("DHAKA,16,5,0,15").leadMinutes)
        assertEquals(0, PrayerReminderSettings.decode("DHAKA,0,5,0,15").leadMinutes)
        assertEquals(10, PrayerReminderSettings.decode("DHAKA,0,10,0,15,;;;;").leadMinutes)
    }

    @Test
    fun reminderWindowAcceptsJitterAndRejectsStaleOrPrematureAlarms() {
        val prayerAt = 1_700_000_000_000L
        val leadMinutes = 7
        val exactReminderAt = prayerAt - leadMinutes * 60_000L
        assertTrue(PrayerReminderAlarm.isReminderWindowDue(exactReminderAt, prayerAt, leadMinutes))
        assertTrue(PrayerReminderAlarm.isReminderWindowDue(exactReminderAt - 30_000L, prayerAt, leadMinutes))
        assertTrue(PrayerReminderAlarm.isReminderWindowDue(prayerAt + 90_000L, prayerAt, leadMinutes))
        assertTrue(!PrayerReminderAlarm.isReminderWindowDue(exactReminderAt - 120_000L, prayerAt, leadMinutes))
        assertTrue(!PrayerReminderAlarm.isReminderWindowDue(prayerAt + 180_000L, prayerAt, leadMinutes))
    }
}
