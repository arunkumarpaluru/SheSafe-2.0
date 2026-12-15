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


    fun readinessDetail(
        appNotificationsEnabled: Boolean,
        runtimePermissionGranted: Boolean,
        channelImportance: Int?
    ): String = when {
        !appNotificationsEnabled -> "Notifications are disabled for SheSafe in system settings."
        !runtimePermissionGranted -> "Grant notification permission to receive journey reminders."
        channelImportance != null && channelImportance <= 0 -> "The Safe Journey notification channel is disabled."
        else -> "System notifications are enabled; device power management may still delay delivery."
    }

    fun startMessage(scheduled: Boolean, notificationsEnabled: Boolean): String = when {
        !scheduled -> "Could not save or schedule the reminder. Please try again."
        !notificationsEnabled -> "Journey saved, but notifications are disabled. The ETA remains visible in SheSafe; enable notifications to receive a reminder."
        else -> "Journey reminder scheduled."
    }
}
