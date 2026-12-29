package com.example.app.domain.model

/** One day of app usage on this phone, detailed enough for the wellbeing screen. */
data class UsageDayDetail(
    val appUsageMs: Map<String, Long>,
    val appOpens: Map<String, Int>,
    /** Screen time per hour of the day, 24 entries. */
    val hourlyMs: List<Long>,
    val unlocks: Int
) {
    val totalMs: Long = appUsageMs.values.sum()
}

enum class UsageSignal { RESUMED, PAUSED, STOPPED, SCREEN_OFF, UNLOCKED }

/** Turns the system's raw usage events, fed in time order, into a [UsageDayDetail]. */
class UsageDayAggregator(
    private val dayStartMs: Long,
    private val countFromMs: Long,
    private val endMs: Long,
    canShrink: (pkg: String, screen: String) -> Boolean = { _, _ -> false },
    /** Name to count an app under, or null for launchers and other system screens. */
    private val countedAs: (String) -> String?
) {
    private val miniWindows = MiniWindowTime(canShrink)
    private val openScreens = HashMap<String, MutableSet<String>>()
    private val startedAt = HashMap<String, Long>()
    private val usage = HashMap<String, Long>()
    private val opens = HashMap<String, Int>()
    private val hourly = LongArray(24)
    private var unlocks = 0
    private var lastFrontPackage = ""
    private var lastClosedAt = 0L

    fun add(signal: UsageSignal, timeMs: Long, pkg: String = "", screen: String = "") {
        when (signal) {
            UsageSignal.UNLOCKED -> if (timeMs in countFromMs until endMs) unlocks++
            UsageSignal.SCREEN_OFF -> {
                startedAt.keys.toList().forEach { close(it, timeMs) }
                openScreens.clear()
                lastFrontPackage = ""
                miniWindows.finish(timeMs).forEach { (app, span) -> count(app, span.first, span.last) }
            }
            UsageSignal.RESUMED -> {
                miniWindows.onResumed(pkg, timeMs)?.let { count(pkg, it.first, it.last) }
                openScreens.getOrPut(pkg) { HashSet() }.add(screen)
                if (pkg !in startedAt) {
                    startedAt[pkg] = timeMs
                    // Moving between two screens of one app closes and reopens it within moments.
                    val sameVisit = pkg == lastFrontPackage && timeMs - lastClosedAt < SAME_VISIT_GAP_MS
                    if (!sameVisit && timeMs in countFromMs until endMs) {
                        countedAs(pkg)?.let { opens[it] = (opens[it] ?: 0) + 1 }
                    }
                }
                lastFrontPackage = pkg
            }
            UsageSignal.PAUSED, UsageSignal.STOPPED -> {
                if (signal == UsageSignal.STOPPED) {
                    miniWindows.onStopped(pkg, screen, timeMs)?.let { count(pkg, it.first, it.last) }
                }
                val wasOpen = pkg in startedAt
                val screens = openScreens[pkg]
                if (screen.isEmpty()) screens?.clear() else {
                    screens?.remove(screen)
                    screens?.remove("")
                }
                if (screens.isNullOrEmpty()) {
                    close(pkg, timeMs)
                    if (wasOpen && signal == UsageSignal.PAUSED) miniWindows.onPaused(pkg, screen, timeMs)
                }
            }
        }
    }

    fun finish(): UsageDayDetail {
        startedAt.keys.toList().forEach { close(it, endMs) }
        miniWindows.finish(endMs).forEach { (app, span) -> count(app, span.first, span.last) }
        return UsageDayDetail(usage.toMap(), opens.toMap(), hourly.toList(), unlocks)
    }

    private fun close(pkg: String, timeMs: Long) {
        openScreens.remove(pkg)
        val openedAt = startedAt.remove(pkg) ?: return
        lastClosedAt = timeMs
        count(pkg, openedAt, timeMs)
    }

    private fun count(pkg: String, fromMs: Long, untilMs: Long) {
        val from = maxOf(fromMs, countFromMs)
        val to = minOf(untilMs, endMs)
        if (to <= from) return
        val name = countedAs(pkg) ?: return
        usage[name] = (usage[name] ?: 0L) + (to - from)
        var cursor = from
        while (cursor < to) {
            val hour = ((cursor - dayStartMs) / HOUR_MS).toInt().coerceIn(0, 23)
            // The last bucket also takes the extra hour of a clock-change day.
            val hourEnd = if (hour == 23) to else minOf(to, dayStartMs + (hour + 1) * HOUR_MS)
            hourly[hour] += hourEnd - cursor
            cursor = hourEnd
        }
    }

    private companion object {
        const val HOUR_MS = 3_600_000L
        const val SAME_VISIT_GAP_MS = 3_000L
    }
}

/** Adds up the app usage of several days. */
fun sumAppUsage(days: List<Map<String, Long>>): Map<String, Long> = buildMap {
    days.forEach { day -> day.forEach { (pkg, ms) -> put(pkg, (this[pkg] ?: 0L) + ms) } }
}
