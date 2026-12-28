package com.example.app.service.reminders

import com.example.app.domain.model.Prayer
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.app.GuardianApplication
import com.example.app.MainActivity
import com.example.app.R
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.PrayerTime
import com.example.app.domain.model.PrayerTimetable
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PrayerReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? GuardianApplication ?: return
        if (intent.action == PrayerReminderAlarm.ACTION_STOP) {
            PrayerReminderAlarm.releaseWakeLock()
            PrayerReminderAlarm.cancelRepeat(app)
            PrayerReminderAlarm.dismiss(app)
            app.stopService(Intent(app, PrayerAlarmService::class.java))
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val prefs = app.container.preferences
                val policy = app.container.policyDao.getPolicy()
                val settings = policy?.takeIf {
                    it.protectionEnabled && (
                        (prefs.isPersonalUse() && it.parentId == "personal") ||
                            (prefs.getRole() == AppRole.CHILD && prefs.isChildPaired() && prefs.isChildSetupComplete() &&
                                it.childDeviceId == prefs.getOrCreateChildDeviceId() && it.parentId == prefs.getChildParentId())
                        )
                }?.let { PrayerReminderSettings.decode(it.prayerRemindersConfig) }
                val now = System.currentTimeMillis()
                if (intent.action == PrayerReminderAlarm.ACTION_RING_AGAIN) {
                    if (settings != null) {
                        PrayerReminderAlarm.duePrayerAgain(intent, settings, now)?.let { prayer ->
                            PrayerReminderAlarm.ring(
                                app, prayer, settings, intent.getIntExtra(PrayerReminderAlarm.REPEAT, 1)
                            )
                        }
                    }
                    return@launch
                }
                val due = if (intent.action == PrayerReminderAlarm.ACTION_RING && settings != null) {
                    PrayerReminderAlarm.duePrayer(intent, settings, now)
                } else {
                    null
                }
                val scheduleBaseNow = if (due != null && settings != null) {
                    maxOf(now, due.reminderAt(settings.leadMinutes) + 1_000L)
                } else {
                    now
                }
                PrayerReminderAlarm.schedule(app, settings, scheduleBaseNow)
                if (due != null && settings != null) {
                    PrayerReminderAlarm.ring(app, due, settings)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

object PrayerReminderAlarm {
    const val CHANNEL_ID = "prayer_reminders_v2"
    const val NOTIFICATION_TAG = "prayer_reminder"
    const val RINGING_ID = 4203
    internal const val ACTION_RING = "com.example.app.action.PRAYER_REMINDER"
    internal const val ACTION_STOP = "com.example.app.action.STOP_PRAYER_ALARM"
    internal const val ACTION_RING_AGAIN = "com.example.app.action.PRAYER_REMINDER_AGAIN"
    internal const val CONFIG = "config"
    /** How many times this prayer has already rung without being stopped. */
    internal const val REPEAT = "repeat"
    internal const val PRAYER_AT = "prayer_at"
    internal const val PRAYER_FLAG = "prayer_flag"
    private const val REQUEST_CODE = 801

    fun canScheduleExact(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true

    internal fun schedule(context: Context, settings: PrayerReminderSettings?, now: Long = System.currentTimeMillis()) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = broadcastIntent(context)
        val upcoming = settings?.let { PrayerTimetable.next(it, now) }
        if (settings == null || upcoming == null || !canScheduleExact(context)) {
            PendingIntent.getBroadcast(
                context, REQUEST_CODE, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )?.let {
                alarms.cancel(it)
                it.cancel()
                context.stopService(Intent(context, PrayerAlarmService::class.java))
            }
            return
        }
        intent.putExtra(CONFIG, settings.encode())
        intent.putExtra(PRAYER_AT, upcoming.atMillis)
        val operation = PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // Permission can be revoked between the capability check and the alarm request.
        try {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, upcoming.reminderAt(settings.leadMinutes), operation)
        } catch (_: SecurityException) {
            alarms.cancel(operation)
        }
    }

    @android.annotation.SuppressLint("WakelockTimeout")
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    internal fun acquireWakeLock(context: Context, timeoutMs: Long = 75_000L) {
        val power = context.getSystemService(android.os.PowerManager::class.java) ?: return
        val lock = wakeLock ?: power.newWakeLock(
            android.os.PowerManager.PARTIAL_WAKE_LOCK,
            "ShieldGuard:PrayerAlarm"
        ).apply {
            setReferenceCounted(false)
            wakeLock = this
        }
        try {
            lock.acquire(timeoutMs)
        } catch (_: SecurityException) {
        }
    }

    internal fun releaseWakeLock() {
        val lock = wakeLock ?: return
        try {
            if (lock.isHeld) lock.release()
        } catch (_: RuntimeException) {
        }
    }

    internal fun isReminderWindowDue(now: Long, prayerAt: Long, leadMinutes: Int): Boolean {
        val leadMillis = leadMinutes * 60_000L
        return now - prayerAt <= 120_000L && prayerAt - now <= leadMillis + 90_000L
    }

    internal fun duePrayer(intent: Intent, settings: PrayerReminderSettings, now: Long): PrayerTime? {
        if (intent.getStringExtra(CONFIG) != settings.encode()) return null
        val prayerAt = intent.getLongExtra(PRAYER_AT, 0)
        if (!isReminderWindowDue(now, prayerAt, settings.leadMinutes)) return null
        return PrayerTimetable.forDay(settings, PrayerTimetable.day(prayerAt))
            .firstOrNull { it.atMillis == prayerAt && settings.isEnabled(it.prayer) }
    }

    internal fun duePrayerAgain(intent: Intent, settings: PrayerReminderSettings, now: Long): PrayerTime? {
        if (intent.getStringExtra(CONFIG) != settings.encode()) return null
        val flag = intent.getIntExtra(PRAYER_FLAG, 0)
        val prayer = Prayer.entries.firstOrNull { it.flag == flag }?.takeIf(settings::isEnabled) ?: return null
        val at = intent.getLongExtra(PRAYER_AT, 0L)
        // A phone that was off or in deep sleep must not ring long after the prayer.
        return PrayerTime(prayer, at).takeIf { now - at <= 90 * 60_000L }
    }

    /** Plans the next ring of an alarm nobody stopped. Returns false when there is none. */
    internal fun scheduleRepeat(
        context: Context, prayer: PrayerTime, settings: PrayerReminderSettings, repeatsDone: Int
    ): Boolean {
        if (settings.repeatMinutes == 0 || repeatsDone >= PrayerReminderSettings.MAX_REPEATS) return false
        if (!canScheduleExact(context)) return false
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return false
        val intent = repeatIntent(context)
            .putExtra(CONFIG, settings.encode())
            .putExtra(PRAYER_FLAG, prayer.prayer.flag)
            .putExtra(PRAYER_AT, prayer.atMillis)
            .putExtra(REPEAT, repeatsDone + 1)
        val operation = PendingIntent.getBroadcast(
            context, REQUEST_CODE + 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return try {
            alarms.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + settings.repeatMinutes * 60_000L, operation
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    internal fun cancelRepeat(context: Context) {
        val operation = PendingIntent.getBroadcast(
            context, REQUEST_CODE + 3, repeatIntent(context), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        context.getSystemService(AlarmManager::class.java)?.cancel(operation)
        operation.cancel()
    }

    internal fun dismiss(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        Prayer.entries.forEach { manager.cancel(NOTIFICATION_TAG, it.flag) }
    }

    internal fun channelBlocked(manager: NotificationManager?): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager?.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE

    internal fun ring(
        context: Context, prayer: PrayerTime, settings: PrayerReminderSettings, repeatsDone: Int = 0
    ) {
        cancelRepeat(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context, manager)
        if (!manager.areNotificationsEnabled() || channelBlocked(manager)) return
        acquireWakeLock(context, 75_000L)
        val intent = Intent(context, PrayerAlarmService::class.java)
            .putExtra(PRAYER_FLAG, prayer.prayer.flag)
            .putExtra(PRAYER_AT, prayer.atMillis)
            .putExtra(CONFIG, settings.encode())
            .putExtra(REPEAT, repeatsDone)
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (_: IllegalStateException) {
            releaseWakeLock()
            notify(context, prayer)
        } catch (_: SecurityException) {
            releaseWakeLock()
            notify(context, prayer)
        }
    }

    internal fun notification(context: Context, prayer: PrayerTime, ringing: Boolean, silent: Boolean, ringsAgain: Boolean = false): Notification {
        val timeFormatter = DateFormat.getTimeFormat(context).apply { timeZone = PrayerTimetable.timeZone() }
        val openApp = PendingIntent.getActivity(
            context, REQUEST_CODE, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(if (ringing) "Come to pray, it's ${prayer.prayer.label}" else "${prayer.prayer.label} reminder")
            .setContentText("Prayer time · ${timeFormatter.format(Date(prayer.atMillis))}")
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(!ringing)
            .setOngoing(ringing)
        if (silent) {
            builder.setSilent(true)
        } else {
            val fallbackSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            if (fallbackSound != null) {
                builder.setSound(fallbackSound)
            }
        }
        val stop = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE + 1,
            Intent(context, PrayerReminderReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (ringsAgain) {
            builder.addAction(0, "Don’t ring again", stop).setDeleteIntent(stop)
        }
        if (ringing) {
            val alarmScreen = PendingIntent.getActivity(
                context, REQUEST_CODE + 2, PrayerAlarmActivity.intent(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // Android opens this by itself while the phone is locked or its screen is off.
            builder.setContentIntent(alarmScreen)
                .setFullScreenIntent(alarmScreen, true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(0, "Stop alarm", stop)
                .setDeleteIntent(stop)
        }
        return builder.build()
    }

    internal fun notify(context: Context, prayer: PrayerTime, silent: Boolean = false, ringsAgain: Boolean = false) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context, manager)
        val notification = notification(context, prayer, ringing = false, silent = silent, ringsAgain = ringsAgain)
        try {
            manager.notify(NOTIFICATION_TAG, prayer.prayer.flag, notification)
        } catch (_: SecurityException) {
            // Permission can be revoked while a reminder is being delivered.
        }
    }

    internal fun ensureChannel(context: Context, manager: NotificationManager? = context.getSystemService(NotificationManager::class.java)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
            manager.deleteNotificationChannel("prayer_reminders")
            val channel = NotificationChannel(CHANNEL_ID, "Prayer Reminders", NotificationManager.IMPORTANCE_HIGH)
            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            channel.setSound(
                alarmSound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun repeatIntent(context: Context): Intent =
        Intent(context, PrayerReminderReceiver::class.java).setAction(ACTION_RING_AGAIN)

    private fun broadcastIntent(context: Context): Intent =
        Intent(context, PrayerReminderReceiver::class.java).setAction(ACTION_RING)
}
