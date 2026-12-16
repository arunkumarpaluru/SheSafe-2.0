package com.shesafe.app

/** Safe normalization for the optional manual SOS cancellation countdown. */
internal object SosCountdownPolicy {
    const val MIN_SECONDS = 0
    const val MAX_SECONDS = 30
    const val INVALID_VALUE_FALLBACK_SECONDS = 5

    fun normalize(seconds: Int): Int =
        if (isValid(seconds)) seconds else INVALID_VALUE_FALLBACK_SECONDS
    fun isValid(seconds: Int): Boolean = seconds in MIN_SECONDS..MAX_SECONDS
    fun sendsImmediately(seconds: Int): Boolean = normalize(seconds) == 0
}
