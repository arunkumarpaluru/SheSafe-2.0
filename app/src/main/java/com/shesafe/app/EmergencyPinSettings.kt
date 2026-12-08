package com.shesafe.app

import android.util.Base64
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp

/**
 * Configures separate normal and duress PIN verifiers in encrypted app storage.
 * PIN values are never persisted. The duress verifier is configuration only until
 * an explicit, tested duress-entry flow is integrated into the app's access flow.
 */
@Composable
fun EmergencyPinSettingsCard() {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var normalPin by remember { mutableStateOf("") }
    var normalConfirm by remember { mutableStateOf("") }
    var duressPin by remember { mutableStateOf("") }
    var duressConfirm by remember { mutableStateOf("") }
    var normalConfigured by remember { mutableStateOf(prefs.contains("emergency_pin_hash") && prefs.contains("emergency_pin_salt")) }
    var duressConfigured by remember { mutableStateOf(prefs.contains("duress_pin_hash") && prefs.contains("duress_pin_salt")) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun saveVerifier(prefix: String, pin: CharArray): Boolean {
        val verifier = EmergencyPinSecurity.createVerifier(pin)
        val salt = Base64.encodeToString(verifier.salt, Base64.NO_WRAP)
        val hash = Base64.encodeToString(verifier.hash, Base64.NO_WRAP)
        return prefs.edit()
            .putString("${prefix}_pin_salt", salt)
            .putString("${prefix}_pin_hash", hash)
            .commit()
    }

    fun matchesStored(prefix: String, pin: CharArray): Boolean {
        val saltText = prefs.getString("${prefix}_pin_salt", null) ?: return false
        val hashText = prefs.getString("${prefix}_pin_hash", null) ?: return false
        return try {
            EmergencyPinSecurity.verify(
                pin,
                EmergencyPinSecurity.PinVerifier(
                    Base64.decode(saltText, Base64.NO_WRAP),
                    Base64.decode(hashText, Base64.NO_WRAP)
                )
            )
        } catch (_: Exception) { false }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Emergency PIN security", style = MaterialTheme.typography.titleLarge)
            Text(
                "Set a six-to-twelve digit PIN verifier. Only a salted PBKDF2 hash is stored in encrypted app preferences; the PIN itself is not saved.",
                style = MaterialTheme.typography.bodySmall
            )
            Text("Regular PIN: " + if (normalConfigured) "Configured" else "Not configured")
            OutlinedTextField(
                value = normalPin,
                onValueChange = { normalPin = it.filter(Char::isDigit).take(12); error = null },
                label = { Text("New regular PIN") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = normalConfirm,
                onValueChange = { normalConfirm = it.filter(Char::isDigit).take(12); error = null },
                label = { Text("Confirm regular PIN") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val pin = normalPin.toCharArray()
                    try {
                        when {
                            !EmergencyPinSecurity.validate(pin) -> error = "Use 6–12 digits for the regular PIN."
                            normalPin != normalConfirm -> error = "The regular PIN entries do not match."
                            duressConfigured && matchesStored("duress", pin) -> error = "Regular and duress PINs must be different."
                            saveVerifier("emergency", pin) -> {
                                normalConfigured = true
                                normalPin = ""; normalConfirm = ""
                                message = "Regular PIN verifier saved securely."
                            }
                            else -> error = "Could not save the regular PIN. Check encrypted storage."
                        }
                    } catch (_: Exception) {
                        error = "Secure PIN storage is unavailable on this device."
                    } finally { pin.fill('\u0000') }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (normalConfigured) "Update regular PIN" else "Set regular PIN") }

            Text("Duress PIN: " + if (duressConfigured) "Configured" else "Not configured")
            OutlinedTextField(
                value = duressPin,
                onValueChange = { duressPin = it.filter(Char::isDigit).take(12); error = null },
                label = { Text("New duress PIN") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = duressConfirm,
                onValueChange = { duressConfirm = it.filter(Char::isDigit).take(12); error = null },
                label = { Text("Confirm duress PIN") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val pin = duressPin.toCharArray()
                    try {
                        when {
                            !normalConfigured -> error = "Set a regular PIN before configuring a duress PIN."
                            !EmergencyPinSecurity.validate(pin) -> error = "Use 6–12 digits for the duress PIN."
                            duressPin != duressConfirm -> error = "The duress PIN entries do not match."
                            matchesStored("emergency", pin) -> error = "Regular and duress PINs must be different."
                            saveVerifier("duress", pin) -> {
                                duressConfigured = true
                                duressPin = ""; duressConfirm = ""
                                message = "Duress PIN verifier saved securely."
                            }
                            else -> error = "Could not save the duress PIN. Check encrypted storage."
                        }
                    } catch (_: Exception) {
                        error = "Secure PIN storage is unavailable on this device."
                    } finally { pin.fill('\u0000') }
                },
                enabled = normalConfigured,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (duressConfigured) "Update duress PIN" else "Set duress PIN") }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            Text(
                "Important: these verifiers are saved, but the app does not yet require a PIN at launch or execute an emergency action when a duress PIN is entered. Do not rely on this configuration as an active duress alert until that entry flow is implemented and device-tested.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
