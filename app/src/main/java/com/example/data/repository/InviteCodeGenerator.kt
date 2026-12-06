package com.example.data.repository

import java.security.SecureRandom
import java.util.UUID

object InviteCodeGenerator {
    // Excludes visually ambiguous characters (0, O, 1, I) while staying strictly ^[A-Z0-9-]+$
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()
    private val idRegex = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
    private val inviteRegex = Regex("^[A-Z0-9\\-]{8,24}$")

    fun generateInviteCode(): String {
        val part1 = buildString(4) {
            repeat(4) { append(ALPHABET[secureRandom.nextInt(ALPHABET.length)]) }
        }
        val part2 = buildString(4) {
            repeat(4) { append(ALPHABET[secureRandom.nextInt(ALPHABET.length)]) }
        }
        return "TB-$part1-$part2"
    }

    fun generateId(prefix: String): String {
        val cleanPrefix = prefix.replace(Regex("[^a-zA-Z0-9_\\-]"), "").take(24).ifBlank { "id" }
        val uuidPart = UUID.randomUUID().toString().replace("-", "").take(20)
        return "${cleanPrefix}_$uuidPart"
    }

    fun isValidId(value: String?): Boolean {
        return value != null && idRegex.matches(value)
    }

    fun isValidInviteCode(code: String?): Boolean {
        return code != null && inviteRegex.matches(code)
    }
}
