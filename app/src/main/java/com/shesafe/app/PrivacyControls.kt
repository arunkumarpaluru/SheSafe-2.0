package com.shesafe.app

import android.app.NotificationManager
import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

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
        // A locally forgotten share must also be revoked remotely. Persist the
        // revocation worker before clearing the only local session identifier;
        // otherwise an offline device could leave a live share link accessible.
        val remoteSessionId = prefs.getString("remote_location_session_id", null)
        if (!remoteSessionId.isNullOrBlank()) {
            val queued = runCatching {
                val request = OneTimeWorkRequestBuilder<GuardianShareRevocationWorker>()
                    .setInputData(Data.Builder().putString(GuardianShareRevocationWorker.KEY_SESSION_ID, remoteSessionId).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(appContext).enqueueUniqueWork(
                    GuardianShareRevocationWorker.workName(remoteSessionId),
                    ExistingWorkPolicy.KEEP,
                    request
                )
            }.isSuccess
            if (!queued) return false
        }

        val encryptedDeleted = try {
            prefs.edit()
                .remove("contacts")
                .remove("event_history")
                .remove("medical_profile")
                .remove("medical_id_include_in_sos")
                .remove("journey_active")
                .remove("journey_destination")
                .remove("journey_eta")
                .remove("journey_guardian_prompt_enabled")
                .remove("sos_countdown_seconds")
                .remove("low_battery_alerts_enabled")
                .remove("history_retention_limit")
                .remove("emergency_pin_salt")
                .remove("emergency_pin_hash")
                .remove("duress_pin_salt")
                .remove("duress_pin_hash")
                .remove("pin_failed_attempts")
                .remove("pin_locked_until")
                .remove("location_session_active")
                .remove("location_session_last_fix")
                .remove("location_session_points")
                .remove("location_session_retention")
                .remove("offline_emergency_resources")
                .remove("offline_emergency_number")
                .remove("remote_location_session_id")
                .remove("remote_location_share_url")
                .remove("remote_location_purpose")
                .putBoolean("remote_location_sharing_active", false)
                .commit()
        } catch (_: Exception) { false }
        if (!encryptedDeleted) return false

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

        // Stop the user-started foreground location service before deleting its history.
        try { LocationSharingService.stop(appContext) } catch (_: Exception) { }
        val evidenceDeleted = try { EvidenceVault.clearAll(appContext) } catch (_: Exception) { false }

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
        return legacyDeleted && evidenceDeleted
    }
}
