package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp
import com.example.app.domain.model.StudyContentClassifier
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** YouTube keeps the empty view "reel_time_bar" on its Home feed after Shorts were watched. */
class YouTubeHomeAfterShortsTest {
    private val youtube = "com.google.android.youtube"
    private val frame = listOf("action_bar_root", "content", "more_drawer_container", "reel_time_bar", "bottom_bar_container",
        "watch_while_layout_coordinator_layout", "pivot_bar", "pane_fragment_container", "appbar_layout", "toolbar")
    private val classes = listOf("android.widget.FrameLayout", "androidx.recyclerview.widget.RecyclerView")
    private fun screen(ids: List<String>, texts: List<String>) = ScreenUiContext(ids.map { "$youtube:id/$it" }, texts, classes)

    private val home = screen(
        frame + listOf("tabs_bar_view", "home_tabs_bar_host", "youtube_logo", "home_tabs_bar", "results"),
        listOf("Home", "Shorts", "Create", "You", "YouTube", "Notifications", "Search", "Ek Patiler Songshar", "Like", "Comments", "Save")
    )
    private val loading = screen(frame, emptyList())
    private val shorts = screen(
        frame + listOf("reel_watch_fragment_root", "reel_watch_player", "reel_recycler", "reel_player_page_container"),
        listOf("Home", "Shorts", "Create", "You")
    )

    @Test
    fun onlyThePlayerItselfIsShorts() {
        val detector = ReelsDetector()
        assertTrue(detector.isShortFormFeed(SocialApp.YOUTUBE, shorts))
        assertFalse(detector.isShortFormFeed(SocialApp.YOUTUBE, home))
        assertFalse(detector.isShortFormFeed(SocialApp.YOUTUBE, loading))
        assertTrue(StudyContentClassifier.isYouTubeShortsContext(shorts))
        assertFalse(StudyContentClassifier.isYouTubeShortsContext(home))
    }

    @Test
    fun goingHomeEndsTheShortsStateAndTheFeedIsNotCounted() {
        val detector = ReelsDetector()
        assertTrue(detector.updateConfirmedContext(youtube, shorts, 1_000L))
        detector.updateConfirmedContext(youtube, home, 2_000L)
        assertFalse(detector.isRecentlyInShortFormContext(youtube, 2_100L))
        repeat(15) {
            assertFalse(detector.shouldCountReelScroll(
                packageName = youtube, uiContext = home, eventClassName = "androidx.recyclerview.widget.RecyclerView",
                fromIndex = it, toIndex = it + 2, scrollX = 0, scrollY = 0, nowElapsedMs = 3_000L + it * 800L,
                scrollDeltaY = 900, requireVerticalMovement = true
            ))
        }
    }
}
