package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Replays scroll events recorded from YouTube Shorts, which sets its offset back to zero after each page. */
class ReelSettleTest {
    private val detector = ReelsDetector()
    private val pkg = "com.google.android.youtube"
    private var now = 100_000L
    private var second = 0

    private fun screen(channel: String?) = ScreenUiContext(
        viewIds = listOf("$pkg:id/reel_recycler"),
        textsAndDescriptions = listOf("0 minutes ${second++} seconds of 0 minutes 18 seconds", "Navigate up", "More actions") +
            listOfNotNull(channel, channel?.let { "$it caption" }),
        classNames = listOf("android.widget.FrameLayout")
    )

    /** Each step is the time since the last event, the new offset and the channel on the screen. */
    private fun swipe(vararg steps: Triple<Long, Int, String?>): Int {
        var counted = 0
        var y = 0
        var last: String? = null
        for ((gap, newY, channel) in steps) {
            // The service looks at the page every 200 ms while a counted scroll has not settled.
            var wait = gap
            while (wait > 200 && detector.hasUnsettledScroll()) {
                now += 200
                wait -= 200
                if (detector.settleScroll(screen(last ?: channel), now) == ReelsDetector.Settle.COUNT) counted++
            }
            now += wait
            last = channel
            val hit = detector.shouldCountReelScroll(
                pkg, screen(channel), "android.widget.FrameLayout", -1, -1, 0, newY, now,
                scrollDeltaY = newY - y, requireVerticalMovement = true
            )
            y = newY
            if (hit && detector.takeOvertakenScroll()) counted++
        }
        repeat(30) {
            now += 200
            if (detector.settleScroll(screen(last), now) == ReelsDetector.Settle.COUNT) counted++
        }
        assertFalse(detector.hasUnsettledScroll())
        return counted
    }

    private fun open(channel: String) {
        detector.checkContentAdvanceAndShouldCount(pkg, screen(channel), now)
        now += 3_000
    }

    private val springBack = arrayOf(
        Triple(1_000L, 681, "@one"), Triple(370L, 451, "@one"), Triple(140L, 25, "@one"), Triple(250L, 0, "@one")
    )

    @Test
    fun pageThatSpringsBackIsNotCounted() {
        open("@one")
        repeat(3) { assertEquals(0, swipe(*springBack)) }
        assertEquals(0, detector.recentScrollCountInWindow())
    }

    @Test
    fun slowSwipeAfterSpringBackIsCounted() {
        open("@one")
        swipe(*springBack)
        val counted = swipe(
            Triple(1_000L, 30, "@one"), Triple(150L, 67, "@one"), Triple(300L, 201, "@one"),
            Triple(200L, 2025, "@one"), Triple(120L, 0, "@two")
        )
        assertEquals(1, counted)
    }

    @Test
    fun everyPageIsCountedOnceWhenTheOffsetRestarts() {
        open("@r0")
        var counted = 0
        for (i in 1..8) {
            counted += swipe(
                Triple(1_000L, 30, "@r${i - 1}"), Triple(100L, 900, "@r${i - 1}"),
                Triple(200L, 2025, "@r${i - 1}"), Triple(100L, 0, "@r$i")
            )
        }
        assertEquals(8, counted)
    }

    /** The finger moves slowly for longer than the debounce time, then the page turns. */
    private fun slowDrag(from: String, to: String) = Array(12) { Triple(if (it == 0) 1_000L else 150L, 40 * (it + 1), from) } +
        arrayOf(Triple(150L, 1_200, from), Triple(150L, 2_025, to), Triple(100L, 0, to))

    @Test
    fun aSlowDragCountsOnePage() {
        open("@r0")
        for (i in 1..4) assertEquals(1, swipe(*slowDrag("@r${i - 1}", "@r$i")))
    }

    @Test
    fun aSlowDragCountsOnePageWithoutCaptions() {
        detector.updateConfirmedContext(pkg, screen(null), now)
        now += 3_000
        val steps = slowDrag("", "").map { Triple(it.first, it.second, null as String?) }.toTypedArray()
        assertEquals(1, swipe(*steps))
    }

    /** Recorded from YouTube when it showed no captions: the offset jumps below zero as the page turns. */
    private val unnamedForward = arrayOf(
        Triple(3_000L, 15, null as String?), Triple(110L, 50, null), Triple(200L, 96, null), Triple(300L, 158, null),
        Triple(130L, -863, null), Triple(190L, -72, null), Triple(160L, 0, null)
    )
    private val unnamedBack = arrayOf(
        Triple(3_000L, -704, null as String?), Triple(190L, 313, null), Triple(70L, 0, null)
    )

