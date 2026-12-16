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
    /** Returns the newest valid timestamp even if a trailing stored point is malformed. */
    fun latestPositiveTimestamp(capturedAtMillis: List<Long?>): Long? =
        capturedAtMillis.filterNotNull().filter { it > 0L }.maxOrNull()

    fun isValidCoordinate(latitude: Double, longitude: Double): Boolean =
        latitude.isFinite() && longitude.isFinite() &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0

    fun isFresh(capturedAtMillis: Long, nowMillis: Long): Boolean =
        capturedAtMillis > 0L &&
            nowMillis >= 0L &&
            capturedAtMillis <= nowMillis + MAX_FUTURE_SKEW_MILLIS &&
            nowMillis - capturedAtMillis <= MAX_FIX_AGE_MILLIS
}
