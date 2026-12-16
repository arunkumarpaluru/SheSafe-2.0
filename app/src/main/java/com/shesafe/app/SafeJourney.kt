package com.shesafe.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import com.google.android.gms.tasks.Tasks
import com.google.firebase.functions.FirebaseFunctions

object SafeJourneyStore {
    private const val ACTIVE_KEY = "journey_active"
    private const val DESTINATION_KEY = "journey_destination"
    private const val ETA_KEY = "journey_eta"
    private const val GUARDIAN_PROMPT_KEY = "journey_guardian_prompt_enabled"
    private const val WORK_NAME = "shesafe-safe-journey-checkin"
    internal const val ESCALATION_WORK_NAME = "shesafe-safe-journey-escalation"

    fun active(context: Context): Boolean =
        SecureStorage.preferences(context).getBoolean(ACTIVE_KEY, false)

    fun destination(context: Context): String =
        SecureStorage.preferences(context).getString(DESTINATION_KEY, "") ?: ""

    fun eta(context: Context): Long =
        SecureStorage.preferences(context).getLong(ETA_KEY, 0L)

    fun guardianPromptEnabled(context: Context): Boolean =
        SecureStorage.preferences(context).getBoolean(GUARDIAN_PROMPT_KEY, false)

    fun start(context: Context, destination: String, minutes: Int, guardianPromptEnabled: Boolean = false): Boolean {
        if (minutes !in 1..1440) return false
        val cleanDestination = destination.trim().ifBlank { "your destination" }
        val due = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(minutes.toLong())
        val prefs = SecureStorage.preferences(context)
        val persisted = prefs.edit()
            .putBoolean(ACTIVE_KEY, true)
            .putString(DESTINATION_KEY, cleanDestination)
            .putLong(ETA_KEY, due)
            .putBoolean(GUARDIAN_PROMPT_KEY, guardianPromptEnabled)
            .commit()
        if (!persisted) return false
        return try {
            val request = OneTimeWorkRequestBuilder<JourneyCheckInWorker>()
                .setInputData(
                    Data.Builder()
                        .putString("destination", cleanDestination)
                        .putLong("journey_eta", due)
                        .build()
                )
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, androidx.work.ExistingWorkPolicy.REPLACE, request)
            true
        } catch (_: Exception) {
            prefs.edit()
                .putBoolean(ACTIVE_KEY, false)
                .remove(DESTINATION_KEY)
                .remove(ETA_KEY)
                .putBoolean(GUARDIAN_PROMPT_KEY, false)
                .commit()
            false
        }
    }

    /** Rebuilds only the pending local ETA reminder after reboot or package replacement. */
    internal fun restorePendingReminder(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = SecureStorage.preferences(context)
        val isActive = prefs.getBoolean(ACTIVE_KEY, false)
        val storedEta = prefs.getLong(ETA_KEY, 0L)
        if (!JourneyReminderRecoveryPolicy.shouldRestore(isActive, storedEta)) return false

        val cleanDestination = prefs.getString(DESTINATION_KEY, "your destination")
            ?.ifBlank { "your destination" } ?: "your destination"
        return try {
            val request = OneTimeWorkRequestBuilder<JourneyCheckInWorker>()
                .setInputData(Data.Builder().putString("destination", cleanDestination).putLong("journey_eta", storedEta).build())
                .setInitialDelay((storedEta - now).coerceAtLeast(0L), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, androidx.work.ExistingWorkPolicy.REPLACE, request)
            true
        } catch (_: Exception) { false }
    }
    fun checkIn(context: Context, expectedEta: Long? = null): Boolean {
        val prefs = SecureStorage.preferences(context)
        if (expectedEta != null && prefs.getLong(ETA_KEY, 0L) != expectedEta) return false
        if (!prefs.edit().putBoolean(ACTIVE_KEY, false).putBoolean(GUARDIAN_PROMPT_KEY, false).commit()) return false
        val remoteSessionId = prefs.getString("remote_location_session_id", null)
        if (!remoteSessionId.isNullOrBlank() &&
            prefs.getString("remote_location_purpose", null) == "JOURNEY") {
            // Persist a WorkManager revocation request before local metadata is
            // cleared. It survives process death and retries transient failures.
            val queued = runCatching {
                val request = OneTimeWorkRequestBuilder<GuardianShareRevocationWorker>()
                    .setInputData(Data.Builder().putString(GuardianShareRevocationWorker.KEY_SESSION_ID, remoteSessionId).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(
                    GuardianShareRevocationWorker.workName(remoteSessionId),
                    ExistingWorkPolicy.KEEP,
                    request
                )
            }.isSuccess
            if (!queued) {
                // Best-effort immediate fallback if WorkManager cannot persist the job.
                FirebaseLocationSharing.stopSession(remoteSessionId)
            }
            prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                .remove("remote_location_purpose").putBoolean("remote_location_sharing_active", false).commit()
            LocationSharingService.stop(context)
        }
        NotificationManagerCompat.from(context).cancel(4202)
        NotificationManagerCompat.from(context).cancel(4204)
        try {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            WorkManager.getInstance(context).cancelUniqueWork(ESCALATION_WORK_NAME)
        } catch (_: Exception) {
            // Persisted inactive state is authoritative if cancellation races a worker.
        }
        return true
    }
}

