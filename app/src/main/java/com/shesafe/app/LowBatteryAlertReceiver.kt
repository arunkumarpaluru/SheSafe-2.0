package com.shesafe.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Pure gate for system battery broadcasts; alerts are strictly user opt-in. */
object LowBatteryAlertPolicy {
    fun shouldNotify(enabled: Boolean, action: String?): Boolean =
        enabled && action == Intent.ACTION_BATTERY_LOW

    fun shouldClear(action: String?): Boolean =
        action == Intent.ACTION_BATTERY_OKAY
}

class LowBatteryAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = try { SecureStorage.preferences(context) } catch (_: Exception) { return }
        if (LowBatteryAlertPolicy.shouldClear(intent.action)) {
            NotificationManagerCompat.from(context).cancel(4301)
            return
        }
        if (!LowBatteryAlertPolicy.shouldNotify(
                prefs.getBoolean("low_battery_alerts_enabled", false),
                intent.action
            )) return

        val channelId = "low_battery_alerts"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Low-battery warnings", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("SheSafe: battery is low")
            .setContentText("Your device battery is low. Consider charging your phone so safety features remain available.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(4301, notification)
        } catch (_: SecurityException) {
            // Notification permission may be denied or revoked; never interrupt system handling.
        }
    }
}
