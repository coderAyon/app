package com.example.app.service.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReelsDetectorTest {

    private lateinit var detector: ReelsDetector

    @Before
    fun setUp() {
        detector = ReelsDetector(debounceMs = 1_500L)
    }

    @Test
    fun `counts Instagram Reels scroll and enforces 1_5s debounce`() {
        val reelsScreen = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container", "com.instagram.android:id/clips_ufi"),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Original audio"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "androidx.recyclerview.widget.RecyclerView")
        )

        val first = detector.shouldCountReelScroll(
            packageName = "com.instagram.android",
            uiContext = reelsScreen,
            eventClassName = "androidx.recyclerview.widget.RecyclerView",
            fromIndex = 0,
            toIndex = 1,
            scrollX = 0,
            scrollY = 1200,
            nowElapsedMs = 5_000L
        )
        assertTrue(first)

        // Rapid scroll within 1.5s debounce must NOT increment again
        val rapid = detector.shouldCountReelScroll(
            packageName = "com.instagram.android",
            uiContext = reelsScreen,
            eventClassName = "androidx.recyclerview.widget.RecyclerView",
            fromIndex = 1,
            toIndex = 2,
            scrollX = 0,
            scrollY = 1200,
            nowElapsedMs = 5_900L
        )
        assertFalse(rapid)

        // Scroll after >= 1.5s increments properly
        val next = detector.shouldCountReelScroll(
            packageName = "com.instagram.android",
            uiContext = reelsScreen,
            eventClassName = "androidx.recyclerview.widget.RecyclerView",
            fromIndex = 1,
            toIndex = 2,
            scrollX = 0,
            scrollY = 1200,
            nowElapsedMs = 6_550L
        )
        assertTrue(next)
    }

    @Test
    fun `ignores horizontal Instagram Stories tray`() {
        val storiesScreen = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/stories_tray", "com.instagram.android:id/reel_tray"),
            textsAndDescriptions = listOf("Your story"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )

        val counted = detector.shouldCountReelScroll(
            packageName = "com.instagram.android",
            uiContext = storiesScreen,
            eventClassName = "androidx.recyclerview.widget.RecyclerView",
            fromIndex = 0,
            toIndex = 1,
            scrollX = 350,
            scrollY = 0,
            nowElapsedMs = 10_000L
        )
        assertFalse(counted)
    }

    @Test
    fun `counts YouTube Shorts vertical scroll`() {
        val shortsScreen = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_watch_player", "com.google.android.youtube:id/reel_recycler"),
            textsAndDescriptions = listOf("Shorts", "Like", "Dislike", "Comment", "Remix"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )

        val counted = detector.shouldCountReelScroll(
            packageName = "com.google.android.youtube",
            uiContext = shortsScreen,
            eventClassName = "androidx.recyclerview.widget.RecyclerView",
            fromIndex = 2,
            toIndex = 3,
            scrollX = 0,
            scrollY = 980,
            nowElapsedMs = 12_000L
        )
        assertTrue(counted)
    }

    @Test
    fun `counts TikTok and Facebook Reels vertical scrolls`() {
        val tiktokScreen = ScreenUiContext(
            viewIds = listOf("com.zhiliaoapp.musically:id/viewpager"),
            textsAndDescriptions = listOf("For You", "Following", "Like", "Comment", "Share"),
            classNames = listOf("com.ss.android.ugc.aweme.common.widget.VerticalViewPager")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.zhiliaoapp.musically",
                uiContext = tiktokScreen,
                eventClassName = "VerticalViewPager",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 1400,
                nowElapsedMs = 2_000L
            )
        )

        val fbScreen = ScreenUiContext(
            viewIds = listOf("com.facebook.katana:id/fb_reels_container"),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Share", "Original audio"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbScreen,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 1100,
                nowElapsedMs = 4_000L
            )
        )
    }

    @Test
    fun `triggers doomscroll burst at 20 rapid reels and respects cooldown`() {
        val reelsScreen = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Original audio"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )

        var nowMs = 10_000L
        for (i in 1..19) {
            val counted = detector.shouldCountReelScroll(
                packageName = "com.instagram.android",
                uiContext = reelsScreen,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = i - 1,
                toIndex = i,
                scrollX = 0,
                scrollY = 1200,
                nowElapsedMs = nowMs
            )
            assertTrue(counted)
            assertFalse(detector.checkAndTriggerDoomscrollBurst(nowMs))
            nowMs += 2_000L
        }

        assertEquals(19, detector.recentScrollCountInWindow())

        // 20th reel within 10-minute window triggers doomscroll burst
        val twentieth = detector.shouldCountReelScroll(
            packageName = "com.instagram.android",
            uiContext = reelsScreen,
            eventClassName = "androidx.viewpager2.widget.ViewPager2",
            fromIndex = 19,
            toIndex = 20,
            scrollX = 0,
            scrollY = 1200,
            nowElapsedMs = nowMs
        )
        assertTrue(twentieth)
        assertTrue(detector.checkAndTriggerDoomscrollBurst(nowMs))

        // During 15-minute cooldown, additional scrolls do not immediately re-trigger
        nowMs += 2_000L
        detector.shouldCountReelScroll(
            packageName = "com.instagram.android",
            uiContext = reelsScreen,
            eventClassName = "androidx.viewpager2.widget.ViewPager2",
            fromIndex = 20,
            toIndex = 21,
            scrollX = 0,
            scrollY = 1200,
            nowElapsedMs = nowMs
        )
        assertFalse(detector.checkAndTriggerDoomscrollBurst(nowMs))
    }

    @Test
    fun `counts Snapchat Spotlight and generic short-video feeds`() {
        val snapSpotlight = ScreenUiContext(
            viewIds = listOf("com.snapchat.android:id/spotlight_feed"),
            textsAndDescriptions = listOf("Spotlight", "Subscribe", "Share"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.snapchat.android",
                uiContext = snapSpotlight,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 1200,
                nowElapsedMs = 3_000L
            )
        )

        val unknownReelsApp = ScreenUiContext(
            viewIds = listOf("com.example.reelsviewer:id/short_video_pager"),
            textsAndDescriptions = listOf("Like", "Comment", "Share"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "android.view.SurfaceView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.example.shortreels",
                uiContext = unknownReelsApp,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 1100,
                nowElapsedMs = 6_000L
            )
        )

        // Strictly horizontal ViewPager swipe even with index change must NOT count as a Reel scroll
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = "com.snapchat.android",
                uiContext = snapSpotlight,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 500,
                scrollY = 0,
                nowElapsedMs = 9_000L
            )
        )
    }

    @Test
    fun `avoids false YouTube comment false positive and prioritizes active Instagram clips container`() {
        val youtubeRegularVideoComments = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player"),
            textsAndDescriptions = listOf("Shorts", "Like", "Comment", "Subscribe"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = youtubeRegularVideoComments,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 2,
                scrollX = 0,
                scrollY = 600,
                nowElapsedMs = 20_000L
            )
        )

        val instagramReelsWithOffscreenTray = ScreenUiContext(
            viewIds = listOf(
                "com.instagram.android:id/reel_tray",
                "com.instagram.android:id/clips_video_container"
            ),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Original audio"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.instagram.android",
                uiContext = instagramReelsWithOffscreenTray,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 1200,
                nowElapsedMs = 24_000L
            )
        )
    }

    @Test
    fun `counts API 28+ scrollDeltaY when scrollY is zero and preserves 45s sticky Reels context`() {
        val shortsNoRemix = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_recycler"),
            textsAndDescriptions = listOf("Shorts", "Like", "Dislike", "Comment", "Subscribe"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = shortsNoRemix,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 1_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 1280
            )
        )

        // Watching a 25s Reel causes UI controls to fade out on Facebook Litho trees;
        // sticky context up to 45s must allow the next scroll to still count.
        val fbInitial = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Share", "Original audio"),
            classNames = listOf("com.facebook.litho.widget.LithoRecyclerView")
        )
        assertTrue(
            detector.updateConfirmedContext("com.facebook.katana", fbInitial, nowElapsedMs = 10_000L)
        )
        val fbFadedControls = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = emptyList(),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "android.view.SurfaceView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbFadedControls,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 1,
                toIndex = 2,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 36_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 980
            )
        )
    }

    @Test
    fun `ignores comment drawer scrolls and clears sticky context on intra-app regular navigation`() {
        val shorts = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_recycler"),
            textsAndDescriptions = listOf("Shorts", "Like", "Dislike", "Comment", "Remix"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertTrue(detector.updateConfirmedContext("com.google.android.youtube", shorts, nowElapsedMs = 5_000L))

        val commentsDrawer = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/comments_list"),
            textsAndDescriptions = listOf("Comments", "Top comments", "Add a comment..."),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = commentsDrawer,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 1,
                toIndex = 4,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 8_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 800
            )
        )

        val watchPage = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player"),
            textsAndDescriptions = listOf("Up next", "Subscribe"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(detector.updateConfirmedContext("com.google.android.youtube", watchPage, nowElapsedMs = 12_000L))
        assertFalse(detector.isRecentlyInShortFormContext("com.google.android.youtube", nowElapsedMs = 12_500L))
    }

    @Test
    fun `counts settled RecyclerView transitions where fromIndex equals toIndex and obfuscated Facebook Litho surface`() {
        val shorts = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Shorts", "Like", "Dislike", "Comment", "Subscribe"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        // First settle at index 0 (scrollDeltaY == 0, fromIndex == toIndex == 0): establishes index baseline + waits for swipe
        assertTrue(detector.updateConfirmedContext("com.google.android.youtube", shorts, nowElapsedMs = 1_000L))
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = shorts,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 0,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 2_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 18
            )
        )
        // Settled swipe to index 1 (fromIndex == 1 == toIndex, scrollDeltaY == 0 after coalescing) must STILL count!
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = shorts,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 1,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 4_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 0
            )
        )

        // Obfuscated Facebook Litho Reels container with SurfaceView & Following creator
        val obfuscatedFbReels = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Following", "Like", "Comment", "Share"),
            classNames = listOf("X.0Ab", "android.view.SurfaceView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = obfuscatedFbReels,
                eventClassName = "X.0Ab",
                fromIndex = 0,
                toIndex = 0,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 7_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 120
            )
        )
    }
}
