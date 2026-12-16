package com.shesafe.app

import android.app.NotificationManager
import android.content.Context
import androidx.work.WorkManager

/**
 * Explicit local-data deletion controls. The encrypted store and all dedicated
 * legacy stores are cleared, queued background work is cancelled, and an active
 * remote location share is revoked on a best-effort basis.
 */
object PrivacyControls {
    fun clearAllPersonalData(context: Context): Boolean {
        val appContext = context.applicationContext
        val prefs = try { SecureStorage.preferences(appContext) } catch (_: Exception) { return false }
        val remoteSessionId = PrivacyDataDeletionPolicy.remoteSessionToRevoke(
            prefs.getString("remote_location_session_id", null),
            prefs.getBoolean("remote_location_sharing_active", false)
        )

        // Stop local collection before clearing its persisted session metadata.
        try { LocationSharingService.stop(appContext) } catch (_: Exception) { }
        // Remote revocation is asynchronous and best-effort; the local deletion
        // result below never claims that a remote server acknowledged revocation.
        try {
            if (remoteSessionId != null) FirebaseLocationSharing.stopSession(remoteSessionId)
        } catch (_: Exception) { }

        val encryptedDeleted = try { prefs.edit().clear().commit() } catch (_: Exception) { false }

        // Clear every dedicated legacy store, including the original plaintext
        // safety_local store if an earlier migration left unsupported values behind.
        var legacyDeleted = true
        PrivacyDataDeletionPolicy.LEGACY_STORE_NAMES.forEach { storeName ->
            val cleared = try {
                appContext.getSharedPreferences(storeName, Context.MODE_PRIVATE)
                    .edit().clear().commit()
            } catch (_: Exception) { false }
            if (!cleared) legacyDeleted = false
        }

        val evidenceDeleted = try { EvidenceVault.clearAll(appContext) } catch (_: Exception) { false }

        // Delete-all also stops pending SMS retry and reminder jobs so no stale
        // safety task can run after the user's local records have been erased.
        try { WorkManager.getInstance(appContext).cancelAllWork() } catch (_: Exception) { }
        try {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(4202)
            manager.cancel(4204)
            manager.cancel(4301)
            manager.cancel(4410)
        } catch (_: Exception) { }
        return encryptedDeleted && legacyDeleted && evidenceDeleted
    }
}

/** Pure decisions for the local and remote portions of delete-all. */
internal object PrivacyDataDeletionPolicy {
    val LEGACY_STORE_NAMES = listOf("safety_local", "medical_id_local", "safe_journey")

    fun remoteSessionToRevoke(sessionId: String?, sharingActive: Boolean): String? {
        if (!sharingActive || sessionId.isNullOrBlank() || sessionId.length > 80) return null
        if (!sessionId.matches(Regex("[A-Fa-f0-9]{8}-[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4}-[A-Fa-f0-9]{4}-[A-Fa-f0-9]{12}"))) return null
        return sessionId
    }
}
