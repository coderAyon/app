package com.example.app.data.remote

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import java.util.Calendar

data class ScreenTimeSnapshot(
    val totalScreenTimeMs: Long,
    val facebookTimeMs: Long,
    val instagramTimeMs: Long,
    val youtubeTimeMs: Long,
    val tiktokTimeMs: Long,
    val currentForegroundPackage: String,
    val currentForegroundName: String
)

class UsageStatsCollector(private val context: Context) {

    @Suppress("DEPRECATION")
    fun hasUsageAccessPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun collectTodayScreenTime(nowMs: Long = System.currentTimeMillis()): ScreenTimeSnapshot {
        if (!hasUsageAccessPermission()) {
            return ScreenTimeSnapshot(
                totalScreenTimeMs = 0L,
                facebookTimeMs = 0L,
                instagramTimeMs = 0L,
                youtubeTimeMs = 0L,
                tiktokTimeMs = 0L,
                currentForegroundPackage = "",
                currentForegroundName = "Permission Needed"
            )
        }

        val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return ScreenTimeSnapshot(0L, 0L, 0L, 0L, 0L, "", "Idle")

        val startOfDayMs = startOfDayMillis(nowMs)
        val events = usageStatsManager.queryEvents(startOfDayMs, nowMs)
        val event = UsageEvents.Event()

        val activeStarts = HashMap<String, Long>()
        val perPackageMs = HashMap<String, Long>()
        var latestResumedPackage = ""
        var latestResumedAt = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED,
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    if (!activeStarts.containsKey(pkg)) {
                        activeStarts[pkg] = event.timeStamp
                    }
                    if (event.timeStamp >= latestResumedAt && pkg != context.packageName) {
                        latestResumedAt = event.timeStamp
                        latestResumedPackage = pkg
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED,
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    val startTs = activeStarts.remove(pkg)
                    if (startTs != null && event.timeStamp > startTs) {
                        perPackageMs[pkg] = (perPackageMs[pkg] ?: 0L) + (event.timeStamp - startTs)
                    }
                    if (pkg == latestResumedPackage && event.timeStamp > latestResumedAt) {
                        latestResumedPackage = ""
                    }
                }
            }
        }

        // Add open sessions still in foreground up to nowMs
        for ((pkg, startTs) in activeStarts) {
            if (nowMs > startTs) {
                perPackageMs[pkg] = (perPackageMs[pkg] ?: 0L) + (nowMs - startTs)
            }
        }

        var totalMs = 0L
        var facebookMs = 0L
        var instagramMs = 0L
        var youtubeMs = 0L
        var tiktokMs = 0L

        for ((pkg, duration) in perPackageMs) {
            if (pkg == context.packageName || pkg == "com.android.systemui") continue
            totalMs += duration
            when (SocialAppCatalog.findByPackage(pkg)) {
                SocialApp.FACEBOOK -> facebookMs += duration
                SocialApp.INSTAGRAM -> instagramMs += duration
                SocialApp.YOUTUBE -> youtubeMs += duration
                SocialApp.TIKTOK -> tiktokMs += duration
                null -> Unit
            }
        }

        val appName = if (latestResumedPackage.isNotBlank()) {
            resolveAppLabel(latestResumedPackage)
        } else {
            "Idle"
        }

        return ScreenTimeSnapshot(
            totalScreenTimeMs = totalMs,
            facebookTimeMs = facebookMs,
            instagramTimeMs = instagramMs,
            youtubeTimeMs = youtubeMs,
            tiktokTimeMs = tiktokMs,
            currentForegroundPackage = latestResumedPackage,
            currentForegroundName = appName
        )
    }

    fun resolveAppLabel(packageName: String): String {
        SocialAppCatalog.findByPackage(packageName)?.let { return it.displayName }
        return runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() })
    }

    companion object {
        fun startOfDayMillis(nowMs: Long = System.currentTimeMillis()): Long {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }
}
