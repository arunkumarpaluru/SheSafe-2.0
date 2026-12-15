package com.shesafe.app

/** Prevents old or clock-invalid location history from being shared as a current snapshot. */
object LocationSnapshotPolicy {
    const val MAX_AGE_MILLIS = 5 * 60 * 1000L
    const val MAX_FUTURE_SKEW_MILLIS = 30 * 1000L

    fun isShareable(capturedAtMillis: Long, nowMillis: Long): Boolean {
        if (capturedAtMillis <= 0L || nowMillis <= 0L) return false
        return if (capturedAtMillis > nowMillis) {
            capturedAtMillis - MAX_FUTURE_SKEW_MILLIS <= nowMillis
        } else {
            capturedAtMillis >= nowMillis - MAX_AGE_MILLIS
        }
    }
}
