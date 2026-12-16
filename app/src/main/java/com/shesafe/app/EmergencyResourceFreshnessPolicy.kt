package com.shesafe.app

enum class EmergencyResourceFreshness { RECENT, STALE, UNKNOWN }

/** Saved user-maintained directory entries are not externally verified. */
object EmergencyResourceFreshnessPolicy {
    const val MAX_AGE_MILLIS = 180L * 24L * 60L * 60L * 1000L

    fun assess(savedAtMillis: Long, nowMillis: Long): EmergencyResourceFreshness {
        if (savedAtMillis <= 0L || nowMillis < 0L || savedAtMillis > nowMillis) {
            return EmergencyResourceFreshness.UNKNOWN
        }
        return if (nowMillis - savedAtMillis > MAX_AGE_MILLIS) {
            EmergencyResourceFreshness.STALE
        } else {
            EmergencyResourceFreshness.RECENT
        }
    }
}
