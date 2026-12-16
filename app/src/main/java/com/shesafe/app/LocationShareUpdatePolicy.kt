package com.shesafe.app

/** Client-side validation before a location update is sent to Firebase. */
internal object LocationShareUpdatePolicy {
    private const val MAX_FUTURE_SKEW_MS = 60 * 1000L
    private const val MAX_LOCATION_AGE_MS = 2 * 60 * 1000L

    fun isValid(
        sessionId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (!GuardianRevocationQueuePolicy.isValidSessionId(sessionId)) return false
        if (!latitude.isFinite() || latitude !in -90.0..90.0) return false
        if (!longitude.isFinite() || longitude !in -180.0..180.0) return false
        if (accuracyMeters != null && (!accuracyMeters.isFinite() || accuracyMeters < 0f)) return false
        if (capturedAtMillis <= 0L || nowMillis <= 0L) return false
        val earliestAccepted = (nowMillis - MAX_LOCATION_AGE_MS).coerceAtLeast(0L)
        if (capturedAtMillis < earliestAccepted) return false
        if (nowMillis > Long.MAX_VALUE - MAX_FUTURE_SKEW_MS) return capturedAtMillis <= nowMillis
        return capturedAtMillis <= nowMillis + MAX_FUTURE_SKEW_MS
    }
}
