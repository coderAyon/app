package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinAndPolicyDomainTest {

    @Test
    fun `pin hasher validates matching 4-digit pin and rejects mismatch`() {
        val parentId = "parent_abc123"
        val hash = PinHasher.hashPin("4829", parentId)

        assertTrue(PinHasher.verifyPin("4829", parentId, hash))
        assertFalse(PinHasher.verifyPin("4828", parentId, hash))
        assertFalse(PinHasher.verifyPin("4829", "other_parent", hash))
        assertFalse(PinHasher.isValidPinFormat("123"))
        assertFalse(PinHasher.isValidPinFormat("12ab"))
    }

    @Test
    fun `pairing payload parser extracts 6-digit code from QR URI and raw text`() {
        val qr = PairingPayloadParser.buildQrPayload("904215", "uid_xyz")
        assertEquals("904215", PairingPayloadParser.extractPairingCode(qr))
        assertEquals("uid_xyz", PairingPayloadParser.extractParentId(qr))
        assertEquals("123456", PairingPayloadParser.extractPairingCode("123456"))
        assertNull(PairingPayloadParser.extractPairingCode("invalid"))
    }

    @Test
    fun `study mode and cut internet expand across all social app aliases`() {
        val policy = ChildDevicePolicy(
            childDeviceId = "c1",
            parentId = "p1",
            studyModeEnabled = true,
            cutAllSocialInternet = true,
            isDeviceLocked = true,
            emergencyUnlockedUntilMs = 2_000L
        )

        val blocked = policy.effectiveBlockedPackages()
        assertTrue("com.facebook.katana" in blocked)
        assertTrue("com.instagram.android" in blocked)
        assertTrue("com.google.android.youtube" in blocked)
        assertTrue("com.zhiliaoapp.musically" in blocked)
        assertTrue("com.ss.android.ugc.trill" in blocked)

        val netBlocked = policy.effectiveInternetBlockedPackages()
        assertTrue("com.instagram.android" in netBlocked)

        assertFalse(policy.isRemoteLockActive(nowMs = 1_500L))
        assertTrue(policy.isRemoteLockActive(nowMs = 3_000L))
    }
}
