package com.example.app.service.reminders

import android.app.AlarmManager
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
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                val prefs = app.container.preferences
                val policy = app.container.policyDao.getPolicy()
                val settings = policy?.takeIf {
                    prefs.isPersonalUse() || (prefs.getRole() == AppRole.CHILD && prefs.isChildPaired() && prefs.isChildSetupComplete() &&
                        it.childDeviceId == prefs.getOrCreateChildDeviceId() && it.parentId == prefs.getChildParentId())
                }?.let { PrayerReminderSettings.decode(it.prayerRemindersConfig) }
                val now = System.currentTimeMillis()
                PrayerReminderAlarm.schedule(app, settings, now)
                if (intent.action == PrayerReminderAlarm.ACTION_RING && settings != null) {
                    val prayer = PrayerReminderAlarm.duePrayer(intent, settings, now)
                    if (prayer != null) PrayerReminderAlarm.notify(app, prayer)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

object PrayerReminderAlarm {
    const val CHANNEL_ID = "prayer_reminders"
    const val NOTIFICATION_TAG = "prayer_reminder"
    internal const val ACTION_RING = "com.example.app.action.PRAYER_REMINDER"
    private const val CONFIG = "config"
    private const val PRAYER_AT = "prayer_at"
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

    internal fun duePrayer(intent: Intent, settings: PrayerReminderSettings, now: Long): PrayerTime? {
        if (intent.getStringExtra(CONFIG) != settings.encode()) return null
        val prayerAt = intent.getLongExtra(PRAYER_AT, 0)
        if (prayerAt <= now || prayerAt - now > settings.leadMinutes * 60_000L) return null
        return PrayerTimetable.forDay(settings.city, PrayerTimetable.day(prayerAt))
            .firstOrNull { it.atMillis == prayerAt && settings.isEnabled(it.prayer) }
    }

    internal fun notify(context: Context, prayer: PrayerTime) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context, manager)
        if (!manager.areNotificationsEnabled()) return
        val timeFormatter = DateFormat.getTimeFormat(context).apply { timeZone = PrayerTimetable.timeZone() }
        val openApp = PendingIntent.getActivity(
            context, REQUEST_CODE, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle("${prayer.prayer.label} reminder")
            .setContentText("Prayer time · ${timeFormatter.format(Date(prayer.atMillis))}")
            .setContentIntent(openApp)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(NOTIFICATION_TAG, prayer.prayer.flag, notification)
        } catch (_: SecurityException) {
            // Permission can be revoked while a reminder is being delivered.
        }
    }

    internal fun ensureChannel(context: Context, manager: NotificationManager? = context.getSystemService(NotificationManager::class.java)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
            val channel = NotificationChannel(CHANNEL_ID, "Prayer Reminders", NotificationManager.IMPORTANCE_HIGH)
            channel.setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build()
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun broadcastIntent(context: Context): Intent =
        Intent(context, PrayerReminderReceiver::class.java).setAction(ACTION_RING)
}
