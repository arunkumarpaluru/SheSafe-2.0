package com.shesafe.app

/** Safe normalization for the optional manual SOS cancellation countdown. */
internal object SosCountdownPolicy {
    const val MIN_SECONDS = 0
    const val MAX_SECONDS = 30

    fun normalize(seconds: Int): Int = seconds.coerceIn(MIN_SECONDS, MAX_SECONDS)
    fun isValid(seconds: Int): Boolean = seconds in MIN_SECONDS..MAX_SECONDS
    fun sendsImmediately(seconds: Int): Boolean = normalize(seconds) == 0
}
