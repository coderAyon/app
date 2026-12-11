package com.example.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.domain.model.DailyLogPoint
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun SevenDayTrendCard(
    logs: List<DailyLogPoint>,
    reelsLimit: Int,
    todayReelsFallback: Int,
    todayScreenTimeFallback: Long,
    todayDateKey: String,
    dateKeys: List<String>? = null
) {
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 = Reels, 1 = Screen Time (mins)

    val displayPoints = remember(logs, todayReelsFallback, todayScreenTimeFallback, todayDateKey, dateKeys) {
        val merged = logs.map { pt ->
            if (pt.date == todayDateKey) {
                pt.copy(
                    dailyReelsCount = maxOf(pt.dailyReelsCount, todayReelsFallback),
                    totalScreenTimeMs = maxOf(pt.totalScreenTimeMs, todayScreenTimeFallback)
                )
            } else {
                pt
            }
        }.toMutableList()
        if (dateKeys == null && merged.none { it.date == todayDateKey }) {
            merged.add(
                DailyLogPoint(
                    date = todayDateKey,
                    dailyReelsCount = todayReelsFallback,
                    totalScreenTimeMs = todayScreenTimeFallback,
                    wellbeingScore = 100
                )
            )
        }
        if (dateKeys != null) {
            val byDate = merged.associateBy { it.date }
            dateKeys.map { it to byDate[it] }
        } else {
            merged.sortedBy { it.date }.takeLast(7).map { it.date to it }
        }
    }

    GuardianCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "7-Day Trend",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (mode == 0) {
                        if (reelsLimit > 0) "Daily Reels vs $reelsLimit limit" else "Daily Reels watched"
                    } else {
                        "Daily screen minutes"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MidnightSlate)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ChartModePill(label = "Reels", selected = mode == 0, onClick = { mode = 0 })
                ChartModePill(label = "Time", selected = mode == 1, onClick = { mode = 1 })
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val values = displayPoints.map { (_, point) ->
            point?.let { if (mode == 0) it.dailyReelsCount.toFloat() else it.totalScreenTimeMs / 60_000f }
        }
        val maxValue = values.filterNotNull().maxOrNull()
        val maxVal = if (mode == 0) {
            maxOf(reelsLimit.toFloat(), maxValue ?: 10f, 10f)
        } else {
            maxOf(maxValue ?: 60f, 60f)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            displayPoints.forEach { (_, point) ->
                val labelText = when {
                    point == null -> "—"
                    mode == 0 -> point.dailyReelsCount.coerceAtLeast(0).toString()
                    else -> "${point.totalScreenTimeMs.coerceAtLeast(0L) / 60_000L}m"
                }
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (mode == 0 && reelsLimit > 0 && point != null && point.dailyReelsCount >= reelsLimit)
                        CrimsonAlert else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
        ) {
            val count = displayPoints.size.coerceAtLeast(1)
            val slotWidth = size.width / count.toFloat()
            val minBarPx = 8.dp.toPx()
            val maxBarPx = 22.dp.toPx()
            val barWidth = (slotWidth * 0.46f).coerceIn(minBarPx, maxBarPx)
            val cornerPx = 5.dp.toPx()
            val corner = CornerRadius(cornerPx, cornerPx)

            if (mode == 0 && reelsLimit > 0) {
                val limitFraction = (reelsLimit.toFloat() / maxVal).coerceIn(0f, 1f)
                val limitY = size.height * (1f - limitFraction)
                drawLine(
                    color = CrimsonAlert.copy(alpha = 0.55f),
                    start = Offset(0f, limitY),
                    end = Offset(size.width, limitY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
                )
            }

            displayPoints.forEachIndexed { index, (_, point) ->
                val value = values[index]
                if (value == null || point == null) return@forEachIndexed
                val fraction = (value / maxVal).coerceIn(0.04f, 1f)
                val barHeight = size.height * fraction
                val x = index * slotWidth + (slotWidth - barWidth) / 2f
                val y = size.height - barHeight

                drawRoundRect(
                    color = SlateBorder.copy(alpha = 0.45f),
                    topLeft = Offset(x, 0f),
                    size = Size(barWidth, size.height),
                    cornerRadius = corner
                )

                val barBrush = if (mode == 0 && reelsLimit > 0 && point.dailyReelsCount >= reelsLimit) {
                    Brush.verticalGradient(listOf(CrimsonAlert, Color(0xFFF87171)))
                } else if (mode == 0) {
                    Brush.verticalGradient(listOf(IndigoBright, ElectricIndigo))
                } else {
                    Brush.verticalGradient(listOf(EmeraldSafe, ElectricIndigo))
                }

                drawRoundRect(
                    brush = barBrush,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = corner
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            displayPoints.forEach { (dateKey, _) ->
                Text(
                    text = formatShortDay(dateKey),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ChartModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) ElectricIndigo else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else TextSecondary
        )
    }
}

private fun formatShortDay(dateKey: String): String {
    return runCatching {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateKey)
        if (parsed != null) {
            SimpleDateFormat("EEE", Locale.US).format(parsed)
        } else {
            dateKey.takeLast(5)
        }
    }.getOrDefault(dateKey.takeLast(5))
}
