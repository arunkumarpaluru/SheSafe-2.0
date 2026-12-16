package com.shesafe.app

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions

object FirebaseGuardianAcknowledgement {
    data class Request(
        val sessionId: String,
        val shareUrl: String,
        val expiresAtMillis: Long
    )
    data class Status(
        val status: String,
        val response: String?,
        val acknowledgedAtMillis: Long?,
        val expiresAtMillis: Long
    )

    fun create(
        context: Context,
        eventId: String,
        recipientPhone: String,
        onResult: (Result<Request>) -> Unit
    ) {
        if (eventId.isBlank() || recipientPhone.isBlank()) {
            onResult(Result.failure(IllegalArgumentException("Event and recipient are required.")))
            return
        }
        if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
            onResult(Result.failure(IllegalStateException("Firebase is not configured for this app.")))
            return
        }
        fun invoke() {
            FirebaseFunctions.getInstance("asia-south1")
                .getHttpsCallable("createGuardianAcknowledgement")
                .call(mapOf("eventId" to eventId, "recipientPhone" to recipientPhone, "expiresInMinutes" to 720))
                .addOnSuccessListener { result ->
                    val data = result.data as? Map<*, *>
                    val id = data?.get("sessionId") as? String
                    val url = data?.get("shareUrl") as? String
                    val expiry = (data?.get("expiresAtMillis") as? Number)?.toLong()
                    if (id.isNullOrBlank() || url.isNullOrBlank() || expiry == null) {
                        onResult(Result.failure(IllegalStateException("The acknowledgement service returned incomplete data.")))
                    } else onResult(Result.success(Request(id, url, expiry)))
                }
                .addOnFailureListener { onResult(Result.failure(it)) }
        }
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) invoke()
        else auth.signInAnonymously()
            .addOnSuccessListener { invoke() }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }

    fun getStatus(context: Context, sessionId: String, onResult: (Result<Status>) -> Unit) {
        if (FirebaseApp.getApps(context.applicationContext).isEmpty()) {
            onResult(Result.failure(IllegalStateException("Firebase is not configured for this app.")))
            return
        }
        fun invoke() {
            FirebaseFunctions.getInstance("asia-south1")
                .getHttpsCallable("getGuardianAcknowledgement")
                .call(mapOf("sessionId" to sessionId))
                .addOnSuccessListener { result ->
                    val data = result.data as? Map<*, *>
                    val status = data?.get("status") as? String
                    val response = data?.get("response") as? String
                    val acknowledgedAt = (data?.get("acknowledgedAtMillis") as? Number)?.toLong()
                    val expiry = (data?.get("expiresAtMillis") as? Number)?.toLong()
                    if (status.isNullOrBlank() || expiry == null) {
                        onResult(Result.failure(IllegalStateException("The acknowledgement status was incomplete.")))
                    } else onResult(Result.success(Status(status, response, acknowledgedAt, expiry)))
                }
                .addOnFailureListener { onResult(Result.failure(it)) }
        }
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) invoke()
        else auth.signInAnonymously()
            .addOnSuccessListener { invoke() }
            .addOnFailureListener { onResult(Result.failure(it)) }
    }
}
