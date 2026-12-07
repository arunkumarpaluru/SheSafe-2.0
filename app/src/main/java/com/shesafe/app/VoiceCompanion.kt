package com.shesafe.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale

@Composable
fun VoiceCompanionCard(onEmergency: () -> Unit) {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf("Start a voice check-in when you are ready.") }
    var reply by remember { mutableStateOf("I am here with you. Are you somewhere you feel safe?") }
    var status by remember { mutableStateOf("Voice runs only while this screen is open.") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }

    fun respond(input: String): String {
        val text = input.lowercase(Locale.ROOT)
        return when {
            text.contains("help me") || text == "help" || text.contains("emergency") -> {
                onEmergency()
                "I heard your emergency request. I am starting your SheSafe emergency actions now."
            }
            text.contains("alone") -> "If you feel unsafe, move toward a well-lit public place or trusted staff. Would you like to contact your trusted people?"
            text.contains("taxi") || text.contains("cab") || text.contains("ride") -> "Check that the vehicle and driver match your booking. Share your trip details with someone you trust and keep your phone accessible."
            text.contains("home") || text.contains("arrived") -> "I am glad you checked in. If you have reached a safe place, you can end this safety session."
            text.contains("call") || text.contains("guardian") || text.contains("contact") -> "You can use the SOS button to message all saved contacts and call your primary contact."
            text.contains("unsafe") || text.contains("scared") || text.contains("follow") -> "Move toward people and a staffed, well-lit place if possible. If there is immediate danger, say Help me or press the SOS button."
            text.contains("safe") -> "Thank you for telling me. Stay aware of your surroundings and let a trusted person know when you arrive."
            else -> "I am listening. Tell me whether you are walking, travelling, waiting for transport, or feeling unsafe. Say Help me for emergency assistance."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val sr = recognizer
            if (sr != null) {
                try {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    }
                    sr.startListening(intent)
                    listening = true
                    status = "Listening on this device. Say Help me to trigger SOS."
                } catch (_: Exception) {
                    status = "Speech recognition could not start on this device."
                }
            }
        } else status = "Microphone permission was not granted."
    }

    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { result ->
            if (result == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
            }
        }
        tts = engine
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            recognizer = if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else null
            status = if (recognizer != null) "On-device speech recognition is available." else "Offline speech recognition is unavailable. No cloud speech fallback is used."
        } else {
            status = "No speech recognition service is installed on this device."
        }
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                status = "Listening stopped (code $error). Tap Listen to try again."
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (heard.isNotBlank()) {
                    transcript = heard
                    reply = respond(heard)
                    tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "shesafe_voice_reply")
                    speaking = true
                } else status = "I did not catch that. Please try again."
            }
            override fun onPartialResults(partialResults: Bundle?) { }
            override fun onEvent(eventType: Int, params: Bundle?) { }
        }
        recognizer?.setRecognitionListener(listener)
        onDispose {
            try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) { }
            try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
            recognizer = null
            tts = null
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color(0xFFFFF0F6))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("SheSafe Voice Companion", style = MaterialTheme.typography.titleLarge)
            Text("A private, on-device guided safety check-in. This version uses Android speech recognition and preset safety responses; it is not a generative AI model or a real human caller.", style = MaterialTheme.typography.bodySmall)
            Text("You said: $transcript", style = MaterialTheme.typography.bodyMedium)
            Text("Companion: $reply", style = MaterialTheme.typography.bodyMedium)
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (recognizer == null) {
                            status = "Offline recognition is not available. Install an offline speech pack or use a supported device."
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            try {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                                }
                                recognizer?.startListening(intent)
                                listening = true
                                status = "Listening on device. Say Help me for emergency assistance."
                            } catch (_: Exception) { status = "Could not start speech recognition." }
                        } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    enabled = !listening,
                    modifier = Modifier.weight(1f)
                ) { Text(if (listening) "Listening…" else "Listen") }
                OutlinedButton(
                    onClick = {
                        tts?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "shesafe_voice_reply")
                        speaking = true
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Speak reply") }
            }
            OutlinedButton(
                onClick = {
                    try { recognizer?.cancel() } catch (_: Exception) { }
                    try { tts?.stop() } catch (_: Exception) { }
                    listening = false
                    speaking = false
                    status = "Voice session paused."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Stop voice session") }
            Text("Safety tip: use the direct SOS button if you need immediate help; voice recognition may fail or be unavailable.", style = MaterialTheme.typography.labelSmall)
        }
    }
}
