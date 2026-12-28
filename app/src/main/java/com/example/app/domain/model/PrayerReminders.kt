package com.example.app.domain.model

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.tan

enum class Prayer(val label: String, val flag: Int) {
    FAJR("Fajr", 1),
    DHUHR("Zuhr", 2),
    ASR("Asr", 4),
    MAGHRIB("Maghrib", 8),
    ISHA("Isha", 16);

    companion object {
        const val ALL = 31
    }
}

enum class PrayerCity(val label: String, val latitude: Double, val longitude: Double) {
    DHAKA("Dhaka", 23.8103, 90.4125),
    BARISHAL("Barishal", 22.7010, 90.3535),
    CHATTOGRAM("Chattogram", 22.3569, 91.7832),
    KHULNA("Khulna", 22.8456, 89.5403),
    MYMENSINGH("Mymensingh", 24.7471, 90.4203),
    RAJSHAHI("Rajshahi", 24.3745, 88.6042),
    RANGPUR("Rangpur", 25.7439, 89.2752),
    SYLHET("Sylhet", 24.8949, 91.8687)
}

data class PrayerReminderSettings(
    val city: PrayerCity = PrayerCity.DHAKA,
    val enabledMask: Int = 0,
    /** 0 rings at the prayer time itself. */
    val leadMinutes: Int = 0,
    val autoFocusPauseEnabled: Boolean = false,
    val pauseMinutes: Int = 15,
    /** Minutes after midnight for the prayers whose calculated time was replaced by hand. */
    val customMinutes: Map<Prayer, Int> = emptyMap(),
    val ringSeconds: Int = 60,
    /** Minutes until an alarm nobody stopped rings again; 0 rings once. */
    val repeatMinutes: Int = 0
) {
    fun isEnabled(prayer: Prayer): Boolean = enabledMask and prayer.flag != 0

    fun isFocusPauseEnabledFor(prayer: Prayer): Boolean =
        autoFocusPauseEnabled && (enabledMask == 0 || isEnabled(prayer))

    fun withPrayer(prayer: Prayer, enabled: Boolean): PrayerReminderSettings =
        copy(enabledMask = if (enabled) enabledMask or prayer.flag else enabledMask and prayer.flag.inv())

    /** A null [minuteOfDay] goes back to the calculated time. */
    fun withCustomTime(prayer: Prayer, minuteOfDay: Int?): PrayerReminderSettings =
        copy(customMinutes = if (minuteOfDay == null) customMinutes - prayer else customMinutes + (prayer to minuteOfDay))

    fun encode(): String = listOf(
        city.name, enabledMask, leadMinutes, if (autoFocusPauseEnabled) 1 else 0, pauseMinutes,
        Prayer.entries.joinToString(";") { customMinutes[it]?.toString().orEmpty() },
        ringSeconds, repeatMinutes
    ).joinToString(",")

    companion object {
        val leadOptions = listOf(0, 5, 7, 10)
        val pauseOptions = listOf(10, 15, 20, 30)
        val ringOptions = listOf(30, 60, 120, 300)
        val repeatOptions = listOf(0, 5, 10, 15)
        const val MAX_REPEATS = 3

        fun decode(raw: String): PrayerReminderSettings {
            val fields = raw.split(',')
            val enabledMask = fields.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..Prayer.ALL } ?: 0
            // Before custom times were added, "5 minutes before" was the default nobody had picked.
            val untouchedOldDefault = fields.size < 6 && enabledMask == 0
            val customFields = fields.getOrNull(5).orEmpty().split(';')
            return PrayerReminderSettings(
                city = PrayerCity.entries.firstOrNull { it.name == fields.getOrNull(0) } ?: PrayerCity.DHAKA,
                enabledMask = enabledMask,
                leadMinutes = fields.getOrNull(2)?.toIntOrNull()?.takeIf { it in leadOptions && !untouchedOldDefault } ?: 0,
                autoFocusPauseEnabled = fields.getOrNull(3) == "1",
                pauseMinutes = fields.getOrNull(4)?.toIntOrNull()?.takeIf { it in pauseOptions } ?: 15,
                customMinutes = Prayer.entries.mapIndexedNotNull { index, prayer ->
                    customFields.getOrNull(index)?.toIntOrNull()?.takeIf { it in 0 until 24 * 60 }?.let { prayer to it }
                }.toMap(),
                ringSeconds = fields.getOrNull(6)?.toIntOrNull()?.takeIf { it in ringOptions } ?: 60,
                repeatMinutes = fields.getOrNull(7)?.toIntOrNull()?.takeIf { it in repeatOptions } ?: 0
            )
        }
    }
}

data class ActivePrayerPause(val prayer: Prayer, val endsAtMillis: Long)

