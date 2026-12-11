package com.example.app.ui.parent

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.WellbeingScorer
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.components.SevenDayTrendCard
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private data class ReportDate(val key: String, val label: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WellbeingDetailsSheet(
    child: ChildDeviceDashboardState,
    detail: WellbeingDetail,
    globalReels: ReelsUsage,
    perAppReels: List<ReelsUsage>,
    dailyLogs: List<DailyLogPoint>,
    todayDateKey: String,
    onSelect: (WellbeingDetail) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dates = remember(todayDateKey) { recentReportDates(todayDateKey) }
    val appUsage = remember(child.socialAppUsageMs) {
        child.socialAppUsageMs.entries.filter { it.value > 0L }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
    }
    val reportedAppTime = remember(appUsage) { appUsage.sumOf { it.value } }
    val logsByDate = remember(dailyLogs) { dailyLogs.associateBy { it.date } }
    val hasTodayTelemetry = child.lastTelemetryAt > 0L &&
        AppPreferences.todayDateKey(child.lastTelemetryAt) == todayDateKey
    val today = if (hasTodayTelemetry || child.totalScreenTimeMs > 0L || child.dailyReelsCount > 0 || appUsage.isNotEmpty()) {
        DailyLogPoint(todayDateKey, child.dailyReelsCount, child.totalScreenTimeMs, child.wellbeingScore)
    } else {
        logsByDate[todayDateKey]
    }
    val status = when {
        !child.policy.childSetupComplete -> "Awaiting child permissions"
        !child.policy.protectionEnabled -> "Monitoring paused"
        child.lastTelemetryAt > 0L -> "Synced ${Formatters.formatLastSeen(child.lastTelemetryAt)}"
        else -> "Awaiting usage data"
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = SlateCard) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Wellbeing details", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "${child.policy.deviceName} · $status",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = {
                    scope.launch {
                        sheetState.hide()
                        onDismiss()
                    }
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close wellbeing details", tint = TextSecondary)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WellbeingDetail.entries.forEach { section ->
                    FilterChip(selected = detail == section, onClick = { onSelect(section) }, label = { Text(section.label) })
                }
            }

            key(detail) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (detail) {
                        WellbeingDetail.TODAY -> {
                            val yesterday = logsByDate[dates[1].key]
                            item {
                                TodayScreenTimeCard(today, yesterday, dates.first().label)
                            }
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ReportMetric("Reels watched", today?.dailyReelsCount?.toString() ?: "—", Modifier.weight(1f))
                                    ReportMetric("Apps used", if (appUsage.isEmpty()) "—" else appUsage.size.toString(), Modifier.weight(1f))
                                }
                            }
                            if (appUsage.isNotEmpty()) {
                                item {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Most used apps", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                        TextButton(onClick = { onSelect(WellbeingDetail.SCREEN_TIME) }) { Text("See all apps") }
                                    }
                                }
                                items(appUsage.take(3), key = { it.key }) { app ->
                                    AppTimeRow(child, app.key, app.value, reportedAppTime)
                                }
                            }
                        }

                        WellbeingDetail.SCREEN_TIME -> {
                            item {
                                GuardianCard(containerColor = IndigoTintBg) {
                                    Text("App screen time today", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (appUsage.isEmpty()) "—" else Formatters.formatDurationMs(reportedAppTime),
                                        style = MaterialTheme.typography.headlineMedium
                                    )
                                    Text(
                                        "${appUsage.size} apps with reported usage",
                                        style = MaterialTheme.typography.bodySmall, color = TextSecondary
                                    )
                                }
                            }
                            if (appUsage.isEmpty()) {
                                item { EmptyReportMessage("No app usage has synced for today.") }
                            } else {
                                item {
                                    Text("Share of reported app time", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                                }
                                items(appUsage, key = { it.key }) { app ->
                                    AppTimeRow(child, app.key, app.value, reportedAppTime)
                                }
                            }
                        }

                        WellbeingDetail.REELS -> {
                            item { ReelsUsageRow(globalReels.copy(count = today?.dailyReelsCount ?: globalReels.count), today != null) }
                            item { Text("Reels by app", style = MaterialTheme.typography.titleMedium) }
                            if (perAppReels.isEmpty()) {
                                item { EmptyReportMessage("No app-level Reels activity or limits to show.") }
                            } else {
                                items(perAppReels, key = { it.packageName.orEmpty() }) { usage ->
                                    ReelsUsageRow(usage, today != null || usage.count > 0)
                                }
                            }
                        }

                        WellbeingDetail.HISTORY -> {
                            val days = dates.associate { date ->
                                date.key to if (date.key == todayDateKey) today else logsByDate[date.key]
                            }
                            val recorded = days.values.filterNotNull()
                            if (recorded.isNotEmpty()) {
                                item {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ReportMetric("Avg. screen time", Formatters.formatDurationMs(
                                            recorded.sumOf { it.totalScreenTimeMs } / recorded.size
                                        ), Modifier.weight(1f))
                                        ReportMetric("Total Reels", recorded.sumOf { it.dailyReelsCount }.toString(), Modifier.weight(1f))
                                    }
                                }
                                item {
                                    Text(
                                        "Based on ${recorded.size} of 7 recorded days",
                                        style = MaterialTheme.typography.bodySmall, color = TextSecondary
                                    )
                                }
                                item {
                                    SevenDayTrendCard(
                                        logs = recorded,
                                        reelsLimit = 0,
                                        todayReelsFallback = 0,
                                        todayScreenTimeFallback = 0L,
                                        todayDateKey = todayDateKey,
                                        dateKeys = dates.asReversed().map { it.key }
                                    )
                                }
                            }
                            item { Text("Day-by-day history", style = MaterialTheme.typography.titleMedium) }
                            items(dates, key = { it.key }) { date ->
                                HistoryDayRow(if (date.key == todayDateKey) "Today · ${date.label}" else date.label, days[date.key])
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayScreenTimeCard(today: DailyLogPoint?, yesterday: DailyLogPoint?, label: String) {
    GuardianCard(containerColor = IndigoTintBg) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = ElectricIndigo)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    today?.let { Formatters.formatDurationMs(it.totalScreenTimeMs) } ?: "—",
                    style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum")
                )
                Text("Total screen time", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            if (today != null) {
                Column(
                    Modifier.padding(start = 8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text("${today.wellbeingScore}/100", style = MaterialTheme.typography.titleMedium, color = scoreColor(today.wellbeingScore))
                    Text(WellbeingScorer.statusLabel(today.wellbeingScore), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
        }
        if (today != null && yesterday != null) {
            val deltaMs = today.totalScreenTimeMs - yesterday.totalScreenTimeMs
            val comparison = when {
                deltaMs == 0L -> "Same screen time as yesterday"
                deltaMs > 0L -> "${Formatters.formatDurationMs(deltaMs)} more than yesterday"
                else -> "${Formatters.formatDurationMs(-deltaMs)} less than yesterday"
            }
            Text(
                comparison,
                modifier = Modifier.padding(top = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = TextSecondary
            )
        }
    }
}

@Composable
private fun ReportMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.medium, color = SlateCardElevated) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Text(value, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
        }
    }
}

@Composable
private fun AppTimeRow(child: ChildDeviceDashboardState, pkg: String, duration: Long, total: Long) {
    val share = (duration.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 1f)
    val percent = (share * 100f).roundToInt()
    Surface(shape = MaterialTheme.shapes.medium, color = SlateCardElevated) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ManagedAppIcon(pkg, size = 34.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    wellbeingAppLabel(child, pkg), style = MaterialTheme.typography.titleSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                UsageProgress(share, ElectricIndigo)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(Formatters.formatDurationMs(duration), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                Text(if (percent == 0) "<1%" else "$percent%", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun ReelsUsageRow(usage: ReelsUsage, hasActivityData: Boolean) {
    val countLabel = when {
        !hasActivityData -> "Awaiting activity"
        usage.limit == null -> "${usage.count} watched"
        else -> "${usage.count} / ${usage.limit} watched"
    }
    val limitLabel = when {
        usage.limit == null -> if (usage.packageName == null) "No daily limit" else "No app limit"
        !hasActivityData -> "${usage.limit} Reels limit"
        usage.count >= usage.limit -> "Limit reached"
        else -> "${usage.limit - usage.count} left"
    }
    Surface(shape = MaterialTheme.shapes.medium, color = SlateCardElevated) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (usage.packageName != null) {
                    ManagedAppIcon(usage.packageName, size = 34.dp)
                } else {
                    Icon(Icons.Rounded.PlayCircleOutline, null, Modifier.size(28.dp), tint = ElectricIndigo)
                }
                Column(Modifier.weight(1f)) {
                    Text(usage.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(countLabel, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Text(limitLabel, style = MaterialTheme.typography.labelSmall, color = if (usage.progress >= 1f) CrimsonAlert else TextSecondary)
            }
            if (usage.limit != null && hasActivityData) UsageProgress(usage.progress, usage.color)
        }
    }
}

@Composable
private fun UsageProgress(progress: Float, color: Color) {
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
        color = color,
        trackColor = SlateBorder,
        gapSize = 0.dp,
        drawStopIndicator = {}
    )
}

@Composable
private fun HistoryDayRow(dateLabel: String, point: DailyLogPoint?) {
    Surface(shape = MaterialTheme.shapes.medium, color = SlateCardElevated) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(dateLabel, style = MaterialTheme.typography.titleSmall)
                Text(
                    point?.let { "${Formatters.formatDurationMs(it.totalScreenTimeMs)} · ${it.dailyReelsCount} Reels" }
                        ?: "No recorded data",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary
                )
            }
            if (point != null) {
                Text("Score ${point.wellbeingScore}", style = MaterialTheme.typography.labelMedium, color = scoreColor(point.wellbeingScore))
            }
        }
    }
}

@Composable
private fun EmptyReportMessage(text: String) {
    GuardianCard { Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary) }
}

private fun scoreColor(score: Int) = when {
    score >= 80 -> EmeraldText
    score >= 55 -> AmberWarn
    else -> CrimsonAlert
}

private fun recentReportDates(todayDateKey: String): List<ReportDate> {
    val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val labelFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    val date = Calendar.getInstance().apply { keyFormat.parse(todayDateKey)?.let { time = it } }
    return List(7) {
        val value = date.time
        ReportDate(keyFormat.format(value), labelFormat.format(value)).also { date.add(Calendar.DATE, -1) }
    }
}

