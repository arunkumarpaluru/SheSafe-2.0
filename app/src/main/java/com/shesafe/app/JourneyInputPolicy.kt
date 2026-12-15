package com.shesafe.app

/** Bounds and sanitizes user-supplied journey labels before WorkManager persistence. */
internal object JourneyInputPolicy {
    const val MAX_DESTINATION_LENGTH = 80

    fun sanitizeDestination(value: String): String = value
        .map { character -> if (character.isISOControl()) ' ' else character }
        .filter { character ->
            character.code !in 0x202A..0x202E &&
                character.code !in 0x2066..0x2069 &&
                character.code != 0xFEFF
        }
        .joinToString("")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_DESTINATION_LENGTH)
        .ifBlank { "your destination" }

    fun isValidDurationMinutes(minutes: Int): Boolean = minutes in 1..1440

    fun remainingDelayMillis(nowMillis: Long, etaMillis: Long): Long? {
        if (nowMillis <= 0L || etaMillis <= 0L) return null
        return (etaMillis - nowMillis).coerceAtLeast(0L)
    }

    fun etaAfter(nowMillis: Long, minutes: Int): Long? {
        if (nowMillis <= 0L || !isValidDurationMinutes(minutes)) return null
        val delayMillis = minutes.toLong() * 60_000L
        if (nowMillis > Long.MAX_VALUE - delayMillis) return null
        return nowMillis + delayMillis
    }
}
