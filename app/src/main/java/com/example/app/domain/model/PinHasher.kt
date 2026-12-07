package com.example.app.domain.model

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

object PinHasher {
    private const val DOMAIN_TAG = "ShieldGuard:ParentPin:v1"

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length == 4 && pin.all { it in '0'..'9' }
    }

    fun hashPin(pin: String, salt: String): String {
        require(isValidPinFormat(pin)) { "PIN must be exactly 4 digits" }
        require(salt.isNotBlank()) { "PIN salt must not be blank" }
        val input = "$DOMAIN_TAG:$salt:$pin"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun verifyPin(pin: String, salt: String, expectedHash: String): Boolean {
        if (!isValidPinFormat(pin) || salt.isBlank() || expectedHash.isBlank()) return false
        val actualHash = hashPin(pin, salt)
        return MessageDigest.isEqual(
            actualHash.toByteArray(StandardCharsets.UTF_8),
            expectedHash.toByteArray(StandardCharsets.UTF_8)
        )
    }
}