    @Test
    fun pagesWithoutCaptionsAreCountedByTheirMovement() {
        detector.updateConfirmedContext(pkg, screen(null), now)
        repeat(3) { assertEquals(1, swipe(*unnamedForward)) }
        assertEquals(1, swipe(Triple(3_000L, 847, null), Triple(100L, -207, null), Triple(90L, 0, null)))
        assertEquals(0, swipe(Triple(3_000L, 200, null), Triple(200L, 681, null), Triple(300L, 25, null), Triple(200L, 0, null)))
        assertEquals(1, swipe(*unnamedForward))
    }

    @Test
    fun captionsThatDisappearDoNotCountAHalfDrag() {
        open("@one")
        assertEquals(1, swipe(*unnamedForward))
        val half = arrayOf(Triple(3_000L, 30, null as String?), Triple(200L, 60, null), Triple(200L, 20, null), Triple(100L, 0, null))
        repeat(2) { assertEquals(0, swipe(*half)) }
        assertEquals(0, swipe(*unnamedBack))
        assertEquals(0, swipe(*unnamedForward))
        assertEquals(1, swipe(*unnamedForward))
    }

    @Test
    fun aSlowDragWhoseEventsAreHandledLateCountsOnePage() {
        open("@a")
        var counted = 0
        var eventTime = now
        for (i in 1..12) {
            eventTime += 150
            now += 400
            val hit = detector.shouldCountReelScroll(
                pkg, screen(if (i < 5) "@a" else "@b"), "androidx.recyclerview.widget.RecyclerView", 2, 3, 0, 0, now,
                scrollDeltaY = if (i == 12) 1_800 else 18, eventTimeMs = eventTime
            )
            if (hit && detector.takeOvertakenScroll()) counted++
            if (detector.settleScroll(screen(if (i < 5) "@a" else "@b"), now + 50) == ReelsDetector.Settle.COUNT) counted++
        }
        repeat(20) {
            now += 200
            if (detector.settleScroll(screen("@b"), now) == ReelsDetector.Settle.COUNT) counted++
        }
        assertEquals(1, counted)
    }

    @Test
    fun aHintThatDisappearsDoesNotCountAHalfDrag() {
        fun facebook(vararg extra: String) = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Rajshahi Simulator", "Development update", "4.4K reactions together", "Video") + extra,
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val fb = "com.facebook.katana"
        detector.checkContentAdvanceAndShouldCount(fb, facebook("Reel. Swipe up to see the next one"), now)
        now += 3_000
        for (dy in listOf(13, 12, 11, 12, -43, -5)) {
            now += 200
            detector.shouldCountReelScroll(
                fb, facebook("Create reel"), "androidx.recyclerview.widget.RecyclerView", 9, 10, 0, 0, now, scrollDeltaY = dy
            )
        }
        repeat(20) {
            now += 200
            assertTrue(detector.settleScroll(facebook("Create reel"), now) != ReelsDetector.Settle.COUNT)
        }
        assertFalse(detector.hasUnsettledScroll())
    }

    @Test
    fun goingBackWithoutCaptionsIsNotCounted() {
        detector.updateConfirmedContext(pkg, screen(null), now)
        repeat(3) { assertEquals(1, swipe(*unnamedForward)) }
        repeat(2) { assertEquals(0, swipe(*unnamedBack)) }
        repeat(2) { assertEquals(0, swipe(*unnamedForward)) }
        repeat(2) { assertEquals(1, swipe(*unnamedForward)) }
    }

    @Test
    fun aSecondSwipeRightAfterTheFirstIsCounted() {
        open("@a")
        val counted = swipe(
            Triple(1_000L, 900, "@a"), Triple(200L, 2_025, "@a"), Triple(100L, 0, "@b"),
            Triple(1_400L, 900, "@b"), Triple(200L, 2_025, "@b"), Triple(100L, 0, "@c")
        )
        assertEquals(2, counted)
    }

    @Test
    fun goingBackToAWatchedShortIsStillNotCounted() {
        open("@a")
        assertEquals(1, swipe(Triple(1_000L, 900, "@a"), Triple(200L, 2025, "@a"), Triple(100L, 0, "@b")))
        assertEquals(0, swipe(Triple(1_000L, -900, "@b"), Triple(200L, -2025, "@b"), Triple(100L, 0, "@a")))
        assertEquals(0, swipe(Triple(1_000L, 900, "@a"), Triple(200L, 2025, "@a"), Triple(100L, 0, "@b")))
        assertEquals(1, swipe(Triple(1_000L, 900, "@b"), Triple(200L, 2025, "@b"), Triple(100L, 0, "@c")))
    }

