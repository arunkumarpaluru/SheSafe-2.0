package com.shesafe.app

/**
 * Prevents delayed or duplicate provider callbacks from moving the locally
 * retained journey trail backwards in time.
 */
object LocationHistoryPolicy {
    const val MAX_FIX_AGE_MILLIS = 120_000L
    const val MAX_FUTURE_SKEW_MILLIS = 30_000L

    fun accepts(previousCapturedAtMillis: Long?, nextCapturedAtMillis: Long): Boolean =
        nextCapturedAtMillis > 0L &&
            (previousCapturedAtMillis == null || nextCapturedAtMillis > previousCapturedAtMillis)

    /** Reject cached/stale fixes and timestamps implausibly ahead of device time. */
    fun isFresh(capturedAtMillis: Long, nowMillis: Long): Boolean =
        capturedAtMillis > 0L &&
            nowMillis >= 0L &&
            capturedAtMillis <= nowMillis + MAX_FUTURE_SKEW_MILLIS &&
            nowMillis - capturedAtMillis <= MAX_FIX_AGE_MILLIS
}
