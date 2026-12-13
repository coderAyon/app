package com.example.app.service.accessibility

import com.example.app.domain.model.ChildDevicePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserGuardDetectorTest {

    private val defaultPolicy = ChildDevicePolicy(
        childDeviceId = "child_1",
        parentId = "parent_1",
        blockAdultDomains = true,
        blockSocialWeb = false
    )

    @Test
    fun `blocks adult searches and sites in Chrome Incognito and any third-party browser`() {
        val chromeIncognito = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "You've gone incognito",
                "https://www.google.com/search?q=free+porn+videos&oq=free+porn"
            ),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=free+porn+videos&oq=free+porn")
        )

        val decision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = chromeIncognito,
            policy = defaultPolicy,
            dailyReelsCount = 5
        )
        assertTrue(decision.blocked)
        assertTrue(decision.isAdultContent)
        assertTrue(decision.isIncognitoDetected)

        val firefoxPrivate = ScreenUiContext(
            viewIds = listOf("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"),
            textsAndDescriptions = listOf("Private Browsing", "example.xxx/videos"),
            classNames = listOf("android.widget.TextView")
        )
        val firefoxDecision = BrowserGuardDetector.evaluate(
            packageName = "org.mozilla.firefox",
            uiContext = firefoxPrivate,
            policy = defaultPolicy,
            dailyReelsCount = 0
        )
        assertTrue(firefoxDecision.blocked)
        assertTrue(firefoxDecision.isAdultContent)
        assertTrue(firefoxDecision.isIncognitoDetected)
    }

    @Test
    fun `never blocks safe words with accidental adult substrings`() {
        val safeSearch = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "https://www.google.com/search?q=sussex+university+classic+cocktail+analytics",
                "Sussex University",
                "Classic cocktail recipe",
                "Sex determination in biology textbook"
            ),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=sussex+university+classic+cocktail+analytics")
        )

        val decision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = safeSearch,
            policy = defaultPolicy,
            dailyReelsCount = 10
        )
        assertFalse(decision.blocked)
    }

    @Test
    fun `blocks social web bypass in browser when blockSocialWeb or app block active`() {
        val socialPolicy = defaultPolicy.copy(blockSocialWeb = true)
        val youtubeShortsInBrave = ScreenUiContext(
            viewIds = listOf("com.brave.browser:id/url_bar"),
            textsAndDescriptions = listOf("m.youtube.com/shorts/xyz"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("m.youtube.com/shorts/xyz")
        )

        val decision = BrowserGuardDetector.evaluate(
            packageName = "com.brave.browser",
            uiContext = youtubeShortsInBrave,
            policy = socialPolicy,
            dailyReelsCount = 0
        )
        assertTrue(decision.blocked)
        assertFalse(decision.isAdultContent)
    }

    @Test
    fun `blocks userinfo credential-trick URL and avoids snippet over-blocking`() {
        val socialPolicy = defaultPolicy.copy(blockSocialWeb = true)
        val userinfoBypass = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("https://safe.com@youtube.com/shorts/123"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://safe.com@youtube.com/shorts/123")
        )
        val blockedDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = userinfoBypass,
            policy = socialPolicy,
            dailyReelsCount = 0
        )
        assertTrue(blockedDecision.blocked)

        val newsResult = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf(
                "https://www.bbc.com/news/technology",
                "Watch full tech documentary later on youtube.com as reported by journalists worldwide in their detailed review."
            ),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.bbc.com/news/technology")
        )
        val safeNewsDecision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = newsResult,
            policy = socialPolicy,
            dailyReelsCount = 0
        )
        assertFalse(safeNewsDecision.blocked)
    }

    @Test
    fun `blocks adult search even when benign words like research or wikipedia are appended`() {
        val evasiveSearch = ScreenUiContext(
            viewIds = listOf("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"),
            textsAndDescriptions = listOf("porn research - Google Search"),
            classNames = listOf("android.widget.TextView"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=porn+research")
        )
        val decision = BrowserGuardDetector.evaluate(
            packageName = "org.mozilla.firefox",
            uiContext = evasiveSearch,
            policy = defaultPolicy,
            dailyReelsCount = 0
        )
        assertTrue(decision.blocked)
        assertTrue(decision.isAdultContent)
    }

    @Test
    fun `blocks explicit anatomical and NSFW terms while preserving safe medical or benign phrases`() {
        val explicitQueries = listOf("boobs", "penis", "breast", "cowgirl", "69")
        for (term in explicitQueries) {
            val ctx = ScreenUiContext(
                viewIds = listOf("com.brave.browser:id/url_bar"),
                textsAndDescriptions = listOf("$term - Google Search"),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf("https://www.google.com/search?q=$term")
            )
            val decision = BrowserGuardDetector.evaluate(
                packageName = "com.brave.browser",
                uiContext = ctx,
                policy = defaultPolicy,
                dailyReelsCount = 0
            )
            assertTrue("Expected query '$term' to be blocked", decision.blocked)
            assertTrue("Expected query '$term' to be marked adult", decision.isAdultContent)
        }

        val safePhrases = listOf("breast cancer symptoms", "chicken breast recipe", "moon landing 1969")
        for (safe in safePhrases) {
            val ctx = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf(safe),
                classNames = listOf("android.widget.EditText"),
                inputOrUrlTexts = listOf(safe)
            )
            val decision = BrowserGuardDetector.evaluate(
                packageName = "com.android.chrome",
                uiContext = ctx,
                policy = defaultPolicy,
                dailyReelsCount = 0
            )
            assertFalse("Expected safe phrase '$safe' to be allowed", decision.blocked)
        }
    }

    @Test
    fun `respects dnsFilterEnabled off, blocks hardcore + safe mix, and allows safe query URLs`() {
        val disabledPolicy = defaultPolicy.copy(dnsFilterEnabled = false)
        val pornQuery = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("https://www.google.com/search?q=porn"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=porn")
        )
        assertFalse(BrowserGuardDetector.evaluate("com.android.chrome", pornQuery, disabledPolicy, 0).blocked)

        val mixedQuery = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("https://www.google.com/search?q=chicken+breast+porn"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=chicken+breast+porn")
        )
        assertTrue(BrowserGuardDetector.evaluate("com.android.chrome", mixedQuery, defaultPolicy, 0).blocked)

        val safeUrlQuery = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("https://www.google.com/search?q=breast+cancer+symptoms"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("https://www.google.com/search?q=breast+cancer+symptoms")
        )
        assertFalse(BrowserGuardDetector.evaluate("com.android.chrome", safeUrlQuery, defaultPolicy, 0).blocked)
    }

    @Test
    fun `blocks explicit anatomical, obfuscated, and Google SERP adult searches automatically`() {
        val terms = listOf("porn", "penis", "breast", "vagina", "clits", "p0rn", "v.a.g.i.n.a")
        for (term in terms) {
            // Simulate Chrome after results load: url_bar collapses to google.com while Wikipedia may appear in SERP snippets.
            val serpCtx = ScreenUiContext(
                viewIds = listOf("com.android.chrome:id/url_bar"),
                textsAndDescriptions = listOf(
                    "google.com",
                    term,
                    "en.wikipedia.org › wiki › Anatomy",
                    "Search results for $term"
                ),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = listOf("google.com")
            )
            val chromeDecision = BrowserGuardDetector.evaluate("com.android.chrome", serpCtx, defaultPolicy, 0)
            assertTrue("Expected Chrome search for '$term' to be blocked", chromeDecision.blocked)
            assertTrue("Expected '$term' to be marked adult", chromeDecision.isAdultContent)

            // Simulate Google App with many filter chips before the query
            val googleAppCtx = ScreenUiContext(
                viewIds = emptyList(),
                textsAndDescriptions = listOf("All", "Images", "Videos", "News", "Shopping", "More", "Filters", "SafeSearch", term),
                classNames = listOf("android.widget.TextView"),
                inputOrUrlTexts = emptyList()
            )
            val appDecision = BrowserGuardDetector.evaluate("com.google.android.googlequicksearchbox", googleAppCtx, defaultPolicy, 0)
            assertTrue("Expected Google App search for '$term' to be blocked", appDecision.blocked)
        }

        // Unfamiliar multi-signal adult domain / page classification without hardcoding the brand
        assertTrue(com.example.app.domain.model.BlockedDomainsCatalog.isAdultDomainHost("free-desi-sex-videos.com"))
        assertTrue(com.example.app.domain.model.BlockedDomainsCatalog.isAdultDomainHost("banglachoti.com"))
        assertTrue(com.example.app.domain.model.BlockedDomainsCatalog.isAdultDomainHost("redgifs.com"))
        assertTrue(com.example.app.domain.model.BlockedDomainsCatalog.isAdultDomainHost("literotica.com"))
        assertFalse(com.example.app.domain.model.BlockedDomainsCatalog.isAdultDomainHost("sussex.ac.uk"))

        // While actively typing "breast", wait so "breast cancer" can be typed, whereas explicit "porn" blocks right away
        val typingBreast = ScreenUiContext(
            viewIds = listOf("com.android.chrome:id/url_bar"),
            textsAndDescriptions = listOf("breast"),
            classNames = listOf("android.widget.EditText"),
            inputOrUrlTexts = listOf("breast")
        )
        assertFalse(BrowserGuardDetector.evaluate("com.android.chrome", typingBreast, defaultPolicy, 0, isActivelyTyping = true).blocked)
        assertTrue(BrowserGuardDetector.evaluate("com.android.chrome", typingBreast, defaultPolicy, 0, isActivelyTyping = false).blocked)
    }
}
