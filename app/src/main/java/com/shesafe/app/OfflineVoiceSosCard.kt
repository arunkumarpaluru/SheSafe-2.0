package com.shesafe.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Explicit, foreground-only offline voice trigger. No hotword/background microphone service.
 * Uses Android's on-device recognizer when the device advertises one; it never falls back
 * to a cloud recognizer because an offline SOS command must not depend on network access.
 */
@Composable
fun OfflineVoiceSosCard(contacts: List<EmergencyContact>, onHelp: (List<EmergencyContact>) -> Unit) {
    val context = LocalContext.current
    var language by remember { mutableStateOf("en-IN") }
    var listening by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Voice recognition is started only when you tap Listen.") }
    var pendingSos by remember { mutableStateOf(false) }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            message = "Microphone permission granted. Tap Listen to start offline recognition."
        } else {
            message = "Microphone permission is required for voice commands. Manual SOS remains available."
        }
    }

    val offlineAvailable = Build.VERSION.SDK_INT >= 31 &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    fun stopListening() {
        listening = false
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    fun startListening() {
        if (contacts.isEmpty()) {
            message = "Add at least one trusted contact before using voice SOS."
            return
        }
        if (!offlineAvailable) {
            message = "This device does not report an on-device speech recognition service. Install an offline language pack or use the manual SOS button."
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        stopListening()
        val engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        recognizer = engine
        listening = true
        message = "Listening on this device. Say “help me”, “emergency”, or “send SOS”."
        engine.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: android.os.Bundle?) = Unit
            override fun onBeginningOfSpeech() { message = "Listening…" }
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                message = "Offline recognition stopped (code $error). Tap Listen to retry. Manual SOS remains available."
                runCatching { engine.destroy() }
                if (recognizer === engine) recognizer = null
            }
            override fun onResults(results: android.os.Bundle?) {
                listening = false
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val normalized = heard.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                    .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
                    .replace(Regex("\\s+"), " ").trim()
                // Require the SheSafe wake phrase in English to reduce accidental activations.
                // Localized emergency phrases remain available when Hindi or Telugu is selected.
                val phrases = when (language) {
                    "hi-IN" -> listOf("मदद", "बचाओ", "आपातकाल")
                    "te-IN" -> listOf("సహాయం", "కాపాడండి", "అత్యవసరం")
                    else -> listOf("shesafe help me", "shesafe sos", "shesafe emergency")
                }
                val matched = phrases.any { normalized.contains(it) }
                message = if (matched) {
                    "Emergency phrase recognized. Confirm to start the existing SOS workflow."
                } else {
                    "No SOS phrase detected. Try again or use the manual SOS button."
                }
                pendingSos = matched
                runCatching { engine.destroy() }
                if (recognizer === engine) recognizer = null
            }
            override fun onPartialResults(partialResults: android.os.Bundle?) = Unit
            override fun onEvent(eventType: Int, params: android.os.Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { engine.startListening(intent) }.onFailure {
            listening = false
            message = "Could not start offline recognition. Check the device language pack and microphone permission."
            runCatching { engine.destroy() }
            recognizer = null
        }
    }

    DisposableEffect(Unit) { onDispose { stopListening() } }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Offline voice SOS", style = MaterialTheme.typography.titleLarge)
            Text(
                "Foreground, tap-to-listen voice commands using Android's on-device recognizer. No audio is sent to Firebase by this feature. An offline language pack must be installed on the phone.",
                style = MaterialTheme.typography.bodySmall
            )
            Text("Recognition language", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("en-IN" to "English", "hi-IN" to "हिन्दी", "te-IN" to "తెలుగు").forEach { (tag, label) ->
                    OutlinedButton(onClick = { language = tag }, enabled = !listening) { Text(label) }
                }
            }
            Text("English trigger: “SheSafe, Help Me” or “SheSafe SOS”. Hindi and Telugu emergency phrases are also supported when their language is selected.", style = MaterialTheme.typography.bodySmall)
            Text(
                if (offlineAvailable) "On-device recognizer detected." else "On-device recognizer unavailable on this device or Android version.",
                color = if (offlineAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelMedium
            )
            Text(message, style = MaterialTheme.typography.bodySmall)
            Button(onClick = { if (listening) stopListening() else startListening() }, enabled = offlineAvailable || listening, modifier = Modifier.fillMaxWidth()) {
                Text(if (listening) "Stop listening" else "Listen for SOS command")
            }
            Text("This is not an always-on wake word. Manual HELP and hardware SOS triggers remain available.", style = MaterialTheme.typography.bodySmall)
        }
    }

    if (pendingSos) AlertDialog(
        onDismissRequest = { pendingSos = false },
        title = { Text("Start emergency SOS?") },
        text = { Text("A voice phrase was recognized. Confirm to run SheSafe's existing emergency workflow for your saved contacts. No alert has been sent yet.") },
        confirmButton = {
            TextButton(onClick = {
                pendingSos = false
                onHelp(contacts)
            }) { Text("Confirm SOS") }
        },
        dismissButton = { TextButton(onClick = { pendingSos = false }) { Text("Cancel") } }
    )
}
