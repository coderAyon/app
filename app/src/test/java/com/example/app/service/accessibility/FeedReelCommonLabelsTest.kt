package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Facebook feed cards as recorded on a phone; only the author and the caption tell two Reels apart. */
class FeedReelCommonLabelsTest {
    private val tracker = FeedReelTracker()
    private var now = 10_000L

    private fun card(vararg own: String): List<FeedNode> {
        val texts = own.toList() + listOf(
            "Unseen story", "Hide post", "Reel", "Like button. Double-tap and hold to react to the comment.", "Comment",
            "86 comments", "Share button. Double-tap to share the post.", "Save post", "React", "Mute sound",
            "Home, tab 1 of 6", "Reels, tab 2 of 6", "10 or more new", "3d•Shared with: Public"
        )
        return listOf(
            FeedNode("", 0, 100, 1080, 2100, scrollable = true),
            FeedNode("", 0, 500, 1080, 1600)
        ) + texts.mapIndexed { i, text -> FeedNode(text, 0, 520 + i * 40, 1000, 550 + i * 40) }
    }

    private fun watch(vararg own: String): Int {
        var counted = 0
        repeat(5) {
            now += 500
            val reel = FeedReelFinder.find(card(*own), 1080, 2142, SocialApp.FACEBOOK)
            if (tracker.observe("com.facebook.katana", reel, now) == FeedReelTracker.Result.COUNT) counted++
        }
        return counted
    }

    @Test
    fun differentReelsWithTheSameButtonsAreAllCountedOnce() {
        assertEquals(1, watch("Prothom News", "A grave was opened after 35 years"))
        // For a moment only the buttons are there.
        assertEquals(0, watch())
        assertEquals(1, watch("Sohel Vlogger", "At the victory fair"))
        assertEquals(1, watch("Nature Lover Mukta", "Mustard field"))
        assertEquals(0, watch("Prothom News", "A grave was opened after 35 years"))
    }
}
