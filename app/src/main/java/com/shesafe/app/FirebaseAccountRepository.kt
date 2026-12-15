package com.shesafe.app

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging

data class GuardianLinkSummary(val id: String, val role: String)

/** Firebase account and consent-based guardian backend boundary. */
object FirebaseAccountRepository {
    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val firestore: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    private val functions: FirebaseFunctions get() = FirebaseFunctions.getInstance("asia-south1")

    fun register(email: String, password: String): Task<AuthResult> =
        auth.createUserWithEmailAndPassword(email.trim(), password)

    fun signIn(email: String, password: String): Task<AuthResult> =
        auth.signInWithEmailAndPassword(email.trim(), password)

    fun sendEmailVerification(): Task<Void> =
        (auth.currentUser ?: throw IllegalStateException("Sign in first.")).sendEmailVerification()

    fun reloadCurrentUser(): Task<Void> {
        val user = auth.currentUser ?: throw IllegalStateException("Sign in first.")
        return user.reload().continueWithTask { reloadTask ->
            if (!reloadTask.isSuccessful) {
                return@continueWithTask Tasks.forException(
                    reloadTask.exception ?: IllegalStateException("Could not refresh the account.")
                )
            }
            user.getIdToken(true).continueWith { tokenTask ->
                if (!tokenTask.isSuccessful) {
                    throw tokenTask.exception ?: IllegalStateException("Could not refresh the authentication token.")
                }
                null
            }
        }
    }

    fun sendPasswordReset(email: String): Task<Void> =
        auth.sendPasswordResetEmail(email.trim())

    fun signOut(onComplete: () -> Unit = {}) {
        val user = auth.currentUser
        if (user == null) {
            onComplete()
            return
        }
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                callable("unregisterGuardianDevice", mapOf("token" to token))
                    .addOnCompleteListener {
                        // Always permit local sign-out, even if cloud cleanup is unavailable.
                        auth.signOut()
                        onComplete()
                    }
            }
            .addOnFailureListener {
                auth.signOut()
                onComplete()
            }
    }
    fun currentUserId(): String? = auth.currentUser?.uid
    fun currentUserEmail(): String? = auth.currentUser?.email
    fun isEmailVerified(): Boolean = auth.currentUser?.isEmailVerified == true

    fun saveDisplayName(displayName: String): Task<Void> {
        val user = auth.currentUser
            ?: throw IllegalStateException("Sign in before saving a profile.")
        return firestore.collection("users").document(user.uid).set(
            mapOf(
                "displayName" to displayName.trim().take(80),
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        )
    }

    private fun callable(name: String, data: Map<String, Any>): Task<com.google.firebase.functions.HttpsCallableResult> =
        functions.getHttpsCallable(name).call(data)

    fun inviteGuardian(email: String) =
        callable("inviteGuardian", mapOf("email" to email.trim()))

    fun acceptGuardianInvitation(invitationId: String) =
        callable("acceptGuardianInvitation", mapOf("invitationId" to invitationId.trim()))

    fun revokeGuardianLink(linkId: String) =
        callable("revokeGuardianLink", mapOf("linkId" to linkId.trim()))

    fun registerGuardianDevice(token: String) =
        callable("registerGuardianDevice", mapOf("token" to token))

    /** Register token rotations only for an account that accepted a guardian link. */
    fun registerGuardianDeviceIfLinked(token: String) {
        if (currentUserId() == null || !isEmailVerified()) return
        loadGuardianLinks().addOnSuccessListener { links ->
            if (links.any { it.role == "You accepted this invitation" }) {
                registerGuardianDevice(token).addOnFailureListener { error ->
                    Log.w("SheSafeGuardian", "Could not refresh guardian device registration.", error)
                }
            }
        }.addOnFailureListener { error ->
            Log.w("SheSafeGuardian", "Could not check guardian links for token refresh.", error)
        }
    }

    fun loadGuardianLinks(): Task<List<GuardianLinkSummary>> {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Sign in before viewing guardian connections.")
        val ownerQuery = firestore.collection("guardianLinks").whereEqualTo("ownerUid", uid).get()
        val guardianQuery = firestore.collection("guardianLinks").whereEqualTo("guardianUid", uid).get()
        return Tasks.whenAllSuccess<QuerySnapshot>(ownerQuery, guardianQuery).continueWith { completed ->
            if (!completed.isSuccessful) throw completed.exception ?: IllegalStateException("Could not load guardian links.")
            completed.result.flatMap { snapshot ->
                snapshot.documents.mapNotNull { document ->
                    if (document.getString("status") != "accepted") return@mapNotNull null
                    val role = if (document.getString("ownerUid") == uid) {
                        "You invited this guardian"
                    } else {
                        "You accepted this invitation"
                    }
                    GuardianLinkSummary(document.id, role)
                }
            }.distinctBy { it.id }
        }
    }

    fun sendGuardianAlert(linkId: String, eventId: String) =
        callable("sendGuardianAlert", mapOf("linkId" to linkId, "eventId" to eventId))

    /**
     * Task used by the network-constrained outbox worker. Local SOS never waits
     * for this task; WorkManager retries transient failures when connectivity returns.
     */
    fun sendGuardianAlertsForEventTask(eventId: String, expectedOwnerUid: String): Task<Void> {
        // WorkManager can outlive an authentication session. Never let a queued
        // event be delivered using a different account that later signs in.
        if (currentUserId() != expectedOwnerUid || !isEmailVerified()) return Tasks.forResult(null)
        return loadGuardianLinks().continueWithTask { linksTask ->
            if (!linksTask.isSuccessful) {
                return@continueWithTask Tasks.forException(
                    linksTask.exception ?: IllegalStateException("Could not load guardian links.")
                )
            }
            // Re-check identity after asynchronous Firestore reads as the account
            // may have changed while the queries were in flight.
            if (currentUserId() != expectedOwnerUid || !isEmailVerified()) {
                return@continueWithTask Tasks.forResult(null)
            }
            val alertTasks = linksTask.result
                .filter { it.role == "You invited this guardian" }
                .map { link -> sendGuardianAlert(link.id, eventId) }
            if (alertTasks.isEmpty()) Tasks.forResult(null) else Tasks.whenAll(alertTasks)
        }
    }
}
