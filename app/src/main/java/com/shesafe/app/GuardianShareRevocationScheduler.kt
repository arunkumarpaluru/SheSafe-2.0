package com.shesafe.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/** Strict session-ID gate and durable scheduling for remote share revocation. */
internal object GuardianShareRevocationScheduler {
    private const val PENDING_KEY = "guardian_revocation_pending_sessions"

    fun isValidSessionId(value: String): Boolean = GuardianRevocationQueuePolicy.isValidSessionId(value)

    @Synchronized
    fun enqueue(context: Context, sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        val canonicalSessionId = sessionId.lowercase()
        val appContext = context.applicationContext
        val prefs = try { SecureStorage.preferences(appContext) } catch (_: Exception) { return false }
        val pending = readPending(prefs.getString(PENDING_KEY, "[]")) ?: return false
        if (canonicalSessionId !in pending) {
            val updated = GuardianRevocationQueuePolicy.add(pending, canonicalSessionId) ?: return false
            if (!prefs.edit().putString(PENDING_KEY, JSONArray(updated).toString()).commit()) return false
        }
        return runCatching {
            val request = OneTimeWorkRequestBuilder<GuardianShareRevocationWorker>()
                .setInputData(Data.Builder().putString(GuardianShareRevocationWorker.KEY_SESSION_ID, canonicalSessionId).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                GuardianShareRevocationWorker.workName(canonicalSessionId),
                ExistingWorkPolicy.KEEP,
                request
            )
            true
        }.getOrDefault(false)
    }

    /** Re-enqueues persisted revocations after process death, reboot or app update. */
    @Synchronized
    fun restorePending(context: Context) {
        val prefs = runCatching { SecureStorage.preferences(context.applicationContext) }.getOrNull() ?: return
        val pending = readPending(prefs.getString(PENDING_KEY, "[]")) ?: return
        pending.forEach { sessionId ->
            enqueue(context, sessionId)
        }
    }

    /** Called only after the remote stop callable has succeeded. */
    @Synchronized
    fun markCompleted(context: Context, sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        val prefs = try { SecureStorage.preferences(context.applicationContext) } catch (_: Exception) { return false }
        val pending = readPending(prefs.getString(PENDING_KEY, "[]")) ?: return false
        val remaining = GuardianRevocationQueuePolicy.remove(pending, sessionId)
        return prefs.edit().putString(PENDING_KEY, JSONArray(remaining).toString()).commit()
    }

    private fun readPending(raw: String?): List<String>? {
        if (raw == null) return emptyList()
        return try {
            val array = JSONArray(raw)
            if (!GuardianRevocationQueuePolicy.isValidQueueSize(array.length())) return null
            GuardianRevocationQueuePolicy.normalize(
                (0 until array.length()).map { index -> array.optString(index) }
            )
        } catch (_: Exception) { null }
    }
}
