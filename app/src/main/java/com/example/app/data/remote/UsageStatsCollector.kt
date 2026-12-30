package com.example.app.data.remote

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import androidx.core.graphics.drawable.toBitmap
import java.io.ByteArrayOutputStream
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Process
import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.InstalledAppInventory
import com.example.app.domain.model.MiniWindowTime
import com.example.app.domain.model.UsageDayAggregator
import com.example.app.domain.model.UsageDayDetail
import com.example.app.domain.model.UsageSignal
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
    val packageUsageMs: Map<String, Long> = emptyMap(),
    /** Apps on the screen now: the front one, others beside it, and videos in a mini window. */
    val onScreenPackages: Set<String> = emptySet(),
    /** Packages currently active specifically inside User 0 UsageStatsManager (excludes Dual App clones). */
    val u0ActivePackages: Set<String> = emptySet(),
    val rawU0PackageUsageMs: Map<String, Long> = emptyMap()
)

class UsageStatsCollector(private val context: Context) {

    private val appLabelCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val appGameCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val miniWindowScreens = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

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

        val miniWindows = MiniWindowTime(::canShrinkToMiniWindow)
        fun countMiniWindow(pkg: String, span: LongRange) {
            val from = maxOf(span.first, startOfDayMs)
            if (span.last > from) perPackageMs[pkg] = (perPackageMs[pkg] ?: 0L) + (span.last - from)
        }

