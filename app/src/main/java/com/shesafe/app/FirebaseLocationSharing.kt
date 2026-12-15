package com.shesafe.app

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException

/**
 * Firebase callable-function client for temporary location shares.
 *
 * This client is inert until app/google-services.json is supplied and Firebase
 * is initialized. No location is uploaded merely by installing the app.
 */
object FirebaseLocationSharing {
    data class ShareSession(val sessionId: String, val shareUrl: String, val expiresAtMillis: Long)

    fun isConfigured(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)

    fun createSession(
        context: Context,
        purpose: String,
        expiresInMinutes: Int = 60,
        onResult: (Result<ShareSession>) -> Unit
    ) {
        if (purpose !in setOf("SOS", "JOURNEY", "MANUAL") || expiresInMinutes !in 5..1440) {
            onResult(Result.failure(IllegalArgumentException("Invalid sharing purpose or expiry.")))
            return
        }
        if (!isConfigured(context)) {
            onResult(Result.failure(IllegalStateException("Firebase is not configured for this app yet.")))
            return
        }
        val auth = FirebaseAuth.getInstance()
        fun invokeCreate() {
            FirebaseFunctions.getInstance("asia-south1")
                .getHttpsCallable("createLocationShare")
                .call(mapOf("purpose" to purpose, "expiresInMinutes" to expiresInMinutes))
                .addOnSuccessListener { result ->
                    val data = result.data as? Map<*, *>
                    val id = data?.get("sessionId") as? String
                    val url = data?.get("shareUrl") as? String
                    val expiry = LocationShareSessionPolicy.parseExpiryMillis(data?.get("expiresAtMillis"))
                    val expectedHost = FirebaseApp.getInstance().options.projectId?.let { "$it.web.app" }.orEmpty()
                    val validSession = !id.isNullOrBlank() && !url.isNullOrBlank() &&
                        expiry != null && expectedHost.isNotBlank() &&
                        LocationShareSessionPolicy.isValid(
                            id!!, url!!, expiry!!, System.currentTimeMillis(), expiresInMinutes, expectedHost
                        )
                    if (!validSession) {
                        onResult(Result.failure(IllegalStateException("The sharing service returned an invalid or incomplete session.")))
                    } else {
                        onResult(Result.success(ShareSession(id!!, url!!, expiry!!)))
                    }
                }
                .addOnFailureListener { onResult(Result.failure(it)) }
        }
        if (auth.currentUser != null) invokeCreate()
        else auth.signInAnonymously()
            .addOnSuccessListener { invokeCreate() }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun updateLocation(
        sessionId: String,
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        capturedAtMillis: Long,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        if (!LocationShareUpdatePolicy.isValid(
                sessionId, latitude, longitude, accuracyMeters, capturedAtMillis
            )) {
            onResult(Result.failure(IllegalArgumentException("Invalid location share update.")))
            return
        }
        val payload = mutableMapOf<String, Any>(
            "sessionId" to sessionId,
            "latitude" to latitude,
            "longitude" to longitude,
            "capturedAtMillis" to capturedAtMillis
        )
        if (accuracyMeters != null && accuracyMeters.isFinite()) payload["accuracyMeters"] = accuracyMeters
        FirebaseFunctions.getInstance("asia-south1")
            .getHttpsCallable("updateSharedLocation")
            .call(payload)
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun stopSession(sessionId: String, onResult: (Result<Unit>) -> Unit = {}) {
        if (!GuardianRevocationQueuePolicy.isValidSessionId(sessionId)) {
            onResult(Result.failure(IllegalArgumentException("Invalid location share session ID.")))
            return
        }
        FirebaseFunctions.getInstance("asia-south1")
            .getHttpsCallable("stopLocationShare")
            .call(mapOf("sessionId" to sessionId))
            .addOnSuccessListener { onResult(Result.success(Unit)) }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }
}
