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

    fun isValidSessionId(value: String): Boolean =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
            .matches(value)

    @Synchronized
    fun enqueue(context: Context, sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        val appContext = context.applicationContext
        val prefs = try { SecureStorage.preferences(appContext) } catch (_: Exception) { return false }
        val pending = readPending(prefs.getString(PENDING_KEY, "[]"))
        if (sessionId !in pending) {
            val updated = GuardianRevocationQueuePolicy.add(pending, sessionId) ?: return false
            if (!prefs.edit().putString(PENDING_KEY, JSONArray(updated).toString()).commit()) return false
        }
        return runCatching {
            val request = OneTimeWorkRequestBuilder<GuardianShareRevocationWorker>()
                .setInputData(Data.Builder().putString(GuardianShareRevocationWorker.KEY_SESSION_ID, sessionId).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                GuardianShareRevocationWorker.workName(sessionId),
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
        readPending(prefs.getString(PENDING_KEY, "[]")).forEach { sessionId ->
            enqueue(context, sessionId)
        }
    }

    /** Called only after the remote stop callable has succeeded. */
    @Synchronized
    fun markCompleted(context: Context, sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        val prefs = try { SecureStorage.preferences(context.applicationContext) } catch (_: Exception) { return false }
        val remaining = GuardianRevocationQueuePolicy.remove(readPending(prefs.getString(PENDING_KEY, "[]")), sessionId)
        return prefs.edit().putString(PENDING_KEY, JSONArray(remaining).toString()).commit()
    }

    private fun readPending(raw: String?): List<String> {
        return try {
            val array = JSONArray(raw ?: "[]")
            GuardianRevocationQueuePolicy.normalize(
                (0 until array.length()).map { index -> array.optString(index) }
            )
        } catch (_: Exception) { emptyList() }
    }
}
