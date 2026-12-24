package com.example.app.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DailyLogPoint
import com.example.app.domain.model.UsageDayDetail
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private data class ReportDate(val key: String, val startMs: Long, val weekday: String, val label: String)

private class AppUsageRow(val pkg: String, val name: String, val ms: Long, val color: Color)

// Checked for color-blind separation on white; each color is also named in the legend below the bar.
private val segmentColors = listOf(ElectricIndigo, Color(0xFF0FA37F), Color(0xFFE08A00), Color(0xFFD6409F))
private const val COLLAPSED_APP_COUNT = 6

/** Full-screen report: where the day's screen time went, app by app. */
@Composable
internal fun WellbeingDetailsSheet(
    child: ChildDeviceDashboardState,
    detail: WellbeingDetail,
    globalReels: ReelsUsage,
    perAppReels: List<ReelsUsage>,
    dailyLogs: List<DailyLogPoint>,
    todayDateKey: String,
    loadDayUsage: (suspend (dayStartMs: Long) -> UsageDayDetail?)?,
    onSelect: (WellbeingDetail) -> Unit,
    onDismiss: () -> Unit
) {
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { visibility.targetState = false }
    LaunchedEffect(visibility.isIdle, visibility.currentState) {
        if (visibility.isIdle && !visibility.currentState && !visibility.targetState) onDismiss()
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = close)
        AnimatedVisibility(
            visibleState = visibility,
            enter = slideInVertically(tween(280)) { it / 6 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(180)) { it / 8 } + fadeOut(tween(160))
        ) {
            Surface(Modifier.fillMaxSize(), color = MidnightSlate) {
                Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                        ReportHeader(child, detail, onSelect, close)
                        when (detail) {
                            WellbeingDetail.SCREEN_TIME ->
                                ScreenTimeReport(child, dailyLogs, todayDateKey, loadDayUsage)
                            WellbeingDetail.REELS -> ReelsReport(globalReels, perAppReels)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportHeader(
    child: ChildDeviceDashboardState,
    detail: WellbeingDetail,
    onSelect: (WellbeingDetail) -> Unit,
    onClose: () -> Unit
) {
    val status = when {
        !child.policy.childSetupComplete -> "Setup not finished"
        !child.policy.protectionEnabled -> "Monitoring paused"
        else -> null
    }
    Row(Modifier.padding(start = 4.dp, end = 16.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
        }
        Column(Modifier.weight(1f)) {
            Text("Wellbeing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(
                listOfNotNull(child.policy.deviceName, status).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WellbeingDetail.entries.forEach { section ->
            FilterChip(selected = detail == section, onClick = { onSelect(section) }, label = { Text(section.label) })
        }
    }
}

@Composable
private fun ScreenTimeReport(
    child: ChildDeviceDashboardState,
    dailyLogs: List<DailyLogPoint>,
    todayDateKey: String,
    loadDayUsage: (suspend (Long) -> UsageDayDetail?)?
) {
    val dates = remember(todayDateKey) { recentReportDates(todayDateKey) }
    var selectedKey by rememberSaveable(todayDateKey) { mutableStateOf(todayDateKey) }
    val selectedIndex = dates.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val date = dates[selectedIndex]
    val isToday = selectedIndex == 0

    val details = remember(todayDateKey) { mutableStateMapOf<String, UsageDayDetail>() }
    if (loadDayUsage != null) {
        // Today keeps growing, so it is read again whenever the live total moves.
        val liveTotal = if (isToday) child.totalScreenTimeMs else 0L
        LaunchedEffect(date.key, liveTotal) {
            loadDayUsage(date.startMs)?.let { details[date.key] = it }
            val previous = dates.getOrNull(selectedIndex + 1)
            if (previous != null && previous.key !in details) {
                loadDayUsage(previous.startMs)?.let { details[previous.key] = it }
            }
        }
    }

    val logs = remember(dailyLogs) { dailyLogs.associateBy { it.date } }
    fun totalFor(key: String): Long? {
        val fromEvents = details[key]?.totalMs?.takeIf { it > 0L }
        if (fromEvents != null) return fromEvents
        if (key == todayDateKey) return child.totalScreenTimeMs
        return logs[key]?.totalScreenTimeMs
    }

    val detail = details[date.key]?.takeIf { it.totalMs > 0L }
    val previousDetail = dates.getOrNull(selectedIndex + 1)?.let { details[it.key] }?.takeIf { it.totalMs > 0L }
    val appUsage = detail?.appUsageMs ?: if (isToday) child.socialAppUsageMs else emptyMap()
    val rows = remember(appUsage, child.installedApps) {
        appUsage.entries.filter { it.value > 0L }
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .mapIndexed { index, (pkg, ms) ->
                AppUsageRow(pkg, wellbeingAppLabel(child, pkg), ms, segmentColors.getOrElse(index) { TextMuted })
            }
    }
    val total = totalFor(date.key)
    val previousTotal = dates.getOrNull(selectedIndex + 1)?.let { totalFor(it.key) }
    val log = logs[date.key]
    val reels = if (isToday) child.dailyReelsCount else log?.dailyReelsCount
    val score = if (isToday) child.wellbeingScore else log?.wellbeingScore
    var showAll by rememberSaveable(date.key) { mutableStateOf(false) }
    var expandedPackage by rememberSaveable(date.key) { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "total") {
            ReportCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isToday) "Today" else date.label,
                            style = MaterialTheme.typography.labelLarge, color = TextSecondary
                        )
                        Text(
                            total?.let(Formatters::formatDurationMs) ?: "No data",
                            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold, color = TextPrimary
                        )
                    }
                    if (total != null && previousTotal != null) {
                        ChangeLabel(total - previousTotal, if (isToday) "yesterday" else "day before")
                    }
                }
                if (rows.isNotEmpty()) UsageSegments(rows)
            }
        }
        item(key = "week") {
            ReportCard {
                val totals = dates.map { totalFor(it.key) }
                val recorded = totals.filterNotNull().filter { it > 0L }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Last 7 days", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    if (recorded.isNotEmpty()) {
                        Text(
                            "Average ${Formatters.formatDurationMs(recorded.sum() / recorded.size)}",
                            style = MaterialTheme.typography.labelMedium, color = TextSecondary
                        )
                    }
                }
                WeekBars(dates, totals, selectedIndex) { selectedKey = dates[it].key }
            }
        }
        if (detail != null) {
            item(key = "hours") { HourlyCard(date.key, detail.hourlyMs) }
        }
        item(key = "facts") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (detail != null) Fact("Unlocks", detail.unlocks.toString(), TextPrimary, Modifier.weight(1f))
                if (rows.isNotEmpty()) Fact("Apps", rows.size.toString(), TextPrimary, Modifier.weight(1f))
                Fact("Reels", reels?.toString() ?: "—", TextPrimary, Modifier.weight(1f))
                Fact("Score", score?.toString() ?: "—", score?.let(::scoreColor) ?: TextPrimary, Modifier.weight(1f))
            }
        }
        item(key = "apps-title") {
            Column(Modifier.padding(top = 4.dp)) {
                Text("App usage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
                if (rows.isEmpty()) {
                    Text(
                        when {
                            isToday -> "No app has been used yet today."
                            loadDayUsage == null -> "App by app details of a linked phone are available for today only."
                            else -> "App by app details for this day are not available."
                        },
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium, color = TextSecondary
                    )
                }
            }
        }
        items(if (showAll) rows else rows.take(COLLAPSED_APP_COUNT), key = { it.pkg }, contentType = { "app" }) { row ->
            AppUsageCard(
                child = child,
                row = row,
                longestMs = rows.first().ms,
                totalMs = rows.sumOf { it.ms },
                opens = detail?.appOpens?.get(row.pkg),
                previousMs = previousDetail?.let { it.appUsageMs[row.pkg] ?: 0L },
                limitMinutes = if (isToday) child.policy.timeLimitForPackage(row.pkg) else null,
                expanded = expandedPackage == row.pkg,
                onToggle = { expandedPackage = if (expandedPackage == row.pkg) null else row.pkg },
                modifier = Modifier.animateItem()
            )
        }
        if (rows.size > COLLAPSED_APP_COUNT) {
            item(key = "show-all") {
                TextButton(onClick = { showAll = !showAll }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showAll) "Show fewer" else "Show all ${rows.size} apps", color = ElectricIndigo, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ChangeLabel(deltaMs: Long, comparedTo: String) {
    val text = when {
        kotlin.math.abs(deltaMs) < 60_000L -> "Same as\n$comparedTo"
        deltaMs > 0L -> "${Formatters.formatDurationMs(deltaMs)} more\nthan $comparedTo"
        else -> "${Formatters.formatDurationMs(-deltaMs)} less\nthan $comparedTo"
    }
    Text(
        text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End,
        color = when {
            kotlin.math.abs(deltaMs) < 60_000L -> TextSecondary
            deltaMs > 0L -> AmberWarn
            else -> EmeraldText
        }
    )
}

/** One bar for the whole day, split between the top apps and everything else. */
@Composable
private fun UsageSegments(rows: List<AppUsageRow>) {
    val top = rows.take(segmentColors.size)
    val otherMs = rows.drop(segmentColors.size).sumOf { it.ms }
    val parts = top.map { Triple(it.name, it.ms, it.color) } +
        if (otherMs > 0L) listOf(Triple("Other", otherMs, TextMuted)) else emptyList()
    val sum = parts.sumOf { it.second }.coerceAtLeast(1L).toFloat()
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp).height(16.dp).clip(RoundedCornerShape(6.dp)),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        parts.forEach { (_, ms, color) ->
            Box(Modifier.weight((ms / sum).coerceAtLeast(0.01f)).fillMaxHeight().background(color))
        }
    }
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parts.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                pair.forEach { (name, ms, color) ->
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(color))
                        Text(
                            name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(Formatters.formatDurationMs(ms), style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeekBars(dates: List<ReportDate>, totals: List<Long?>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    val longest = totals.maxOf { it ?: 0L }.coerceAtLeast(1L)
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        dates.indices.reversed().forEach { index ->
            val selected = index == selectedIndex
            val value = totals[index]
            Column(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onSelect(index) }
                    .semantics {
                        contentDescription = "${dates[index].label}, ${value?.let(Formatters::formatDurationMs) ?: "no data"}"
                    }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Bar((value ?: 0L) / longest.toFloat(), if (selected) ElectricIndigo else ElectricIndigo.copy(alpha = 0.28f), 96.dp, 18.dp)
                Text(
                    dates[index].weekday, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) ElectricIndigo else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun HourlyCard(dateKey: String, hourlyMs: List<Long>) {
    var pickedHour by remember(dateKey) { mutableStateOf<Int?>(null) }
    val busiest = hourlyMs.indices.maxByOrNull { hourlyMs[it] } ?: 0
    val shown = pickedHour ?: busiest
    val longest = hourlyMs.max().coerceAtLeast(1L)
    ReportCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("By hour", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Text(
                (if (pickedHour == null) "Busiest " else "") +
                    "${hourLabel(shown)}: ${Formatters.formatDurationMs(hourlyMs[shown])}",
                style = MaterialTheme.typography.labelMedium, color = TextSecondary
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            hourlyMs.forEachIndexed { hour, ms ->
                Box(
                    Modifier.weight(1f)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { pickedHour = hour }
                        .semantics { contentDescription = "${hourLabel(hour)}, ${Formatters.formatDurationMs(ms)}" },
                    contentAlignment = Alignment.Center
                ) {
                    Bar(ms / longest.toFloat(), if (hour == shown) ElectricIndigo else ElectricIndigo.copy(alpha = 0.28f), 72.dp, 7.dp)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            listOf(0, 6, 12, 18).forEach {
                Text(hourLabel(it), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, maxHeight: Dp, width: Dp) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(420), label = "usageBar")
    Box(
        Modifier.size(width, maxHeight).drawBehind {
            val radius = CornerRadius(4.dp.toPx())
            val height = maxOf(size.height * animated, 2.dp.toPx())
            drawRoundRect(
                color = if (fraction > 0f) color else SlateBorder,
                topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - height),
                size = Size(size.width, height),
                cornerRadius = radius
            )
        }
    )
}

@Composable
private fun AppUsageCard(
    child: ChildDeviceDashboardState,
    row: AppUsageRow,
    longestMs: Long,
    totalMs: Long,
    opens: Int?,
    previousMs: Long?,
    limitMinutes: Int?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val percent = (row.ms * 100f / totalMs.coerceAtLeast(1L)).roundToInt()
    val shape = RoundedCornerShape(18.dp)
    Surface(modifier.fillMaxWidth(), shape = shape, color = SlateCard, border = BorderStroke(1.dp, SlateBorder)) {
        Column(
            Modifier.clickable(onClickLabel = if (expanded) "Hide details" else "Show details", onClick = onToggle)
                .animateContentSize(tween(200)).padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ManagedAppIcon(row.pkg, size = 40.dp, syncedIcon = child.installedAppIcons[row.pkg])
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            row.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            Formatters.formatDurationMs(row.ms), style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold, color = TextPrimary
                        )
                    }
                    UsageProgress(row.ms / longestMs.coerceAtLeast(1L).toFloat(), row.color)
                    Text(
                        listOfNotNull(
                            if (percent == 0) "Under 1% of screen time" else "$percent% of screen time",
                            opens?.let { if (it == 1) "opened once" else "opened $it times" }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall, color = TextSecondary
                    )
                }
                Icon(
                    Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted,
                    modifier = Modifier.size(18.dp).rotate(if (expanded) 90f else 0f)
                )
            }
            if (expanded) {
                Column(Modifier.padding(start = 52.dp, top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (opens != null && opens > 0) FactLine("Average per open", Formatters.formatDurationMs(row.ms / opens))
                    if (previousMs != null) FactLine("The day before", Formatters.formatDurationMs(previousMs))
                    if (limitMinutes != null) {
                        val leftMs = limitMinutes * 60_000L - row.ms
                        FactLine(
                            "Daily limit",
                            if (leftMs > 0L) "${Formatters.formatDurationMs(limitMinutes * 60_000L)}, ${Formatters.formatDurationMs(leftMs)} left"
                            else "${Formatters.formatDurationMs(limitMinutes * 60_000L)}, reached"
                        )
                    } else {
                        FactLine("Daily limit", "Not set")
                    }
                }
            }
        }
    }
}

@Composable
private fun FactLine(label: String, value: String) {
    Row {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
    }
}

@Composable
private fun Fact(label: String, value: String, valueColor: Color, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = SlateCard, border = BorderStroke(1.dp, SlateBorder)) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1)
        }
    }
}

@Composable
private fun ReportCard(content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = SlateCard,
        border = BorderStroke(1.dp, SlateBorder)
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
private fun UsageProgress(progress: Float, color: Color) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(420), label = "usageProgress")
    Box(
        Modifier.fillMaxWidth().height(8.dp).drawBehind {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(IndigoTintBg, cornerRadius = radius)
            drawRoundRect(color, size = Size(maxOf(size.width * animated, size.height), size.height), cornerRadius = radius)
        }
    )
}

@Composable
private fun ReelsReport(globalReels: ReelsUsage, perAppReels: List<ReelsUsage>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ReelsUsageRow(globalReels) }
        item { Text("Reels by app", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary) }
        if (perAppReels.isEmpty()) {
            item { Text("No Reels watched and no app limits set today.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary) }
        }
        items(perAppReels, key = { it.packageName.orEmpty() }) { ReelsUsageRow(it) }
    }
}

@Composable
private fun ReelsUsageRow(usage: ReelsUsage) {
    val limitLabel = when {
        usage.limit == null -> "No limit"
        usage.count >= usage.limit -> "Limit reached"
        else -> "${usage.limit - usage.count} left"
    }
    ReportCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (usage.packageName != null) {
                ManagedAppIcon(usage.packageName, size = 36.dp)
            } else {
                Icon(Icons.Rounded.PlayCircleOutline, null, Modifier.size(32.dp), tint = ElectricIndigo)
            }
            Column(Modifier.weight(1f)) {
                Text(usage.label, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (usage.limit == null) "${usage.count} watched" else "${usage.count} of ${usage.limit} watched",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary
                )
            }
            Text(
                limitLabel, style = MaterialTheme.typography.labelMedium,
                color = if (usage.limit != null && usage.progress >= 1f) CrimsonAlert else TextSecondary
            )
        }
        if (usage.limit != null) Box(Modifier.padding(top = 12.dp)) { UsageProgress(usage.progress, usage.color) }
    }
}

private fun scoreColor(score: Int) = when {
    score >= 80 -> EmeraldText
    score >= 55 -> AmberWarn
    else -> CrimsonAlert
}

private fun hourLabel(hour: Int): String = when {
    hour == 0 -> "12 AM"
    hour < 12 -> "$hour AM"
    hour == 12 -> "12 PM"
    else -> "${hour - 12} PM"
}

private fun recentReportDates(todayDateKey: String): List<ReportDate> {
    val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val weekdayFormat = SimpleDateFormat("EEE", Locale.getDefault())
    val labelFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    val date = Calendar.getInstance().apply { keyFormat.parse(todayDateKey)?.let { time = it } }
    return List(7) {
        val value = date.time
        ReportDate(keyFormat.format(value), value.time, weekdayFormat.format(value), labelFormat.format(value))
            .also { date.add(Calendar.DATE, -1) }
    }
}
