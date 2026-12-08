package com.shesafe.app

/** Pure validation for delayed journey workers; isolated for deterministic unit tests. */
object JourneyReminderGuard {
    fun isCurrent(active: Boolean, storedEta: Long, scheduledEta: Long): Boolean =
        active && scheduledEta > 0L && storedEta == scheduledEta
}


/** Guardian SMS is offered only when explicitly enabled and a primary contact exists. */
object JourneyGuardianEscalationPolicy {
    fun shouldOffer(enabled: Boolean, primaryPhone: String?): Boolean =
        enabled && !primaryPhone.isNullOrBlank()
}
