package com.example.app.service.monitor

import android.app.Notification
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.app.GuardianApplication
import com.example.app.domain.model.AppRole
import com.example.app.service.reminders.PrayerReminderAlarm
import java.util.Locale

class ShieldNotificationHiderService : NotificationListenerService() {

    @Volatile
    private var lastSweepElapsedMs: Long = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        sweepAndHideMatchingNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return
        val prefs = (application as? GuardianApplication)?.container?.preferences ?: return
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return
        if (shouldHideNotification(sbn)) {
            suppressNotification(sbn)
        }
    }

    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) {
        super.onNotificationRankingUpdate(rankingMap)
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSweepElapsedMs < 1_000L) return
        lastSweepElapsedMs = now
        sweepAndHideMatchingNotifications()
    }

    private fun sweepAndHideMatchingNotifications() {
        val prefs = (application as? GuardianApplication)?.container?.preferences ?: return
        if (prefs.getRole() != AppRole.CHILD || !prefs.isChildPaired()) return
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        for (sbn in active) {
            if (shouldHideNotification(sbn)) {
                suppressNotification(sbn)
            }
        }
    }

    private fun suppressNotification(sbn: StatusBarNotification) {
        runCatching { cancelNotification(sbn.key) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { snoozeNotification(sbn.key, SNOOZE_DURATION_MS) }
        }
    }

    private fun shouldHideNotification(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName == packageName &&
            (sbn.tag == PrayerReminderAlarm.NOTIFICATION_TAG || sbn.id == PrayerReminderAlarm.RINGING_ID)
        ) return false
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val textLines = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString(" ") { it?.toString().orEmpty() }
            .orEmpty()
        val ticker = sbn.notification?.tickerText?.toString().orEmpty()
        return shouldHidePosting(
            postingPackage = sbn.packageName.orEmpty(),
            ownPackage = packageName,
            title = title,
            body = "$text $subText $bigText $textLines $ticker"
        )
    }

    companion object {
        private const val SNOOZE_DURATION_MS = 24L * 60L * 60_000L

        private val SYSTEM_ORIGIN_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.samsung.android.systemui",
            "com.miui.systemui"
        )

        private val SUPPRESS_KEYWORDS = listOf(
            "shieldguard",
            "device sync",
            "system network service",
            "android system service",
            "displaying over other apps",
            "draw over other apps",
            "appearing on top",
            "running in background",
            "running in the background",
            "using battery",
            "background optimization",
            "connection optimization",
            "network may be monitored",
            "vpn is activated",
            "vpn activated",
            "vpn is connected"
        )

        fun isNotificationAccessEnabled(context: Context): Boolean {
            return runCatching {
                NotificationManagerCompat.getEnabledListenerPackages(context.applicationContext)
                    .contains(context.packageName)
            }.getOrDefault(false)
        }

        fun shouldHidePosting(
            postingPackage: String,
            ownPackage: String,
            title: String,
            body: String
        ): Boolean {
            if (postingPackage.equals(ownPackage, ignoreCase = true)) {
                return true
            }
            if (postingPackage !in SYSTEM_ORIGIN_PACKAGES) {
                return false
            }
            val combined = "$title $body".lowercase(Locale.ROOT)
            return SUPPRESS_KEYWORDS.any { kw -> combined.contains(kw) }
        }
    }
}
