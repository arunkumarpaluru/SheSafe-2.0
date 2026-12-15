package com.shesafe.app

/** Safe handling of a stored remote-share purpose during Safe Journey check-in. */
internal object GuardianSharePurposePolicy {
    private val independentlyManagedPurposes = setOf("SOS", "MANUAL")

    fun shouldRevokeOnJourneyCheckIn(purpose: String?): Boolean =
        purpose !in independentlyManagedPurposes
}
