package com.shesafe.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

/**
 * Retries optional guardian push delivery when the device regains internet.
 *
 * The outbox contains only the random SOS event ID. Emergency SMS/call and
 * locally saved event history are executed independently by the SOS flow.
 */
class GuardianAlertOutboxWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val eventId = inputData.getString(KEY_EVENT_ID)
            ?.takeIf { EVENT_ID_PATTERN.matches(it) }
            ?: return Result.failure()

        return try {
            Tasks.await(FirebaseAccountRepository.sendGuardianAlertsForEventTask(eventId), 30, TimeUnit.SECONDS)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val KEY_EVENT_ID = "guardian_alert_event_id"
        private val EVENT_ID_PATTERN = Regex(
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$"
        )

        fun enqueue(context: Context, eventId: String) {
            if (!EVENT_ID_PATTERN.matches(eventId)) return
            val request = OneTimeWorkRequestBuilder<GuardianAlertOutboxWorker>()
                .setInputData(workDataOf(KEY_EVENT_ID to eventId))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(
                    androidx.work.BackoffPolicy.EXPONENTIAL,
                    30,
                    TimeUnit.SECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "guardian-alert-$eventId",
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
