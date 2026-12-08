package com.shesafe.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

object SafeJourneyStore {
    private const val ACTIVE_KEY = "journey_active"
    private const val DESTINATION_KEY = "journey_destination"
    private const val ETA_KEY = "journey_eta"
    private const val WORK_NAME = "shesafe-safe-journey-checkin"

    fun active(context: Context): Boolean =
        SecureStorage.preferences(context).getBoolean(ACTIVE_KEY, false)

    fun destination(context: Context): String =
        SecureStorage.preferences(context).getString(DESTINATION_KEY, "") ?: ""

    fun eta(context: Context): Long =
        SecureStorage.preferences(context).getLong(ETA_KEY, 0L)

    fun start(context: Context, destination: String, minutes: Int): Boolean {
        if (minutes !in 1..1440) return false
        val cleanDestination = destination.trim().ifBlank { "your destination" }
        val due = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(minutes.toLong())
        val prefs = SecureStorage.preferences(context)
        val persisted = prefs.edit()
            .putBoolean(ACTIVE_KEY, true)
            .putString(DESTINATION_KEY, cleanDestination)
            .putLong(ETA_KEY, due)
            .commit()
        if (!persisted) return false
        return try {
            val request = OneTimeWorkRequestBuilder<JourneyCheckInWorker>()
                .setInputData(Data.Builder().putString("destination", cleanDestination).putLong("journey_eta", due).build())
                .setInitialDelay(minutes.toLong(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, androidx.work.ExistingWorkPolicy.REPLACE, request)
            true
        } catch (_: Exception) {
            // Roll back the entire persisted journey record if scheduling did not succeed.
            prefs.edit()
                .putBoolean(ACTIVE_KEY, false)
                .remove(DESTINATION_KEY)
                .remove(ETA_KEY)
                .commit()
            false
        }
    }

    fun checkIn(context: Context, expectedEta: Long? = null): Boolean {
        val prefs = SecureStorage.preferences(context)
        // A notification action from an older journey must not clear a newer journey.
        if (expectedEta != null && prefs.getLong(ETA_KEY, 0L) != expectedEta) return false
        // Persisted inactive state is authoritative: any worker that still runs checks it before notifying.
        if (!prefs.edit().putBoolean(ACTIVE_KEY, false).commit()) return false
        try {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        } catch (_: Exception) {
            // Best effort only; the worker's active/ETA guard prevents a stale notification.
        }
        return true
    }
}

class JourneyCheckInWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = SecureStorage.preferences(applicationContext)
        if (!prefs.getBoolean("journey_active", false)) return Result.success()
        // A replaced/cancelled worker must never alert for a newer journey.
        val scheduledEta = inputData.getLong("journey_eta", -1L)
        if (!JourneyReminderGuard.isCurrent(true, prefs.getLong("journey_eta", 0L), scheduledEta)) return Result.success()
        val destination = inputData.getString("destination") ?: prefs.getString("journey_destination", "your destination").orEmpty()
        val channelId = "safe_journey_checkin"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(channelId, "Safe Journey check-ins", NotificationManager.IMPORTANCE_HIGH))
        }
        val notificationsAllowed = NotificationManagerCompat.from(applicationContext).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || manager.getNotificationChannel(channelId)?.importance != NotificationManager.IMPORTANCE_NONE)
        if (notificationsAllowed) {
            val openAppIntent = android.app.PendingIntent.getActivity(
                applicationContext,
                4202,
                android.content.Intent(applicationContext, MainActivity::class.java).apply {
                    flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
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
            NotificationManagerCompat.from(applicationContext).notify(4202, notification)
        }
        return Result.success()
    }
}

/** Handles the explicit "I'm safe" action on a Safe Journey notification. */
class JourneyCheckInActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_CHECK_IN = "com.shesafe.app.action.JOURNEY_CHECK_IN"
        const val EXTRA_JOURNEY_ETA = "journey_eta"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CHECK_IN) return
        val expectedEta = intent.getLongExtra(EXTRA_JOURNEY_ETA, -1L)
        if (expectedEta <= 0L) return
        if (SafeJourneyStore.checkIn(context, expectedEta)) {
            NotificationManagerCompat.from(context).cancel(4202)
        }
    }
}
