package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedReelTrackerTest {
    private val width = 1080
    private val height = 2340
    private val feedList = FeedNode("", 0, 200, 1080, 2200, scrollable = true)
    private val wrapper = FeedNode("", 0, 180, 1080, 2210)

    private fun find(vararg nodes: FeedNode) =
        FeedReelFinder.find(listOf(feedList, wrapper) + nodes, width, height)

    private fun reel(label: String = "View reel by Rakib", caption: String = "Morning in Dhaka", top: Int = 600) = arrayOf(
        FeedNode("", 0, top, 1080, top + 1100),
        FeedNode(label, 20, top + 10, 1060, top + 80),
        FeedNode(caption, 20, top + 900, 900, top + 960),
        FeedNode("Like", 20, top + 1000, 200, top + 1060)
    )

    @Test fun findsReelBetweenPosts() {
        val found = find(*reel())
        assertEquals("view reel by rakib", found?.label)
        assertEquals(setOf("morning in dhaka"), found?.details)
        assertNotNull(find(FeedNode("Reel by dailynews. 2,113 likes", 0, 700, 1080, 1900)))
    }

    @Test fun ignoresPostsTraysAndPeekingCards() {
        assertNull(find(FeedNode("Photo by dailynews", 0, 600, 1080, 1700)))
        assertNull(find(FeedNode("", 0, 600, 1080, 1700), FeedNode("Reels", 0, 2210, 200, 2300)))
        // Label inside the list, but no card of its own.
        assertNull(find(FeedNode("View reel by Rakib", 20, 900, 1060, 960)))
        // Horizontal tray of thumbnails.
        assertNull(find(
            FeedNode("", 0, 600, 1080, 1400),
            FeedNode("View reel by A", 20, 620, 500, 1380), FeedNode("View reel by B", 520, 620, 1000, 1380)
        ))
        assertNull(find(*reel(top = 1900)))
    }

    @Test fun recognisesOnlyRealLabels() {
        for (text in listOf("Reel by nasa", "Watch reel by A", "Rakib's reel", "Rakib shared a reel", "Watch full reel", "রিল দেখুন"))
            assertTrue(text, FeedReelFinder.isReelLabel(text))
        for (text in listOf("Reels", "Reels and short videos", "Fishing reel for sale", "এপ্রিল দেখুন", "Create reel"))
            assertFalse(text, FeedReelFinder.isReelLabel(text))
    }

    @Test fun countsOnceAfterStayingOnScreen() {
        val tracker = FeedReelTracker()
        val first = find(*reel())
        assertEquals(FeedReelTracker.Result.WAIT, tracker.observe("fb", first, 1_000))
        assertEquals(FeedReelTracker.Result.WAIT, tracker.observe("fb", first, 1_500))
        assertEquals(FeedReelTracker.Result.NONE, tracker.observe("fb", null, 1_700))
        assertEquals(FeedReelTracker.Result.COUNT, tracker.observe("fb", first, 2_050))
        assertEquals(FeedReelTracker.Result.NONE, tracker.observe("fb", first, 4_000))
        // Scrolled past, then back up.
        tracker.observe("fb", null, 6_000)
        assertEquals(FeedReelTracker.Result.NONE, tracker.observe("fb", find(*reel(top = 700)), 9_000))
        // Another Reel by the same page.
        val second = find(*reel(caption = "Evening in Sylhet"))
        assertEquals(FeedReelTracker.Result.WAIT, tracker.observe("fb", second, 10_000))
        assertEquals(FeedReelTracker.Result.COUNT, tracker.observe("fb", second, 11_000))
    }

    @Test fun reelFlickedPastIsNotCounted() {
        val tracker = FeedReelTracker()
        tracker.observe("fb", find(*reel()), 1_000)
        tracker.observe("fb", null, 1_800)
        assertEquals(FeedReelTracker.Result.WAIT, tracker.observe("fb", find(*reel()), 2_600))
    }

    @Test fun instagramHomeFeedIsNotTheReelsPlayer() {
        val nav = listOf("com.instagram.android:id/feed_tab", "com.instagram.android:id/clips_tab")
        val texts = listOf("Rakib", "Like", "Comment", "Share", "Original audio", "Reels", "Home", "Profile")
        val classes = listOf("androidx.recyclerview.widget.RecyclerView", "android.view.TextureView")
        fun isPlayer(vararg ids: String) = ReelsDetector().isShortFormFeed(
            SocialApp.INSTAGRAM, ScreenUiContext(nav + ids.map { "com.instagram.android:id/$it" }, texts, classes)
        )
        assertFalse(isPlayer())
        assertFalse(isPlayer("row_feed_button_like", "clips_audio_attribution"))
        assertTrue(isPlayer("clips_viewer_view_pager", "clips_video_container"))
    }
}
