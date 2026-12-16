package com.shesafe.app

import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkManager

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

        // Queue remote revocation before erasing the session identifier. The worker
        // re-authenticates and retries transient failures, so deleting local data
        // does not silently abandon an active guardian link.
        val remoteSessionId = prefs.getString("remote_location_session_id", null)
        if (!remoteSessionId.isNullOrBlank()) {
            val revocationQueued = try {
                val request = androidx.work.OneTimeWorkRequestBuilder<GuardianShareRevocationWorker>()
                    .setInputData(
                        androidx.work.Data.Builder()
                            .putString(GuardianShareRevocationWorker.KEY_SESSION_ID, remoteSessionId)
                            .build()
                    )
                    .setBackoffCriteria(
                        androidx.work.BackoffPolicy.EXPONENTIAL,
                        30,
                        java.util.concurrent.TimeUnit.SECONDS
                    )
                    .build()
                WorkManager.getInstance(appContext).enqueueUniqueWork(
                    GuardianShareRevocationWorker.workName(remoteSessionId),
                    androidx.work.ExistingWorkPolicy.KEEP,
                    request
                )
                true
            } catch (_: Exception) { false }
            if (!revocationQueued) return false
        }

        // Revoke any pending/recorded guardian acknowledgement capabilities before erasing their local session IDs.
        val acknowledgementSessions = try {
            val history = JSONArray(prefs.getString("event_history", "[]") ?: "[]")
            buildSet {
                for (index in 0 until history.length()) {
                    val event = history.optJSONObject(index) ?: continue
                    val request = event.optJSONObject("guardianAcknowledgementRequest") ?: continue
                    request.optString("sessionId").takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        } catch (_: Exception) { emptySet() }
        if (acknowledgementSessions.isNotEmpty()) {
            val queued = try {
                acknowledgementSessions.forEach { sessionId ->
                    val request = androidx.work.OneTimeWorkRequestBuilder<GuardianAcknowledgementRevocationWorker>()
                        .setInputData(
                            androidx.work.Data.Builder()
                                .putString(GuardianAcknowledgementRevocationWorker.KEY_SESSION_ID, sessionId)
                                .build()
                        )
                        .setBackoffCriteria(
                            androidx.work.BackoffPolicy.EXPONENTIAL,
                            30,
                            java.util.concurrent.TimeUnit.SECONDS
                        )
                        .build()
                    WorkManager.getInstance(appContext).enqueueUniqueWork(
                        GuardianAcknowledgementRevocationWorker.workName(sessionId),
                        androidx.work.ExistingWorkPolicy.KEEP,
                        request
                    )
                }
                true
            } catch (_: Exception) { false }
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
                .remove("location_session_provider_available")
                .remove("remote_location_session_id")
                .remove("remote_location_share_url")
                .remove("remote_location_purpose")
                .remove("remote_location_sharing_active")
                .remove("remote_location_last_upload")
                .remove("remote_location_last_upload_attempt")
                .remove("remote_location_last_upload_success")
                .remove("remote_location_last_upload_failed")
                .remove("remote_location_last_upload_error")
                .remove("sos_live_location_prompt_enabled")
                .remove("offline_emergency_resources")
                .remove("offline_emergency_number")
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
        try { EvidenceCaptureRuntime.stopAndDiscard() } catch (_: Exception) { }
        val evidenceDeleted = try { EvidenceVault.clearAll(appContext) } catch (_: Exception) { false }
        val offlineMapDeleted = try { OfflineMbtilesStore.delete(appContext) } catch (_: Exception) { false }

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
        return legacyDeleted && evidenceDeleted && offlineMapDeleted
    }
}