private fun notificationsAllowed(context: Context, channelId: String): Boolean {
    val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
    return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        manager.getNotificationChannel(channelId)?.importance != NotificationManager.IMPORTANCE_NONE
}

private fun ensureJourneyChannel(context: Context, channelId: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Safe Journey check-ins", NotificationManager.IMPORTANCE_HIGH)
        )
    }
}

class JourneyCheckInWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = SecureStorage.preferences(applicationContext)
        val scheduledEta = inputData.getLong("journey_eta", -1L)
        if (!JourneyReminderGuard.isCurrent(
                prefs.getBoolean("journey_active", false),
                prefs.getLong("journey_eta", 0L),
                scheduledEta
            )) return Result.success()

        // Give the user ten minutes after the due reminder to check in before
        // offering the optional guardian SMS composer.
        if (SafeJourneyStore.guardianPromptEnabled(applicationContext)) {
            try {
                val escalation = OneTimeWorkRequestBuilder<JourneyEscalationWorker>()
                    .setInputData(Data.Builder().putLong("journey_eta", scheduledEta).build())
                    .setInitialDelay(10, TimeUnit.MINUTES)
                    .build()
                WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                    SafeJourneyStore.ESCALATION_WORK_NAME,
                    androidx.work.ExistingWorkPolicy.REPLACE,
                    escalation
                )
            } catch (_: Exception) {
                // The due reminder still works if the optional follow-up cannot be scheduled.
            }
        }

        val channelId = "safe_journey_checkin"
        ensureJourneyChannel(applicationContext, channelId)
        if (!notificationsAllowed(applicationContext, channelId)) return Result.success()

        val destination = inputData.getString("destination")
            ?: prefs.getString("journey_destination", "your destination").orEmpty()
        val openAppIntent = android.app.PendingIntent.getActivity(
            applicationContext,
            4202,
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val checkInIntent = Intent(applicationContext, JourneyCheckInActionReceiver::class.java).apply {
            action = JourneyCheckInActionReceiver.ACTION_CHECK_IN
            putExtra(JourneyCheckInActionReceiver.EXTRA_JOURNEY_ETA, scheduledEta)
        }
        val checkInAction = android.app.PendingIntent.getBroadcast(
            applicationContext,
            4203,
            checkInIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentIntent(openAppIntent)
            .setContentTitle("SheSafe: journey check-in due")
            .setContentText("Have you arrived safely at $destination? Check in here or open SheSafe for HELP.")
            .addAction(android.R.drawable.ic_menu_mylocation, "I'm safe", checkInAction)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(applicationContext).notify(4202, notification) } catch (_: SecurityException) { return Result.success() }
        return Result.success()
    }
}

/**
 * Runs ten minutes after the due reminder. It only offers a notification and
 * prefilled SMS composer; sending remains an explicit user action.
 */
class JourneyEscalationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = SecureStorage.preferences(applicationContext)
        val scheduledEta = inputData.getLong("journey_eta", -1L)
        val enabled = prefs.getBoolean("journey_guardian_prompt_enabled", false)
        if (!JourneyEscalationPolicy.shouldPrompt(
                prefs.getBoolean("journey_active", false),
                prefs.getLong("journey_eta", 0L),
                scheduledEta,
                enabled
            )) return Result.success()

        val channelId = "safe_journey_checkin"
        ensureJourneyChannel(applicationContext, channelId)
        if (!notificationsAllowed(applicationContext, channelId)) return Result.success()

        val destination = prefs.getString("journey_destination", "your destination").orEmpty()
        val contacts = try {
            JSONArray(prefs.getString("contacts", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        var primaryPhone: String? = null
        for (index in 0 until contacts.length()) {
            val contact = contacts.optJSONObject(index) ?: continue
            if (contact.optBoolean("primary", false)) {
                primaryPhone = contact.optString("phone").trim().takeIf { it.isNotBlank() }
                break
            }
        }

        val builder = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SheSafe: journey check-in missed")
            .setContentText("No check-in recorded for $destination. Review the reminder and contact someone if needed.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        if (JourneyGuardianEscalationPolicy.shouldOffer(enabled, primaryPhone)) {
            val recipient = primaryPhone ?: return Result.success()
            val message = "SheSafe journey check-in overdue for $destination. I have not checked in. Please try calling me. This message is only sent if I review it and tap Send."
            val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", recipient, null))
                .putExtra("sms_body", message)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val smsPendingIntent = android.app.PendingIntent.getActivity(
                applicationContext,
                4205,
                smsIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_dialog_email, "Review guardian SMS", smsPendingIntent)
        }

        val checkInIntent = Intent(applicationContext, JourneyCheckInActionReceiver::class.java).apply {
            action = JourneyCheckInActionReceiver.ACTION_CHECK_IN
            putExtra(JourneyCheckInActionReceiver.EXTRA_JOURNEY_ETA, scheduledEta)
        }
        val checkInPendingIntent = android.app.PendingIntent.getBroadcast(
            applicationContext,
            4206,
            checkInIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        builder.addAction(android.R.drawable.ic_menu_mylocation, "I'm safe", checkInPendingIntent)

        val openAppIntent = android.app.PendingIntent.getActivity(
            applicationContext,
            4207,
            Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        builder.setContentIntent(openAppIntent)
        try { NotificationManagerCompat.from(applicationContext).notify(4204, builder.build()) } catch (_: SecurityException) { return Result.success() }
        return Result.success()
    }
}

class JourneyCheckInActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_CHECK_IN = "com.shesafe.app.action.JOURNEY_CHECK_IN"
        const val EXTRA_JOURNEY_ETA = "journey_eta"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CHECK_IN) return
        val expectedEta = intent.getLongExtra(EXTRA_JOURNEY_ETA, -1L)
        if (expectedEta <= 0L) return
        SafeJourneyStore.checkIn(context, expectedEta)
    }
}


/** Pure retry classification so permanent authorization/state errors never loop. */
internal object GuardianRevocationRetryPolicy {
    private val permanentCodes = setOf(
        "PERMISSION_DENIED",
        "INVALID_ARGUMENT",
        "NOT_FOUND",
        "FAILED_PRECONDITION"
    )

    const val MAX_RETRIES = 8

    fun shouldRetry(firebaseCode: String?, runAttemptCount: Int = 0): Boolean =
        firebaseCode !in permanentCodes && runAttemptCount < MAX_RETRIES
}

/** Retries remote guardian-link revocation after a local journey check-in. */
class GuardianShareRevocationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    companion object {
        const val KEY_SESSION_ID = "guardian_revocation_session_id"
        fun workName(sessionId: String) = "shesafe-guardian-revoke-$sessionId"
    }

    override fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        return try {
            // Firebase anonymous auth normally persists across process restarts.
            // If it is unavailable, retry rather than silently dropping revocation.
            if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null) {
                Tasks.await(com.google.firebase.auth.FirebaseAuth.getInstance().signInAnonymously(), 20, TimeUnit.SECONDS)
            }
            Tasks.await(
                FirebaseFunctions.getInstance("asia-south1")
                    .getHttpsCallable("stopLocationShare")
                    .call(mapOf("sessionId" to sessionId)),
                20, TimeUnit.SECONDS
            )
            Result.success()
        } catch (error: Exception) {
            val code = (error as? com.google.firebase.functions.FirebaseFunctionsException)?.code?.name
            if (GuardianRevocationRetryPolicy.shouldRetry(code, runAttemptCount)) Result.retry() else Result.failure()
        }
    }
}

/** Retries remote one-time guardian-link revocation before/after local privacy deletion. */
class GuardianAcknowledgementRevocationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    companion object {
        const val KEY_SESSION_ID = "guardian_ack_revocation_session_id"
        fun workName(sessionId: String) = "shesafe-guardian-ack-revoke-$sessionId"
    }

    override fun doWork(): Result {
        val sessionId = inputData.getString(KEY_SESSION_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        return try {
            val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
            if (auth.currentUser == null) Tasks.await(auth.signInAnonymously(), 20, TimeUnit.SECONDS)
            Tasks.await(
                FirebaseFunctions.getInstance("asia-south1")
                    .getHttpsCallable("revokeGuardianAcknowledgement")
                    .call(mapOf("sessionId" to sessionId)),
                20, TimeUnit.SECONDS
            )
            Result.success()
        } catch (error: Exception) {
            val cause = error.cause ?: error
            val code = (cause as? com.google.firebase.functions.FirebaseFunctionsException)?.code?.name
            if (code == "NOT_FOUND") Result.success()
            else if (GuardianRevocationRetryPolicy.shouldRetry(code, runAttemptCount)) Result.retry()
            else Result.failure()
        }
    }
}
