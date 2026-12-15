package com.shesafe.app

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/** Strict session-ID gate and durable scheduling for remote share revocation. */
internal object GuardianShareRevocationScheduler {
    fun isValidSessionId(value: String): Boolean =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
            .matches(value)

    fun enqueue(context: Context, sessionId: String): Boolean {
        if (!isValidSessionId(sessionId)) return false
        return runCatching {
            val request = OneTimeWorkRequestBuilder<GuardianShareRevocationWorker>()
                .setInputData(Data.Builder().putString(GuardianShareRevocationWorker.KEY_SESSION_ID, sessionId).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                GuardianShareRevocationWorker.workName(sessionId),
                ExistingWorkPolicy.KEEP,
                request
            )
            true
        }.getOrDefault(false)
    }
}
