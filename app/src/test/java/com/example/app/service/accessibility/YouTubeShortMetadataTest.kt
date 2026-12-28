package com.example.app.service.accessibility

import com.example.app.domain.model.ContentVerdict
import com.example.app.domain.model.StudyContentClassifier
import com.example.app.domain.model.StudySessionOutcome
import com.example.app.domain.model.YouTubeStudySessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeShortMetadataTest {
    private val player = ScreenUiContext(
        viewIds = listOf("com.google.android.youtube:id/reel_watch_player"),
        textsAndDescriptions = listOf("BFS DFS", "Shorts", "Like", "Share"),
        classNames = emptyList(),
        inputOrUrlTexts = listOf("BFS DFS")
    )

    private fun classify(metadata: YouTubeShortMetadata) = StudyContentClassifier.classifyYouTubeScreen(
        player, watchTitleHints = listOf(metadata.title), channelHint = metadata.channel,
        captionHint = metadata.caption
    )

    @Test
    fun captionJustAboveTheBottomTabsIsRead() {
        val metadata = YouTubeShortMetadata(1080, 2143)
        metadata.consider("", null, "Go to channel @CutFluxMedia", 38, 1923, 115, 2000)
        metadata.consider("", null, "@CutFluxMedia", 134, 1919, 414, 2003)
        metadata.consider("", null, "Will AI Replace Software Engineers?", 38, 2023, 926, 2071)
        metadata.consider("", null, "Library", 0, 2060, 270, 2142)
        metadata.consider("", null, "0 minutes 0 seconds of 0 minutes 29 seconds", 0, 2052, 1080, 2142)
        assertEquals("Will AI Replace Software Engineers?", metadata.title)
        assertEquals("@CutFluxMedia", metadata.channel)
    }

    @Test
    fun lateDescriptionCanResolveAnAmbiguousTitleWithoutChangingTheVideoKey() {
        val state = YouTubeStudySessionState()
        val metadata = YouTubeShortMetadata(1080, 2400)
        metadata.consider("reel_title", "Part two", null, 40, 1800, 840, 1900)
        val first = classify(metadata)
        assertTrue(state.evaluate(first, 1000, true, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(first, 1500, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        metadata.consider("reel_description", "How does photosynthesis work?", null, 40, 1910, 840, 2070)
        val updated = classify(metadata)
        assertEquals(first.videoKey, updated.videoKey)
        assertEquals(ContentVerdict.STUDY, updated.verdict)
        assertEquals(StudySessionOutcome.AllowStudyAndReleaseFocus, state.evaluate(updated, 1700, false, true))
        assertEquals("", state.pendingNonStudyVideoKey)
    }

    @Test
    fun richDescriptionAndActualChannelAreSeparateFromTheTitleAndNeverOverrideSafety() {
        val metadata = YouTubeShortMetadata(1080, 2400)
        metadata.consider("reel_title", "Part two", "Part two | Chemical bonding", 40, 1800, 840, 1900)
        assertEquals(ContentVerdict.STUDY, classify(metadata).verdict)
        metadata.consider("reel_description", "1xbet betting tips", null, 40, 1910, 840, 2010)
        assertEquals(ContentVerdict.HARMFUL, classify(metadata).verdict)
        val generic = YouTubeShortMetadata(1080, 2400)
        generic.consider("reel_title", "Part two", null, 40, 1800, 840, 1900)
        generic.consider("", "@NesoAcademy", null, 40, 1650, 700, 1750)
        assertEquals(ContentVerdict.STUDY, classify(generic).verdict)
    }

    @Test
    fun readsEducationalShortFromLowerCaptionOrDescription() {
        for (title in listOf("BFS", "DFS", "BFS vs DFS #shorts", "Breadth First Search",
            "Depth-first search", "বিএফএস ও ডিএফএস", "গণিত ক্লাস", "SQL #shorts")
        ) {
            val metadata = YouTubeShortMetadata(1080, 2400)
            metadata.consider("", null, title, 40, 1860, 810, 1980)
            metadata.consider("like_button", "Like", null, 900, 1820, 1040, 1940)
            val decision = classify(metadata)
            assertEquals(title, ContentVerdict.STUDY, decision.verdict)
            assertFalse(decision.shouldPause)
        }
    }

    @Test
    fun usesPlayerDescriptionWhenCaptionIsExposedOnFullScreenContainer() {
        val metadata = YouTubeShortMetadata(1080, 2400)
        metadata.consider("reel_player_page_container", null, "BFS vs DFS #shorts", 0, 60, 1080, 2280)
        assertEquals(ContentVerdict.STUDY, classify(metadata).verdict)
        metadata.consider("reel_title_button", null, "Gaming highlights", 40, 1840, 850, 1960)
        assertTrue(classify(metadata).shouldPause)
    }

    @Test
    fun previousSearchCommentsAndAdjacentPagesCannotPermitEntertainment() {
        val metadata = YouTubeShortMetadata(1080, 2400)
        metadata.consider("search_edit_text", "BFS DFS", null, 10, 90, 920, 210)
        metadata.consider("comment", "Great DSA lecture", null, 20, 1660, 880, 1720)
        metadata.consider("reel_title", "BFS DFS Full Course", null, 40, 2420, 840, 2520)
        assertEquals(StudyContentClassifier.UNTITLED_SHORT_KEY, classify(metadata).videoKey)
        metadata.consider("reel_title", "Funny gameplay", null, 40, 1810, 840, 1910)
        metadata.consider("", "BFS DFS study recommendations", null, 40, 1940, 850, 2060)
        val decision = classify(metadata)
        assertEquals(ContentVerdict.SHORTS, decision.verdict)
        assertTrue(decision.shouldPause)
        assertEquals("shorts_funny_gameplay", decision.videoKey)
    }

    @Test
    fun safetyStillOverridesEducationalTerms() {
        val metadata = YouTubeShortMetadata(1080, 2400)
        metadata.consider("reel_description", null, "BFS tutorial 1xbet betting tips", 40, 1910, 810, 2010)
        assertEquals(ContentVerdict.HARMFUL, classify(metadata).verdict)
    }

    @Test
    fun waitsForCaptionThenAllowsStudyAndLocksOnlyTheNewEntertainmentShort() {
        val state = YouTubeStudySessionState()
        val metadata = YouTubeShortMetadata(1080, 2400)
        val loading = classify(metadata)
        assertTrue(state.evaluate(loading, 1000, true, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(loading, 1100, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        metadata.consider("reel_title", "BFS DFS", null, 40, 1810, 840, 1910)
        val study = classify(metadata)
        assertEquals(StudySessionOutcome.AllowStudyAndReleaseFocus, state.evaluate(study, 1550, false, true))

        val next = YouTubeShortMetadata(1080, 2400)
        next.consider("reel_title", "Free Fire Gameplay", null, 40, 1810, 840, 1910)
        val gaming = classify(next)
        assertTrue(state.evaluate(gaming, 2000, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(gaming, 2350, false, true) is StudySessionOutcome.PauseAndShowLock)
        state.onDismissToScroll(gaming.videoKey, 2400)
        assertTrue(state.evaluate(gaming, 3000, true, false) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(gaming, 5000, false, true) is StudySessionOutcome.PauseAndShowLock)
        state.onDismissToScroll(gaming.videoKey, 5100)
        assertEquals(StudySessionOutcome.AllowStudyAndReleaseFocus, state.evaluate(study, 5200, false, true))
        assertFalse(state.holdStudyAudioFocus)
        assertEquals("", state.dismissedVideoKey)
    }

    @Test
    fun untitledShortStillPausesOnceMetadataWaitExpires() {
        val state = YouTubeStudySessionState()
        val unknown = classify(YouTubeShortMetadata(1080, 2400))
        val first = state.evaluate(unknown, 1000, true, true) as StudySessionOutcome.ScheduleConfirmationScan
        assertTrue(state.evaluate(unknown, 1000 + first.delayMs, false, true) is StudySessionOutcome.PauseAndShowLock)
        state.onAllowVideoWithPin(unknown.videoKey, 3000)
        assertEquals(StudySessionOutcome.AllowStudyAndReleaseFocus, state.evaluate(unknown, 3100, true, true))
        state.onShortAdvanced()
        assertTrue(state.evaluate(unknown, 3500, false, true) is StudySessionOutcome.ScheduleConfirmationScan)
        assertTrue(state.evaluate(unknown, 5000, false, true) is StudySessionOutcome.PauseAndShowLock)
    }

    // Positions from a real phone (1080 x 2340), where these labels have no ids.
    @Test
    fun captionUnderTheChannelWinsOverALongerSoundName() {
        val short = YouTubeShortMetadata(1080, 2340)
        short.consider("", null, "Go to channel @maths_with_fareha", 38, 1838, 115, 1915)
        short.consider("", null, "USA ANTHEM SONG FOR FIFA WORLD CUP 2026 (Soccer Is The New American Dream) · Samoa Wave", 163, 2009, 580, 2067)
        short.consider("", null, "Mrf Cricket Bat For 15+ Yrs, BDT 1,734.25 , from Flipkart", 38, 1900, 700, 1930)
        short.consider("", null, "Multiply Fast Math Trick #maths #shorts", 38, 1938, 926, 1985)
        org.junit.Assert.assertEquals("Multiply Fast Math Trick #maths #shorts", short.title)
        org.junit.Assert.assertEquals("@maths_with_fareha", short.channel)
    }

    @Test
    fun captionIsFoundInAnyLanguageOfYouTube() {
        for (label in listOf("@CutFluxMedia চ্যানেলে যান", "Go to channel @CutFluxMedia", "@CutFluxMedia चैनल पर जाएं")) {
            val metadata = YouTubeShortMetadata(1080, 2424)
            metadata.consider("", null, label, 42, 2038, 126, 2122)
            metadata.consider("", null, "Will AI Replace Software Engineers?", 42, 2144, 912, 2192)
            assertEquals("Will AI Replace Software Engineers?", metadata.title)
            assertTrue(metadata.channel, metadata.channel.endsWith("@CutFluxMedia"))
        }
    }

    @Test
    fun banglaButtonsAreNotTitles() {
        for (label in listOf(
            "Countless Math-এ সাবস্ক্রাইব করুন", "এই ভিডিওটি অন্য 1,257 জনের মতো লাইক করুন", "এই ভিডিও ডিসলাইক করুন",
            "শেয়ার করুন", "ডাউনলোড করুন", "@CutFluxMedia চ্যানেলে যান"
        )) assertFalse(label, StudyContentClassifier.isMeaningfulVideoText(label))
        assertTrue(StudyContentClassifier.isMeaningfulVideoText("এই ভিডিও দেখলে বীজগণিত সহজ লাগবে"))
        assertTrue(StudyContentClassifier.isMeaningfulVideoText("নিউটনের সূত্র | চ্যানেলটি সাবস্ক্রাইব করুন"))
    }
}
