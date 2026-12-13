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
