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
    fun `personal mode ignores restored scroll position and counts a real vertical move`() {
        val reel = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@alice", "Morning coffee"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        val pkg = "com.instagram.android"
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 3, 4, 0, 950, 1_000L, requireVerticalMovement = true))
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 3, 4, 0, 950, 3_000L, scrollDeltaY = 4, requireVerticalMovement = true))
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 3, 5, 0, 950, 4_000L, requireVerticalMovement = true))
        assertTrue(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 4, 5, 0, 1_900, 5_000L, scrollDeltaY = 950, requireVerticalMovement = true))
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 4, 5, 0, 1_900, 7_000L, requireVerticalMovement = true))
    }

    @Test
    fun `personal mode ignores non-pager SeekBar scroll without resetting lastObservedScrollY`() {
        val reel = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@alice", "Morning coffee"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        val pkg = "com.instagram.android"
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 0, 1, 0, 950, 1_000L, requireVerticalMovement = true))
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "android.widget.SeekBar", 0, 0, 0, 0, 2_000L, requireVerticalMovement = true))
        assertFalse(detector.shouldCountReelScroll(pkg, reel, "ViewPager2", 0, 1, 0, 950, 4_000L, scrollDeltaY = 0, requireVerticalMovement = true))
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
    fun `one pager target is counted once even if scroll and caption events arrive late`() {
        val first = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@alice", "Morning coffee"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        val second = first.copy(textsAndDescriptions = listOf("Reels", "@bob", "Street food"))
        val pkg = "com.instagram.android"

        assertTrue(detector.shouldCountReelScroll(pkg, first, "ViewPager2", 0, 1, 0, 980, 1_000L))
        assertFalse(detector.shouldCountReelScroll(pkg, first, "ViewPager2", 1, 1, 0, 980, 2_700L))
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, second, 3_500L))
        assertFalse(detector.shouldCountReelScroll(pkg, second, "ViewPager2", 0, 1, 0, 980, 4_200L))
        assertTrue(detector.shouldCountReelScroll(pkg, second, "ViewPager2", 1, 2, 0, 980, 4_300L))
    }

    @Test
    fun `late scroll does not recount a Reel counted from its caption change`() {
        val first = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@alice", "Morning coffee"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        val second = first.copy(textsAndDescriptions = listOf("Reels", "@bob", "Street food"))
        val pkg = "com.instagram.android"

        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, first, 1_000L))
        assertTrue(detector.checkContentAdvanceAndShouldCount(pkg, second, 2_800L))
        assertFalse(detector.shouldCountReelScroll(pkg, second, "ViewPager2", 0, 1, 0, 980, 4_700L))
        assertTrue(detector.shouldCountReelScroll(pkg, second, "ViewPager2", 1, 2, 0, 980, 6_000L))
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
    fun `custom doomscroll limit leaves the twentieth Reel available`() {
        val screen = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Original audio"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        for (threshold in listOf(30, 50, 63)) {
            val customDetector = ReelsDetector()
            for (reel in 1..threshold) {
                val now = 10_000L + reel * 2_000L
                assertTrue(customDetector.shouldCountReelScroll(
                    packageName = "com.instagram.android",
                    uiContext = screen,
                    eventClassName = "androidx.viewpager2.widget.ViewPager2",
                    fromIndex = reel - 1,
                    toIndex = reel,
                    scrollX = 0,
                    scrollY = 1200,
                    nowElapsedMs = now
                ))
                assertEquals(reel == threshold, customDetector.checkAndTriggerDoomscrollBurst(now, threshold))
            }
        }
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

    @Test
    fun `counts YouTube Shorts with bottom nav bar present and Facebook Reels without original audio`() {
        // Real 2025/2026 YouTube Shorts keep bottom nav ("Home", "Shorts", "Subscriptions") in the tree and often hide "Remix"
        val ytShortsWithBottomNav = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Home", "Shorts", "Subscriptions", "@creatorOne", "Like", "Dislike", "Comments", "Share", "Subscribe"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView", "android.view.SurfaceView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = ytShortsWithBottomNav,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 3_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 850
            )
        )

        // Facebook Reels with licensed music/no "Original audio" string and LithoView + Like/Comment/Share
        val fbReelsNoOriginalAudio = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Creator Name", "Follow", "Like", "Comment", "Share"),
            classNames = listOf("com.facebook.litho.LithoView", "androidx.recyclerview.widget.RecyclerView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbReelsNoOriginalAudio,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 6_000L,
                scrollDeltaX = 0,
                scrollDeltaY = 920
            )
        )
    }

    @Test
    fun `counts Litho content-advance transitions without scroll event and avoids double counting`() {
        val reel1 = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Share", "@alice", "Morning coffee routine"),
            classNames = listOf("com.facebook.litho.LithoView", "androidx.viewpager2.widget.ViewPager2")
        )
        // Initial open establishes baseline without counting
        assertFalse(detector.checkContentAdvanceAndShouldCount("com.facebook.katana", reel1, nowElapsedMs = 1_000L))

        // First Short watched past 1s dwell counts once even when only overlay labels change
        val reel1WithOverlayTick = reel1.copy(
            textsAndDescriptions = reel1.textsAndDescriptions + listOf("0:05", "Tap to unmute")
        )
        assertTrue(detector.checkContentAdvanceAndShouldCount("com.facebook.katana", reel1WithOverlayTick, nowElapsedMs = 3_000L))
        // Further overlay ticks on the same Short must NOT recount
        assertFalse(detector.checkContentAdvanceAndShouldCount("com.facebook.katana", reel1WithOverlayTick, nowElapsedMs = 4_000L))

        // Swiping to a different reel replaces @alice + caption -> counts once
        val reel2 = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Share", "@bob", "Street food tour"),
            classNames = listOf("com.facebook.litho.LithoView", "androidx.viewpager2.widget.ViewPager2")
        )
        assertTrue(detector.checkContentAdvanceAndShouldCount("com.facebook.katana", reel2, nowElapsedMs = 5_000L))

        // Immediate second content change within 1.5s debounce must NOT double-count
        val reel2Rapid = reel2.copy(
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Share", "@charlie", "Night train")
        )
        assertFalse(detector.checkContentAdvanceAndShouldCount("com.facebook.katana", reel2Rapid, nowElapsedMs = 5_400L))
    }

    @Test
    fun `messengers search and browsers ignore short video pager events`() {
        val feed = ScreenUiContext(
            viewIds = listOf("reel_video_pager"),
            textsAndDescriptions = listOf("Like", "Comment", "Share"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "android.view.SurfaceView")
        )
        for (pkg in listOf("com.facebook.orca", "org.telegram.messenger", "com.android.chrome",
            "com.google.android.googlequicksearchbox", "com.roblox.client")) {
            assertFalse(detector.updateConfirmedContext(pkg, feed, nowElapsedMs = 1_000L))
            assertFalse(detector.shouldCountReelScroll(
                pkg, feed, "androidx.viewpager2.widget.ViewPager2", 0, 1, 0, 900, 2_000L
            ))
        }
    }

    @Test
    fun `counts Facebook Reels tab with SurfaceView and nav bar while rejecting scrolled News Feed`() {
        val fbReelsTab = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Home", "Notifications", "Menu", "Reels", "Follow", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView", "android.view.SurfaceView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbReelsTab,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 980,
                nowElapsedMs = 2_000L
            )
        )

        val fbScrolledNewsFeed = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Home", "Friends", "Notifications", "Menu", "Follow", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbScrolledNewsFeed,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 1,
                toIndex = 2,
                scrollX = 0,
                scrollY = 980,
                nowElapsedMs = 5_000L
            )
        )
    }

    @Test
    fun `personal mode accumulates 120hz small deltas and counts ViewPager index advances`() {
        val igRecyclerReel = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@creator_alpha", "Morning workout"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val pkg = "com.instagram.android"

        // Restored initial position with zero delta establishes baseline without counting
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = pkg,
                uiContext = igRecyclerReel,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 1_000L,
                scrollDeltaY = 0,
                requireVerticalMovement = true
            )
        )

        // Multiple small 120Hz frame deltas (< 24px each) accumulate past the threshold
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = pkg,
                uiContext = igRecyclerReel,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 2,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 2_800L,
                scrollDeltaY = 10,
                requireVerticalMovement = true
            )
        )
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = pkg,
                uiContext = igRecyclerReel,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 2,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 2_816L,
                scrollDeltaY = 10,
                requireVerticalMovement = true
            )
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = pkg,
                uiContext = igRecyclerReel,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 2,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 2_832L,
                scrollDeltaY = 10,
                requireVerticalMovement = true
            )
        )

        // ViewPager2 transitions with scrollY = 0 and scrollDeltaY = 0 also count cleanly after debounce
        val vpDetector = ReelsDetector(debounceMs = 1_500L)
        val ytPagerShorts = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_watch_player"),
            textsAndDescriptions = listOf("Shorts", "Like", "Comment", "Share"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        assertFalse(
            vpDetector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = ytPagerShorts,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 10_000L,
                scrollDeltaY = 0,
                requireVerticalMovement = true
            )
        )
        assertTrue(
            vpDetector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = ytPagerShorts,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 1,
                toIndex = 2,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 12_000L,
                scrollDeltaY = 0,
                requireVerticalMovement = true
            )
        )
        assertTrue(
            vpDetector.shouldCountReelScroll(
                packageName = "com.google.android.youtube",
                uiContext = ytPagerShorts,
                eventClassName = "androidx.viewpager2.widget.ViewPager2",
                fromIndex = 2,
                toIndex = 3,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 14_000L,
                scrollDeltaY = 0,
                requireVerticalMovement = true
            )
        )
    }

    @Test
    fun `virtualized toIndex zero swipe counts with fresh vertical delta after debounce`() {
        val fbReels = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Reels", "Like", "Comment", "Share", "@fb_creator"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbReels,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 0,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 1_000L,
                scrollDeltaY = 180,
                requireVerticalMovement = true
            )
        )
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbReels,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 0,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 3_000L,
                scrollDeltaY = 220,
                requireVerticalMovement = true
            )
        )
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = "com.facebook.katana",
                uiContext = fbReels,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 0,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 5_000L,
                scrollDeltaY = 4,
                requireVerticalMovement = true
            )
        )
    }

    @Test
    fun `content advance ignores single button or ad label toggles on same reel`() {
        val reelOne = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@creator_one", "Morning coffee walk", "Like", "Comment", "Share", "Mute"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        val reelOneToggled = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@creator_one", "Morning coffee walk", "Liked by you", "Comment", "Share", "Unmute", "Sponsored"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        val reelTwo = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/clips_video_container"),
            textsAndDescriptions = listOf("Reels", "@creator_two", "Sunset timelapse at beach", "Like", "Comment", "Share", "Mute"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )

        assertFalse(
            detector.checkContentAdvanceAndShouldCount("com.instagram.android", reelOne, 1_000L)
        )
        // First Short is counted once after >= 1s dwell even if only overlay buttons toggled.
        assertTrue(
            detector.checkContentAdvanceAndShouldCount("com.instagram.android", reelOneToggled, 2_800L)
        )
        // Further overlay toggles on that same Short must NOT count it a second time.
        assertFalse(
            detector.checkContentAdvanceAndShouldCount("com.instagram.android", reelOneToggled, 4_600L)
        )
        assertTrue(
            detector.checkContentAdvanceAndShouldCount("com.instagram.android", reelTwo, 6_400L)
        )
    }

    @Test
    fun `first short counts after 1s dwell without skipping quick second swipe or recounting revisit`() {
        val pkg = "com.google.android.youtube"
        val shortOne = ScreenUiContext(
            viewIds = listOf("$pkg:id/reel_recycler"),
            textsAndDescriptions = listOf("Shorts", "@first_creator", "First funny clip"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val shortTwo = ScreenUiContext(
            viewIds = listOf("$pkg:id/reel_recycler"),
            textsAndDescriptions = listOf("Shorts", "@second_creator", "Second viral clip"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )

        // Not counted immediately on frame 0
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, shortOne, 1_000L))
        assertTrue(detector.remainingFirstReelDwellMs(pkg, 1_400L) > 0L)
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, shortOne, 1_800L))

        // Counted once after >= 1s dwell
        assertTrue(detector.checkContentAdvanceAndShouldCount(pkg, shortOne, 2_100L))
        assertEquals(-1L, detector.remainingFirstReelDwellMs(pkg, 2_200L))
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, shortOne, 4_000L))

        // Quick swipe to Short #2 while Short #1 caption lags must still count Short #2
        assertTrue(
            detector.shouldCountReelScroll(
                packageName = pkg,
                uiContext = shortOne,
                eventClassName = "android.widget.FrameLayout",
                fromIndex = -1,
                toIndex = -1,
                scrollX = 0,
                scrollY = 900,
                nowElapsedMs = 4_200L,
                scrollDeltaY = 900,
                requireVerticalMovement = true
            )
        )
        assertEquals(ReelsDetector.Settle.COUNT, detector.settleScroll(shortTwo, 5_000L))

        // Leaving Shorts and reopening the exact same Short #1 must not recount it
        detector.clearShortFormContext(pkg)
        assertFalse(detector.isRecentlyInShortFormContext(pkg, 5_100L))
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, shortOne, 6_000L))
        assertFalse(detector.checkContentAdvanceAndShouldCount(pkg, shortOne, 8_000L))
    }

    @Test
    fun `explicit non reels youtube screen clears sticky context and resets unnamed pages back`() {
        val pkg = "com.google.android.youtube"
        val unnamedShort = ScreenUiContext(
            viewIds = listOf("$pkg:id/reel_recycler"),
            textsAndDescriptions = listOf("Shorts", "Like", "Dislike", "Comment"),
            classNames = listOf("android.widget.FrameLayout")
        )
        val watchScreen = ScreenUiContext(
            viewIds = listOf("$pkg:id/watch_player", "$pkg:id/video_metadata"),
            textsAndDescriptions = listOf("Up next", "Subscribe"),
            classNames = listOf("android.view.SurfaceView")
        )

        assertTrue(detector.updateConfirmedContext(pkg, unnamedShort, 1_000L))
        // Simulate real unnamed back swipe sequence recorded from YouTube Shorts
        assertFalse(
            detector.shouldCountReelScroll(pkg, unnamedShort, "android.widget.FrameLayout", -1, -1, 0, -704, 3_000L, scrollDeltaY = -704, eventTimeMs = 3_000L)
        )
        assertFalse(
            detector.shouldCountReelScroll(pkg, unnamedShort, "android.widget.FrameLayout", -1, -1, 0, 313, 3_190L, scrollDeltaY = 1_017, eventTimeMs = 3_190L)
        )
        assertFalse(
            detector.shouldCountReelScroll(pkg, unnamedShort, "android.widget.FrameLayout", -1, -1, 0, 0, 3_260L, scrollDeltaY = -313, eventTimeMs = 3_260L)
        )

        assertTrue(detector.isExplicitNonReelsContext(pkg, watchScreen))
        detector.clearShortFormContext(pkg)
        assertFalse(detector.isRecentlyInShortFormContext(pkg, 3_200L))

        // After re-entering Shorts fresh, a forward move must NOT be skipped as a revisit
        assertTrue(detector.updateConfirmedContext(pkg, unnamedShort, 10_000L))
        assertTrue(
            detector.shouldCountReelScroll(pkg, unnamedShort, "android.widget.FrameLayout", -1, -1, 0, 900, 12_000L, scrollDeltaY = 900, eventTimeMs = 12_000L)
        )
    }
}
