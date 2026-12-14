package com.shesafe.app

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.auth.FirebaseAuth

/**
 * Guardian linking is opt-in on both sides. Invitation IDs are shared out-of-band;
 * accepting requires the invited, email-verified SheSafe account.
 */
@Composable
fun GuardianConnectionsCard() {
    val context = LocalContext.current
    var guardianEmail by remember { mutableStateOf("") }
    var invitationCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var links by remember { mutableStateOf<List<GuardianLinkSummary>>(emptyList()) }
    var selectedRevoke by remember { mutableStateOf<GuardianLinkSummary?>(null) }
    var signedIn by remember { mutableStateOf(FirebaseAccountRepository.currentUserEmail()) }
    var verified by remember { mutableStateOf(FirebaseAccountRepository.isEmailVerified()) }
    DisposableEffect(Unit) {
        val auth = FirebaseAuth.getInstance()
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            signedIn = user?.email
            verified = user?.isEmailVerified == true
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    val validEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(guardianEmail.trim()).matches()
    val validCode = invitationCode.trim().matches(Regex("[a-fA-F0-9]{48}"))
    val refreshLinks: () -> Unit = {
        if (signedIn != null && verified) {
            FirebaseAccountRepository.loadGuardianLinks().addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    links = task.result.orEmpty()
                    if (links.any { it.role == "You accepted this invitation" }) {
                        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                            FirebaseAccountRepository.registerGuardianDevice(token)
                                .addOnFailureListener { error ->
                                    message = error.localizedMessage ?: "Could not refresh guardian notification registration."
                                }
                        }
                    }
                } else {
                    message = task.exception?.localizedMessage ?: "Could not load guardian connections."
                }
            }
        } else links = emptyList()
    }

    LaunchedEffect(signedIn, verified) { refreshLinks() }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Trusted guardian connection", style = MaterialTheme.typography.titleLarge)
            Text(
                "The invited person can create a SheSafe account using this email, verify it, and explicitly accept. You can share only a short invitation code; safety and medical records are not shared.",
                style = MaterialTheme.typography.bodySmall
            )

            if (signedIn == null) {
                Text("Sign in to a SheSafe account to invite or accept a guardian.")
            } else if (!verified) {
                Text("Verify $signedIn before managing guardian connections.")
                Button(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        FirebaseAccountRepository.sendEmailVerification()
                            .addOnCompleteListener { task ->
                                busy = false
                                message = if (task.isSuccessful) {
                                    "Verification email sent. Verify your address, then return and refresh your account session."
                                } else {
                                    task.exception?.localizedMessage ?: "Could not send verification email."
                                }
                            }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Send verification email") }
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        FirebaseAccountRepository.reloadCurrentUser()
                            .addOnCompleteListener { task ->
                                busy = false
                                signedIn = FirebaseAccountRepository.currentUserEmail()
                                verified = FirebaseAccountRepository.isEmailVerified()
                                message = if (task.isSuccessful && verified) {
                                    "Email verified. You can now use guardian connections."
                                } else {
                                    "Email is not verified yet. Open the verification email, then try again."
                                }
                            }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("I've verified — refresh status") }
            } else {
                Text("Signed in and email verified: $signedIn")
                if (links.isNotEmpty()) {
                    Text("Active connections", style = MaterialTheme.typography.titleMedium)
                    links.forEach { link ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(link.role, style = MaterialTheme.typography.bodyMedium)
                            Text("Connection ID: " + link.id.take(8) + "…", style = MaterialTheme.typography.bodySmall)
                            TextButton(enabled = !busy, onClick = { selectedRevoke = link }) {
                                Text("Revoke connection")
                            }
                        }
                    }
                } else {
                    Text("No active guardian connections yet.", style = MaterialTheme.typography.bodySmall)
                }
                TextButton(enabled = !busy, onClick = refreshLinks) { Text("Refresh connections") }
                OutlinedTextField(
                    value = guardianEmail,
                    onValueChange = { guardianEmail = it.trim().take(254); message = null },
                    label = { Text("Guardian's SheSafe account email") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !busy && validEmail,
                    onClick = {
                        busy = true
                        message = null
                        FirebaseAccountRepository.inviteGuardian(guardianEmail)
                            .addOnCompleteListener { task ->
                                busy = false
                                if (task.isSuccessful) {
                                    val data = task.result?.getData() as? Map<*, *>
                                    val code = data?.get("invitationId") as? String
                                    if (code != null) {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(
                                                Intent.EXTRA_TEXT,
                                                "You've been invited to connect as a trusted guardian in SheSafe. Sign in using this email address: $guardianEmail. Enter this one-time invitation code in SheSafe: $code. It expires in 7 days."
                                            )
                                        }
                                        runCatching {
                                            context.startActivity(Intent.createChooser(share, "Share SheSafe invitation"))
                                        }
                                        message = "Invitation created. Share the code only with the intended guardian."
                                    } else {
                                        message = "Invitation created, but the invitation code could not be read."
                                    }
                                } else {
                                    message = task.exception?.localizedMessage ?: "Could not create guardian invitation."
                                }
                            }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "Please wait…" else "Create guardian invitation") }

                OutlinedTextField(
                    value = invitationCode,
                    onValueChange = { invitationCode = it.filter { c -> c.isLetterOrDigit() }.take(48); message = null },
                    label = { Text("Invitation code received from the account owner") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    enabled = !busy && validCode,
                    onClick = {
                        busy = true
                        message = null
                        FirebaseAccountRepository.acceptGuardianInvitation(invitationCode)
                            .addOnCompleteListener { accepted ->
                                if (!accepted.isSuccessful) {
                                    busy = false
                                    message = accepted.exception?.localizedMessage ?: "Could not accept invitation."
                                } else {
                                    FirebaseMessaging.getInstance().token
                                        .addOnCompleteListener { tokenTask ->
                                            if (tokenTask.isSuccessful) {
                                                FirebaseAccountRepository.registerGuardianDevice(tokenTask.result)
                                                    .addOnCompleteListener { registered ->
                                                        busy = false
                                                        invitationCode = ""
                                                        message = if (registered.isSuccessful) {
                                                            "Guardian connection accepted. This device is registered for generic safety alerts."
                                                        } else {
                                                            "Connection accepted, but notification registration failed. Try again later."
                                                        }
                                                    }
                                            } else {
                                                busy = false
                                                invitationCode = ""
                                                message = "Connection accepted. Notification token could not be registered on this device."
                                            }
                                        }
                                }
                            }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "Please wait…" else "Accept guardian invitation") }
            }

            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            selectedRevoke?.let { link ->
                AlertDialog(
                    onDismissRequest = { if (!busy) selectedRevoke = null },
                    title = { Text("Revoke guardian connection?") },
                    text = { Text("This stops future SheSafe push alerts through this connection. It does not affect SMS emergency contacts.") },
                    confirmButton = {
                        Button(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                FirebaseAccountRepository.revokeGuardianLink(link.id).addOnCompleteListener { task ->
                                    busy = false
                                    selectedRevoke = null
                                    if (task.isSuccessful) {
                                        links = links.filterNot { it.id == link.id }
                                        message = "Guardian connection revoked."
                                    } else {
                                        message = task.exception?.localizedMessage ?: "Could not revoke this connection."
                                    }
                                }
                            }
                        ) { Text("Revoke") }
                    },
                    dismissButton = {
                        TextButton(enabled = !busy, onClick = { selectedRevoke = null }) { Text("Keep connection") }
                    }
                )
            }
            Text(
                "Push alerts are best-effort and are not a substitute for SMS, a phone call, or emergency services. No precise location or medical information is included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
