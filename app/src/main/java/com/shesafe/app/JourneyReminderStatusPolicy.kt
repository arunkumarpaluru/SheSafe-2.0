package com.shesafe.app

/** Distinguishes a future local check-in reminder from a passed ETA. */
object JourneyReminderStatusPolicy {
    enum class Status { INACTIVE, SCHEDULED, DUE }

    fun assess(active: Boolean, etaMillis: Long, nowMillis: Long): Status = when {
        !active -> Status.INACTIVE
        etaMillis <= 0L || nowMillis <= 0L -> Status.DUE
        etaMillis <= nowMillis -> Status.DUE
        else -> Status.SCHEDULED
    }
}
