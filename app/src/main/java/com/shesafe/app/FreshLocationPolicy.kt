package com.shesafe.app

/** Validates a newly acquired foreground location fix before it is included in SOS. */
object FreshLocationPolicy {
    private const val MAX_FIX_AGE_MS = 30_000L
    private const val MAX_FUTURE_SKEW_MS = 30_000L

    fun assessment(
        latitude: Double,
        longitude: Double,
        timestampMillis: Long,
        nowMillis: Long,
        hasAccuracy: Boolean,
        accuracyMeters: Float
    ): String? {
        if (!latitude.isFinite() || !longitude.isFinite() ||
            latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        if (timestampMillis <= 0L || nowMillis < 0L) return null
        // Compare the difference only after ordering timestamps. This avoids
        // overflowing nowMillis + skew near the upper Long boundary.
        if (timestampMillis > nowMillis) {
            if (timestampMillis - nowMillis > MAX_FUTURE_SKEW_MS) return null
        } else if (nowMillis - timestampMillis > MAX_FIX_AGE_MS) {
            return null
        }
        if (hasAccuracy && (!accuracyMeters.isFinite() || accuracyMeters < 0f)) return null
        return when {
            hasAccuracy && accuracyMeters > 100f -> "FRESH LOCATION — LOW ACCURACY"
            else -> "FRESH DEVICE LOCATION"
        }
    }
}
