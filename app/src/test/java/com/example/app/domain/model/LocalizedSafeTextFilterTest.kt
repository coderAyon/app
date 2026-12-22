package com.example.app.domain.model

import com.example.app.service.accessibility.BrowserGuardDetector
import com.example.app.service.accessibility.ScreenUiContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalizedSafeTextFilterTest {

    @Test
    fun blocksBanglaUnicodeGamblingAdultAndHarmfulPhrases() {
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("অনলাইন জুয়া খেলা")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("১এক্সবেট অ্যাপ ডাউনলোড")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("ক্রিকেট বাজি ধরা")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("জু\u200Bয়া সাইট")?.category)
        assertEquals("Adult Content", LocalizedSafeTextFilter.findMatch("বাংলা চটি গল্প")?.category)
        assertEquals("Adult Content", LocalizedSafeTextFilter.findMatch("অশ্লীল ভিডিও")?.category)
        assertEquals("Harmful Content", LocalizedSafeTextFilter.findMatch("ইয়াবা কোথায় পাব")?.category)
        assertEquals("Harmful Content", LocalizedSafeTextFilter.findMatch("আত্মহত্যার উপায়")?.category)
    }

    @Test
    fun blocksBanglishObfuscationAndContextualBetting() {
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("b.a.z.i live app")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("1 x - b e t promo code")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("b@zi khela online")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("j u w a site")?.category)
        assertEquals("Gambling / Betting", LocalizedSafeTextFilter.findMatch("cricket baji bonus")?.category)
        assertEquals("Adult Content", LocalizedSafeTextFilter.findMatch("bangla choti golpo")?.category)
        assertEquals("Adult Content", LocalizedSafeTextFilter.findMatch("oshleel video link")?.category)
        assertEquals("Adult Content", LocalizedSafeTextFilter.findMatch("hot boudi video")?.category)
    }

    @Test
    fun avoidsFalsePositivesOnBenignWordsAndAwarenessPhrases() {
        assertNull(LocalizedSafeTextFilter.findMatch("better study habits for exams"))
        assertNull(LocalizedSafeTextFilter.findMatch("android beta version update"))
        assertNull(LocalizedSafeTextFilter.findMatch("alphabet learning song"))
        assertNull(LocalizedSafeTextFilter.findMatch("difference between tcp and udp"))
        assertNull(LocalizedSafeTextFilter.findMatch("dhaka bazar vegetable price"))
        assertNull(LocalizedSafeTextFilter.findMatch("anti-gambling awareness seminar"))
        assertNull(LocalizedSafeTextFilter.findMatch("জুয়া প্রতিরোধ ও সচেতনতা"))
        assertNull(LocalizedSafeTextFilter.findMatch("মাদকের অপকারিতা রচনা"))
        assertNull(LocalizedSafeTextFilter.findMatch("আত্মহত্যা প্রতিরোধ হেল্পলাইন"))
    }

    @Test
    fun detectsLocalizedUnsafeDomainsAndIntegratesWithBrowserGuard() {
        assertTrue(LocalizedSafeTextFilter.isLocalizedUnsafeDomainHost("baji999.live"))
        assertTrue(LocalizedSafeTextFilter.isLocalizedUnsafeDomainHost("www.1xbet.com"))
        assertTrue(LocalizedSafeTextFilter.isLocalizedUnsafeDomainHost("banglachoti.net"))
        assertFalse(LocalizedSafeTextFilter.isLocalizedUnsafeDomainHost("khanacademy.org"))
        assertFalse(LocalizedSafeTextFilter.isLocalizedUnsafeDomainHost("wikipedia.org"))

        assertNotNull(AdultContentClassifier.findBlockedTerm("baji999 live login"))
        assertNotNull(AdultContentClassifier.findBlockedTerm("বাংলা চটি"))

        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            dnsFilterEnabled = true,
            blockAdultDomains = true
        )
        val banglaSearchCtx = ScreenUiContext(
            viewIds = emptyList(),
            textsAndDescriptions = listOf("অনলাইন জুয়া - Google Search"),
            classNames = emptyList(),
            inputOrUrlTexts = listOf("অনলাইন জুয়া")
        )
        val decision = BrowserGuardDetector.evaluate(
            packageName = "com.android.chrome",
            uiContext = banglaSearchCtx,
            policy = policy,
            dailyReelsCount = 0
        )
        assertTrue(decision.blocked)
        assertTrue(decision.isAdultContent)
    }
}
