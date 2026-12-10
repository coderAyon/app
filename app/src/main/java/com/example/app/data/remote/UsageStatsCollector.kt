package com.example.app.data.remote

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import java.util.Calendar
import java.util.Locale

data class ScreenTimeSnapshot(
    val totalScreenTimeMs: Long,
    val facebookTimeMs: Long,
    val instagramTimeMs: Long,
    val youtubeTimeMs: Long,
    val tiktokTimeMs: Long,
    val currentForegroundPackage: String,
    val currentForegroundName: String,
    val packageUsageMs: Map<String, Long> = emptyMap()
)

class UsageStatsCollector(private val context: Context) {

    private val appLabelCache = java.util.concurrent.ConcurrentHashMap<String, String>()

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

        val startOfDayMs = getEffectiveSessionStartMs(nowMs)
        val lookbackStartMs = (startOfDayMs - LOOKBACK_WINDOW_MS).coerceAtLeast(0L)
        val events = runCatching { usageStatsManager.queryEvents(lookbackStartMs, nowMs) }.getOrNull()
            ?: return ScreenTimeSnapshot(0L, 0L, 0L, 0L, 0L, "", "Idle")
        val event = UsageEvents.Event()

        val activeActivitiesByPkg = HashMap<String, MutableSet<String>>()
        val activeStarts = HashMap<String, Long>()
        val perPackageMs = HashMap<String, Long>()
        var latestResumedPackage = ""
        var latestResumedAt = 0L

        fun closePackageSession(pkg: String, endTs: Long) {
            activeActivitiesByPkg.remove(pkg)
            val rawStart = activeStarts.remove(pkg) ?: return
            val clampedStart = maxOf(rawStart, startOfDayMs)
            if (endTs > clampedStart) {
                perPackageMs[pkg] = (perPackageMs[pkg] ?: 0L) + (endTs - clampedStart)
            }
            if (pkg == latestResumedPackage && endTs >= latestResumedAt) {
                val nextActive = activeStarts.entries
                    .filter { (otherPkg, _) -> otherPkg != context.packageName && !isInfrastructurePackage(otherPkg) }
                    .maxByOrNull { it.value }
                latestResumedPackage = nextActive?.key.orEmpty()
                if (nextActive != null) {
                    latestResumedAt = nextActive.value
                }
            }
        }

        fun closeAllSessions(endTs: Long) {
            val openPackages = activeStarts.keys.toList()
            for (pkg in openPackages) {
                closePackageSession(pkg, endTs)
            }
            activeActivitiesByPkg.clear()
            latestResumedPackage = ""
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            when (event.eventType) {
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.KEYGUARD_SHOWN,
                UsageEvents.Event.DEVICE_SHUTDOWN -> {
                    closeAllSessions(ts)
                    continue
                }
            }
            val pkg = event.packageName ?: continue
            val activityKey = event.className ?: ""
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED,
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_FOREGROUND -> {
                    val activeSet = activeActivitiesByPkg.getOrPut(pkg) { HashSet() }
                    activeSet.add(activityKey)
                    if (!activeStarts.containsKey(pkg)) {
                        activeStarts[pkg] = ts
                    }
                    if (ts >= startOfDayMs &&
                        ts >= latestResumedAt &&
                        pkg != context.packageName &&
                        !isInfrastructurePackage(pkg)
                    ) {
                        latestResumedAt = ts
                        latestResumedPackage = pkg
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED,
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_BACKGROUND -> {
                    val activeSet = activeActivitiesByPkg[pkg]
                    if (activeSet != null) {
                        if (activityKey.isNotEmpty()) {
                            activeSet.remove(activityKey)
                            activeSet.remove("")
                        } else {
                            activeSet.clear()
                        }
                    }
                    if (activeSet.isNullOrEmpty()) {
                        closePackageSession(pkg, ts)
                    }
                }
            }
        }

        // Add open sessions still in foreground up to nowMs (clamped to today's midnight)
        for ((pkg, rawStart) in activeStarts) {
            val clampedStart = maxOf(rawStart, startOfDayMs)
            if (nowMs > clampedStart) {
                perPackageMs[pkg] = (perPackageMs[pkg] ?: 0L) + (nowMs - clampedStart)
            }
        }

        var totalMs = 0L
        var facebookMs = 0L
        var instagramMs = 0L
        var youtubeMs = 0L
        var tiktokMs = 0L
        val canonicalUsage = LinkedHashMap<String, Long>()

        for ((pkg, duration) in perPackageMs) {
            if (pkg == context.packageName || isInfrastructurePackage(pkg)) continue
            totalMs += duration
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(pkg)
            canonicalUsage[canonicalPkg] = (canonicalUsage[canonicalPkg] ?: 0L) + duration
            when (SocialAppCatalog.findByPackage(pkg)) {
                SocialApp.FACEBOOK -> facebookMs += duration
                SocialApp.INSTAGRAM -> instagramMs += duration
                SocialApp.YOUTUBE -> youtubeMs += duration
                SocialApp.TIKTOK -> tiktokMs += duration
                else -> Unit
            }
        }

        // Guarantee canonical tracked apps always exist in the map, plus top active user apps.
        val sortedExtra = canonicalUsage.entries
            .sortedByDescending { it.value }
            .take(35)
        val exposedUsageMap = LinkedHashMap<String, Long>()
        for (app in SocialAppCatalog.entriesList) {
            exposedUsageMap[app.primaryPackage] = canonicalUsage[app.primaryPackage] ?: 0L
        }
        for ((pkg, ms) in sortedExtra) {
            if (pkg !in exposedUsageMap &&
                !isInfrastructurePackage(pkg) &&
                SocialAppCatalog.isRelevantMonitoredApp(pkg, resolveAppLabel(pkg))
            ) {
                exposedUsageMap[pkg] = ms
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
            currentForegroundName = appName,
            packageUsageMs = exposedUsageMap
        )
    }

    fun listInstalledUserPackages(): List<Pair<String, String>> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        }.getOrDefault(emptyList())

