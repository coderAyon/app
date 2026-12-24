package com.example.app.ui.parent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.UsageDayDetail
import com.example.app.ui.components.CircularGauge
import com.example.app.ui.components.Formatters
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoBright

internal enum class WellbeingDetail(val label: String) {
    SCREEN_TIME("Screen time"),
    REELS("Reels")
}

internal data class ReelsUsage(val label: String, val count: Int, val limit: Int?, val packageName: String? = null) {
    val progress: Float get() = limit?.let { (count.toFloat() / it).coerceIn(0f, 1f) } ?: 0f
    val color: Color get() = when {
        progress >= 1f -> CrimsonAlert
        progress >= 0.75f -> AmberWarn
        else -> ElectricIndigo
    }
}

internal fun selectOverviewReelsSummary(
    globalReels: ReelsUsage,
    perAppReels: List<ReelsUsage>
): ReelsUsage {
    if (globalReels.limit != null) return globalReels
    return perAppReels.firstOrNull { it.limit != null } ?: globalReels
}

@Composable
internal fun WellbeingSummary(
    child: ChildDeviceDashboardState,
    dailyLogs: List<DailyLogPoint>,
    todayDateKey: String,
    openDetail: WellbeingDetail?,
    loadDayUsage: (suspend (dayStartMs: Long) -> UsageDayDetail?)? = null,
    onOpenDetailChange: (WellbeingDetail?) -> Unit
) {
    val policy = child.policy
    val globalReels = ReelsUsage(
        label = "Daily Reels",
        count = child.dailyReelsCount,
        limit = policy.reelsLimit.takeIf { policy.hasGlobalReelsLimit() }
    )
    val perAppReels = remember(policy.perAppReelsLimits, child.perAppReelsCount, child.installedApps) {
        val caps = policy.perAppReelsLimits.mapKeys { SocialAppCatalog.canonicalPackageFor(it.key) }
        val counts = buildMap {
            child.perAppReelsCount.forEach { (pkg, count) ->
                if (count > 0) {
                    val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                    put(canonical, maxOf(this[canonical] ?: 0, count))
                }
            }
        }
        (caps.keys + counts.keys).map { pkg ->
            ReelsUsage(
                label = wellbeingAppLabel(child, pkg),
                count = counts[pkg] ?: 0,
                limit = caps[pkg]?.coerceAtLeast(1),
                packageName = pkg
            )
        }.sortedWith(
            compareByDescending<ReelsUsage> { it.limit != null }
                .thenByDescending { it.count.toFloat() / (it.limit ?: 1) }
                .thenByDescending { it.count }
                .thenBy { it.label }
        )
    }
    val reels = selectOverviewReelsSummary(globalReels = globalReels, perAppReels = perAppReels)
    val timeScale = when {
        child.totalScreenTimeMs <= 3_600_000L -> 3_600_000f
        child.totalScreenTimeMs <= 7_200_000L -> 7_200_000f
        else -> 14_400_000f
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp)
    ) {
        val dialSize = ((maxWidth - 16.dp) / 2).coerceAtMost(134.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularGauge(
                progress = reels.progress,
                primaryValue = reels.count.toString(),
                secondaryValue = reels.limit?.let { "/ $it Reels" } ?: "No limit",
                title = reels.label,
                accentStart = IndigoBright,
                accentEnd = ElectricIndigo,
                size = dialSize,
                strokeWidth = 10.dp,
                replayTrigger = policy.childDeviceId,
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button, onClickLabel = "Open Reels details") {
                        onOpenDetailChange(WellbeingDetail.REELS)
                    }
                    .padding(vertical = 4.dp)
            )
            CircularGauge(
                progress = child.totalScreenTimeMs / timeScale,
                primaryValue = Formatters.formatDurationMs(child.totalScreenTimeMs),
                secondaryValue = "Today total",
                title = "Screen Time",
                accentStart = IndigoBright,
                accentEnd = ElectricIndigo,
                size = dialSize,
                strokeWidth = 10.dp,
                replayTrigger = policy.childDeviceId,
                modifier = Modifier
                    .weight(1f)
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button, onClickLabel = "Open screen time details") {
                        onOpenDetailChange(WellbeingDetail.SCREEN_TIME)
                    }
                    .padding(vertical = 4.dp)
            )
        }
    }

    openDetail?.let { detail ->
        WellbeingDetailsSheet(
            child = child,
            detail = detail,
            globalReels = globalReels,
            perAppReels = perAppReels,
            dailyLogs = dailyLogs,
            todayDateKey = todayDateKey,
            loadDayUsage = loadDayUsage,
            onSelect = { onOpenDetailChange(it) },
            onDismiss = { onOpenDetailChange(null) }
        )
    }
}

internal fun wellbeingAppLabel(child: ChildDeviceDashboardState, packageName: String): String =
    child.installedApps[packageName]
        ?: SocialAppCatalog.findByPackage(packageName)?.displayName
        ?: packageName.substringAfterLast('.').replaceFirstChar { it.titlecase() }