data class PrayerTime(val prayer: Prayer, val atMillis: Long) {
    fun reminderAt(leadMinutes: Int): Long = atMillis - leadMinutes * 60_000L
}

object PrayerTimetable {
    fun timeZone(): TimeZone = TimeZone.getTimeZone("Asia/Dhaka")

    fun day(nowMillis: Long, daysAhead: Int = 0): Calendar =
        Calendar.getInstance(timeZone()).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DATE, daysAhead)
        }

    fun forDay(city: PrayerCity, localDay: Calendar): List<PrayerTime> {
        val utcDate = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(localDay.get(Calendar.YEAR), localDay.get(Calendar.MONTH), localDay.get(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val julianDay = utcDate / 86_400_000.0 + 2440587.5
        val latitude = Math.toRadians(city.latitude)
        val noonEstimate = 12.0 - city.longitude / 15.0

        // Karachi method with the Hanafi shadow ratio for Asr.
        fun event(prayer: Prayer, estimateUtc: Double): Double {
            val (declination, equationHours) = sunPosition(julianDay + estimateUtc / 24.0)
            val noon = noonEstimate - equationHours
            if (prayer == Prayer.DHUHR) return noon
            val altitude = when (prayer) {
                Prayer.FAJR, Prayer.ISHA -> Math.toRadians(-18.0)
                Prayer.MAGHRIB -> Math.toRadians(-0.833)
                Prayer.ASR -> atan(1.0 / (2.0 + tan(abs(latitude - declination))))
                Prayer.DHUHR -> error("Solar noon has no altitude threshold")
            }
            val cosine = (sin(altitude) - sin(latitude) * sin(declination)) /
                (cos(latitude) * cos(declination))
            val hourAngle = Math.toDegrees(acos(cosine.coerceIn(-1.0, 1.0))) / 15.0
            return if (prayer == Prayer.FAJR) noon - hourAngle else noon + hourAngle
        }

        return Prayer.entries.map { prayer ->
            val first = event(prayer, noonEstimate)
            val utcMinutes = (event(prayer, first) * 60).roundToLong()
            PrayerTime(prayer, utcDate + utcMinutes * 60_000L)
        }
    }

    /** The day's times with the ones set by hand in place of the calculated ones. */
    fun forDay(settings: PrayerReminderSettings, localDay: Calendar): List<PrayerTime> =
        forDay(settings.city, localDay).map { calculated ->
            settings.customMinutes[calculated.prayer]?.let { minutes ->
                calculated.copy(atMillis = day(localDay.timeInMillis).timeInMillis + minutes * 60_000L)
            } ?: calculated
        }

    /** Times set by hand can be in any order, so this looks at both days before it picks the nearest. */
    fun next(settings: PrayerReminderSettings, nowMillis: Long): PrayerTime? {
        if (settings.enabledMask == 0) return null
        return (0..1).flatMap { forDay(settings, day(nowMillis, it)) }
            .filter { settings.isEnabled(it.prayer) && it.reminderAt(settings.leadMinutes) > nowMillis }
            .minByOrNull { it.atMillis }
    }

    fun activePrayerPauseWindow(settings: PrayerReminderSettings, nowMillis: Long): ActivePrayerPause? {
        if (!settings.autoFocusPauseEnabled) return null
        val durationMs = settings.pauseMinutes.coerceIn(5, 60) * 60_000L
        for (offset in -1..0) {
            val match = forDay(settings, day(nowMillis, offset)).firstOrNull { entry ->
                settings.isFocusPauseEnabledFor(entry.prayer) &&
                    nowMillis >= entry.atMillis &&
                    nowMillis < entry.atMillis + durationMs
            }
            if (match != null) {
                return ActivePrayerPause(match.prayer, match.atMillis + durationMs)
            }
        }
        return null
    }

    private fun sunPosition(julianDate: Double): Pair<Double, Double> {
        val days = julianDate - 2451545.0
        val anomaly = Math.toRadians(wrap(357.529 + 0.98560028 * days, 360.0))
        val meanLongitude = wrap(280.459 + 0.98564736 * days, 360.0)
        val longitude = Math.toRadians(wrap(meanLongitude + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly), 360.0))
        val obliquity = Math.toRadians(23.439 - 0.00000036 * days)
        val rightAscension = wrap(Math.toDegrees(atan2(cos(obliquity) * sin(longitude), cos(longitude))), 360.0)
        val equationHours = (wrap(meanLongitude - rightAscension + 180.0, 360.0) - 180.0) / 15.0
        return asin(sin(obliquity) * sin(longitude)) to equationHours
    }

    private fun wrap(value: Double, range: Double): Double = (value % range + range) % range
}