        val result = LinkedHashMap<String, String>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || isInfrastructurePackage(pkg)) continue
            val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
            if (result.containsKey(canonical)) continue
            val appInfo = info.activityInfo?.applicationInfo
            val isPureSystem = appInfo != null &&
                (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            val isEntertainmentOrGame = !isPureSystem &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                appInfo != null &&
                (
                    appInfo.category == ApplicationInfo.CATEGORY_GAME ||
                        appInfo.category == ApplicationInfo.CATEGORY_SOCIAL ||
                        appInfo.category == ApplicationInfo.CATEGORY_VIDEO
                    )
            val label = resolveAppLabel(canonical)
            val isKnownOrBrowser = SocialAppCatalog.isSocialPackage(canonical) ||
                SocialAppCatalog.isShortFormCapablePackage(canonical) ||
                BrowserGuardDetector_isBrowser(canonical)
            val isMonitored = SocialAppCatalog.isRelevantMonitoredApp(
                packageName = canonical,
                displayName = label,
                isEntertainmentOrGameCategory = isEntertainmentOrGame
            ) || isKnownOrBrowser
            if (isMonitored && (!isPureSystem || isKnownOrBrowser)) {
                result[canonical] = label
            }
        }
        return result.entries.map { it.key to it.value }
    }

    fun isPackageInstalledOnDevice(packageName: String): Boolean {
        val pm = context.packageManager
        val candidates = SocialAppCatalog.expandWithAliases(setOf(packageName)) + packageName
        return candidates.any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    fun listInstalledMonitoredPackages(): Map<String, String> {
        val installed = LinkedHashMap<String, String>()
        for (socialApp in SocialAppCatalog.entriesList) {
            if (isPackageInstalledOnDevice(socialApp.primaryPackage)) {
                installed[socialApp.primaryPackage] = socialApp.displayName
            }
        }
        for ((pkg, label) in listInstalledUserPackages()) {
            installed.putIfAbsent(pkg, label)
        }
        return installed
    }

    private fun BrowserGuardDetector_isBrowser(pkg: String): Boolean {
        return com.example.app.service.accessibility.BrowserGuardDetector.isBrowserOrSearchPackage(pkg)
    }

    fun isInfrastructurePackage(pkg: String): Boolean {
        val lower = pkg.lowercase(Locale.ROOT)
        return lower == "com.android.settings" ||
            lower == "com.android.systemui" ||
            lower.contains("packageinstaller") ||
            lower.contains("permissioncontroller") ||
            lower.contains("launcher") ||
            lower == "com.miui.home" ||
            lower == "com.android.dialer" ||
            lower == "com.google.android.dialer" ||
            lower == "com.android.contacts" ||
            lower == "com.android.phone" ||
            lower == "com.google.android.gms" ||
            lower == "com.google.android.gsf" ||
            lower == "com.android.vending" ||
            lower == "com.miui.securitycenter" ||
            lower == "com.samsung.android.lool" ||
            lower == "com.coloros.safecenter" ||
            lower == "com.oplus.safecenter" ||
            lower == "com.oneplus.security" ||
            lower == "com.vivo.permissionmanager" ||
            lower == "com.iqoo.secure" ||
            lower == "com.huawei.systemmanager" ||
            lower.contains("inputmethod") ||
            lower.contains("gboard")
    }

    fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return "Idle"
        SocialAppCatalog.findByPackage(packageName)?.let { return it.displayName }
        appLabelCache[packageName]?.let { return it }
        val resolved = runCatching {
            val pm = context.packageManager
            val info = pm.getApplicationInfo(packageName, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(packageName.substringAfterLast('.').replaceFirstChar { it.uppercase() })
        appLabelCache[packageName] = resolved
        return resolved
    }

    fun getEffectiveSessionStartMs(nowMs: Long = System.currentTimeMillis()): Long {
        val midnight = startOfDayMillis(nowMs)
        val pairedSessionStart = com.example.app.data.local.AppPreferences(context)
            .getChildUsageSessionStartMs()
        return maxOf(midnight, pairedSessionStart)
    }

    companion object {
        private const val LOOKBACK_WINDOW_MS = 12 * 3_600_000L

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
