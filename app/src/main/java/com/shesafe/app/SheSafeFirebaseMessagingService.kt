package com.shesafe.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives app-targeted FCM messages. Notification text is intentionally generic:
 * sensitive SOS, medical, location, and evidence details must not be placed in push payloads.
 */
class SheSafeFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        runCatching {
            SecureStorage.preferences(applicationContext).edit()
                .putString(SheSafeApplication.KEY_FCM_TOKEN, token)
                .apply()
        }.onFailure { Log.w(TAG, "Could not persist refreshed FCM token.", it) }
        // Token rotation is registered only when this verified account has
        // accepted a guardian connection. Ordinary signed-in users are not
        // silently enrolled in guardian notification delivery.
        runCatching {
            FirebaseAccountRepository.registerGuardianDeviceIfLinked(token)
        }.onFailure { Log.w(TAG, "Could not refresh guardian FCM registration.", it) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        showGenericSafetyNotification()
    }

    private fun showGenericSafetyNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL_ID) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "SheSafe safety updates",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "General notifications from SheSafe"
                }
            )
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.she_safe_logo)
            .setContentTitle("SheSafe safety update")
            .setContentText("Open SheSafe to view your latest update.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (error: SecurityException) {
            Log.w(TAG, "Notification permission is not available.", error)
        }
    }

    companion object {
        private const val TAG = "SheSafeFcm"
        private const val CHANNEL_ID = "shesafe_firebase_updates"
        private const val NOTIFICATION_ID = 7301
    }
}
