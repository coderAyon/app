package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Boxes read from Facebook Lite 544 on a Galaxy A50. */
class FacebookLiteScreenTest {
    private fun box(l: Int, t: Int, r: Int, b: Int, clickable: Boolean = false) = ScreenBox(l, t, r, b, clickable)

    private val list = box(0, 207, 1080, 2142)
    private val rail = listOf(
        box(931, 1531, 1061, 1685, true),
        box(29, 1694, 154, 1819, true),
        box(173, 1727, 793, 1785, true),
        box(931, 1704, 1061, 1858, true),
        box(931, 1877, 1061, 2031, true),
        box(931, 2049, 1061, 2142, true)
    )

    @Test
    fun aPageThatFillsTheListWithAButtonRailIsAReel() {
        assertEquals(FacebookLiteScreen.REELS_ID, FacebookLiteScreen.viewIdFor(list, listOf(list, box(0, 0, 0, 0)), rail))
    }

    @Test
    fun theFeedAndTheFriendsListAreNotReels() {
        val rows = listOf(box(0, 309, 1080, 420), box(0, 420, 1080, 591), box(0, 598, 1080, 754), box(0, 754, 1080, 2142))
        assertEquals(FacebookLiteScreen.FEED_ID, FacebookLiteScreen.viewIdFor(box(0, 309, 1080, 2142), rows, rail))
    }

    @Test
    fun openCommentsAreNotReels() {
        val comments = box(0, 490, 1080, 2088)
        val inside = listOf(box(19, 605, 134, 705, true), box(134, 605, 1061, 1191, true), box(373, 1206, 502, 1263, true))
        assertEquals(FacebookLiteScreen.FEED_ID, FacebookLiteScreen.viewIdFor(comments, listOf(comments), inside))
    }

    @Test
    fun onePhotoPostThatFillsTheScreenIsNotAReel() {
        val inside = listOf(box(7, 2045, 353, 2142, true), box(367, 2045, 713, 2142, true), box(727, 2045, 1073, 2142, true))
        assertEquals(FacebookLiteScreen.FEED_ID, FacebookLiteScreen.viewIdFor(list, listOf(list), inside))
    }

    @Test
    fun aTurningPageIsLeftUndecided() {
        assertNull(FacebookLiteScreen.viewIdFor(list, listOf(box(0, 207, 1080, 1100), box(0, 1100, 1080, 2142)), rail))
    }

    private val reels = ScreenUiContext(listOf(FacebookLiteScreen.REELS_ID), emptyList(), listOf("androidx.recyclerview.widget.RecyclerView"))
    private val feed = ScreenUiContext(listOf(FacebookLiteScreen.FEED_ID), emptyList(), listOf("androidx.recyclerview.widget.RecyclerView"))
    private val turning = ScreenUiContext(emptyList(), emptyList(), listOf("androidx.recyclerview.widget.RecyclerView"))

    private fun ReelsDetector.scroll(ctx: ScreenUiContext, dy: Int, at: Long) = shouldCountReelScroll(
        packageName = FacebookLiteScreen.PACKAGE, uiContext = ctx, eventClassName = "androidx.recyclerview.widget.RecyclerView",
        fromIndex = -1, toIndex = -1, scrollX = 0, scrollY = 0, nowElapsedMs = at, scrollDeltaY = dy, requireVerticalMovement = true
    )

    @Test
    fun everySwipeCountsOnce() {
        val detector = ReelsDetector()
        detector.updateConfirmedContext(FacebookLiteScreen.PACKAGE, reels, 1_000L)
        var counted = 0
        for (swipe in 1..5) {
            val at = 1_000L + swipe * 4_000L
            if (detector.scroll(turning, 862, at)) Unit
            detector.scroll(turning, 1079, at + 150)
            detector.scroll(reels, 83, at + 300)
            var now = at + 400
            while (detector.hasUnsettledScroll() && now < at + 3_500) {
                if (detector.settleScroll(reels, now) == ReelsDetector.Settle.COUNT) counted++
                now += 100
            }
        }
        assertEquals(5, counted)
    }

    @Test
    fun scrollingOpenCommentsDoesNotCount() {
        assertTrue(FacebookLiteScreen.isListOnTop(list, box(0, 490, 1080, 2088)))
        assertFalse(FacebookLiteScreen.isListOnTop(list, box(0, 700, 1080, 900)))
        val comments = ScreenUiContext(listOf(FacebookLiteScreen.REELS_ID, FacebookLiteScreen.COMMENTS_ID), emptyList(), reels.classNames)
        val detector = ReelsDetector()
        assertTrue(detector.updateConfirmedContext(FacebookLiteScreen.PACKAGE, reels, 1_000L))
        repeat(6) { assertFalse(detector.scroll(comments, 800, 2_000L + it * 1_500L)) }
        assertTrue(detector.scroll(reels, 1079, 12_000L))
    }

    @Test
    fun theFeedNeverCountsAlsoRightAfterReels() {
        val detector = ReelsDetector()
        assertTrue(detector.updateConfirmedContext(FacebookLiteScreen.PACKAGE, reels, 1_000L))
        assertFalse(detector.updateConfirmedContext(FacebookLiteScreen.PACKAGE, feed, 2_000L))
        repeat(20) { assertFalse(detector.scroll(if (it % 2 == 0) feed else turning, 900, 3_000L + it * 700L)) }
    }
}
