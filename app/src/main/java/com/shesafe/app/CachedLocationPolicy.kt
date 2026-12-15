package com.shesafe.app

/** Validates cached SOS coordinates and labels age/accuracy without claiming a fresh fix. */
object CachedLocationPolicy {
    private const val MAX_FUTURE_SKEW_MS = 30_000L
    private const val STALE_AFTER_MS = 120_000L
    private const val LOW_ACCURACY_METERS = 100f

    fun assessment(latitude: Double, longitude: Double, timestampMillis: Long, nowMillis: Long, hasAccuracy: Boolean, accuracyMeters: Float): String? {
        if (!latitude.isFinite() || !longitude.isFinite() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        if (timestampMillis <= 0L || nowMillis < 0L) return null
        // Compare after ordering to avoid overflow near Long.MAX_VALUE.
        val age = if (timestampMillis > nowMillis) {
            if (timestampMillis - nowMillis > MAX_FUTURE_SKEW_MS) return null
            0L
        } else {
            nowMillis - timestampMillis
        }
        if (hasAccuracy && (!accuracyMeters.isFinite() || accuracyMeters < 0f)) return null
        return when {
            age > STALE_AFTER_MS -> "LAST KNOWN LOCATION — MAY BE OUTDATED"
            hasAccuracy && accuracyMeters > LOW_ACCURACY_METERS -> "Last known location — low accuracy"
            else -> "Last known device location"
        }
    }

    fun ageMinutes(timestampMillis: Long, nowMillis: Long): Long {
        if (timestampMillis <= 0L || nowMillis < 0L || timestampMillis >= nowMillis) return 0L
        return (nowMillis - timestampMillis) / 60_000L
    }
}
