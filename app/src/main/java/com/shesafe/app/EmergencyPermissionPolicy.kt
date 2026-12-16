package com.shesafe.app

/** Only permissions required to attempt the two core SOS actions belong here. */
object EmergencyPermissionPolicy {
    fun missingCriticalPermissions(
        smsGranted: Boolean,
        callGranted: Boolean,
        smsPermission: String,
        callPermission: String
    ): List<String> = buildList {
        if (!smsGranted && smsPermission.isNotBlank()) add(smsPermission)
        if (!callGranted && callPermission.isNotBlank()) add(callPermission)
    }.distinct()
}
