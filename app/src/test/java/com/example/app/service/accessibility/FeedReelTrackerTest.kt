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

    @Test fun findsCardsThatOnlyCarryTheReelsMark() {
        val card = FeedNode("", 0, 600, 1080, 1700)
        val caption = FeedNode("Morning in Dhaka", 20, 1500, 900, 1560)
        val found = find(card, FeedNode("Reels", 200, 640, 320, 690), caption)
        assertTrue("morning in dhaka" in found!!.details)
        assertNotNull(find(card, FeedNode("Rakib Hasan, 2 hrs ago, Reels, Shared with: Public", 20, 610, 1060, 700), caption))
        assertNotNull(find(card, FeedNode("", 0, 700, 1080, 1500, reelView = true), caption))
        // Bottom bar, a photo about something else, and a tray of previews.
        assertNull(find(card, FeedNode("Reels", 0, 2210, 200, 2300), caption))
        assertNull(find(card, FeedNode("Fishing reels for sale", 20, 610, 1060, 700), caption))
        assertNull(find(card, FeedNode("Reels", 20, 610, 200, 660), FeedNode("A", 20, 700, 500, 1600), FeedNode("B", 520, 700, 1000, 1600)))
    }

    /** Facebook on the A50: the list reaches under the bottom bar, whose second tab is called "Reels". */
    @Test fun aTabBarOverTheListDoesNotTurnAPhotoIntoAReel() {
        val list = FeedNode("", 0, 83, 1080, 2142, scrollable = true)
        val photo = FeedNode("Photo", 0, 1100, 1080, 2142)
        val names = listOf("Home", "Reels", "Friends", "Marketplace", "Notifications", "Profile")
        val tabs = names.mapIndexed { i, name -> FeedNode("$name, tab ${i + 1} of 6", i * 180, 2091, (i + 1) * 180, 2142) }
        assertNull(FeedReelFinder.find(listOf(list, photo) + tabs, width, height, SocialApp.FACEBOOK))
        // A post that says it is a Reel is still found above the same bar.
        val label = FeedNode("Rakib Hasan, Reels, Shared with: Public", 20, 1110, 1060, 1180)
        assertNotNull(FeedReelFinder.find(listOf(list, photo, label) + tabs, width, height, SocialApp.FACEBOOK))
    }

    /** Boxes read from Facebook on the A50, where every video in the feed is called "Reel". */
    @Test fun onlyAnUprightVideoThatIsNoAdvertCounts() {
        val list = FeedNode("", 0, 83, 1080, 2225, scrollable = true)
        fun at(vararg nodes: FeedNode) = FeedReelFinder.find(listOf(list) + nodes, width, height, SocialApp.FACEBOOK)
        val header = FeedNode("12h•Shared with: Public", 144, 216, 264, 254)
        val adHeader = FeedNode("Ad•Shared with: Public", 144, 216, 264, 254)
        // An upright Reel between the posts.
        assertNotNull(at(header, FeedNode("Reel", 0, 399, 1080, 1750)))
        // The same shape as an advert, by its header or by its footer.
        assertNull(at(adHeader, FeedNode("Reel", 0, 399, 1080, 1750)))
        assertNull(at(FeedNode("Reel", 0, 399, 1080, 1750), FeedNode("Shared link: App store, Shop", 0, 1751, 1080, 1866)))
        // A square advert, a wide news clip, and a video that is half scrolled away.
        assertNull(at(FeedNode("Ad•Shared with: Public", 144, 578, 249, 616), FeedNode("Reel", 0, 720, 1080, 1800)))
        assertNull(at(header, FeedNode("Reel", 0, 700, 1080, 1380)))
        assertNull(at(FeedNode("Reel", 0, 83, 1080, 1134)))
        // The title of the row of previews next to a post with a picture.
        assertNull(at(FeedNode("Photo", 0, 399, 1080, 1861), FeedNode("Reels", 0, 1700, 1080, 1796), FeedNode("Reels", 96, 1725, 500, 1772)))
        // The next post is an advert, this one is not.
        assertNotNull(at(header, FeedNode("Reel", 0, 399, 1080, 1750), FeedNode("Ad•Shared with: Public", 144, 2010, 264, 2048)))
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
