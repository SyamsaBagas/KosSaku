package com.bumbuhabang.kossaku.util

import java.security.MessageDigest
import java.security.SecureRandom

object PasswordHasher {

    private const val SALT_BYTES = 16
    private const val DELIMITER = "$"

    fun hashPassword(rawPassword: String): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        val saltHex = salt.toHex()
        val digestHex = sha256Hex(saltHex + ":" + rawPassword)
        return "$saltHex$DELIMITER$digestHex"
    }

    fun verifyPassword(rawPassword: String, storedHash: String): Boolean {
        if (storedHash.isBlank()) return false
        val parts = storedHash.split(DELIMITER, limit = 2)
        if (parts.size != 2) return false
        val saltHex = parts[0]
        val expectedHex = parts[1]
        val actualHex = sha256Hex(saltHex + ":" + rawPassword)
        return MessageDigest.isEqual(
            expectedHex.toByteArray(Charsets.UTF_8),
            actualHex.toByteArray(Charsets.UTF_8)
        )
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return bytes.toHex()
    }

    private fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }
}
