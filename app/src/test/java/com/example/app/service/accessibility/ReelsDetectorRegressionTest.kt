package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReelsDetectorRegressionTest {

    private val detector = ReelsDetector()

    @Before
    fun setUp() {
        detector.resetForTest()
    }

    @After
    fun tearDown() {
        detector.resetForTest()
    }

    @Test
    fun rejectsHomeFeedsProfilesAndZeroDisplacementViewPager() {
        val ytHome = ScreenUiContext(
            viewIds = listOf(
                "com.google.android.youtube:id/bottom_bar_container",
                "com.google.android.youtube:id/results",
                "com.google.android.youtube:id/home_tab"
            ),
            textsAndDescriptions = listOf("Home", "Subscriptions", "All", "Shorts", "Play video"),
            classNames = listOf("android.support.v7.widget.RecyclerView")
        )
        assertFalse(
            "YouTube Home with 'Shorts' shelf header must not be misidentified as Shorts player",
            detector.isShortFormFeed(SocialApp.YOUTUBE, ytHome)
        )

        val fbNewsFeed = ScreenUiContext(
            viewIds = listOf("com.facebook.katana:id/feed_story_container"),
            textsAndDescriptions = listOf("News Feed", "Write something here...", "Reels"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            "Scrolled Facebook News Feed must not match Reels viewer",
            detector.isShortFormFeed(SocialApp.FACEBOOK, fbNewsFeed)
        )

        val igHomeFeed = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/row_feed_photo_profile_name"),
            textsAndDescriptions = listOf("Your story", "Liked by user", "Home", "Reels"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            "Instagram Home Feed must not match Reels player",
            detector.isShortFormFeed(SocialApp.INSTAGRAM, igHomeFeed)
        )

        val ttProfile = ScreenUiContext(
            viewIds = listOf("com.zhiliaoapp.musically:id/profile_header"),
            textsAndDescriptions = listOf("Following", "Followers", "Likes", "Edit profile"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            "TikTok Followers/Profile screen must not match For You video player",
            detector.isShortFormFeed(SocialApp.TIKTOK, ttProfile)
        )

        // Confirm YouTube Shorts player first, then test zero-displacement ViewPager scroll
        val ytShortsCtx = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_recycler"),
            textsAndDescriptions = listOf("Like", "Dislike", "Comments"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        assertTrue(detector.isShortFormFeed(SocialApp.YOUTUBE, ytShortsCtx))
        val zeroDisplacement = detector.shouldCountReelScroll(
            packageName = SocialApp.YOUTUBE.primaryPackage,
            uiContext = ytShortsCtx,
            eventClassName = "androidx.viewpager2.widget.ViewPager2",
            fromIndex = 2,
            toIndex = 2,
            scrollX = 0,
            scrollY = 0,
            nowElapsedMs = 5_000L,
            scrollDeltaX = 0,
            scrollDeltaY = 0
        )
        assertFalse(
            "Zero-displacement ViewPager event must not increment Reels count",
            zeroDisplacement
        )
    }
}
