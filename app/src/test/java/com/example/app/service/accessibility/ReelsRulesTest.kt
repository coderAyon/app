package com.example.app.service.accessibility

import com.example.app.domain.model.SocialApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsRulesTest {
    private val detector = ReelsDetector()
    private fun screen(ids: List<String> = emptyList(), texts: List<String> = emptyList()) =
        ScreenUiContext(ids, texts, emptyList())

    private fun use(vararg fields: Pair<String, Any?>) {
        ReelsRules.current = ReelsRules.parse(mapOf("facebook" to mapOf(*fields)))
    }

    @After
    fun tearDown() {
        ReelsRules.current = ReelsRules()
    }

    @Test
    fun noRulesLeaveEveryDecisionToTheApp() {
        assertNull(ReelsRules().isPlayer(SocialApp.FACEBOOK, screen(texts = listOf("reels"))))
        assertEquals(ReelsRules(), ReelsRules.parse(emptyMap()))
    }

    @Test
    fun newPlayerIdIsRecognisedOnlyForItsApp() {
        val renamed = screen(ids = listOf("com.facebook.katana:id/Video_Loop_Root"))
        assertFalse(detector.isShortFormFeed(SocialApp.FACEBOOK, renamed))
        use("playerIds" to listOf("video_loop_root"))
        assertTrue(detector.isShortFormFeed(SocialApp.FACEBOOK, renamed))
        assertFalse(detector.isShortFormFeed(SocialApp.INSTAGRAM, renamed))
    }

    @Test
    fun allPartsOfATextLineAreNeeded() {
        use("playerTexts" to listOf("loop by + turn sound on"))
        assertTrue(detector.isShortFormFeed(SocialApp.FACEBOOK, screen(texts = listOf("Loop by Rafi", "Turn sound on"))))
        assertFalse(detector.isShortFormFeed(SocialApp.FACEBOOK, screen(texts = listOf("Loop by Rafi"))))
    }

    @Test
    fun exclusionWinsAndClearsTheReelsScreen() {
        use("playerIds" to listOf("video_loop_root"), "notPlayerTexts" to listOf("live now"))
        val player = screen(ids = listOf("id/video_loop_root"))
        assertTrue(detector.updateConfirmedContext("com.facebook.katana", player, 1_000L))
        val live = screen(ids = listOf("id/video_loop_root"), texts = listOf("Live now"))
        assertFalse(detector.updateConfirmedContext("com.facebook.katana", live, 1_500L))
        assertFalse(detector.isRecentlyInShortFormContext("com.facebook.katana", 1_600L))
    }

    @Test
    fun newFeedMarkMakesACardCount() {
        val nodes = listOf(
            FeedNode("", 0, 200, 1080, 2200, scrollable = true),
            FeedNode("", 0, 400, 1080, 1700),
            FeedNode("Loops · Rafi Ahmed", 40, 420, 900, 480)
        )
        assertNull(FeedReelFinder.find(nodes, 1080, 2400, SocialApp.FACEBOOK))
        use("feedMarks" to listOf("Loops"))
        assertNotNull(FeedReelFinder.find(nodes, 1080, 2400, SocialApp.FACEBOOK))
        assertNull(FeedReelFinder.find(nodes, 1080, 2400, SocialApp.INSTAGRAM))
    }

    @Test
    fun brokenDocumentsAreHarmless() {
        val rules = ReelsRules.parse(
            mapOf(
                "facebook" to mapOf("playerIds" to listOf("", " a", 5, null, "x".repeat(200)), "playerTexts" to listOf("+", "ab+cd")),
                "instagram" to "text",
                "unknown" to mapOf("playerIds" to listOf("everything"))
            )
        )
        assertNull(rules.isPlayer(SocialApp.FACEBOOK, screen(listOf("a", "x"), listOf("abcd", ""))))
        assertNull(rules.isPlayer(SocialApp.INSTAGRAM, screen(listOf("everything"))))
    }
}
