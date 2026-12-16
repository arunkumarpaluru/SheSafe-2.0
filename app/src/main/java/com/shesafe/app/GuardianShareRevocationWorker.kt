package com.shesafe.app

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.firebase.functions.FirebaseFunctionsException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Retries server-side revocation until the guardian bearer link is confirmed inactive. */
class GuardianShareRevocationWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {
    override fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID) ?: return Result.failure()
        if (!GuardianRevocationQueuePolicy.isValidSessionId(sessionId)) return Result.failure()

        val completed = CountDownLatch(1)
        val outcome = AtomicReference<kotlin.Result<Unit>?>(null)
        try {
            FirebaseLocationSharing.stopSession(sessionId) { result ->
                outcome.set(result)
                completed.countDown()
            }
        } catch (error: Exception) {
            outcome.set(kotlin.Result.failure(error))
            completed.countDown()
        }

        val callbackArrived = try {
            completed.await(CALLBACK_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!callbackArrived) {
            return if (GuardianRevocationRetryPolicy.shouldRetry(null, runAttemptCount)) Result.retry()
            else Result.failure()
        }

        val error = outcome.get()?.exceptionOrNull()
        if (error != null) {
            val code = (error as? FirebaseFunctionsException)?.code?.name
            return if (GuardianRevocationRetryPolicy.shouldRetry(code, runAttemptCount)) Result.retry()
            else Result.failure()
        }

        return if (GuardianShareRevocationScheduler.markCompleted(applicationContext, sessionId)) {
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        const val KEY_SESSION_ID = "session_id"
        private const val CALLBACK_TIMEOUT_SECONDS = 25L

        fun workName(sessionId: String): String = "shesafe-guardian-revoke-${sessionId.lowercase()}"
    }
}
