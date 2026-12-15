package com.shesafe.app

/** Monotonic throttle for explicit live-location session uploads. */
internal object LocationUploadThrottlePolicy {
    const val MIN_INTERVAL_MS = 30_000L

    fun shouldUpload(
        sessionActive: Boolean,
        sessionId: String?,
        uploadInFlight: Boolean,
        nowElapsedMillis: Long,
        lastUploadElapsedMillis: Long?
    ): Boolean {
        val validSessionId = sessionId?.let { GuardianRevocationQueuePolicy.isValidSessionId(it) } == true
        if (!sessionActive || !validSessionId || uploadInFlight || nowElapsedMillis < 0L) return false
        if (lastUploadElapsedMillis == null) return true
        if (lastUploadElapsedMillis < 0L) return false
        if (nowElapsedMillis < lastUploadElapsedMillis) return true
        return nowElapsedMillis - lastUploadElapsedMillis >= MIN_INTERVAL_MS
    }
}
