package com.shesafe.app

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions

/**
 * Optional server-mediated AI check-in. The API credential stays in Firebase
 * Secret Manager; only the text the user explicitly submits is sent.
 */
object FirebaseAiCompanion {
    fun isConfigured(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)

    fun send(context: Context, message: String, onResult: (Result<String>) -> Unit) {
        val prompt = message.trim()
        if (prompt.isEmpty() || prompt.length > 1200) {
            onResult(Result.failure(IllegalArgumentException("Enter between 1 and 1200 characters.")))
            return
        }
        if (!isConfigured(context)) {
            onResult(Result.failure(IllegalStateException("AI check-ins are unavailable until Firebase is configured.")))
            return
        }
        fun invoke() {
            FirebaseFunctions.getInstance("asia-south1")
                .getHttpsCallable("safetyCompanionChat")
                .call(mapOf("messages" to listOf(mapOf("role" to "user", "content" to prompt))))
                .addOnSuccessListener { result ->
                    val data = result.data as? Map<*, *>
                    val reply = data?.get("reply") as? String
                    if (reply.isNullOrBlank()) onResult(Result.failure(IllegalStateException("The companion returned no reply.")))
                    else onResult(Result.success(reply))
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
