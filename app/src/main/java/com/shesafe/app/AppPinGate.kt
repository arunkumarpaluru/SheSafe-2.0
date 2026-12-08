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
import androidx.compose.ui.res.stringResource
import android.util.Base64

@Composable
fun AppPinGate(
    onDuressTriggered: () -> Unit,
    onEmergency: () -> Unit,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { runCatching { SecureStorage.preferences(context) }.getOrNull() }
    val normalConfigured = prefs?.contains("emergency_pin_hash") == true
    var unlocked by remember { mutableStateOf(!normalConfigured) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var attempts by remember { mutableIntStateOf(prefs?.getInt("pin_failed_attempts", 0) ?: 0) }
    var lockedUntil by remember { mutableLongStateOf(prefs?.getLong("pin_locked_until", 0L) ?: 0L) }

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
            Text(stringResource(R.string.pin_gate_title), style = MaterialTheme.typography.headlineMedium)
            Text(stringResource(R.string.pin_gate_prompt))
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter(Char::isDigit).take(12); error = null },
                        label = { Text(stringResource(R.string.pin_gate_label)) },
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
                                error = context.getString(R.string.pin_gate_locked, (remaining + 999L) / 1000L)
                            } else {
                                val candidate = pin.toCharArray()
                                try {
                                    when {
                                        verify("emergency", candidate) -> {
                                            attempts = 0; lockedUntil = 0L
                                            prefs?.edit()?.putInt("pin_failed_attempts", 0)?.putLong("pin_locked_until", 0L)?.commit()
                                            unlocked = true; pin = ""; error = null
                                        }
                                        verify("duress", candidate) -> {
                                            attempts = 0; lockedUntil = 0L
                                            prefs?.edit()?.putInt("pin_failed_attempts", 0)?.putLong("pin_locked_until", 0L)?.commit()
                                            unlocked = true; pin = ""; error = null
                                            onDuressTriggered()
                                        }
                                        else -> {
                                            val next = EmergencyPinLockoutPolicy.recordFailure(state, now)
                                            attempts = next.failures; lockedUntil = next.lockedUntilMillis
                                            prefs?.edit()?.putInt("pin_failed_attempts", attempts)?.putLong("pin_locked_until", lockedUntil)?.commit()
                                            pin = ""
                                            error = if (lockedUntil > now) context.getString(R.string.pin_gate_wait) else context.getString(R.string.pin_gate_invalid)
                                        }
                                    }
                                } finally { candidate.fill(0.toChar()) }
                            }
                        },
                        enabled = pin.length in EmergencyPinSecurity.MIN_PIN_LENGTH..EmergencyPinSecurity.MAX_PIN_LENGTH,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.pin_gate_unlock)) }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text(stringResource(R.string.pin_gate_attempts, attempts), style = MaterialTheme.typography.labelSmall)
                }
            }
            Button(onClick = onEmergency, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pin_gate_emergency))
            }
            Text(
                stringResource(R.string.pin_gate_explanation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
