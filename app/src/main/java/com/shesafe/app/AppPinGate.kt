package com.shesafe.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import android.util.Base64

private fun persistLockoutState(
    prefs: android.content.SharedPreferences,
    state: EmergencyPinLockoutPolicy.State
): Boolean = runCatching {
    prefs.edit()
        .putInt("pin_failed_attempts", state.failures)
        .putLong("pin_locked_until", state.lockedUntilMillis)
        .commit()
}.getOrDefault(false)

@Composable
fun AppPinGate(
    onDuressTriggered: () -> Unit,
    onEmergency: () -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { runCatching { SecureStorage.preferences(context) }.getOrNull() }
    val normalConfigured = prefs?.contains("emergency_pin_hash") == true
    var unlocked by remember {
        mutableStateOf(EmergencyPinSecurity.shouldUnlockWithoutPin(prefs != null, normalConfigured))
    }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val persistedLockout = EmergencyPinLockoutPolicy.normalize(
        EmergencyPinLockoutPolicy.State(
            prefs?.getInt("pin_failed_attempts", 0) ?: 0,
            prefs?.getLong("pin_locked_until", 0L) ?: 0L
        )
    )
    var attempts by remember { mutableIntStateOf(persistedLockout.failures) }
    var lockedUntil by remember { mutableLongStateOf(persistedLockout.lockedUntilMillis) }

    fun verify(prefix: String, candidate: CharArray): Boolean {
        val store = prefs ?: return false
        return try {
            val salt = store.getString("${prefix}_pin_salt", null) ?: return false
            val hash = store.getString("${prefix}_pin_hash", null) ?: return false
            EmergencyPinSecurity.verify(
                candidate,
                EmergencyPinSecurity.PinVerifier(
                    Base64.decode(salt, Base64.NO_WRAP),
                    Base64.decode(hash, Base64.NO_WRAP)
                )
            )
        } catch (_: Exception) { false }
    }

    if (unlocked) {
        content()
    } else {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("SheSafe is locked", style = MaterialTheme.typography.headlineMedium)
            Text(
                if (prefs == null) "Secure storage is unavailable. The dashboard remains locked until encrypted storage can be opened."
                else "Enter your regular PIN to open your safety dashboard."
            )
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (prefs != null) {
                        OutlinedTextField(
                            value = pin,
                            onValueChange = { pin = it.filter(Char::isDigit).take(12); error = null },
                            label = { Text("Emergency PIN") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val now = System.currentTimeMillis()
                                val state = EmergencyPinLockoutPolicy.State(attempts, lockedUntil)
                                val remaining = EmergencyPinLockoutPolicy.remainingLockoutMillis(state, now)
                                if (remaining > 0L) {
                                    error = "PIN entry is locked for " + EmergencyPinLockoutPolicy.remainingLockoutSeconds(state, now) + " more seconds."
                                } else {
                                    val candidate = pin.toCharArray()
                                    try {
                                        when {
                                            verify("emergency", candidate) -> {
                                                if (persistLockoutState(prefs, EmergencyPinLockoutPolicy.recordSuccess())) {
                                                    attempts = 0; lockedUntil = 0L
                                                    unlocked = true; pin = ""; error = null
                                                } else {
                                                    pin = ""
                                                    error = "Secure storage could not save the unlock state. SheSafe remains locked."
                                                }
                                            }
                                            verify("duress", candidate) -> {
                                                if (persistLockoutState(prefs, EmergencyPinLockoutPolicy.recordSuccess())) {
                                                    attempts = 0; lockedUntil = 0L
                                                    unlocked = true; pin = ""; error = null
                                                    onDuressTriggered()
                                                } else {
                                                    pin = ""
                                                    error = "Secure storage could not save the unlock state. SheSafe remains locked."
                                                }
                                            }
                                            else -> {
                                                val next = EmergencyPinLockoutPolicy.recordFailure(state, now)
                                                pin = ""
                                                if (persistLockoutState(prefs, next)) {
                                                    attempts = next.failures; lockedUntil = next.lockedUntilMillis
                                                    error = if (lockedUntil > now) "Too many attempts. Wait before trying again." else "PIN not accepted. Try again."
                                                } else {
                                                    // Never allow another attempt when its failure cannot be persisted.
                                                    attempts = EmergencyPinLockoutPolicy.FAILURE_THRESHOLD
                                                    lockedUntil = Long.MAX_VALUE
                                                    error = "Secure storage could not record this attempt. SheSafe remains locked."
                                                }
                                            }
                                        }
                                    } finally { candidate.fill(0.toChar()) }
                                }
                            },
                            enabled = pin.length in EmergencyPinSecurity.MIN_PIN_LENGTH..EmergencyPinSecurity.MAX_PIN_LENGTH,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Unlock SheSafe") }
                        error?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                        Text(
                            "Failed attempts: $attempts",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            }
                        )
                    } else {
                        Text("Encrypted preferences could not be opened. No PIN bypass is available.", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Button(onClick = onEmergency, modifier = Modifier.fillMaxWidth()) {
                Text("Emergency SOS without unlocking")
            }
            Text(
                "The emergency SOS action remains available while the app is locked. A configured duress PIN triggers the normal SOS workflow and opens the app. SOS still depends on contacts, Android permissions, carrier and device availability.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
