package com.shesafe.app

/** Input and legacy-record validation for user-maintained offline emergency contacts. */
internal object OfflineEmergencyResourcePolicy {
    const val MAX_ENTRIES = 100
    private const val MAX_FUTURE_TIMESTAMP_SKEW_MS = 5 * 60 * 1000L
    private val DISALLOWED_FORMAT_CODE_POINTS = setOf(0x061C, 0x200E, 0x200F, 0x2060, 0xFEFF)

    fun sanitizeText(value: String, limit: Int): String {
        if (limit <= 0) return ""
        val normalized = value
            .map { character -> if (character.isISOControl() || character.isWhitespace() || Character.isSpaceChar(character)) ' ' else character }
            .filter { character ->
                character.code !in DISALLOWED_FORMAT_CODE_POINTS &&
                    character.code !in 0x202A..0x202E &&
                    character.code !in 0x2066..0x206F
            }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
        val truncated = normalized.take(limit)
        // Kotlin String.take counts UTF-16 code units; never persist a dangling high surrogate.
        return if (truncated.isNotEmpty() && truncated.last().isHighSurrogate()) {
            truncated.dropLast(1)
        } else {
            truncated
        }
    }


    fun parseFiniteCoordinate(value: Any?): Double? =
        (value as? Number)?.toDouble()?.takeIf { it.isFinite() }

    fun parseSafeIntegerTimestamp(value: Any?): Long? = when (value) {
        is Byte, is Short, is Int, is Long -> (value as Number).toLong()
        is Number -> value.toString()
            .takeIf { it.matches(Regex("^-?(0|[1-9][0-9]*)$")) }
            ?.toLongOrNull()
        else -> null
    }

    fun isValidPhone(value: String): Boolean {
        if (value.isBlank() || value.any { !(it in '0'..'9' || it in "+- ()") }) return false
        val trimmed = value.trim()
        if (trimmed.count { it == '+' } > 1 || ('+' in trimmed && !trimmed.startsWith("+"))) return false
        val digits = trimmed.count { it in '0'..'9' }
        return digits in 7..15
    }

    fun hasValidCoordinates(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null && longitude == null) return true
        if (latitude == null || longitude == null) return false
        return latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0
    }

    fun isValidRecordTimestamp(savedAt: Long, now: Long = System.currentTimeMillis()): Boolean {
        if (savedAt <= 0L || now <= 0L) return false
        if (now > Long.MAX_VALUE - MAX_FUTURE_TIMESTAMP_SKEW_MS) return savedAt <= now
        return savedAt <= now + MAX_FUTURE_TIMESTAMP_SKEW_MS
    }

    fun canAddEntry(currentCount: Int): Boolean = currentCount in 0 until MAX_ENTRIES
}
