package com.shesafe.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.messaging.FirebaseMessaging

/**
 * Initializes Firebase without making emergency SMS flows depend on network services.
 * App Check uses the debug provider in debuggable builds and Play Integrity otherwise.
 */
class SheSafeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        createFirebaseNotificationChannel()

        val firebaseApp = try {
            FirebaseApp.initializeApp(this)
        } catch (error: Exception) {
            Log.e(TAG, "Firebase initialization failed; local safety features remain available.", error)
            null
        } ?: return

        try {
            val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            val appCheck = FirebaseAppCheck.getInstance(firebaseApp)
            val providerFactory = if (isDebuggable) {
                // Keep the debug-only provider out of the release compile classpath.
                Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                    .getMethod("getInstance")
                    .invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
            } else {
                PlayIntegrityAppCheckProviderFactory.getInstance()
            }
            appCheck.installAppCheckProviderFactory(providerFactory)
        } catch (error: Exception) {
            Log.e(TAG, "App Check provider could not be installed.", error)
        }

        try {
            FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(
                (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0
            )
        } catch (error: Exception) {
            Log.w(TAG, "Crashlytics configuration unavailable.", error)
        }

        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                // Keep the installation token on-device; the guardian UI
                // registers it with the server only after verified acceptance.
                runCatching {
                    SecureStorage.preferences(this).edit()
                        .putString(KEY_FCM_TOKEN, token)
                        .apply()
                }.onFailure { Log.w(TAG, "Could not persist the FCM token locally.", it) }
            }
            .addOnFailureListener { Log.w(TAG, "FCM token retrieval failed.", it) }
    }

    private fun createFirebaseNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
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
    }

    companion object {
        private const val TAG = "SheSafeFirebase"
        private const val CHANNEL_ID = "shesafe_firebase_updates"
        const val KEY_FCM_TOKEN = "firebase_fcm_registration_token"
    }
}
