package com.example.app.domain.model

import java.util.Calendar
import java.util.Locale

data class ActiveScheduleState(
    val isBedtimeLocked: Boolean = false,
    val isStudyModeActive: Boolean = false,
    val activeLabels: List<String> = emptyList()
)

object ScheduleEvaluator {

    fun isRuleActiveAt(rule: ScheduleRule, hour: Int, minute: Int): Boolean {
        if (!rule.enabled) return false
        val currentMinutes = hour * 60 + minute
        val startMinutes = rule.startHour * 60 + rule.startMinute
        val endMinutes = rule.endHour * 60 + rule.endMinute

        if (startMinutes == endMinutes) return false

        return if (startMinutes < endMinutes) {
            currentMinutes in startMinutes until endMinutes
        } else {
            // Overnight span e.g. 23:00 -> 06:00
            currentMinutes >= startMinutes || currentMinutes < endMinutes
        }
    }

    fun evaluate(
        schedules: List<ScheduleRule>,
        nowMs: Long = System.currentTimeMillis()
    ): ActiveScheduleState {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return evaluateAtTime(
            schedules = schedules,
            hour = cal.get(Calendar.HOUR_OF_DAY),
            minute = cal.get(Calendar.MINUTE)
        )
    }

    fun evaluateAtTime(
        schedules: List<ScheduleRule>,
        hour: Int,
        minute: Int
    ): ActiveScheduleState {
        var bedtime = false
        var study = false
        val labels = ArrayList<String>()

        for (rule in schedules) {
            if (isRuleActiveAt(rule, hour, minute)) {
                labels.add(rule.label)
                when (rule.type) {
                    ScheduleType.BEDTIME_LOCK -> bedtime = true
                    ScheduleType.STUDY_MODE -> study = true
                }
            }
        }
        return ActiveScheduleState(
            isBedtimeLocked = bedtime,
            isStudyModeActive = study,
            activeLabels = labels
        )
    }

    fun formatTimeRange(rule: ScheduleRule): String {
        return "${formatClock(rule.startHour, rule.startMinute)} – ${formatClock(rule.endHour, rule.endMinute)}"
    }

    fun formatClock(hour24: Int, minute: Int): String {
        val period = if (hour24 >= 12) "PM" else "AM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return String.format(Locale.US, "%d:%02d %s", hour12, minute, period)
    }
}
