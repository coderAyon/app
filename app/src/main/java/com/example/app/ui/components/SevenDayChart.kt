package com.example.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.DailyLogPoint
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

private enum class TrendMetric(val label: String, val axisLabel: String, val accent: Color, val tint: Color) {
    REELS("Reels", "Daily Reels watched", IndigoSoft, IndigoTintBg),
    TIME("Time", "Daily screen time", Color(0xFF047857), EmeraldBg);

    fun value(point: DailyLogPoint): Long =
        if (this == REELS) point.dailyReelsCount.coerceAtLeast(0).toLong() else point.totalScreenTimeMs.coerceAtLeast(0L)

    fun format(value: Long): String =
        if (this == REELS) value.toString() else Formatters.formatDurationMs(value)
}

private data class TrendDay(val key: String, val weekday: String, val dateLabel: String)

@Composable
fun SevenDayTrendCard(
    logs: List<DailyLogPoint>,
    reelsLimit: Int,
    todayReelsFallback: Int,
    todayScreenTimeFallback: Long,
    todayDateKey: String,
    includeTodayFallback: Boolean = false,
    childDeviceId: String = ""
) {
    var metric by rememberSaveable(childDeviceId) { mutableStateOf(TrendMetric.REELS) }
    var selectedDate by rememberSaveable(childDeviceId, todayDateKey) { mutableStateOf<String?>(null) }
    val days = remember(todayDateKey) { trendWeek(todayDateKey) }
    val valuesByDate = remember(logs, todayReelsFallback, todayScreenTimeFallback, todayDateKey, includeTodayFallback) {
        logs.associateBy { it.date }.toMutableMap().apply {
            val today = get(todayDateKey)
            if (today != null || includeTodayFallback) {
                put(
                    todayDateKey,
                    DailyLogPoint(
                        date = todayDateKey,
                        dailyReelsCount = maxOf(today?.dailyReelsCount ?: 0, todayReelsFallback),
                        totalScreenTimeMs = maxOf(today?.totalScreenTimeMs ?: 0L, todayScreenTimeFallback),
                        wellbeingScore = today?.wellbeingScore ?: 100
                    )
                )
            }
        }
    }
    val values = remember(days, valuesByDate, metric) {
        days.map { day -> valuesByDate[day.key]?.let(metric::value) }
    }
    val selectedIndex = days.indexOfFirst { it.key == selectedDate }.takeIf { it >= 0 }
        ?: values.indexOfLast { it != null }.takeIf { it >= 0 }
        ?: days.lastIndex
    val selectedDay = days[selectedIndex]
    val selectedValue = values[selectedIndex]
    val previousValue = values.getOrNull(selectedIndex - 1)
    val limit = if (metric == TrendMetric.REELS) reelsLimit.coerceAtLeast(0) else 0
    val cursor by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = tween(230),
        label = "trendSelectedDay"
    )
    val selectDay: (Int) -> Unit = { selectedDate = days[it].key }

    GuardianCard(shadowElevation = 0.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier.size(34.dp).clip(MaterialTheme.shapes.small).background(metric.tint),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.ShowChart, null, tint = metric.accent, modifier = Modifier.size(19.dp))
            }
            Column(Modifier.weight(1f)) {
                Text("7-Day Trend", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(metric.axisLabel, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Row(
                modifier = Modifier.selectableGroup().clip(MaterialTheme.shapes.small).background(MidnightSlate).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TrendMetric.entries.forEach { option ->
                    val active = metric == option
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) metric.accent else Color.Transparent)
                            .selectable(selected = active, role = Role.Tab, onClick = { metric = option })
                            .heightIn(min = 36.dp)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            option.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) Color.White else TextSecondary
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(Brush.verticalGradient(listOf(metric.tint, SlateCard)))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (selectedDay.key == todayDateKey) "Today · ${selectedDay.dateLabel}" else selectedDay.dateLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        selectedValue?.let {
                            if (metric == TrendMetric.REELS) "$it Reels" else metric.format(it)
                        } ?: "No data",
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                        color = TextPrimary
                    )
                }
                if (selectedValue != null && previousValue != null) {
                    val difference = selectedValue - previousValue
                    val summary = when {
                        difference == 0L -> "No change"
                        difference > 0L -> "${metric.format(abs(difference))} more"
                        metric == TrendMetric.REELS -> "${abs(difference)} fewer"
                        else -> "${metric.format(abs(difference))} less"
                    }
                    Column(
                        modifier = Modifier.clip(MaterialTheme.shapes.small).background(SlateCard)
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(summary, style = MaterialTheme.typography.labelMedium, color = metric.accent)
                        Text("vs ${days[selectedIndex - 1].weekday}", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            TrendPlot(
                values = values,
                limit = limit,
                accent = metric.accent,
                cursor = { cursor },
                dates = days,
                onSelectDay = selectDay
            )

            Row(Modifier.fillMaxWidth().selectableGroup()) {
                days.forEachIndexed { index, day ->
                    val value = values[index]
                    val active = index == selectedIndex
                    val label = if (day.key == todayDateKey) "Today" else day.weekday
                    val compact = when {
                        value == null -> "—"
                        metric == TrendMetric.TIME -> if (value in 1..59_999L) "<1m" else "${value / 60_000L}m"
                        else -> value.toString()
                    }
                    val spokenValue = when {
                        value == null -> "No recorded data"
                        metric == TrendMetric.REELS -> "$value Reels"
                        else -> "${metric.format(value)} screen time"
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 1.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) metric.tint else Color.Transparent)
                            .selectable(selected = active, role = Role.Tab, onClick = { selectDay(index) })
                            .semantics { contentDescription = "${day.dateLabel}, $spokenValue" }
                            .heightIn(min = 46.dp)
                            .padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            label, style = MaterialTheme.typography.labelSmall,
                            color = if (active) metric.accent else TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            compact, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (active) TextPrimary else TextSecondary,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (limit > 0) {
            Text(
                "Current daily limit · $limit Reels",
                modifier = Modifier.padding(top = 6.dp, start = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFB91C1C)
            )
        }
    }
}

@Composable
private fun TrendPlot(
    values: List<Long?>,
    limit: Int,
    accent: Color,
    cursor: () -> Float,
    dates: List<TrendDay>,
    onSelectDay: (Int) -> Unit
) {
    val ceiling = maxOf(values.filterNotNull().maxOrNull() ?: 0L, limit.toLong(), 1L)
    Canvas(
        modifier = Modifier.fillMaxWidth().height(102.dp).pointerInput(dates) {
            detectTapGestures { position ->
                if (size.width > 0) {
                    val index = (position.x * dates.size / size.width).toInt().coerceIn(dates.indices)
                    onSelectDay(index)
                }
            }
        }
    ) {
        val slotWidth = size.width / values.size
        val padding = 9.dp.toPx()
        val baseline = size.height - padding
        val plotHeight = baseline - padding
        val cursorX = (cursor() + 0.5f) * slotWidth
        val gridColor = SlateBorder.copy(alpha = 0.85f)
        for (level in 0..2) {
            val y = padding + plotHeight * level / 2f
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        drawLine(accent.copy(alpha = 0.35f), Offset(cursorX, padding), Offset(cursorX, baseline), 1.5.dp.toPx())

        if (limit > 0) {
            val y = baseline - plotHeight * limit.toFloat() / ceiling
            drawLine(
                CrimsonAlert.copy(alpha = 0.60f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            )
        }

        val points = values.mapIndexed { index, value ->
            value?.let { Offset((index + 0.5f) * slotWidth, baseline - plotHeight * (it.toFloat() / ceiling)) }
        }
        val fillBrush = Brush.verticalGradient(
            listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.04f)),
            startY = padding,
            endY = baseline
        )
        points.zipWithNext().forEach { (left, right) ->
            if (left != null && right != null) {
                val middleX = (left.x + right.x) / 2f
                val line = Path().apply {
                    moveTo(left.x, left.y)
                    cubicTo(middleX, left.y, middleX, right.y, right.x, right.y)
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(right.x, baseline)
                    lineTo(left.x, baseline)
                    close()
                }
                drawPath(area, fillBrush)
                drawPath(line, accent, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        points.forEachIndexed { index, point ->
            if (point == null) {
                val x = (index + 0.5f) * slotWidth
                drawLine(gridColor, Offset(x - 3.dp.toPx(), baseline), Offset(x + 3.dp.toPx(), baseline), 2.dp.toPx())
            } else {
                val color = if (limit > 0 && (values[index] ?: 0L) >= limit) CrimsonAlert else accent
                if (abs(cursorX - point.x) < slotWidth * 0.15f) {
                    drawCircle(color.copy(alpha = 0.18f), 8.dp.toPx(), point)
                }
                drawCircle(SlateCard, 5.dp.toPx(), point)
                drawCircle(color, 3.5.dp.toPx(), point)
            }
        }
    }
}

private fun trendWeek(todayDateKey: String): List<TrendDay> {
    val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val weekdayFormat = SimpleDateFormat("EEE", Locale.getDefault())
    val labelFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    val calendar = Calendar.getInstance().apply {
        keyFormat.parse(todayDateKey)?.let { time = it }
        add(Calendar.DATE, -6)
    }
    return List(7) {
        val date = calendar.time
        TrendDay(keyFormat.format(date), weekdayFormat.format(date), labelFormat.format(date))
            .also { calendar.add(Calendar.DATE, 1) }
    }
}
