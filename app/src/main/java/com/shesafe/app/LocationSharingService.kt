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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * User-started foreground location session. Points are retained locally and,
 * only when the user explicitly creates a remote share, the latest fix is
 * uploaded to that expiring Firebase session.
 */
class LocationSharingService : Service(), LocationListener {
    companion object {
        const val ACTION_START = "com.shesafe.app.location.START"
        const val ACTION_STOP = "com.shesafe.app.location.STOP"
        private const val CHANNEL_ID = "live_location_session"
        private const val NOTIFICATION_ID = 4410
        private const val RETENTION_POINTS = 500

        const val EXTRA_REMOTE_SESSION_ID = "remote_session_id"
        const val EXTRA_REMOTE_SESSION_PURPOSE = "remote_session_purpose"

        fun start(context: Context, remoteSessionId: String? = null, remotePurpose: String? = null) {
            val intent = Intent(context, LocationSharingService::class.java).setAction(ACTION_START)
            if (!remoteSessionId.isNullOrBlank()) intent.putExtra(EXTRA_REMOTE_SESSION_ID, remoteSessionId)
            if (!remotePurpose.isNullOrBlank()) intent.putExtra(EXTRA_REMOTE_SESSION_PURPOSE, remotePurpose)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LocationSharingService::class.java).setAction(ACTION_STOP))
        }
    }

    private var locationManager: LocationManager? = null
    private var active = false
    private var remoteUploadInFlight = false
    private var lastRemoteUploadElapsed: Long? = null
    private var activeRemoteSessionId: String? = null
    private var activeRemoteSessionPurpose: String? = null
    private var activeRemoteShareUrl: String? = null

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
        val requestedRemoteId = intent.getStringExtra(EXTRA_REMOTE_SESSION_ID)?.lowercase()
        val requestedRemotePurpose = intent.getStringExtra(EXTRA_REMOTE_SESSION_PURPOSE)
        if (!requestedRemoteId.isNullOrBlank() &&
            (!GuardianRevocationQueuePolicy.isValidSessionId(requestedRemoteId) ||
                requestedRemotePurpose !in setOf("SOS", "MANUAL"))) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!requestedRemoteId.isNullOrBlank()) {
            val prefs = runCatching { SecureStorage.preferences(this) }.getOrNull()
            if (active && !activeRemoteSessionId.isNullOrBlank() && !activeRemoteSessionId.equals(requestedRemoteId, ignoreCase = true)) {
                runCatching { FirebaseLocationSharing.stopSession(requestedRemoteId) }
                runCatching {
                    prefs?.edit()?.putString("remote_location_session_id", activeRemoteSessionId)
                        ?.putString("remote_location_purpose", activeRemoteSessionPurpose)
                        ?.putString("remote_location_share_url", activeRemoteShareUrl)
                        ?.putBoolean("remote_location_sharing_active", true)?.commit()
                }
                return START_NOT_STICKY
            }
            if (activeRemoteSessionId.isNullOrBlank()) {
                activeRemoteSessionId = requestedRemoteId
                activeRemoteSessionPurpose = requestedRemotePurpose
                activeRemoteShareUrl = prefs?.getString("remote_location_share_url", null)
            }
            runCatching {
                prefs?.edit()?.putString("remote_location_session_id", requestedRemoteId)
                    ?.apply { if (!requestedRemotePurpose.isNullOrBlank()) putString("remote_location_purpose", requestedRemotePurpose) }
                    ?.putBoolean("remote_location_sharing_active", true)
                    ?.putBoolean("remote_location_last_upload_failed", false)
                    ?.putLong("remote_location_last_upload_attempt", 0L)
                    ?.putLong("remote_location_last_upload_success", 0L)
                    ?.remove("remote_location_last_upload_error")?.commit()
            }
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        active = true
        runCatching { requestAvailableProviders() }.onFailure { stopSession() }
        return START_NOT_STICKY
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    override fun onLocationChanged(location: Location) {
        if (!active) return
        val now = System.currentTimeMillis()
        if (FreshLocationPolicy.assessment(
                location.latitude, location.longitude, location.time, now,
                location.hasAccuracy(), if (location.hasAccuracy()) location.accuracy else Float.NaN
            ) == null) return
        val prefs = runCatching { SecureStorage.preferences(this) }.getOrNull() ?: return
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

        // Throttle remote updates to at most one per 30 seconds. A remote
        // session exists only after the user has explicitly shared its link.
        val remoteId = prefs.getString("remote_location_session_id", null)
        val remoteExpiry = prefs.getLong("remote_location_share_expires_at", 0L)
        if (!remoteId.isNullOrBlank() && remoteExpiry > 0L &&
            LocationShareSessionPolicy.isExpired(remoteExpiry, now)) {
            if (!GuardianShareRevocationScheduler.enqueue(this, remoteId)) {
                FirebaseLocationSharing.stopSession(remoteId)
            }
            prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                .remove("remote_location_purpose").remove("remote_location_share_expires_at")
                .putBoolean("remote_location_sharing_active", false).commit()
            activeRemoteSessionId = null
            activeRemoteSessionPurpose = null
            activeRemoteShareUrl = null
            remoteUploadInFlight = false
            lastRemoteUploadElapsed = null
            runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification()) }
        }
        val elapsedNow = android.os.SystemClock.elapsedRealtime()
        if (LocationUploadThrottlePolicy.shouldUpload(
                prefs.getBoolean("remote_location_sharing_active", false),
                remoteId,
                remoteUploadInFlight,
                elapsedNow,
                lastRemoteUploadElapsed
            )) {
            val sessionId = remoteId ?: return
            lastRemoteUploadElapsed = elapsedNow
            prefs.edit().putLong("remote_location_last_upload_attempt", now)
                .remove("remote_location_last_upload_error").commit()
            remoteUploadInFlight = true
            FirebaseLocationSharing.updateLocation(
                sessionId, location.latitude, location.longitude,
                if (location.hasAccuracy()) location.accuracy else null,
                location.time
            ) { result ->
                val currentPrefs = runCatching { SecureStorage.preferences(this) }.getOrNull()
                // Ignore late callbacks before changing the in-flight state for a newer session.
                if (currentPrefs == null ||
                    !LocationUploadCallbackPolicy.isCurrentSession(
                        currentPrefs.getString("remote_location_session_id", null), sessionId
                    )) return@updateLocation
                remoteUploadInFlight = false
                if (!active || !currentPrefs.getBoolean("remote_location_sharing_active", false)) return@updateLocation
                if (result.isFailure) {
                    runCatching {
                        SecureStorage.preferences(this).edit()
                            .putBoolean("remote_location_last_upload_failed", true)
                            .putString("remote_location_last_upload_error", result.exceptionOrNull()?.let { error ->
                                if (error is com.google.firebase.functions.FirebaseFunctionsException) error.code.name else error.javaClass.simpleName
                            } ?: "UPLOAD_FAILED").commit()
                    }
                } else {
                    runCatching {
                        SecureStorage.preferences(this).edit()
                            .putBoolean("remote_location_last_upload_failed", false)
                            .putLong("remote_location_last_upload_success", System.currentTimeMillis())
                            .remove("remote_location_last_upload_error").commit()
                    }
                }
            }
        }
    }

    /**
     * Register every enabled provider allowed by the current permission grant.
     * This avoids losing fixes when GPS is disabled but network location works,
     * and lets GPS provide a fallback when the network provider is unavailable.
     */
    private fun requestAvailableProviders() {
        val manager = locationManager ?: return
        runCatching { manager.removeUpdates(this) }
        val hasFine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (hasFine && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 30_000L, 0f, this)
        }
        if ((hasFine || hasCoarse) && manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            manager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 30_000L, 0f, this)
        }
        val providerAvailable = (hasFine && manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) ||
            ((hasFine || hasCoarse) && manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
        runCatching {
            SecureStorage.preferences(this).edit()
                .putBoolean("location_session_provider_available", providerAvailable).commit()
        }
    }

    override fun onProviderEnabled(provider: String) {
        if (active) runCatching { requestAvailableProviders() }
    }

    override fun onProviderDisabled(provider: String) {
        if (active) runCatching { requestAvailableProviders() }
    }

    @Deprecated("Deprecated by Android")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

    private fun stopSession() {
        active = false
        remoteUploadInFlight = false
        lastRemoteUploadElapsed = null
        runCatching { locationManager?.removeUpdates(this) }
        runCatching {
            val prefs = SecureStorage.preferences(this)
            val remoteId = prefs.getString("remote_location_session_id", null)
            if (!remoteId.isNullOrBlank()) {
                // Queue durable revocation before removing the only local session ID.
                if (!GuardianShareRevocationScheduler.enqueue(this, remoteId)) {
                    FirebaseLocationSharing.stopSession(remoteId)
                }
            }
            prefs.edit()
                .putBoolean("location_session_active", false)
                .putBoolean("remote_location_sharing_active", false)
                .remove("remote_location_session_id")
                .remove("remote_location_share_url")
                .remove("remote_location_share_expires_at")
                .remove("remote_location_purpose")
                .remove("remote_location_last_upload")
                .commit()
        }
        activeRemoteSessionId = null
        activeRemoteSessionPurpose = null
        activeRemoteShareUrl = null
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
            .setContentText(
                if (SecureStorage.preferences(this).getBoolean("remote_location_sharing_active", false))
                    "Your latest location is being shared through an expiring guardian link. Tap Stop to revoke it."
                else "Location is stored on this device only. Tap Stop to end the session."
            )
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopIntent)
            .build()
    }

    override fun onDestroy() {
        active = false
        runCatching { locationManager?.removeUpdates(this) }
        runCatching {
            val prefs = SecureStorage.preferences(this)
            val remoteId = prefs.getString("remote_location_session_id", null)
            if (!remoteId.isNullOrBlank()) {
                // Queue durable revocation before removing the only local session ID.
                if (!GuardianShareRevocationScheduler.enqueue(this, remoteId)) {
                    FirebaseLocationSharing.stopSession(remoteId)
                }
            }
            prefs.edit()
                .putBoolean("location_session_active", false)
                .putBoolean("remote_location_sharing_active", false)
                .remove("remote_location_session_id")
                .remove("remote_location_share_url")
                .remove("remote_location_share_expires_at")
                .remove("remote_location_purpose")
                .remove("remote_location_last_upload")
                .commit()
        }
        remoteUploadInFlight = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
