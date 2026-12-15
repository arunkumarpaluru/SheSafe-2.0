package com.shesafe.app

import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkManager
import android.content.Intent

/**
 * Explicit local-data deletion controls. Encrypted and dedicated legacy stores are
 * cleared before dependent reminders are cancelled. Queued SMS work finds no event
 * to retry after the encrypted history has been deleted.
 */
object PrivacyControls {
    private val LEGACY_PERSONAL_DATA_STORES = listOf("medical_id_local", "safe_journey")

    fun clearAllPersonalData(context: Context): Boolean {
        val appContext = context.applicationContext
        val prefs = try { SecureStorage.preferences(appContext) } catch (_: Exception) { return false }
        // Cancel queued notifications while event IDs are still available to
        // enumerate their notification IDs before deleting the event history.
        runCatching { SmartSosEscalation.cancelAll(appContext) }
        runCatching { WorkManager.getInstance(appContext).cancelAllWorkByTag(SmsRetryWorker.WORK_TAG) }

        // Serialize against GPS callbacks before removing the opt-in marker and points.
        val locationDeleted = try { LocationSessionStorage.clear(appContext) } catch (_: Exception) { false }
        val encryptedDeleted = try {
            synchronized(EmergencyEventHistoryStorage.lock) {
                prefs.edit()
                .remove("contacts")
                .remove("event_history")
                .remove("medical_profile")
                .remove("journey_active")
                .remove("journey_destination")
                .remove("journey_eta")
                .remove("journey_guardian_prompt_enabled")
                .remove("sos_countdown_seconds")
                .remove("emergency_pin_salt")
                .remove("emergency_pin_hash")
                .remove("duress_pin_salt")
                .remove("duress_pin_hash")
                .remove("pin_failed_attempts")
                .remove("pin_locked_until")
                .remove("low_battery_alerts_enabled")
                .remove("history_retention_limit")
                .remove("evidence_retention_limit")
                .remove("offline_emergency_resources")
                .remove("location_session_points")
                .remove("location_session_active")
                .remove("location_session_last_fix")
                .remove("location_session_retention")
                .remove(SmartSosEscalation.KEY_ENABLED)
                .commit()
            }
        } catch (_: Exception) { false }
        if (!encryptedDeleted) return false

        // Stop any active location collection before clearing its retained points.
        // stopService is safe from this cleanup path even when the app is backgrounded;
        // the service's onDestroy removes location callbacks and persists inactive state.
        try {
            appContext.stopService(Intent(appContext, LocationSharingService::class.java))
        } catch (_: Exception) { }

        val evidenceDeleted = try { EvidenceVault.clearAll(appContext) } catch (_: Exception) { false }

        // These files were used by older Medical ID and Safe Journey implementations.
        // They are dedicated feature stores, so clearing them cannot erase unrelated settings.
        var legacyDeleted = true
        LEGACY_PERSONAL_DATA_STORES.forEach { storeName ->
            val cleared = try {
                appContext.getSharedPreferences(storeName, Context.MODE_PRIVATE)
                    .edit().clear().commit()
            } catch (_: Exception) { false }
            if (!cleared) legacyDeleted = false
        }

        try {
            WorkManager.getInstance(appContext).cancelUniqueWork("shesafe-safe-journey-checkin")
            WorkManager.getInstance(appContext).cancelUniqueWork("shesafe-safe-journey-escalation")
        } catch (_: Exception) { }
        try {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(4202)
            manager.cancel(4204)
            manager.cancel(4301)
        } catch (_: Exception) { }
        return locationDeleted && legacyDeleted && evidenceDeleted
    }
}
