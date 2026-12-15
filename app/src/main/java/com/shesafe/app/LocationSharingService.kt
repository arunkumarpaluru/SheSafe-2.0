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
            stopSession()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        // Android may deliver repeated START intents. Keep an active session idempotent:
        // do not register the same listener again or reset its persisted active state.
        if (active) return START_NOT_STICKY
        runCatching {
            val manager = locationManager ?: error("Location service is unavailable")
            val hasFine = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            val provider = when (
                LocationProviderPolicy.select(
                    hasFinePermission = hasFine,
                    gpsEnabled = manager.isProviderEnabled(LocationManager.GPS_PROVIDER),
                    hasCoarsePermission = hasCoarse,
                    networkEnabled = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                )
            ) {
                LocationProviderPolicy.Provider.GPS -> LocationManager.GPS_PROVIDER
                LocationProviderPolicy.Provider.NETWORK -> LocationManager.NETWORK_PROVIDER
                null -> error("No permitted location provider is currently available")
            }
            manager.requestLocationUpdates(provider, 30_000L, 25f, this)
            check(LocationSessionStorage.activate(this)) {
                "Could not persist location session state"
            }
            active = true
        }.onFailure {
            stopSession()
        }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onLocationChanged(location: Location) {
        if (!active) return
        // Permission may be revoked while a callback is already queued.
        if (!hasLocationPermission()) {
            stopSession()
            return
        }
        if (!location.latitude.isFinite() || !location.longitude.isFinite()) return
        if (location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0) return
        runCatching { LocationSessionStorage.appendIfActive(this, location) }
            .onFailure { stopSession() }
    }

    override fun onProviderEnabled(provider: String) {
        // Provider broadcasts can arrive after the user revoked location access.
        if (active && !hasLocationPermission()) stopSession()
    }

    override fun onProviderDisabled(provider: String) {
        if (!active) return
        if (!hasLocationPermission()) {
            stopSession()
            return
        }
        runCatching {
            val manager = locationManager ?: error("Location service is unavailable")
            val hasFine = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val hasCoarse = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val nextProvider = LocationProviderPolicy.select(
                hasFinePermission = hasFine,
                gpsEnabled = manager.isProviderEnabled(LocationManager.GPS_PROVIDER),
                hasCoarsePermission = hasCoarse,
                networkEnabled = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            ) ?: error("No permitted location provider is currently available")
            manager.removeUpdates(this)
            val providerName = when (nextProvider) {
                LocationProviderPolicy.Provider.GPS -> LocationManager.GPS_PROVIDER
                LocationProviderPolicy.Provider.NETWORK -> LocationManager.NETWORK_PROVIDER
            }
            manager.requestLocationUpdates(providerName, 30_000L, 25f, this)
        }.onFailure {
            stopSession()
        }
    }

    @Deprecated("Deprecated by Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun stopSession() {
        active = false
        runCatching { locationManager?.removeUpdates(this) }
        runCatching { LocationSessionStorage.deactivate(this) }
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
        runCatching { LocationSessionStorage.deactivate(this) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
