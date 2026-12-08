package com.shesafe.app

/** Only permissions required to attempt the two core SOS actions belong here. */
object EmergencyPermissionPolicy {
    fun missingCriticalPermissions(
        smsGranted: Boolean,
        callGranted: Boolean,
        smsPermission: String,
        callPermission: String
    ): List<String> = buildList {
        if (!smsGranted) add(smsPermission)
        if (!callGranted) add(callPermission)
    }

    /** Reports only denied SOS permissions that were part of the completed permission request. */
    fun deniedCriticalPermissions(
        requestedPermissions: Collection<String>,
        smsGranted: Boolean,
        callGranted: Boolean,
        smsPermission: String,
        callPermission: String
    ): List<String> = buildList {
        if (smsPermission in requestedPermissions && !smsGranted) add(smsPermission)
        if (callPermission in requestedPermissions && !callGranted) add(callPermission)
    }
    
    /** Gives a concrete in-app recovery path after a critical SOS permission is denied. */
    fun permissionRecoveryMessage(permissionLabel: String): String =
        "$permissionLabel permission was denied. SOS will continue only with actions currently allowed. To enable it later, open Profile & settings > Permission center."

    /** Offer a system-settings route only after a prior request was denied without rationale. */
    fun shouldOfferAppSettingsRecovery(
        permissionGranted: Boolean,
        wasRequestedBefore: Boolean,
        shouldShowRationale: Boolean
    ): Boolean = !permissionGranted && wasRequestedBefore && !shouldShowRationale
}
