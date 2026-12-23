package com.example.app.ui.components

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun formatDurationMs(ms: Long): String {
        val totalMinutes = (ms.coerceAtLeast(0L) / 60_000L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0 -> "${hours}h ${minutes}m"
            minutes > 0 -> "${minutes}m"
            ms > 0 -> "<1m"
            else -> "0m"
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", safe / 1_073_741_824.0)
            safe >= 1_048_576L -> String.format(Locale.US, "%.1f MB", safe / 1_048_576.0)
            safe >= 1_024L -> String.format(Locale.US, "%.0f KB", safe / 1_024.0)
            else -> "$safe B"
        }
    }

    fun formatLastSeen(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "Never seen"
        val diffSec = ((nowMs - timestampMs).coerceAtLeast(0L)) / 1_000L
        return when {
            diffSec < 15 -> "Just now"
            diffSec < 60 -> "${diffSec}s ago"
            diffSec < 3_600 -> "${diffSec / 60}m ago"
            diffSec < 86_400 -> SimpleDateFormat("hh:mm a", Locale.US).format(Date(timestampMs))
            else -> SimpleDateFormat("MMM d, hh:mm a", Locale.US).format(Date(timestampMs))
        }
    }

    fun formatExactTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "Unknown time"
        val nowCal = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
        val tsCal = java.util.Calendar.getInstance().apply { timeInMillis = timestampMs }
        val sameDay = nowCal.get(java.util.Calendar.YEAR) == tsCal.get(java.util.Calendar.YEAR) &&
            nowCal.get(java.util.Calendar.DAY_OF_YEAR) == tsCal.get(java.util.Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "hh:mm a" else "MMM d, hh:mm a"
        return SimpleDateFormat(pattern, Locale.US).format(Date(timestampMs))
    }

    fun formatCountdownMs(remainingMs: Long): String {
        val sec = (remainingMs.coerceAtLeast(0L) / 1_000L)
        val hours = sec / 3_600L
        val min = (sec % 3_600L) / 60L
        val remSec = sec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%dh %02dm", hours, min)
        } else {
            String.format(Locale.US, "%02d:%02d", min, remSec)
        }
    }
}
