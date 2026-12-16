package com.shesafe.app

/** Bounds and sanitizes user-supplied journey labels before WorkManager persistence. */
internal object JourneyInputPolicy {
    const val MAX_DESTINATION_LENGTH = 80

    fun sanitizeDestination(value: String): String {
        val normalized = value
            .map { character ->
                if (character.isISOControl() || character.isWhitespace() || Character.isSpaceChar(character)) ' '
                else character
            }
            .filter { character ->
                character.code != 0x00AD &&
                    character.code != 0x034F &&
                    character.code != 0x061C &&
                    character.code !in 0x200B..0x200F &&
                    character.code !in 0x202A..0x202E &&
                    character.code !in 0x2060..0x206F &&
                    character.code != 0xFEFF
            }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
        val truncated = normalized.take(MAX_DESTINATION_LENGTH)
        // String.take counts UTF-16 code units; retain complete supplementary characters.
        val safe = if (truncated.isNotEmpty() && truncated.last().isHighSurrogate()) {
            truncated.dropLast(1)
        } else {
            truncated
        }
        return safe.ifBlank { "your destination" }
    }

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
