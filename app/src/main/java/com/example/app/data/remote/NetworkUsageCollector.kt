package com.example.app.data.remote

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Process
import android.os.RemoteException
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.SocialAppCatalog

class NetworkUsageCollector(
    private val context: Context,
    private val usageStatsCollector: UsageStatsCollector
) {

    @Suppress("DEPRECATION")
    fun collectTodayNetworkUsage(nowMs: Long = System.currentTimeMillis()): List<AppNetworkStats> {
        if (!usageStatsCollector.hasUsageAccessPermission()) {
            return defaultSocialPlaceholders()
        }

        val networkStatsManager =
            context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
                ?: return defaultSocialPlaceholders()

        val startOfDayMs = UsageStatsCollector.startOfDayMillis(nowMs)
        val prefs = com.example.app.data.local.AppPreferences(context)
        val baselineByPkg = prefs.getChildNetworkBaseline(
            com.example.app.data.local.AppPreferences.todayDateKey(nowMs)
        )
        val wifiBytesByUid = queryBytesByUid(
            manager = networkStatsManager,
            networkType = ConnectivityManager.TYPE_WIFI,
            startMs = startOfDayMs,
            endMs = nowMs
        )
        val mobileBytesByUid = queryBytesByUid(
            manager = networkStatsManager,
            networkType = ConnectivityManager.TYPE_MOBILE,
            startMs = startOfDayMs,
            endMs = nowMs
        )

        val pm = context.packageManager
        val mergedByPackage = LinkedHashMap<String, MutableUsage>()

        val allUids = wifiBytesByUid.keys + mobileBytesByUid.keys
        for (uid in allUids) {
            if (uid < Process.FIRST_APPLICATION_UID) continue
            val pkgs = pm.getPackagesForUid(uid) ?: continue
            val chosenPkg = pickRepresentativePackage(pm, pkgs) ?: continue
            if (chosenPkg == context.packageName) continue
            if (usageStatsCollector.isInfrastructurePackage(chosenPkg)) continue

            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(chosenPkg)
            val label = usageStatsCollector.resolveAppLabel(canonicalPkg)
            val isMonitored = SocialAppCatalog.isRelevantMonitoredApp(canonicalPkg, label)
            val wifi = wifiBytesByUid[uid] ?: 0L
            val mobile = mobileBytesByUid[uid] ?: 0L
            if (!isMonitored && (wifi + mobile) < 51_200L) continue
            if (wifi == 0L && mobile == 0L && !isMonitored) continue

            val entry = mergedByPackage.getOrPut(canonicalPkg) {
                MutableUsage(
                    packageName = canonicalPkg,
                    appName = label,
                    isSocial = isMonitored
                )
            }
            entry.wifiBytes += wifi
            entry.mobileBytes += mobile
        }

        // Only add catalog & user monitored apps that are ACTUALLY installed on this child device
        for (socialApp in SocialAppCatalog.entriesList) {
            if (usageStatsCollector.isPackageInstalledOnDevice(socialApp.primaryPackage)) {
                mergedByPackage.putIfAbsent(
                    socialApp.primaryPackage,
                    MutableUsage(
                        packageName = socialApp.primaryPackage,
                        appName = socialApp.displayName,
                        isSocial = true
                    )
                )
            }
        }

        for ((installedPkg, installedLabel) in usageStatsCollector.listInstalledUserPackages()) {
            mergedByPackage.putIfAbsent(
                installedPkg,
                MutableUsage(
                    packageName = installedPkg,
                    appName = installedLabel,
                    isSocial = SocialAppCatalog.isRelevantMonitoredApp(installedPkg, installedLabel)
                )
            )
        }

        return mergedByPackage.values
            .map {
                val basePair = baselineByPkg[it.packageName]
                val adjustedWifi = (it.wifiBytes - (basePair?.first ?: 0L)).coerceAtLeast(0L)
                val adjustedMobile = (it.mobileBytes - (basePair?.second ?: 0L)).coerceAtLeast(0L)
                AppNetworkStats(
                    packageName = it.packageName,
                    appName = it.appName,
                    wifiBytes = adjustedWifi,
                    mobileBytes = adjustedMobile,
                    isSocialApp = it.isSocial
                )
            }
            .sortedWith(
                compareByDescending<AppNetworkStats> { it.totalBytes > 0L }
                    .thenByDescending { it.isSocialApp }
                    .thenByDescending { it.totalBytes }
                    .thenBy { it.appName }
            )
            .take(80)
    }

    @Suppress("DEPRECATION")
    fun captureBaselineNow(nowMs: Long = System.currentTimeMillis()): Map<String, Pair<Long, Long>> {
        if (!usageStatsCollector.hasUsageAccessPermission()) return emptyMap()
        val networkStatsManager =
            context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
                ?: return emptyMap()
        val startOfDayMs = UsageStatsCollector.startOfDayMillis(nowMs)
        val wifiByUid = queryBytesByUid(networkStatsManager, ConnectivityManager.TYPE_WIFI, startOfDayMs, nowMs)
        val mobileByUid = queryBytesByUid(networkStatsManager, ConnectivityManager.TYPE_MOBILE, startOfDayMs, nowMs)
        val pm = context.packageManager
        val result = HashMap<String, Pair<Long, Long>>()
        for (uid in (wifiByUid.keys + mobileByUid.keys)) {
            if (uid < Process.FIRST_APPLICATION_UID) continue
            val pkgs = pm.getPackagesForUid(uid) ?: continue
            val chosenPkg = pickRepresentativePackage(pm, pkgs) ?: continue
            if (chosenPkg == context.packageName || usageStatsCollector.isInfrastructurePackage(chosenPkg)) continue
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(chosenPkg)
            val prev = result[canonicalPkg] ?: (0L to 0L)
            result[canonicalPkg] = (prev.first + (wifiByUid[uid] ?: 0L)) to (prev.second + (mobileByUid[uid] ?: 0L))
        }
        return result
    }

    private fun queryBytesByUid(
        manager: NetworkStatsManager,
        networkType: Int,
        startMs: Long,
        endMs: Long
    ): Map<Int, Long> {
        val result = HashMap<Int, Long>()
        var stats: NetworkStats? = null
        try {
            stats = manager.querySummary(networkType, null, startMs, endMs)
            if (stats != null) {
                val bucket = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(bucket)
                    val total = (bucket.rxBytes + bucket.txBytes).coerceAtLeast(0L)
                    if (total > 0L) {
                        result[bucket.uid] = (result[bucket.uid] ?: 0L) + total
                    }
                }
            }
        } catch (_: SecurityException) {
            // Ignored when permission or subscriber ID restriction blocks mobile stats on older APIs
        } catch (_: RemoteException) {
            // Ignored if system service momentarily unavailable
        } finally {
            runCatching { stats?.close() }
        }
        return result
    }

    private fun pickRepresentativePackage(pm: PackageManager, packages: Array<String>): String? {
        for (pkg in packages) {
            if (SocialAppCatalog.isSocialPackage(pkg)) return pkg
        }
        for (pkg in packages) {
            val isLaunchable = pm.getLaunchIntentForPackage(pkg) != null
            if (isLaunchable) return pkg
        }
        for (pkg in packages) {
            val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) == 0) return pkg
        }
        return packages.firstOrNull()
    }

    private fun defaultSocialPlaceholders(): List<AppNetworkStats> {
        val merged = LinkedHashMap<String, AppNetworkStats>()
        for (app in SocialAppCatalog.entriesList) {
            if (usageStatsCollector.isPackageInstalledOnDevice(app.primaryPackage)) {
                merged[app.primaryPackage] = AppNetworkStats(
                    packageName = app.primaryPackage,
                    appName = app.displayName,
                    wifiBytes = 0L,
                    mobileBytes = 0L,
                    isSocialApp = true
                )
            }
        }
        for ((pkg, label) in usageStatsCollector.listInstalledUserPackages()) {
            merged.putIfAbsent(
                pkg,
                AppNetworkStats(
                    packageName = pkg,
                    appName = label,
                    wifiBytes = 0L,
                    mobileBytes = 0L,
                    isSocialApp = SocialAppCatalog.isRelevantMonitoredApp(pkg, label)
                )
            )
        }
        return merged.values.take(60)
    }

    private data class MutableUsage(
        val packageName: String,
        val appName: String,
        val isSocial: Boolean,
        var wifiBytes: Long = 0L,
        var mobileBytes: Long = 0L
    )
}