    @Test
    fun appsWithoutCaptionsAreCountedAsBefore() {
        detector.updateConfirmedContext(pkg, screen(null), now)
        now += 3_000
        assertEquals(1, swipe(Triple(1_000L, 900, null), Triple(200L, 2025, null)))
    }

    @Test
    fun aReelIsCountedWhenTheUserLeavesBeforeThePageRests() {
        open("@a")
        assertTrue(
            detector.shouldCountReelScroll(
                pkg, screen("@a"), "android.widget.FrameLayout", -1, -1, 0, 900, now,
                scrollDeltaY = 900, requireVerticalMovement = true
            )
        )
        assertEquals(ReelsDetector.Settle.COUNT, detector.settleScroll(null, now + 200))
        assertFalse(detector.hasUnsettledScroll())
    }

    /** The page that opens is named through a content change, as its caption loads after the swipe. */
    private fun caption(channel: String): Int {
        now += 700
        return if (detector.checkContentAdvanceAndShouldCount(pkg, screen(channel), now)) 1 else 0
    }

    /** Recorded on a slow phone: the offset jumps report more distance back than forward. */
    @Test
    fun newReelsCountAgainAfterGoingBackOnASlowPhone() {
        open("@a")
        fun forward(from: String, to: String) = swipe(
            Triple(3_000L, 696, from), Triple(10L, -500, from), Triple(10L, 0, from)
        ) + caption(to)
        fun back(from: String, to: String) = swipe(
            Triple(3_000L, -919, from), Triple(10L, -1_605, from), Triple(10L, -2_760, from), Triple(400L, -783, from)
        ) + caption(to)
        assertEquals(1, forward("@a", "@b"))
        assertEquals(1, forward("@b", "@c"))
        assertEquals(0, back("@c", "@b"))
        assertEquals(0, back("@b", "@a"))
        assertEquals(0, forward("@a", "@b"))
        assertEquals(0, forward("@b", "@c"))
        for (next in listOf("@d", "@e", "@f")) assertEquals(next, 1, forward("@" + (next[1] - 1), next))
    }

    @Test
    fun goingBackIsNotCountedWhenTheCaptionLoadsLate() {
        open("@a")
        val forward = arrayOf(Triple(3_000L, 900, ""), Triple(200L, 2_025, ""), Triple(100L, 0, ""))
        fun steps(channel: String, sign: Int) = forward.map { Triple(it.first, it.second * sign, channel as String?) }.toTypedArray()
        assertEquals(1, swipe(*steps("@a", 1)) + caption("@b"))
        // A little further back up than down, so the distance alone looks like a new page.
        assertEquals(0, swipe(Triple(3_000L, -900, "@b"), Triple(200L, -1_950, "@b"), Triple(100L, 75, "@b")) + caption("@a"))
        assertEquals(0, swipe(*steps("@a", 1)) + caption("@b"))
        assertEquals(1, swipe(*steps("@b", 1)) + caption("@c"))
    }

    @Test
    fun aTabLabelIsNotAReel() {
        val loading = ScreenUiContext(listOf("$pkg:id/reel_recycler"), listOf("Library", "Shorts"), emptyList())
        detector.checkContentAdvanceAndShouldCount(pkg, loading, now)
        now += 5_000
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, screen("@a"), now))
    }

    /** A back swipe of YouTube Shorts on the A50; the caption changes before the first scroll event. */
    private fun back(channel: String): Int {
        now += 3_000
        val early = if (detector.checkContentAdvanceAndShouldCount(pkg, screen(channel), now)) 1 else 0
        return early + swipe(Triple(250L, -739, channel), Triple(110L, 355, channel), Triple(70L, 0, channel))
    }

    @Test
    fun captionReadOnlyWhileLeavingIsStillWatched() {
        open("@one")
        var counted = swipe(Triple(1_000L, 698, null), Triple(150L, -447, null), Triple(50L, 0, null))
        now += 3_000
        if (detector.checkContentAdvanceAndShouldCount(pkg, screen("@two"), now)) counted++
        now += 170
        counted += swipe(Triple(5L, 684, "@two"), Triple(190L, -460, "@three"), Triple(110L, 0, "@three"))
        now += 3_000
        counted += swipe(Triple(5L, 749, "@three"), Triple(70L, -344, "@four"), Triple(80L, 0, "@four"))
        assertEquals(3, counted)
        assertEquals(0, back("@three"))
        assertEquals(0, back("@two"))
    }

    @Test
    fun theNumberOfPeopleWatchingALiveReelIsNotItsCaption() {
        assertEquals(
            setOf("raw egg peeling live"),
            ReelsDetector.contentTokens(listOf("raw egg peeling live", "3,770 watching now", "1.2K watching"))
        )
    }
}
