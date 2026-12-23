package com.example.app.ui.parent

import org.junit.Assert.assertEquals
import org.junit.Test

class WellbeingSummarySelectionTest {

    @Test
    fun globalLimitTakesPriorityOverIndividualAppLimitOnOverviewGauge() {
        val global = ReelsUsage(
            label = "Daily Reels",
            count = 10,
            limit = 10
        )
        val perApp = listOf(
            ReelsUsage(
                label = "YouTube",
                count = 5,
                limit = 5,
                packageName = "com.google.android.youtube"
            ),
            ReelsUsage(
                label = "Facebook",
                count = 5,
                limit = null,
                packageName = "com.facebook.katana"
            )
        )

        val selected = selectOverviewReelsSummary(globalReels = global, perAppReels = perApp)
        assertEquals("Daily Reels", selected.label)
        assertEquals(10, selected.count)
        assertEquals(10, selected.limit)
    }

    @Test
    fun individualAppLimitUsedWhenGlobalLimitIsOff() {
        val global = ReelsUsage(
            label = "Daily Reels",
            count = 6,
            limit = null
        )
        val perApp = listOf(
            ReelsUsage(
                label = "YouTube",
                count = 5,
                limit = 5,
                packageName = "com.google.android.youtube"
            )
        )

        val selected = selectOverviewReelsSummary(globalReels = global, perAppReels = perApp)
        assertEquals("YouTube", selected.label)
        assertEquals(5, selected.count)
        assertEquals(5, selected.limit)
    }
}
