package com.shesafe.app

object JourneyNotificationPolicy {
    fun notificationsAvailable(
        appNotificationsEnabled: Boolean,
        runtimePermissionGranted: Boolean,
        channelImportance: Int?
    ): Boolean =
        appNotificationsEnabled &&
            runtimePermissionGranted &&
            (channelImportance == null || channelImportance > 0)

    fun startMessage(scheduled: Boolean, notificationsEnabled: Boolean): String = when {
        !scheduled -> "Could not save or schedule the reminder. Please try again."
        !notificationsEnabled -> "Journey saved, but notifications are disabled. The ETA remains visible in SheSafe; enable notifications to receive a reminder."
        else -> "Journey reminder scheduled."
    }
}
