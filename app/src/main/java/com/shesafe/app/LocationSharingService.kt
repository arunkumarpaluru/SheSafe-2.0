package com.shesafe.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * User-started foreground location session. Location points stay on-device in
 * encrypted preferences; this service does not transmit them to anyone.
 */
class LocationSharingService : Service(), LocationListener {
    companion object {
        const val ACTION_START = "com.shesafe.app.location.START"
        const val ACTION_STOP = "com.shesafe.app.location.STOP"
        private const val CHANNEL_ID = "live_location_session"
        private const val NOTIFICATION_ID = 4410
        private const val RETENTION_POINTS = 500

        fun start(context: Context) {
            val intent = Intent(context, LocationSharingService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LocationSharingService::class.java).setAction(ACTION_STOP))
        }
    }

    private var locationManager: LocationManager? = null
    private var active = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        locationManager = getSystemService(LOCATION_SERVICE) as LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSession()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!hasLocationPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        val sessionPrefs = runCatching { SecureStorage.preferences(this) }.getOrNull()
        if (sessionPrefs == null || !sessionPrefs.edit().putBoolean("location_session_active", true).commit()) {
            stopSession()
            return START_NOT_STICKY
        }
        active = true
        runCatching {
            val manager = locationManager ?: return@runCatching
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                    manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 25f, this)
                }
            } else if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 30_000L, 25f, this)
            }
        }.onFailure {
            stopSession()
        }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onLocationChanged(location: Location) {
        if (!active || !location.latitude.isFinite() || !location.longitude.isFinite()) return
        if (location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0) return
        val prefs = runCatching { SecureStorage.preferences(this) }.getOrNull() ?: return
        // A privacy reset removes this opt-in marker before the asynchronous STOP
        // command is processed. Do not write another location point after deletion.
        if (!prefs.getBoolean("location_session_active", false)) {
            stopSession()
            return
        }
        val points = try { JSONArray(prefs.getString("location_session_points", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        points.put(
            JSONObject()
                .put("latitude", location.latitude)
                .put("longitude", location.longitude)
                .put("capturedAt", location.time)
                .put("accuracyMeters", if (location.hasAccuracy()) location.accuracy.toDouble() else JSONObject.NULL)
        )
        val retention = prefs.getInt("location_session_retention", RETENTION_POINTS).coerceIn(10, RETENTION_POINTS)
        while (points.length() > retention) points.remove(0)
        prefs.edit()
            .putString("location_session_points", points.toString())
            .putBoolean("location_session_active", true)
            .putLong("location_session_last_fix", location.time)
            .commit()
    }

    override fun onProviderEnabled(provider: String) = Unit

    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            runCatching {
                locationManager?.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 30_000L, 25f, this)
            }
        }
    }

    @Deprecated("Deprecated by Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun stopSession() {
        active = false
        runCatching { locationManager?.removeUpdates(this) }
        runCatching {
            SecureStorage.preferences(this).edit().putBoolean("location_session_active", false).commit()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Live location session",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Visible while SheSafe records an opted-in local location session"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val stopIntent = PendingIntent.getService(
            this,
            4411,
            Intent(this, LocationSharingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("SheSafe location session active")
            .setContentText("Location is stored on this device only. Tap Stop to end the session.")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        active = false
        runCatching { locationManager?.removeUpdates(this) }
        runCatching {
            SecureStorage.preferences(this).edit()
                .putBoolean("location_session_active", false)
                .commit()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
