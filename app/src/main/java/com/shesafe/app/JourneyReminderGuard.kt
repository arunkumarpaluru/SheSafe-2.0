package com.shesafe.app

/** Pure validation for delayed journey workers; isolated for deterministic unit tests. */
object JourneyReminderGuard {
    fun isCurrent(active: Boolean, storedEta: Long, scheduledEta: Long): Boolean =
        active && scheduledEta > 0L && storedEta == scheduledEta
}
