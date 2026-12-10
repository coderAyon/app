package com.example.app.ui.parent

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.WellbeingScorer
import com.example.app.ui.components.CircularGauge
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private val usageColors = listOf(ElectricIndigo, EmeraldSafe, Color(0xFFF59E0B))

internal enum class WellbeingDetail(val label: String) {
    SCREEN_TIME("Screen Time"),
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

@Composable
internal fun WellbeingSummary(
    child: ChildDeviceDashboardState,
    openDetail: WellbeingDetail?,
    onOpenDetailChange: (WellbeingDetail?) -> Unit
) {
    val policy = child.policy
    val globalReels = ReelsUsage(
        label = "Daily Reels",
        count = child.dailyReelsCount,
        limit = policy.reelsLimit.takeIf { policy.hasGlobalReelsLimit() }
    )
    val perAppReels = remember(policy.perAppReelsLimits, child.perAppReelsCount, child.installedApps) {
        policy.perAppReelsLimits.map { (pkg, cap) ->
            val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
            ReelsUsage(
                label = appLabel(child, canonical),
                count = child.perAppReelsCount[canonical] ?: child.perAppReelsCount[pkg] ?: 0,
                limit = cap.coerceAtLeast(1),
                packageName = canonical
            )
        }.sortedWith(
            compareByDescending<ReelsUsage> { it.count.toFloat() / (it.limit ?: 1) }
                .thenByDescending { it.count }
                .thenBy { it.label }
        )
    }
    val reels = perAppReels.firstOrNull() ?: globalReels
    val timeScale = when {
        child.totalScreenTimeMs <= 3_600_000L -> 3_600_000f
        child.totalScreenTimeMs <= 7_200_000L -> 7_200_000f
        else -> 14_400_000f
    }
    val scoreColor = when {
        child.wellbeingScore >= 80 -> EmeraldText
        child.wellbeingScore >= 55 -> AmberWarn
        else -> CrimsonAlert
    }

    // Airy side-by-side circular gauges without heavy dark outer frame, matching reference Overview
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
                title = WellbeingDetail.SCREEN_TIME.label,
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
            scoreColor = scoreColor,
            onSelect = { onOpenDetailChange(it) },
            onDismiss = { onOpenDetailChange(null) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WellbeingDetailsSheet(
    child: ChildDeviceDashboardState,
    detail: WellbeingDetail,
    globalReels: ReelsUsage,
    perAppReels: List<ReelsUsage>,
    scoreColor: Color,
    onSelect: (WellbeingDetail) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wellbeing details", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                IconButton(onClick = {
                    sheetScope.launch {
                        sheetState.hide()
                        onDismiss()
                    }
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close wellbeing details", tint = TextSecondary)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WellbeingDetail.entries.forEach { page ->
                    FilterChip(selected = page == detail, onClick = { onSelect(page) }, label = { Text(page.label) })
                }
            }
            key(detail) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (detail) {
                        WellbeingDetail.SCREEN_TIME -> ScreenTimeDetails(child, scoreColor)
                        WellbeingDetail.REELS -> {
                            ReelsUsageRow(globalReels)
                            if (perAppReels.isNotEmpty()) {
                                Text("App limits", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                perAppReels.forEach { ReelsUsageRow(it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScreenTimeDetails(child: ChildDeviceDashboardState, scoreColor: Color) {
    val topApps = remember(child.socialAppUsageMs) {
        child.socialAppUsageMs.entries
            .filter { it.value > 0 }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .take(3)
    }
    val policy = child.policy
    Surface(
        shape = MaterialTheme.shapes.large,
        color = SlateCardElevated,
        border = androidx.compose.foundation.BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(IndigoTintBg, SlateCardElevated)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        Formatters.formatDurationMs(child.totalScreenTimeMs),
                        style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                        color = TextPrimary
                    )
                    Text("Total screen time today", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                if (policy.isEffectiveProtectionOn() && child.lastTelemetryAt > 0L) {
                    Text(
                        text = "${child.wellbeingScore} · ${WellbeingScorer.statusLabel(child.wellbeingScore)}",
                        modifier = Modifier.clip(CircleShape)
                            .background(if (child.wellbeingScore >= 80) EmeraldBg else scoreColor.copy(alpha = 0.14f))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = scoreColor
                    )
                }
            }
            if (topApps.isNotEmpty()) {
                val total = maxOf(child.totalScreenTimeMs, topApps.sumOf { it.value }, 1L).toFloat()
                Canvas(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)) {
                    drawRect(SlateBorder.copy(alpha = 0.5f))
                    var left = 0f
                    topApps.forEachIndexed { index, app ->
                        val width = size.width * (app.value / total)
                        drawRect(usageColors[index], Offset(left, 0f), Size(width, size.height))
                        left += width
                    }
                }
                topApps.forEachIndexed { index, app ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(usageColors[index]))
                        ManagedAppIcon(app.key, size = 27.dp)
                        Text(
                            appLabel(child, app.key), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            Formatters.formatDurationMs(app.value),
                            style = MaterialTheme.typography.labelMedium, color = TextSecondary
                        )
                    }
                }
            }
            Text(
                text = when {
                    !policy.childSetupComplete -> "Awaiting child permissions"
                    !policy.protectionEnabled -> "Monitoring paused"
                    child.lastTelemetryAt > 0L -> "Synced ${Formatters.formatLastSeen(child.lastTelemetryAt)}"
                    else -> "Awaiting usage data"
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun ReelsUsageRow(usage: ReelsUsage) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = SlateCardElevated,
        border = androidx.compose.foundation.BorderStroke(1.dp, SlateBorder)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (usage.packageName != null) {
                    ManagedAppIcon(usage.packageName, size = 30.dp)
                } else {
                    Icon(Icons.Rounded.PlayCircleOutline, null, Modifier.size(26.dp), tint = usage.color)
                }
                Column(Modifier.weight(1f)) {
                    Text(usage.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (usage.limit != null) "${usage.count} / ${usage.limit} watched"
                        else "${usage.count} watched · No daily limit",
                        style = MaterialTheme.typography.bodySmall, color = TextSecondary
                    )
                }
            }
            if (usage.limit != null) {
                LinearProgressIndicator(
                    progress = { usage.progress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                    color = usage.color,
                    trackColor = usage.color.copy(alpha = 0.14f)
                )
            }
        }
    }
}

private fun appLabel(child: ChildDeviceDashboardState, packageName: String): String =
    child.installedApps[packageName]
        ?: SocialAppCatalog.findByPackage(packageName)?.displayName
        ?: packageName.substringAfterLast('.').replaceFirstChar { it.titlecase() }

