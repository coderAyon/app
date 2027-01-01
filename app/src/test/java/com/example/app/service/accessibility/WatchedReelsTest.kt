package com.example.app.service.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedReelsTest {
    private val page = 2_000
    private fun reel(n: Int) = setOf("reels tab", "author $n", "caption number $n")

    @Test fun goingBackAndForwardAgainIsNotCounted() {
        val reels = WatchedReels()
        var now = 0L
        fun move(to: Int, delta: Int) = reels.onScroll("fb", reel(to), to, delta, now.also { now += 3_000 })
        reels.onContent("fb", reel(0), now); now += 3_000
        for (n in 1..4) assertFalse("new $n", move(n, page))
        for (n in 3 downTo 1) assertTrue("back $n", move(n, -page))
        for (n in 2..4) assertTrue("again $n", move(n, page))
        assertFalse(move(5, page))
    }

    @Test fun worksWithOnlyTheCaption() {
        val reels = WatchedReels()
        var now = 0L
        fun show(n: Int) = reels.onContent("fb", reel(n), now.also { now += 3_000 })
        show(0)
        assertFalse(show(1)); assertFalse(show(2))
        assertTrue(show(1)); assertTrue(show(2))
        assertFalse(show(3))
        // Opening the player again still knows them.
        reels.leavePlayer(now)
        show(9)
        assertTrue(show(2))
        assertFalse(show(4))
    }

    @Test fun worksWithOnlyTheScrollDistance() {
        val reels = WatchedReels()
        var now = 0L
        fun move(delta: Int) = reels.onScroll("yt", emptySet(), -1, delta, now.also { now += 3_000 })
        assertFalse(move(page)); assertFalse(move(page))
        assertTrue(move(-page)); assertTrue(move(page))
        assertFalse(move(page))
    }

    @Test fun rememberCountedSavesSettledTokensEvenWhenCurrentWasEmpty() {
        val reels = WatchedReels()
        reels.rememberCounted(reel(42))
        assertTrue(reels.isWatched(reel(42)))
        assertFalse(reels.isWatched(reel(43)))
    }

    @Test fun aNewReelCountsEvenIfScrollEventsWereLost() {
        val reels = WatchedReels()
        reels.onContent("fb", reel(0), 0)
        assertFalse(reels.onScroll("fb", reel(1), -1, page, 3_000))
        assertTrue(reels.onScroll("fb", reel(0), -1, -3 * page, 6_000))
        assertTrue(reels.onScroll("fb", reel(1), -1, page, 9_000))
        assertFalse(reels.onScroll("fb", reel(2), -1, page, 12_000))
    }
}
