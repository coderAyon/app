package com.example.app.service.accessibility

import com.example.app.domain.model.ChildDevicePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserStudyModeDetectorTest {

    private val browserStudyPolicy = ChildDevicePolicy(
        childDeviceId = "child_1",
        parentId = "parent_1",
        browserStudyModeEnabled = true,
        blockAdultDomains = true
    )

    @Test
    fun `allows study portals and reference websites under Browser Study Mode`() {
        val studySites = listOf(
            "https://en.wikipedia.org/wiki/Binary_search",
            "https://www.khanacademy.org/computing/computer-science",
            "https://stackoverflow.com/questions/12345",
            "https://github.com/kotlin/kotlinx.coroutines",
            "https://ocw.mit.edu/courses/mathematics/",
            "https://10minuteschool.com/academic/",
            "https://coderayon.github.io/app/"
        )

        for (url in studySites) {
            val decision = BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = ScreenUiContext(
                    viewIds = listOf("com.android.chrome:id/url_bar"),
                    textsAndDescriptions = listOf(url, "Study article"),
                    classNames = emptyList(),
                    inputOrUrlTexts = listOf(url)
                ),
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            )
            assertFalse("Expected educational URL to remain allowed: $url", decision.blocked)
        }
    }

    @Test
    fun `blocks gaming OTT and social distraction websites under Browser Study Mode`() {
        val distractionUrls = listOf(
            "https://poki.com/en/g/subway-surfers",
            "https://www.crazygames.com/",
            "https://www.roblox.com/discover",
            "https://www.netflix.com/browse",
            "https://hianime.to/home",
            "https://www.cricbuzz.com/cricket-match/live-scores",
            "https://www.imdb.com/title/tt0111161/",
            "https://www.tiktok.com/@user"
        )

        for (url in distractionUrls) {
            val decision = BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = ScreenUiContext(
                    viewIds = listOf("com.android.chrome:id/url_bar"),
                    textsAndDescriptions = listOf(url),
                    classNames = emptyList(),
                    inputOrUrlTexts = listOf(url)
                ),
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            )
            assertTrue("Expected distraction URL to be blocked: $url", decision.blocked)
            assertTrue(decision.isStudyFiltered)
            assertFalse(decision.isAdultContent)
        }
    }

    @Test
    fun `allows study searches and blocks distraction queries only after submission`() {
        val studySearch = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "https://www.google.com/search?q=binary+search+tree+algorithm",
                "binary search tree algorithm - Google Search"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=binary+search+tree+algorithm")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = studySearch,
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            ).blocked
        )

        val banglaCalculus = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "ক্যালকুলাস লেকচার - Google Search",
                "google.com"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("google.com")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = banglaCalculus,
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            ).blocked
        )

        val typingGta = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("gta 5"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("gta 5")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = typingGta,
                policy = browserStudyPolicy,
                dailyReelsCount = 0,
                isActivelyTyping = true
            ).blocked
        )

        val submittedGtaSearch = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "https://www.google.com/search?q=gta+5+gameplay",
                "gta 5 gameplay - Google Search"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=gta+5+gameplay")
        )
        val blockedDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = submittedGtaSearch,
            policy = browserStudyPolicy,
            dailyReelsCount = 0,
            isActivelyTyping = false
        )
        assertTrue(blockedDecision.blocked)
        assertTrue(blockedDecision.isStudyFiltered)
    }

    @Test
    fun `filters YouTube web inside browser allowing study lectures and blocking Shorts or gaming`() {
        val studyLecture = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "https://m.youtube.com/watch?v=abc123",
                "Data Structures & Algorithms Lecture 1 - YouTube"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("m.youtube.com/watch?v=abc123")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = studyLecture,
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            ).blocked
        )

        val distractionVideo = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "https://m.youtube.com/watch?v=xyz987",
                "Funny Prank Gone Wrong Vlog - YouTube"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("m.youtube.com/watch?v=xyz987")
        )
        val videoBlocked = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = distractionVideo,
            policy = browserStudyPolicy,
            dailyReelsCount = 0
        )
        assertTrue(videoBlocked.blocked)
        assertTrue(videoBlocked.isStudyFiltered)

        val webShorts = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("https://m.youtube.com/shorts/abcdef"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("https://m.youtube.com/shorts/abcdef")
        )
        assertTrue(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = webShorts,
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            ).blocked
        )

        val chromeWebWatchMusic = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "YouTube Home",
                "Search YouTube",
                "Rick Astley - Never Gonna Give You Up (Official Video) (4K Remaster) @RickAstleyYT 19 million likes 1.8bn views 17 years ago #RickAstley more",
                "Rick Astley 4.57m subscribers",
                "Subscribe to Rick Astley.",
                "Share",
                "Comments",
                "All",
                "CodeWithHarry Python Tutorial"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("m.youtube.com/watch?v=dQw4w9WgXcQ")
        )
        val chromeWebWatchBlocked = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = chromeWebWatchMusic,
            policy = browserStudyPolicy,
            dailyReelsCount = 0
        )
        assertTrue(chromeWebWatchBlocked.blocked)
        assertTrue(chromeWebWatchBlocked.isStudyFiltered)

        val chromeWebWatchStudy = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "YouTube Home",
                "Search YouTube",
                "1.1 HSC Physics 1st Paper Chapter 1 | ভৌতজগৎ ও পরিমাপ @ApurboPhysics 12k likes 240k views 1 year ago more",
                "Apurbo Physics online class 50k subscribers",
                "Subscribe to Apurbo Physics online class.",
                "Comments",
                "GTA 5 Gameplay Funny Moments"
            ),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("m.youtube.com/watch?v=hsc123")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = chromeWebWatchStudy,
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            ).blocked
        )

        val chromeWebViewLoadingPlaceholder = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("Web View"),
            classNames = listOf("android.webkit.WebView"),
            inputOrUrlTexts = listOf("m.youtube.com/watch?v=hsc123")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = chromeWebViewLoadingPlaceholder,
                policy = browserStudyPolicy,
                dailyReelsCount = 0
            ).blocked
        )
    }

    @Test
    fun `browser study filter blocks gaming and neutral utilities remain allowed`() {
        val studyPolicy = ChildDevicePolicy(
            childDeviceId = "child_1",
            parentId = "parent_1",
            browserStudyModeEnabled = true
        )
        assertTrue(studyPolicy.isBrowserStudyFilterActive())

        val gamingDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = emptyList(),
                textsAndDescriptions = listOf("https://poki.com/"),
                classNames = emptyList(),
                inputOrUrlTexts = listOf("https://poki.com/")
            ),
            policy = studyPolicy,
            dailyReelsCount = 0
        )
        assertTrue(gamingDecision.blocked)

        val weatherSearch = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("weather dhaka - Google Search"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=weather+dhaka")
        )
        assertFalse(
            BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = weatherSearch,
                policy = studyPolicy,
                dailyReelsCount = 0
            ).blocked
        )
    }

    @Test
    fun `blocks adult sites in browser study mode even when safe browsing is off`() {
        val studyWithoutSafeBrowsing = ChildDevicePolicy(
            childDeviceId = "child_1",
            parentId = "parent_1",
            protectionEnabled = true,
            dnsFilterEnabled = false,
            blockAdultDomains = false,
            browserStudyModeEnabled = true
        )
        assertTrue(studyWithoutSafeBrowsing.isBrowserStudyFilterActive())

        val decision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = emptyList(),
                textsAndDescriptions = listOf("pornhub.com"),
                classNames = emptyList(),
                inputOrUrlTexts = listOf("https://www.pornhub.com/")
            ),
            policy = studyWithoutSafeBrowsing,
            dailyReelsCount = 0
        )
        assertTrue(decision.blocked)
    }
}
