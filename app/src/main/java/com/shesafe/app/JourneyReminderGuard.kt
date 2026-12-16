package com.shesafe.app

/** Pure validation for delayed journey workers; isolated for deterministic unit tests. */
object JourneyReminderGuard {
    fun isCurrent(active: Boolean, storedEta: Long, scheduledEta: Long): Boolean =
        active && scheduledEta > 0L && storedEta == scheduledEta
}


/** Guardian SMS is offered only for an enabled flow and a normalized valid phone number. */
object JourneyGuardianEscalationPolicy {
    fun shouldOffer(enabled: Boolean, primaryPhone: String?): Boolean =
        enabled && primaryPhone?.trim()?.matches(Regex("^\\+?[0-9]{7,15}$")) == true
}


/** Allows a delayed guardian prompt only for the still-active journey that scheduled it. */
object JourneyEscalationPolicy {
    fun shouldPrompt(active: Boolean, storedEta: Long, scheduledEta: Long, enabled: Boolean): Boolean =
        enabled && JourneyReminderGuard.isCurrent(active, storedEta, scheduledEta)
}


/** A reboot may restore only a valid, still-active ETA reminder. */
object JourneyReminderRecoveryPolicy {
    fun shouldRestore(active: Boolean, storedEta: Long): Boolean = active && storedEta > 0L
}
