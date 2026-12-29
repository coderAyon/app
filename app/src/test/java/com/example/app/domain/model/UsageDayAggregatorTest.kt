package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageDayAggregatorTest {
    private val day = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute

    private fun aggregator(countFrom: Long = day, end: Long = day + 24 * hour) =
        UsageDayAggregator(day, countFrom, end) { pkg -> pkg.takeIf { it != "launcher" } }

    @Test
    fun `splits a session across hours and keeps totals equal`() {
        val detail = aggregator().apply {
            add(UsageSignal.RESUMED, day + 50 * minute, "video", "Player")
            add(UsageSignal.PAUSED, day + 80 * minute, "video", "Player")
        }.finish()
        assertEquals(30 * minute, detail.appUsageMs["video"])
        assertEquals(10 * minute, detail.hourlyMs[0])
        assertEquals(20 * minute, detail.hourlyMs[1])
        assertEquals(detail.totalMs, detail.hourlyMs.sum())
    }

    @Test
    fun `a video in a mini window keeps counting until it is closed`() {
        fun detail(stoppedAt: Long?, screenOffAt: Long? = null) = UsageDayAggregator(
            day, day, day + hour, canShrink = { pkg, _ -> pkg == "video" }
        ) { pkg -> pkg.takeIf { it != "launcher" } }.apply {
            add(UsageSignal.RESUMED, day, "video", "Player")
            add(UsageSignal.PAUSED, day + minute, "video", "Player")
            add(UsageSignal.RESUMED, day + minute, "chat", "Room")
            add(UsageSignal.PAUSED, day + 2 * minute, "chat", "Room")
            add(UsageSignal.STOPPED, day + 2 * minute + 900, "chat", "Room")
            stoppedAt?.let { add(UsageSignal.STOPPED, it, "video", "Player") }
            screenOffAt?.let { add(UsageSignal.SCREEN_OFF, it) }
        }.finish().appUsageMs
        assertEquals(mapOf("video" to 11 * minute, "chat" to minute), detail(day + 11 * minute))
        assertEquals(5 * minute, detail(null, screenOffAt = day + 5 * minute)["video"])
        assertEquals(hour, detail(null)["video"])
        // Left for good: the screen stops a moment later, and that moment is no watching.
        val left = UsageDayAggregator(day, day, day + hour, canShrink = { _, _ -> true }) { it }.apply {
            add(UsageSignal.RESUMED, day, "video", "Player")
            add(UsageSignal.PAUSED, day + minute, "video", "Player")
            add(UsageSignal.STOPPED, day + minute + 10_000, "video", "Player")
        }.finish()
        assertEquals(minute, left.appUsageMs["video"])
    }

    @Test
    fun `screen changes inside one app are one open and home in between is two`() {
        val detail = aggregator().apply {
            add(UsageSignal.RESUMED, day + 1_000, "chat", "List")
            add(UsageSignal.PAUSED, day + 5_000, "chat", "List")
            add(UsageSignal.RESUMED, day + 5_100, "chat", "Room")
            add(UsageSignal.PAUSED, day + 9_000, "chat", "Room")
            add(UsageSignal.RESUMED, day + 9_100, "launcher", "Home")
            add(UsageSignal.PAUSED, day + 9_900, "launcher", "Home")
            add(UsageSignal.RESUMED, day + 10_000, "chat", "List")
            add(UsageSignal.PAUSED, day + 12_000, "chat", "List")
        }.finish()
        assertEquals(2, detail.appOpens["chat"])
        assertEquals(null, detail.appUsageMs["launcher"])
        assertEquals(4_000L + 3_900L + 2_000L, detail.totalMs)
    }

    @Test
    fun `ignores time before the counted start and stops at screen off and day end`() {
        val detail = aggregator(countFrom = day + hour, end = day + 5 * hour).apply {
            add(UsageSignal.RESUMED, day - 10 * minute, "game", "Main")
            add(UsageSignal.UNLOCKED, day + 30 * minute)
            add(UsageSignal.SCREEN_OFF, day + hour + 15 * minute)
            add(UsageSignal.UNLOCKED, day + 2 * hour)
            add(UsageSignal.RESUMED, day + 4 * hour + 50 * minute, "game", "Main")
        }.finish()
        assertEquals(25 * minute, detail.appUsageMs["game"])
        assertEquals(1, detail.unlocks)
        assertEquals(1, detail.appOpens["game"])
    }
}
