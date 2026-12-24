package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedParentAccountTest {

    @Test
    fun encodeAndDecode_emptyList_returnsEmpty() {
        assertEquals("", SavedParentAccountCodec.encode(emptyList()))
        assertTrue(SavedParentAccountCodec.decode("").isEmpty())
        assertTrue(SavedParentAccountCodec.decode("invalid|line").isEmpty())
    }

    @Test
    fun encodeAndDecode_preservesSpecialCharactersAndOrdering() {
        val older = SavedParentAccount(
            uid = "uid-1",
            email = "mom@example.com",
            nickname = "Mom | Home\n100%",
            avatarBase64 = "abc123==",
            encryptedPassword = "gcm1:iv:body",
            lastUsedAt = 1_000L
        )
        val newer = SavedParentAccount(
            uid = "uid-2",
            email = "dad@example.com",
            nickname = "Dad",
            avatarBase64 = "xyz987==",
            encryptedPassword = "gcm1:iv2:body2",
            lastUsedAt = 5_000L
        )

        val encoded = SavedParentAccountCodec.encode(listOf(older, newer))
        val decoded = SavedParentAccountCodec.decode(encoded)

        assertEquals(2, decoded.size)
        assertEquals("uid-2", decoded[0].uid)
        assertEquals("uid-1", decoded[1].uid)
        assertEquals("Mom | Home\n100%", decoded[1].nickname)
        assertEquals("abc123==", decoded[1].avatarBase64)
        assertEquals("gcm1:iv:body", decoded[1].encryptedPassword)
    }

    @Test
    fun upsertFromSession_preservesExistingCredentialWhenBlank() {
        val initial = SavedParentAccountCodec.upsertFromSession(
            existing = emptyList(),
            uid = "uid-1",
            email = "promi@example.com",
            nickname = "promi",
            avatarBase64 = "avatar-old",
            encryptedPassword = "gcm1:secret-iv:secret-body",
            lastUsedAt = 1_000L
        )

        val refreshed = SavedParentAccountCodec.upsertFromSession(
            existing = initial,
            uid = "uid-1",
            email = "PROMI@example.com",
            nickname = "",
            avatarBase64 = "",
            encryptedPassword = "",
            lastUsedAt = 2_000L
        )

        assertEquals(1, refreshed.size)
        assertEquals("promi", refreshed[0].nickname)
        assertEquals("avatar-old", refreshed[0].avatarBase64)
        assertEquals("gcm1:secret-iv:secret-body", refreshed[0].encryptedPassword)
        assertEquals(2_000L, refreshed[0].lastUsedAt)
        assertTrue(refreshed[0].hasSavedCredential)
    }

    @Test
    fun updateProfile_updatesAvatarAndNicknameWithoutLosingCredential() {
        val initial = listOf(
            SavedParentAccount(
                uid = "uid-1",
                email = "ayon@example.com",
                nickname = "Ayon",
                avatarBase64 = "old-avatar",
                encryptedPassword = "gcm1:iv:body",
                lastUsedAt = 3_000L
            )
        )

        val updated = SavedParentAccountCodec.updateProfile(
            existing = initial,
            uid = "uid-1",
            email = "ayon@example.com",
            nickname = "Ayon Khan",
            avatarBase64 = ""
        )

        assertEquals(1, updated.size)
        assertEquals("Ayon Khan", updated[0].nickname)
        assertEquals("", updated[0].avatarBase64)
        assertEquals("gcm1:iv:body", updated[0].encryptedPassword)
        assertEquals(3_000L, updated[0].lastUsedAt)
    }

    @Test
    fun removeAccount_removesMatchingUidOrEmailOnly() {
        val list = listOf(
            SavedParentAccount(uid = "uid-1", email = "one@example.com", nickname = "One", lastUsedAt = 100L),
            SavedParentAccount(uid = "uid-2", email = "two@example.com", nickname = "Two", lastUsedAt = 200L)
        )

        val afterRemoveByEmail = SavedParentAccountCodec.removeAccount(list, "ONE@EXAMPLE.COM")
        assertEquals(1, afterRemoveByEmail.size)
        assertEquals("uid-2", afterRemoveByEmail[0].uid)

        val afterRemoveByUid = SavedParentAccountCodec.removeAccount(afterRemoveByEmail, "uid-2")
        assertTrue(afterRemoveByUid.isEmpty())
    }

    @Test
    fun displayName_fallsBackCleanlyAndDetectsCredential() {
        val noNick = SavedParentAccount(uid = "u1", email = "ayonr1670@gmail.com", nickname = "")
        assertEquals("ayonr1670", noNick.displayName)
        assertFalse(noNick.hasSavedCredential)

        val blankAll = SavedParentAccount(uid = "u2", email = "", nickname = "  ")
        assertEquals("Parent", blankAll.displayName)
    }

    @Test
    fun codec_capsSavedAccountsAtEightMostRecent() {
        var list = emptyList<SavedParentAccount>()
        for (i in 1..10) {
            list = SavedParentAccountCodec.upsertFromSession(
                existing = list,
                uid = "uid-$i",
                email = "user$i@example.com",
                nickname = "User $i",
                avatarBase64 = "",
                encryptedPassword = "gcm1:$i:$i",
                lastUsedAt = i * 1_000L
            )
        }

        val decoded = SavedParentAccountCodec.decode(SavedParentAccountCodec.encode(list))
        assertEquals(8, decoded.size)
        assertEquals("uid-10", decoded.first().uid)
        assertEquals("uid-3", decoded.last().uid)
    }
}
