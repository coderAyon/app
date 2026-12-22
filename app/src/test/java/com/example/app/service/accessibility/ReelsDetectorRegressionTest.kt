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

    @Test
    fun rejectsScrolledNewsFeedNormalAndInlineVideoPostsForBothModes() {
        // 1. Facebook News Feed normal photo/page post scrolled down past the top composer/header
        val fbScrolledNormalPost = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Tech Page", "Follow", "May be an image of smartphone", "See more", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            "Scrolled Facebook News Feed normal post must not count in Child/Remote mode",
            detector.shouldCountReelScroll(
                packageName = SocialApp.FACEBOOK.primaryPackage,
                uiContext = fbScrolledNormalPost,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 2,
                toIndex = 3,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 3_000L,
                scrollDeltaY = 900,
                requireVerticalMovement = false
            )
        )
        assertFalse(
            "Scrolled Facebook News Feed normal post must not count in Personal mode",
            detector.shouldCountReelScroll(
                packageName = SocialApp.FACEBOOK.primaryPackage,
                uiContext = fbScrolledNormalPost,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 3,
                toIndex = 4,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 6_000L,
                scrollDeltaY = 920,
                requireVerticalMovement = true
            )
        )
        assertFalse(
            "Scrolled Facebook News Feed content change must not count as Reels in Child/Remote mode",
            detector.checkContentAdvanceAndShouldCount(SocialApp.FACEBOOK.primaryPackage, fbScrolledNormalPost, 9_000L)
        )

        // 2. Facebook News Feed post containing an inline autoplay video + Reels shelf card / Mute button
        val fbInlineVideoFeedPost = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Home", "Friends", "Notifications", "Menu", "Reels and short videos", "Mute", "Follow", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView", "android.view.SurfaceView")
        )
        assertFalse(detector.isShortFormFeed(SocialApp.FACEBOOK, fbInlineVideoFeedPost))

        // 3. Instagram Home Feed post scrolled past Stories bar (with bottom nav "Reels" tab visible)
        val igScrolledHomePost = ScreenUiContext(
            viewIds = listOf("com.instagram.android:id/media_group"),
            textsAndDescriptions = listOf("Photo by dailynews", "Liked by alex and others", "View all 12 comments", "Home", "Search", "Reels", "Profile", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(detector.isShortFormFeed(SocialApp.INSTAGRAM, igScrolledHomePost))
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = SocialApp.INSTAGRAM.primaryPackage,
                uiContext = igScrolledHomePost,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 4,
                toIndex = 5,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 12_000L,
                scrollDeltaY = 880,
                requireVerticalMovement = true
            )
        )

        // 4. Exiting Facebook Reels directly back into mid-scroll News Feed must immediately clear sticky Reels context
        val fbReelsPlayer = ScreenUiContext(
            viewIds = listOf("com.facebook.katana:id/fb_reels_container"),
            textsAndDescriptions = listOf("Reels", "Original audio", "Like", "Comment", "Share"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2")
        )
        assertTrue(detector.updateConfirmedContext(SocialApp.FACEBOOK.primaryPackage, fbReelsPlayer, 20_000L))
        assertTrue(detector.isRecentlyInShortFormContext(SocialApp.FACEBOOK.primaryPackage, 20_500L))
        val returnedToFeedPost = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("John Doe", "Morning walk", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            detector.shouldCountReelScroll(
                packageName = SocialApp.FACEBOOK.primaryPackage,
                uiContext = returnedToFeedPost,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 23_000L,
                scrollDeltaY = 950,
                requireVerticalMovement = false
            )
        )
        assertFalse(detector.isRecentlyInShortFormContext(SocialApp.FACEBOOK.primaryPackage, 23_100L))

        // 5. YouTube Home feed containing an embedded Shorts shelf (shorts_container) must still reject Home chrome
        val ytHomeShortsShelf = ScreenUiContext(
            viewIds = listOf(
                "com.google.android.youtube:id/home_tab",
                "com.google.android.youtube:id/filter_bar",
                "com.google.android.youtube:id/shorts_container"
            ),
            textsAndDescriptions = listOf("Home", "Shorts", "Like", "Dislike", "Comments"),
            classNames = listOf("android.support.v7.widget.RecyclerView")
        )
        assertFalse(
            "YouTube Home Feed with embedded Shorts shelf must NOT count as Shorts Player",
            detector.isShortFormFeed(SocialApp.YOUTUBE, ytHomeShortsShelf)
        )

        // 6. YouTube Comments drawer ('Comments' + 'Top'/'Newest') must suppress reel swipe counting
        val ytCommentDrawer = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_watch_player"),
            textsAndDescriptions = listOf("Comments", "Top", "Newest", "Like"),
            classNames = listOf("android.support.v7.widget.RecyclerView")
        )
        assertFalse(
            "Scrolling comments inside YouTube Shorts comment drawer must not count as new Reels",
            detector.shouldCountReelScroll(
                packageName = SocialApp.YOUTUBE.primaryPackage,
                uiContext = ytCommentDrawer,
                eventClassName = "android.support.v7.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 3,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 30_000L,
                scrollDeltaY = 400,
                requireVerticalMovement = false
            )
        )
    }

    @Test
    fun acceptsYouTubeShortsWithChromeAndSearchLabelsWhileRejectingWatch() {
        val ytShortsWithChrome = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf(
                "Search YouTube",
                "Action menu",
                "Go to channel @creator_daily",
                "Like",
                "Dislike",
                "Comment",
                "Share",
                "Remix",
                "Home",
                "Shorts",
                "Subscriptions",
                "You"
            ),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView", "android.view.SurfaceView")
        )
        assertTrue(
            "YouTube Shorts with Search/Action menu/Go to channel and engagement rail must be detected",
            detector.isShortFormFeed(SocialApp.YOUTUBE, ytShortsWithChrome)
        )

        val ytRegularWatch = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player"),
            textsAndDescriptions = listOf("Up next", "Autoplay", "Comments", "Share"),
            classNames = listOf("android.view.SurfaceView")
        )
        assertFalse(
            "Regular YouTube watch_player must remain rejected",
            detector.isShortFormFeed(SocialApp.YOUTUBE, ytRegularWatch)
        )
    }

    @Test
    fun acceptsFacebookReelsSeeMoreSponsoredAndFullScreenWithoutReelsLabel() {
        val fbSponsoredReels = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("See more", "Sponsored", "Original audio", "Like", "Comment", "Share", "@brand_reel"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "android.view.SurfaceView")
        )
        assertTrue(
            "Facebook Reels with See more / Sponsored must still be detected",
            detector.isShortFormFeed(SocialApp.FACEBOOK, fbSponsoredReels)
        )

        val fbFullScreenNoReelsWord = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Like", "Comment", "Share", "Follow", "@street_food_vlog", "Morning street tour"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "android.view.SurfaceView")
        )
        assertTrue(
            "Full-screen Facebook Reels without literal 'Reels' label must still be detected",
            detector.isShortFormFeed(SocialApp.FACEBOOK, fbFullScreenNoReelsWord)
        )
    }

    @Test
    fun acceptsInstagramReelsTabWithoutClipsIdsAndTikTokObfuscatedIds() {
        val igLiteReelsTab = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("Home", "Search", "Create", "Reels", "Profile", "Like", "Comment", "Share", "@dance_crew"),
            classNames = listOf("androidx.viewpager2.widget.ViewPager2", "android.view.SurfaceView")
        )
        assertTrue(
            "Instagram Reels tab with SurfaceView and bottom nav must be detected even without clips_ IDs",
            detector.isShortFormFeed(SocialApp.INSTAGRAM, igLiteReelsTab)
        )

        val tikTokObfuscated = ScreenUiContext(
            viewIds = listOf("com.zhiliaoapp.musically:id/a1b", "com.zhiliaoapp.musically:id/c2d"),
            textsAndDescriptions = listOf("Following", "For You", "Like", "Comment", "Share", "@tiktok_creator"),
            classNames = listOf("androidx.viewpager.widget.ViewPager", "android.view.SurfaceView")
        )
        assertTrue(
            "TikTok with obfuscated resource IDs must still be detected",
            detector.isShortFormFeed(SocialApp.TIKTOK, tikTokObfuscated)
        )
    }

    @Test
    fun rejectsFacebookNewsFeedInlineSponsoredAdAndYouTubeWatchWithCachedShorts() {
        val fbInlineAd = ScreenUiContext(
            viewIds = listOf("android:id/list"),
            textsAndDescriptions = listOf(
                "Like button. Double-tap and hold to react to the comment.",
                "Comment, 13 comments",
                "Share button. Double-tap to share the post.",
                "Save post",
                "Comment publicly as user",
                "Ad•Shared with: Public",
                "More options for Circle Network's post",
                "Hide Ad",
                "Reel",
                "Mute sound",
                "Shared link: MESSENGER",
                "Send message"
            ),
            classNames = listOf("androidx.viewpager.widget.ViewPager", "androidx.recyclerview.widget.RecyclerView")
        )
        assertFalse(
            "Facebook News Feed inline sponsored Reel ad must NOT be counted as Reels",
            detector.isShortFormFeed(SocialApp.FACEBOOK, fbInlineAd)
        )

        val fbRealReels = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf(
                "Reels",
                "Create reel",
                "Open your library",
                "View Creator's reels",
                "Like button. Double-tap and hold to react.",
                "119K reactions",
                "622 comments",
                "Share, 2.4k shares",
                "Save, 2.9k saves",
                "Reels, tab 2 of 6"
            ),
            classNames = listOf("androidx.viewpager.widget.ViewPager", "androidx.recyclerview.widget.RecyclerView")
        )
        assertTrue(
            "Real Facebook Reels viewer must continue to be detected",
            detector.isShortFormFeed(SocialApp.FACEBOOK, fbRealReels)
        )

        val ytWatchWithCachedReel = ScreenUiContext(
            viewIds = listOf(
                "com.google.android.youtube:id/watch_player",
                "com.google.android.youtube:id/video_metadata_layout",
                "com.google.android.youtube:id/watch_list",
                "com.google.android.youtube:id/reel_watch_player"
            ),
            textsAndDescriptions = listOf("Like", "Dislike", "Comments", "Share", "Subscribe"),
            classNames = listOf("android.view.SurfaceView", "android.support.v7.widget.RecyclerView")
        )
        assertFalse(
            "Regular YouTube Watch page with cached Shorts fragment must NOT count as Shorts",
            detector.isShortFormFeed(SocialApp.YOUTUBE, ytWatchWithCachedReel)
        )
    }

    @Test
    fun countsModernFacebookReelsWithInlineAddACommentBarButRejectsOpenCommentDrawer() {
        val fbReelInlineComposer = ScreenUiContext(
            viewIds = listOf("com.facebook.katana:id/(name removed)"),
            textsAndDescriptions = listOf(
                "Reel",
                "Video",
                "View Vicky Chauhan's reels",
                "Vicky Chauhan · Original audio",
                "Vicky Chauhan, privacy setting Public. View profile",
                "Follow",
                "Chatgpt in 2099 #cybersecurity #coding #ai",
                "Like button. Double-tap and hold to react.",
                "46K reactions",
                "441 comments",
                "Share, 1.2k shares",
                "Save, 4.4k saves",
                "More options",
                "Add a Comment",
                "Add a comment",
                "Mention",
                "FbShortsComposerAttachmentComponentSpec_STICKER",
                "Add a GIF"
            ),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView", "android.view.ViewGroup")
        )
        val fbReelInlineComposerNext = fbReelInlineComposer.copy(
            textsAndDescriptions = fbReelInlineComposer.textsAndDescriptions.map {
                when {
                    it.contains("Vicky Chauhan") -> it.replace("Vicky Chauhan", "Farhan")
                    it.contains("Chatgpt") -> "Narayanganj street tour #reels"
                    else -> it
                }
            }
        )
        assertTrue(
            "Modern Facebook Reel with inline 'Add a comment' bar must be detected",
            detector.isShortFormFeed(SocialApp.FACEBOOK, fbReelInlineComposer)
        )
        assertTrue(
            "First real Facebook Reel swipe with inline composer bar must count",
            detector.shouldCountReelScroll(
                packageName = SocialApp.FACEBOOK.primaryPackage,
                uiContext = fbReelInlineComposer,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 0,
                toIndex = 1,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 40_000L,
                scrollDeltaY = 1_200,
                requireVerticalMovement = false
            )
        )
        assertTrue(
            "Second real Facebook Reel swipe with inline composer bar must count",
            detector.shouldCountReelScroll(
                packageName = SocialApp.FACEBOOK.primaryPackage,
                uiContext = fbReelInlineComposerNext,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 1,
                toIndex = 2,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 43_000L,
                scrollDeltaY = 1_200,
                requireVerticalMovement = false
            )
        )

        val fbOpenCommentDrawer = fbReelInlineComposer.copy(
            textsAndDescriptions = fbReelInlineComposer.textsAndDescriptions + listOf("Most relevant", "All comments")
        )
        assertFalse(
            "Scrolling inside an open Facebook comment drawer must NOT count as a new Reel",
            detector.shouldCountReelScroll(
                packageName = SocialApp.FACEBOOK.primaryPackage,
                uiContext = fbOpenCommentDrawer,
                eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = 2,
                toIndex = 3,
                scrollX = 0,
                scrollY = 0,
                nowElapsedMs = 46_000L,
                scrollDeltaY = 900,
                requireVerticalMovement = false
            )
        )
    }
}
