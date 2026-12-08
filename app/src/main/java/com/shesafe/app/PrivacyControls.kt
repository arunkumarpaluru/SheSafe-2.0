package com.shesafe.app

import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkManager

/**
 * Explicit local-data deletion controls. Deletion is committed to encrypted storage
 * before dependent reminders are cancelled. Queued SMS work finds no event to retry.
 */
object PrivacyControls {
    fun clearAllPersonalData(context: Context): Boolean {
        val appContext = context.applicationContext
        val prefs = try { SecureStorage.preferences(appContext) } catch (_: Exception) { return false }
        val deleted = try {
            prefs.edit()
                .remove("contacts")
                .remove("event_history")
                .remove("medical_profile")
                .remove("journey_active")
                .remove("journey_destination")
                .remove("journey_eta")
                .commit()
        } catch (_: Exception) { false }
        if (!deleted) return false
        try { WorkManager.getInstance(appContext).cancelUniqueWork("shesafe-safe-journey-checkin") } catch (_: Exception) { }
        try {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(4202)
        } catch (_: Exception) { }
        return true
    }
}
