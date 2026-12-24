package com.example.app.service.accessibility

import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.ScheduleRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserGuardRegressionTest {

    @Test
    fun reachingReelsBudgetDoesNotBlockMessengerWebsite() {
        val context = ScreenUiContext(
            emptyList(), emptyList(), emptyList(), inputOrUrlTexts = listOf("https://www.messenger.com/")
        )
        assertFalse(BrowserGuardDetector.evaluate("com.android.chrome", context, permissivePolicy, 100).blocked)
        val instagram = context.copy(inputOrUrlTexts = listOf("https://www.instagram.com/"))
        assertTrue(BrowserGuardDetector.evaluate("com.android.chrome", instagram, permissivePolicy, 100).blocked)
    }

    private val permissivePolicy = ChildDevicePolicy(
        dnsFilterEnabled = true,
        blockAdultDomains = true,
        blockSocialWeb = false,
        studyModeEnabled = false,
        cutAllSocialInternet = false,
        reelsLimit = 100,
        schedules = ScheduleRule.defaults().map { it.copy(enabled = false) }
    )

    @Test
    fun avoidsFalsePositivesOnProseBreadcrumbsAndMedicalPages() {
        // Time notation "p.m." must not look like .pm domain; fractions "10/12" must not look like URL
        val timeAndFractionCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "Class starts at 4:00 p.m. today",
                "Quiz score 10/12 recorded",
                "Highway Route #69 traffic update",
                "Breast pain symptoms and when to see a doctor"
            ),
            classNames = listOf("android.widget.TextView"),
            inputOrUrlTexts = listOf("https://www.healthline.com/health/breast-pain")
        )
        val decision1 = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = timeAndFractionCtx,
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("Normal medical/time/route text must not trigger adult block", decision1.blocked)

        // Wikipedia medical page under en.m.wikipedia.org/wiki/ must not be blocked as porn
        val wikiCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("Breast anatomy - Wikipedia"),
            classNames = listOf("android.widget.TextView"),
            inputOrUrlTexts = listOf("en.m.wikipedia.org/wiki/Breast")
        )
        val decision2 = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = wikiCtx,
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("Wikipedia medical URL must not be blocked", decision2.blocked)

        // Google SERP result breadcrumb "https://www.youtube.com › watch" in webpage body during Study Mode
        val now = 1_000_000L
        val studyPolicy = permissivePolicy.copy(studyModeEnabled = true)
        val serpCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("https://www.youtube.com › watch?v=math_lecture"),
            classNames = listOf("android.widget.TextView"),
            inputOrUrlTexts = listOf("www.google.com/search?q=calculus+lecture")
        )
        val decision3 = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = serpCtx,
            policy = studyPolicy,
            dailyReelsCount = 0,
            nowMs = now
        )
        assertFalse("SERP breadcrumb text in body must not false-trigger social web block", decision3.blocked)
    }

    @Test
    fun stillBlocksExplicitAdultQueriesAndRespectsTempUnlockDuringStudyMode() {
        val adultSearchCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("Google Search"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=69+positions")
        )
        val adultDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = adultSearchCtx,
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertTrue("Explicit numeric adult query in search URL must stay blocked", adultDecision.blocked)
        assertTrue(adultDecision.isAdultContent)

        val ageGatedSearchCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/search_box_text"),
            textsAndDescriptions = listOf("18+ web series"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("18+ web series")
        )
        val ageDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ageGatedSearchCtx,
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertTrue("Explicit 18+ search query must stay blocked", ageDecision.blocked)
        assertTrue(ageDecision.isAdultContent)

        val now = 2_000_000L
        val studyPolicy = permissivePolicy.copy(
            studyModeEnabled = true,
            blockSocialWeb = false,
            perAppTempUnlockUntilMs = mapOf("com.google.android.youtube" to now + 60_000L)
        )
        val unlockedYtCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("YouTube"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://m.youtube.com/watch?v=123")
        )
        val ytDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = unlockedYtCtx,
            policy = studyPolicy,
            dailyReelsCount = 0,
            nowMs = now
        )
        assertFalse("Temp-unlocked YouTube should open in browser during Study Mode", ytDecision.blocked)

        val nonUnlockedIgCtx = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("Instagram"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.instagram.com/")
        )
        val igDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = nonUnlockedIgCtx,
            policy = studyPolicy,
            dailyReelsCount = 0,
            nowMs = now
        )
        assertTrue("Non-unlocked Instagram stays blocked in browser during Study Mode", igDecision.blocked)
    }

    @Test
    fun defaultSafeBrowsingAllowsFacebookAndYoutubeWhileBlockingAdultSites() {
        val defaultSafeBrowsingPolicy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            schedules = ScheduleRule.defaults().map { it.copy(enabled = false) }
        )
        assertFalse("Default blockSocialWeb must be false", defaultSafeBrowsingPolicy.blockSocialWeb)

        val fbDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Facebook"),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf("https://www.facebook.com/")
            ),
            policy = defaultSafeBrowsingPolicy,
            dailyReelsCount = 0
        )
        assertFalse("Default Safe Browsing must not block facebook.com", fbDecision.blocked)

        val adultDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Pornhub"),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf("https://www.pornhub.com/")
            ),
            policy = defaultSafeBrowsingPolicy,
            dailyReelsCount = 0
        )
        assertTrue("Default Safe Browsing must still block adult sites", adultDecision.blocked)
        assertTrue(adultDecision.isAdultContent)
    }

    @Test
    fun allowsGoogleDocsScholarUniversityEduAndWikipediaArticlesWithoutFalsePositive() {
        val docsDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Biology Homework - Google Docs", "Example test string xxx"),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = listOf("https://docs.google.com/document/d/abc123")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("Google Docs must not be misclassified as search engine or blocked", docsDecision.blocked)

        val scholarDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Google Scholar", "Algorithm analysis"),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = listOf("https://scholar.google.com/scholar?q=operating+systems")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("Google Scholar must not be treated as web search blocker", scholarDecision.blocked)

        val eduCamsDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("MIT CAMS Portal"),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = listOf("https://cams.mit.edu/", "https://jerome.edu/")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("University .edu portals like cams.mit.edu or jerome.edu must not be blocked", eduCamsDecision.blocked)

        val wikiPornographyDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Pornography - Wikipedia"),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = listOf("https://en.wikipedia.org/wiki/Pornography")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("Wikipedia encyclopedic pages must remain accessible", wikiPornographyDecision.blocked)

        val stackOverflowDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Placeholder xxx variable in Kotlin - Stack Overflow"),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = listOf("https://stackoverflow.com/questions/12345/placeholder-xxx-variable")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("StackOverflow technical 'xxx' placeholder must not trigger adult block", stackOverflowDecision.blocked)
    }

    @Test
    fun adultSearchQueryTriggersBlockWithoutBlockingCleanGooglePage() {
        val adultSearchDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("porn videos - Google Search"),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf("https://www.google.com/search?q=porn+videos")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertTrue(adultSearchDecision.blocked)
        assertTrue(adultSearchDecision.isAdultContent)

        val cleanGoogleHome = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf("Google"),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf("https://www.google.com/")
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse(cleanGoogleHome.blocked)
    }

    @Test
    fun offlineBlockPageNeverTriggersRedirectLoop() {
        val offlinePage = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf(
                    "This site can't be reached",
                    "no-internet.invalid",
                    "DNS_PROBE_FINISHED_NXDOMAIN",
                    "Reload"
                ),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf(BrowserGuardDetector.OFFLINE_BLOCK_URL)
            ),
            policy = permissivePolicy,
            dailyReelsCount = 0
        )
        assertFalse("Native offline block URL must never re-trigger BrowserGuard", offlinePage.blocked)
    }

    private fun chrome(input: List<String>, texts: List<String>, ids: List<String> = listOf("com.android.chrome:id/url_bar")) =
        BrowserGuardDetector.evaluate("com.android.chrome", ScreenUiContext(ids, texts, emptyList(), input), permissivePolicy, 0)

    @Test
    fun `an earlier adult search does not block the next normal one`() {
        val history = listOf("porn videos", "sex video", "xxx", "pornhub.com")
        assertFalse(chrome(listOf("https://www.google.com/"), listOf("Google", "I'm Feeling Lucky") + history).blocked)
        assertFalse(chrome(listOf("google.com"), listOf("Google", "Recent searches") + history).blocked)
        // Suggestions and the new tab page.
        assertFalse(chrome(listOf("weather"), history, listOf("com.android.chrome:id/omnibox_suggestions_dropdown")).blocked)
        assertFalse(chrome(listOf("Search or type URL"), history, listOf("com.android.chrome:id/search_box_text")).blocked)
        // Results of a clean query that mention an adult word.
        val results = listOf("dhaka weather - Google Search", "Is porn bad for you?", "Weather today")
        assertFalse(chrome(listOf("https://www.google.com/search?q=dhaka+weather", "dhaka weather"), results).blocked)
        assertFalse(chrome(emptyList(), results).blocked)

        val app = "com.google.android.googlequicksearchbox"
        assertFalse(BrowserGuardDetector.evaluate(app, ScreenUiContext(emptyList(), listOf("Discover", "Search") + history, emptyList()), permissivePolicy, 0).blocked)
        assertFalse(BrowserGuardDetector.evaluate(app, ScreenUiContext(emptyList(), history, emptyList(), listOf("dhaka weather")), permissivePolicy, 0).blocked)
    }

    @Test
    fun `adult searches stay blocked on every search page`() {
        assertTrue(chrome(listOf("https://www.google.com/search?q=porn+videos"), listOf("Google")).blocked)
        assertTrue(chrome(listOf("google.com", "porn videos"), listOf("Google")).blocked)
        assertTrue(chrome(emptyList(), listOf("porn videos - Google Search")).blocked)
        assertTrue(chrome(listOf("https://www.pornhub.com/"), listOf("Google")).blocked)
        assertTrue(chrome(emptyList(), listOf("porn videos - Google সার্চ")).blocked)
        val banglaApp = ScreenUiContext(emptyList(), listOf("সমস্ত কিছু", "ছবি", "ভিডিও", "porn videos"), emptyList())
        assertTrue(BrowserGuardDetector.evaluate("com.google.android.googlequicksearchbox", banglaApp, permissivePolicy, 0).blocked)
        val app = ScreenUiContext(emptyList(), listOf("All", "Images", "Videos"), emptyList(), listOf("porn videos"))
        assertTrue(BrowserGuardDetector.evaluate("com.google.android.googlequicksearchbox", app, permissivePolicy, 0).blocked)
    }

    @Test
    fun `tab overview is told apart from an open page`() {
        val overview = ScreenUiContext(listOf("com.android.chrome:id/tab_list_recycler_view"), listOf("Old tab"), emptyList())
        assertTrue(BrowserGuardDetector.isTabOverview(overview))
        val page = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar", "com.android.chrome:id/tab_list_recycler_view"),
            textsAndDescriptions = listOf("Page"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("example.com")
        )
        assertFalse(BrowserGuardDetector.isTabOverview(page))
    }
}
