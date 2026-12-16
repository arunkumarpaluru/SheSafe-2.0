package com.shesafe.app

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions

/**
 * Optional server-mediated AI check-in. The API credential stays in Firebase
 * Secret Manager; only text the user explicitly submits is sent.
 */
object FirebaseAiCompanion {
    data class Message(val role: String, val content: String)

    fun isConfigured(context: Context): Boolean =
        runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)

    fun send(context: Context, messages: List<Message>, onResult: (Result<String>) -> Unit) {
        val normalized = messages.map { Message(it.role, it.content.trim()) }
        val totalChars = normalized.sumOf { it.content.length }
        if (normalized.isEmpty() || normalized.size > 8 || normalized.last().role != "user" ||
            normalized.any { it.role !in setOf("user", "assistant") || it.content.isEmpty() || it.content.length > 1200 } ||
            totalChars > 4000) {
            onResult(Result.failure(IllegalArgumentException("Start a new check-in or shorten the message.")))
            return
        }
        if (!isConfigured(context)) {
            onResult(Result.failure(IllegalStateException("AI check-ins are unavailable until Firebase is configured.")))
            return
        }
        fun invoke() {
            FirebaseFunctions.getInstance("asia-south1")
                .getHttpsCallable("safetyCompanionChat")
                .call(mapOf("messages" to normalized.map { mapOf("role" to it.role, "content" to it.content) }))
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
