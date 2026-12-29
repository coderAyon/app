package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingPayloadParserTest {
    private val key = "Ab3_dE-9xYz01234567890Qr"
    private val link = PairingPayloadParser.buildInviteUrl("123456", "parentA", key)

    @Test
    fun linkCarriesCodeParentAndKey() {
        assertEquals("123456", PairingPayloadParser.extractPairingCode(link))
        assertEquals("parentA", PairingPayloadParser.extractParentId(link))
        assertEquals(key, PairingPayloadParser.extractLinkKey(link))
        assertEquals(link, PairingPayloadParser.extractVerifiedInviteUrl(link))
    }

    @Test
    fun linkIsFoundInsideACopiedMessage() {
        val message = "Open this link on the phone you want to connect with ShieldGuard:\n$link\nThanks"
        assertEquals(link, PairingPayloadParser.extractVerifiedInviteUrl(message))
        assertEquals(key, PairingPayloadParser.extractLinkKey(message))
        assertEquals("123456", PairingPayloadParser.extractPairingCode(message))
    }

    @Test
    fun olderLinksAndCodesStillWork() {
        val old = "https://coderayon.github.io/app/pair/?code=654321&pid=parentA"
        assertEquals(old, PairingPayloadParser.extractVerifiedInviteUrl(old))
        assertNull(PairingPayloadParser.extractLinkKey(old))
        assertNull(PairingPayloadParser.extractLinkKey(PairingPayloadParser.buildQrPayload("654321", "parentA")))
        assertEquals("654321", PairingPayloadParser.extractPairingCode("654 321"))
    }

    @Test
    fun otherSitesAreNotTrusted() {
        for (text in listOf(
            "https://evil.example/app/pair?code=123456&pid=x",
            "https://evil.example/?u=$link",
            "https://coderayon.github.io.evil.example/app/pair?code=123456",
            "https://coderayon.github.io/app/pair?pid=x",
            "my code is 123456",
            ""
        )) assertNull(text, PairingPayloadParser.extractVerifiedInviteUrl(text))
        assertNull(PairingPayloadParser.extractLinkKey("https://coderayon.github.io/app/pair?code=123456&k=short"))
    }
}
