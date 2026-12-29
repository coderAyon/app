package com.example.app.domain.model

import com.example.app.service.accessibility.BrowserGuardDetector
import com.example.app.service.accessibility.ScreenUiContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyContentClassifierTest {

    private fun watchCtx(title: String, channel: String = ""): ScreenUiContext {
        return ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player", "com.google.android.youtube:id/video_metadata"),
            textsAndDescriptions = listOfNotNull(title, channel.takeIf { it.isNotBlank() }, "Like", "Dislike", "Share", "Subscribe"),
            classNames = listOf("android.view.SurfaceView")
        )
    }

    @Test
    fun allowsStudyAndEducationalVideosAcrossEnglishBanglaAndBanglish() {
        val samples = listOf(
            "Data Structures & Algorithms Full Course" to "freeCodeCamp",
            "এইচএসসি পদার্থবিজ্ঞান প্রথম পত্র ক্লাস লেকচার" to "10 Minute School",
            "Python Bangla Tutorial for Beginners" to "Anisul Islam",
            "BUET Admission Math Solution Chapter 3" to "Udvash",
            "Operating System Deadlock Lecture" to "Neso Academy",
            "HSC Islamic Studies 1st Paper Chapter 2 MCQ Solution" to "Islam Shikkha"
        )
        for ((title, channel) in samples) {
            val decision = StudyContentClassifier.classifyYouTubeScreen(
                uiContext = watchCtx(title, channel),
                isShortsPlayer = false,
                watchTitleHints = listOf(title, channel)
            )
            assertEquals("Expected STUDY for '$title'", ContentVerdict.STUDY, decision.verdict)
            assertFalse(decision.shouldPause)
        }
    }

    @Test
    fun pausesEntertainmentGamingNatokMusicAndUnknownVideos() {
        val samples = listOf(
            "Free Fire Booyah Funny Gameplay",
            "New Bangla Natok 2026 | Full Episode",
            "Cox's Bazar Daily Vlog with Friends",
            "Official Music Video | New Bangla Song",
            "Cricket Match Highlights BPL",
            "Random Unrecognized Video Title XYZ"
        )
        for (title in samples) {
            val decision = StudyContentClassifier.classifyYouTubeScreen(
                uiContext = watchCtx(title),
                isShortsPlayer = false,
                watchTitleHints = listOf(title)
            )
            assertEquals("Expected DISTRACTION for '$title'", ContentVerdict.DISTRACTION, decision.verdict)
            assertTrue(decision.shouldPause)
        }
    }

    @Test
    fun pausesShortsAndHarmfulBanglaBanglishVideos() {
        val shortsCtx = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_watch_player"),
            textsAndDescriptions = listOf("Shorts", "Like", "Comment", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val shortsDecision = StudyContentClassifier.classifyYouTubeScreen(shortsCtx, isShortsPlayer = true)
        assertEquals(ContentVerdict.SHORTS, shortsDecision.verdict)
        assertTrue(shortsDecision.shouldPause)

        val gamblingVideo = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = watchCtx("1xbet betting tips bangla winning trick"),
            isShortsPlayer = false,
            watchTitleHints = listOf("1xbet betting tips bangla winning trick")
        )
        assertEquals(ContentVerdict.HARMFUL, gamblingVideo.verdict)
        assertTrue(gamblingVideo.shouldPause)
    }

    @Test
    fun embeddedShortsShelfDoesNotBlockLectureAndSearchTitleIsNotPlayback() {
        val watch = watchCtx("BFS DFS")
        val lecture = watch.copy(viewIds = watch.viewIds + "reel_recycler")
        assertEquals(ContentVerdict.STUDY, StudyContentClassifier.classifyYouTubeScreen(
            lecture, watchTitleHints = listOf("BFS DFS")
        ).verdict)
        val search = watch.copy(viewIds = listOf("search_edit_text", "reel_recycler"))
        assertEquals(ContentVerdict.NEUTRAL, StudyContentClassifier.classifyYouTubeScreen(
            search, watchTitleHints = listOf("Funny gameplay")
        ).verdict)
    }

    @Test
    fun returnsNeutralOnYouTubeHomeBrowseAndSearch() {
        val homeCtx = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/home_tab"),
            textsAndDescriptions = listOf("Home", "Shorts", "Subscriptions", "You", "Search YouTube", "Trending movie trailer"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val decision = StudyContentClassifier.classifyYouTubeScreen(homeCtx, isShortsPlayer = false)
        assertEquals(ContentVerdict.NEUTRAL, decision.verdict)
        assertFalse(decision.shouldPause)

        val homeWithMiniPlayerCtx = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player", "com.google.android.youtube:id/home_tab"),
            textsAndDescriptions = listOf("Home", "Shorts", "Subscriptions", "You", "Funny Vlog"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val miniDecision = StudyContentClassifier.classifyYouTubeScreen(homeWithMiniPlayerCtx, isShortsPlayer = false)
        assertEquals(ContentVerdict.NEUTRAL, miniDecision.verdict)
        assertFalse(miniDecision.shouldPause)
    }

    @Test
    fun browserGuardAllowsYoutubeLecturesWhileBlockingYoutubeShortsDuringStudyMode() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            studyModeEnabled = true,
            youtubeStudyModeEnabled = true,
            dnsFilterEnabled = true
        )
        val lectureCtx = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("youtube.com/watch?v=abc"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("https://www.youtube.com/watch?v=abc")
        )
        assertFalse(
            BrowserGuardDetector.evaluate("com.android.chrome", lectureCtx, policy, 0).blocked
        )

        val shortsCtx = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("youtube.com/shorts/xyz"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("https://www.youtube.com/shorts/xyz")
        )
        assertTrue(
            BrowserGuardDetector.evaluate("com.android.chrome", shortsCtx, policy, 0).blocked
        )
    }

    @Test
    fun allowsStemBanglaBanglishAndSoftWordCollisionsWhileBlockingGamingTutorials() {
        val allowedSamples = listOf(
            "Build a Netflix Clone with React" to "",
            "Coding Challenge Day 1: Binary Tree" to "",
            "Game Theory — Nash Equilibrium Lecture" to "",
            "Recursion in 10 Minutes" to "",
            "TCP 3-Way Handshake" to "",
            "Newton's Laws of Motion" to "",
            "Linked List Insertion & Deletion" to "",
            "কোষ বিভাজন মাইটোসিস" to "",
            "তথ্য ও যোগাযোগ প্রযুক্তি অধ্যায় ৩" to "",
            "Special Class Review" to "10 Minute School",
            "Quick Concept Recap" to "Neso Academy"
        )
        for ((title, channel) in allowedSamples) {
            val decision = StudyContentClassifier.classifyYouTubeScreen(
                uiContext = watchCtx(title, channel),
                isShortsPlayer = false,
                watchTitleHints = listOf(title),
                channelHint = channel,
                hasHighConfidenceTitle = true
            )
            assertEquals("Expected STUDY for '$title' ($channel)", ContentVerdict.STUDY, decision.verdict)
            assertFalse(decision.shouldPause)
        }

        val gamingTutorial = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = watchCtx("Free Fire Live Stream Gameplay Tutorial"),
            isShortsPlayer = false,
            watchTitleHints = listOf("Free Fire Live Stream Gameplay Tutorial"),
            hasHighConfidenceTitle = true
        )
        assertEquals(ContentVerdict.DISTRACTION, gamingTutorial.verdict)
        assertTrue(gamingTutorial.shouldPause)
    }

    @Test
    fun ignoresPlayerChromeAndReturnsNeutralWhenHighConfidenceTitleIsMissing() {
        val chromeSamples = listOf(
            "Video player",
            "Double tap to seek",
            "Seek slider",
            "0:15 / 12:34",
            "2 minutes 15 seconds of 14 minutes 30 seconds",
            "12K views",
            "12K views · 3 days ago",
            "Go to channel Neso Academy",
            "১২ হাজার ভিউ"
        )
        for (sample in chromeSamples) {
            assertFalse("Expected chrome to be ignored: '$sample'", StudyContentClassifier.isMeaningfulVideoText(sample))
        }

        val loadingWatch = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player"),
            textsAndDescriptions = listOf("Video player", "Double tap to seek", "Pause video", "Like", "Share"),
            classNames = listOf("android.view.SurfaceView")
        )
        val decision = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = loadingWatch,
            isShortsPlayer = false,
            watchTitleHints = emptyList(),
            hasHighConfidenceTitle = false
        )
        assertEquals(ContentVerdict.NEUTRAL, decision.verdict)
        assertFalse(decision.shouldPause)
    }

    @Test
    fun banglaYoutubeUiChromeAndHomeTabsDoNotMisclassify() {
        for (chrome in listOf("হোম", "শর্টস", "সাবস্ক্রিপশন", "সাবস্ক্রাইব", "লাইক", "শেয়ার", "ডাউনলোড")) {
            assertFalse("Bangla UI label should be ignored: $chrome", StudyContentClassifier.isMeaningfulVideoText(chrome))
        }
        val banglaHome = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player"),
            textsAndDescriptions = listOf("হোম", "শর্টস", "সাবস্ক্রিপশন", "আপনি", "Free Fire Gameplay"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        assertEquals(
            ContentVerdict.NEUTRAL,
            StudyContentClassifier.classifyYouTubeScreen(
                banglaHome,
                isShortsPlayer = false,
                watchTitleHints = listOf("Free Fire Gameplay")
            ).verdict
        )
    }

    @Test
    fun detectsWatchNextFeedAndModernShortsFragmentOverlays() {
        val modernWatch = ScreenUiContext(
            viewIds = listOf(
                "com.google.android.youtube:id/watch_player",
                "com.google.android.youtube:id/watch_next_feed"
            ),
            textsAndDescriptions = listOf("GTA 5", "Subscribe", "Like", "Share"),
            classNames = listOf("androidx.recyclerview.widget.RecyclerView")
        )
        val watchDistraction = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = modernWatch,
            isShortsPlayer = false,
            watchTitleHints = listOf("GTA 5")
        )
        assertEquals(ContentVerdict.DISTRACTION, watchDistraction.verdict)
        assertTrue(watchDistraction.shouldPause)

        val watchStudy = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = modernWatch,
            isShortsPlayer = false,
            watchTitleHints = listOf("Operating System Lecture 4"),
            channelHint = "Neso Academy"
        )
        assertEquals(ContentVerdict.STUDY, watchStudy.verdict)
        assertFalse(watchStudy.shouldPause)

        val overlayShorts = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_player_overlay"),
            textsAndDescriptions = listOf("Like", "Comment", "Share"),
            classNames = listOf("android.widget.FrameLayout")
        )
        assertTrue(StudyContentClassifier.isYouTubeShortsContext(overlayShorts))
        val shortsVerdict = StudyContentClassifier.classifyYouTubeScreen(overlayShorts, isShortsPlayer = true)
        assertEquals(ContentVerdict.SHORTS, shortsVerdict.verdict)
        assertTrue(shortsVerdict.shouldPause)
    }

    @Test
    fun activeSearchOrTypingAlwaysReturnsNeutralEvenOverWatchOrShorts() {
        val typingOverWatch = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/watch_player", "com.google.android.youtube:id/watch_next_feed"),
            textsAndDescriptions = listOf("Free Fire", "Pause video", "Subscribe", "Like"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("__editing__")
        )
        val decision1 = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = typingOverWatch,
            isShortsPlayer = false,
            watchTitleHints = listOf("Free Fire"),
            isSearchOrTyping = true
        )
        assertEquals(ContentVerdict.NEUTRAL, decision1.verdict)
        assertFalse(decision1.shouldPause)

        val searchBoxOverShorts = ScreenUiContext(
            viewIds = listOf("com.google.android.youtube:id/reel_watch_player", "com.google.android.youtube:id/search_edit_text"),
            textsAndDescriptions = listOf("Funny song", "Clear query"),
            classNames = emptyList()
        )
        val decision2 = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = searchBoxOverShorts,
            isShortsPlayer = true,
            watchTitleHints = listOf("Funny song")
        )
        assertEquals(ContentVerdict.NEUTRAL, decision2.verdict)
        assertFalse(decision2.shouldPause)
    }

    @Test
    fun watchPageIdsOverrideCachedShortsFragmentAndIgnoreSponsoredAdTitles() {
        val watchWithCachedShorts = ScreenUiContext(
            viewIds = listOf(
                "com.google.android.youtube:id/watch_player",
                "com.google.android.youtube:id/video_metadata_layout",
                "com.google.android.youtube:id/watch_list",
                "com.google.android.youtube:id/reel_watch_player"
            ),
            textsAndDescriptions = listOf(
                "Data Structures Easy to Advanced Course - Full Tutorial",
                "Subscribe",
                "Like",
                "Share"
            ),
            classNames = listOf("android.view.SurfaceView", "android.support.v7.widget.RecyclerView")
        )
        assertFalse(StudyContentClassifier.isYouTubeShortsContext(watchWithCachedShorts))
        val studyDecision = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = watchWithCachedShorts,
            watchTitleHints = listOf("Data Structures Easy to Advanced Course - Full Tutorial")
        )
        assertEquals(ContentVerdict.STUDY, studyDecision.verdict)
        assertFalse(studyDecision.shouldPause)

        assertFalse(
            StudyContentClassifier.isMeaningfulVideoText(
                "Sponsored – বিশ্বের দ্রুততম রোলিং মিলের অত্যাধুনিক প্রযুক্তিতে প্রস্তুত হচ্ছে AKS TMT"
            )
        )
        assertFalse(StudyContentClassifier.isMeaningfulVideoText("Sponsored · Acme Brand Deal"))
        assertFalse(StudyContentClassifier.isMeaningfulVideoText("Ad · Learn more"))
    }

    @Test
    fun mediaSessionMetadataPausesWatchVideosWhenLithoHidesTitleText() {
        val lithoWatchWithoutTitle = ScreenUiContext(
            viewIds = listOf(
                "com.google.android.youtube:id/watch_player",
                "com.google.android.youtube:id/video_metadata_layout",
                "com.google.android.youtube:id/watch_panel",
                "com.google.android.youtube:id/watch_list"
            ),
            textsAndDescriptions = listOf(
                "1.8bn views",
                "19m likes",
                "Subscribe to Rick Astley.",
                "like this video along with 19,597,020 other people",
                "Dislike this video",
                "Share",
                "More actions"
            ),
            classNames = listOf("android.support.v7.widget.RecyclerView")
        )
        assertTrue(StudyContentClassifier.isYouTubeWatchPlayer(lithoWatchWithoutTitle))

        val gtaDecision = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = lithoWatchWithoutTitle,
            isShortsPlayer = false,
            watchTitleHints = listOf("Grand Theft Auto V Trailer"),
            channelHint = "Rockstar Games",
            hasHighConfidenceTitle = true
        )
        assertEquals(ContentVerdict.DISTRACTION, gtaDecision.verdict)
        assertTrue(gtaDecision.shouldPause)

        val rickDecision = StudyContentClassifier.classifyYouTubeScreen(
            uiContext = lithoWatchWithoutTitle,
            isShortsPlayer = false,
            watchTitleHints = listOf("Rick Astley - Never Gonna Give You Up (Official Video) (4K Remaster)"),
            channelHint = "Rick Astley",
            hasHighConfidenceTitle = true
        )
        assertEquals(ContentVerdict.DISTRACTION, rickDecision.verdict)
        assertTrue(rickDecision.shouldPause)

        val banglaNatok = StudyContentClassifier.classifyTopicText(
            titleForDisplay = "Jackpot | জ্যাকপট | Zibon | Shimul | Rumel | Nidra Neha | Bangla New Natok 2026 | Bongo Original",
            channelHint = "Bongo"
        )
        assertEquals(ContentVerdict.DISTRACTION, banglaNatok.verdict)
        assertTrue(banglaNatok.shouldPause)

        val pyqStudy = StudyContentClassifier.classifyTopicText(
            titleForDisplay = "IBPS Clerk Mains Machine Input PYQ Based | IBPS Clerk Mains Reasoning | By Shubham Sir",
            channelHint = "Adda247 Bank Exams"
        )
        assertEquals(ContentVerdict.STUDY, pyqStudy.verdict)
        assertFalse(pyqStudy.shouldPause)

        val jsBangla = StudyContentClassifier.classifyTopicText(
            titleForDisplay = "#00 JavaScript Bangla Tutorial | Course Outline",
            channelHint = "Learn with Sumit"
        )
        assertEquals(ContentVerdict.STUDY, jsBangla.verdict)
        assertFalse(jsBangla.shouldPause)
    }

    @Test
    fun examinerRandomSearchStressTestAllowsRealStudyAndBlocksLifestyleNewsReviews() {
        val studyTitles = listOf(
            "Projectile Motion Physics Lecture 1" to "Fahad's Tutorial",
            "TCP vs UDP Explained" to "NetworkChuck",
            "Virtual Memory and Paging in OS" to "Gate Smashers",
            "Binomial Theorem Class 11 Math" to "Physics Wallah",
            "Gradient Descent & Backpropagation" to "3Blue1Brown",
            "ESP32 IoT Project Tutorial" to "Tech",
            "English Grammar Tense Bangla" to "10 Minute School",
            "Accounting Journal Entry Basics" to "Shikho",
            "The history of World War 2" to "Oversimplified",
            "How DNS works" to "Computerphile",
            "What is recursion?" to "Abdul Bari",
            "সন্ধি ও সমাস বাংলা ২য় পত্র" to "10 Minute School",
            "মুক্তিযুদ্ধের ইতিহাস বিসিএস প্রস্তুতি" to "Udvash",
            "ক্যালকুলাস হলো সেই ভাষা" to "Curious Bangali"
        )
        for ((title, ch) in studyTitles) {
            val d = StudyContentClassifier.classifyTopicText(titleForDisplay = title, channelHint = ch)
            assertEquals("Expected STUDY for '$title' ($ch)", ContentVerdict.STUDY, d.verdict)
        }

        val distractionTitles = listOf(
            "Samsung S27 Ultra is here - A BIG Change Is Coming!" to "Technology Gyan",
            "iPhone 18 Pro Max VS Galaxy S26 Ultra" to "SamZone",
            "What is the price of iPhone 17 in Bangladesh?" to "Tech Shop",
            "কিভাবে বিরিয়ানি রান্না করবেন" to "Bangla Kitchen",
            "জেনে নিন আজকের তাজা খবর" to "Somoy TV",
            "Chicken Biryani Recipe at Home" to "Food Channel",
            "Bridal Makeup Tutorial 2026" to "Beauty Tips",
            "ASMR Eating Crispy Chicken Mukbang" to "Foodie",
            "Cox's Bazar Travel Vlog" to "Wanderer",
            "Messi Best Goals & Skills" to "Football HD",
            "Breaking News Live Update" to "Channel 24",
            "Free Fire New Update Headshot" to "Gamer BD"
        )
        for ((title, ch) in distractionTitles) {
            val d = StudyContentClassifier.classifyTopicText(titleForDisplay = title, channelHint = ch)
            assertEquals("Expected DISTRACTION for '$title' ($ch)", ContentVerdict.DISTRACTION, d.verdict)
            assertTrue(d.shouldPause)
        }
    }
}