        fun closeAllSessions(endTs: Long) {
            miniWindows.finish(endTs).forEach { (pkg, span) -> countMiniWindow(pkg, span) }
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
                    miniWindows.onResumed(pkg, ts)?.let { countMiniWindow(pkg, it) }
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
                    val stopped = event.eventType == UsageEvents.Event.ACTIVITY_STOPPED
                    if (stopped) miniWindows.onStopped(pkg, activityKey, ts)?.let { countMiniWindow(pkg, it) }
                    val wasOpen = activeStarts.containsKey(pkg)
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
                        if (wasOpen && !stopped) miniWindows.onPaused(pkg, activityKey, ts)
                    }
                }
            }
        }
        val openMiniWindows = miniWindows.finish(nowMs)
        openMiniWindows.forEach { (pkg, span) -> countMiniWindow(pkg, span) }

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

        val rawU0Canonical = LinkedHashMap<String, Long>(canonicalUsage)
        val u0Active = (activeStarts.keys + openMiniWindows.keys)
            .mapTo(HashSet()) { SocialAppCatalog.canonicalPackageFor(it) }

        val dualUsage = com.example.app.data.local.AppPreferences(context)
            .getDualAppUsageMs(com.example.app.data.local.AppPreferences.todayDateKey(nowMs))
        for ((canonicalPkg, dualMs) in dualUsage) {
            if (dualMs <= 0L) continue
            totalMs += dualMs
            canonicalUsage[canonicalPkg] = (canonicalUsage[canonicalPkg] ?: 0L) + dualMs
            when (SocialAppCatalog.findByPackage(canonicalPkg)) {
                SocialApp.FACEBOOK -> facebookMs += dualMs
                SocialApp.INSTAGRAM -> instagramMs += dualMs
                SocialApp.YOUTUBE -> youtubeMs += dualMs
                SocialApp.TIKTOK -> tiktokMs += dualMs
                else -> Unit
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
            packageUsageMs = canonicalUsage,
            onScreenPackages = u0Active,
            u0ActivePackages = u0Active,
            rawU0PackageUsageMs = rawU0Canonical
        )
    }

    private fun canShrinkToMiniWindow(pkg: String, screen: String): Boolean {
        // Older versions never report that a screen has stopped.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || screen.isBlank()) return false
        return miniWindowScreens.getOrPut("$pkg/$screen") {
            runCatching {
                val info = context.packageManager.getActivityInfo(ComponentName(pkg, screen), 0)
                info.flags and FLAG_SUPPORTS_PICTURE_IN_PICTURE != 0
            }.getOrDefault(false)
        }
    }

    /** App-by-app detail for the local day starting at [dayStartMs], or null when Android has none. */
    fun collectDayDetail(dayStartMs: Long, nowMs: Long = System.currentTimeMillis()): UsageDayDetail? {
        if (!hasUsageAccessPermission()) return null
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val nextDayMs = Calendar.getInstance().apply {
            timeInMillis = dayStartMs
            add(Calendar.DATE, 1)
        }.timeInMillis
        val endMs = minOf(nextDayMs, nowMs)
        val sessionStartMs = com.example.app.data.local.AppPreferences(context).getChildUsageSessionStartMs()
        val countFromMs = maxOf(dayStartMs, sessionStartMs)
        if (countFromMs >= endMs) return null
        val events = runCatching {
            manager.queryEvents((dayStartMs - LOOKBACK_WINDOW_MS).coerceAtLeast(0L), endMs)
        }.getOrNull() ?: return null
        val day = UsageDayAggregator(dayStartMs, countFromMs, endMs, ::canShrinkToMiniWindow) { pkg ->
            if (pkg == context.packageName || isInfrastructurePackage(pkg)) null
            else SocialAppCatalog.canonicalPackageFor(pkg)
        }
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val signal = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageSignal.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED -> UsageSignal.PAUSED
                UsageEvents.Event.ACTIVITY_STOPPED -> UsageSignal.STOPPED
                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.KEYGUARD_SHOWN,
                UsageEvents.Event.DEVICE_SHUTDOWN -> UsageSignal.SCREEN_OFF
                UsageEvents.Event.KEYGUARD_HIDDEN -> UsageSignal.UNLOCKED
                else -> continue
            }
            day.add(signal, event.timeStamp, event.packageName.orEmpty(), event.className.orEmpty())
        }
        return day.finish()
    }

    fun listInstalledUserPackages(): List<Pair<String, String>> {
        val resolved = runCatching { launcherActivities() }.getOrDefault(emptyList())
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

    @Suppress("DEPRECATION")
    fun readInstalledAppInventory(forLocalDisplay: Boolean = false): InstalledAppInventory {
        val apps = LinkedHashMap<String, String>()
        val games = LinkedHashSet<String>()
        val social = LinkedHashSet<String>()
        val icons = LinkedHashMap<String, String>()
        val pm = context.packageManager
        val vpnApps = pm.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
            .mapNotNullTo(hashSetOf()) { it.serviceInfo?.packageName }
        val videoTargets = pm.queryIntentActivities(Intent(Intent.ACTION_SEND).setType("video/*"), 0)
            .mapNotNullTo(hashSetOf()) { it.activityInfo?.packageName }
        val entries = launcherActivities()
        val presentRawPackages = entries.mapNotNullTo(hashSetOf()) { it.activityInfo?.packageName }
        val prioritized = entries.sortedWith(
            compareBy<android.content.pm.ResolveInfo>(
                { info ->
                    val appInfo = info.activityInfo?.applicationInfo
                    val isPureSystem = appInfo != null &&
                        (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    if (isPureSystem) 1 else 0
                },
                { info ->
                    val pkg = info.activityInfo?.packageName.orEmpty()
                    val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                    if (pkg == canonical) 0 else 1
                }
            )
        )
        var iconBudget = 480_000
        for (entry in prioritized) {
            val info = entry.activityInfo?.applicationInfo ?: continue
            val pkg = info.packageName
            if (pkg == context.packageName || !info.enabled || isInfrastructurePackage(pkg)) continue
            val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
            val label = apps.getOrPut(canonical) {
                SocialAppCatalog.findByPackage(pkg)?.displayName
                    ?: runCatching { info.loadLabel(pm).toString() }.getOrDefault(pkg)
            }
            appLabelCache[pkg] = label
            val isGame = isGame(info)
            appGameCache[pkg] = isGame
            val isPureSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            val category = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) info.category else null
            if (isGame) {
                games.add(canonical)
            } else if (pkg !in vpnApps && SocialAppCatalog.belongsInSocialList(
                    canonical, label,
                    socialCategory = category == ApplicationInfo.CATEGORY_SOCIAL,
                    sharesVideo = category == ApplicationInfo.CATEGORY_VIDEO && pkg in videoTargets,
                    videoCategory = !isPureSystem && category == ApplicationInfo.CATEGORY_VIDEO,
                    excludedCategory = isExcludedSocialCategory(category)
                )
            ) {
                social.add(canonical)
            }
            // Local screens load visible icons lazily. Only pre-encode an alias icon when its
            // canonical package is not installed locally (e.g. Instagram Lite without Instagram).
            val shouldEncodeIcon = if (forLocalDisplay) {
                pkg != canonical && canonical !in presentRawPackages
            } else {
                true
            }
            if (shouldEncodeIcon && canonical !in icons && iconBudget > 0) {
                val icon = encodeLauncherIcon(entry)
                if (icon != null && icon.length <= iconBudget) {
                    icons[canonical] = icon
                    iconBudget -= icon.length
                }
            }
        }
        return InstalledAppInventory(apps, games, icons, social - games)
    }

    private fun isExcludedSocialCategory(category: Int?): Boolean {
        if (category == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return category == ApplicationInfo.CATEGORY_AUDIO ||
            category == ApplicationInfo.CATEGORY_IMAGE ||
            category == ApplicationInfo.CATEGORY_NEWS ||
            category == ApplicationInfo.CATEGORY_MAPS ||
            category == ApplicationInfo.CATEGORY_PRODUCTIVITY ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                category == ApplicationInfo.CATEGORY_ACCESSIBILITY)
    }

    @Suppress("DEPRECATION")
    private fun encodeLauncherIcon(entry: android.content.pm.ResolveInfo): String? = runCatching {
        val icon = entry.loadIcon(context.packageManager).toBitmap(48, 48)
        val bytes = ByteArrayOutputStream()
        if (icon.compress(Bitmap.CompressFormat.WEBP, 82, bytes)) {
            Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP).takeIf { it.length <= 8_000 }
        } else null
    }.getOrNull()

    fun isInstalledGame(packageName: String): Boolean = appGameCache.computeIfAbsent(packageName) {
        runCatching { isGame(context.packageManager.getApplicationInfo(it, 0)) }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun isGame(info: ApplicationInfo): Boolean =
        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && info.category == ApplicationInfo.CATEGORY_GAME) ||
            (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0 || SocialAppCatalog.isKnownGamePackage(info.packageName)

    private fun launcherActivities(): List<android.content.pm.ResolveInfo> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, 0)
        }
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

        /** ActivityInfo keeps this one to itself. */
        private const val FLAG_SUPPORTS_PICTURE_IN_PICTURE = 0x400000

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
