package com.shesafe.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale

@Composable
fun VoiceCompanionCard(onEmergency: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var listening by remember { mutableStateOf(false) }
    var recognitionSessionActive by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var activeUtteranceId by remember { mutableStateOf<String?>(null) }
    var utteranceSequence by remember { mutableIntStateOf(0) }
    var transcript by remember { mutableStateOf("Start a voice check-in when you are ready.") }
    var reply by remember { mutableStateOf("I am here with you. Are you somewhere you feel safe?") }
    var status by remember { mutableStateOf("Voice runs only while this screen is open.") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val languages = listOf(
        "English" to "en-IN", "Assamese" to "as-IN", "Bengali" to "bn-IN", "Bodo" to "brx-IN",
        "Dogri" to "doi-IN", "Gujarati" to "gu-IN", "Hindi" to "hi-IN", "Kannada" to "kn-IN",
        "Kashmiri" to "ks-IN", "Konkani" to "kok-IN", "Maithili" to "mai-IN", "Malayalam" to "ml-IN",
        "Manipuri (Meitei)" to "mni-IN", "Marathi" to "mr-IN", "Nepali" to "ne-IN", "Odia" to "or-IN",
        "Punjabi" to "pa-IN", "Sanskrit" to "sa-IN", "Santali" to "sat-IN", "Sindhi" to "sd-IN",
        "Tamil" to "ta-IN", "Telugu" to "te-IN", "Urdu" to "ur-IN"
    )
    val prefs = remember { context.getSharedPreferences("voice_companion", android.content.Context.MODE_PRIVATE) }
    var selectedLanguage by remember { mutableStateOf(prefs.getString("language", "en-IN") ?: "en-IN") }
    var languageMenu by remember { mutableStateOf(false) }
    val selectedLanguageName = languages.firstOrNull { it.second == selectedLanguage }?.first ?: "English"
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }

    fun respond(input: String): String {
        if (VoiceCompanionPolicy.isEmergencyPhrase(input)) onEmergency()
        return VoiceCompanionPolicy.responseFor(input)
    }

    fun speakReply(text: String) {
        val engine = tts
        if (!ttsReady || engine == null) {
            speaking = false
            status = "Text-to-speech is not ready on this device."
            return
        }
        utteranceSequence += 1
        val utteranceId = "shesafe_voice_reply_$utteranceSequence"
        activeUtteranceId = utteranceId
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR) {
            activeUtteranceId = null
            speaking = false
            status = "Text-to-speech could not play the reply."
        } else {
            speaking = true
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val sr = recognizer
            if (sr != null) {
                try {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage)
                        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                    }
                    recognitionSessionActive = true
                    sr.startListening(intent)
                    listening = true
                    status = "Listening on this device. Say Help me to trigger SOS."
                } catch (_: Exception) {
                    recognitionSessionActive = false
                    listening = false
                    status = "Speech recognition could not start on this device."
                }
            }
        } else status = "Microphone permission was not granted."
    }

    LaunchedEffect(ttsReady, selectedLanguage) {
        if (ttsReady) {
            val availability = tts?.setLanguage(Locale.forLanguageTag(selectedLanguage))
                ?: TextToSpeech.LANG_NOT_SUPPORTED
            if (availability < TextToSpeech.LANG_AVAILABLE) {
                status = "Text-to-speech voice unavailable for $selectedLanguageName on this device."
            }
        }
    }

    DisposableEffect(Unit) {
        val engine = TextToSpeech(context) { result ->
            mainHandler.post {
                ttsReady = result == TextToSpeech.SUCCESS
                if (result != TextToSpeech.SUCCESS) {
                    status = "Text-to-speech could not initialize on this device."
                }
            }
        }
        tts = engine
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                mainHandler.post {
                    if (utteranceId == activeUtteranceId) speaking = true
                }
            }

            override fun onDone(utteranceId: String?) {
                mainHandler.post {
                    if (utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                        speaking = false
                    }
                }
            }

            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) {
                mainHandler.post {
                    if (utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                        speaking = false
                        status = "Text-to-speech stopped before the reply finished."
                    }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post {
                    if (utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                        speaking = false
                        status = "Text-to-speech could not finish the reply (code $errorCode)."
                    }
                }
            }
        })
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
                if (!recognitionSessionActive) return
                recognitionSessionActive = false
                listening = false
                status = "Listening stopped (code $error). Tap Listen to try again."
            }
            override fun onResults(results: Bundle?) {
                if (!recognitionSessionActive) return
                recognitionSessionActive = false
                listening = false
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (heard.isNotBlank()) {
                    transcript = heard
                    reply = respond(heard)
                    speakReply(reply)
                } else status = "I did not catch that. Please try again."
            }
            override fun onPartialResults(partialResults: Bundle?) { }
            override fun onEvent(eventType: Int, params: Bundle?) { }
        }
        recognizer?.setRecognitionListener(listener)
        onDispose {
            try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) { }
            try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
            recognitionSessionActive = false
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
            Text("A private guided safety check-in. This version uses Android speech recognition and preset safety responses; it is not a generative AI model or a real human caller.", style = MaterialTheme.typography.bodySmall)
            Text("Voice language", style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(onClick = { languageMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selectedLanguageName + "  ·  " + selectedLanguage, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                    languages.forEach { (label, tag) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                selectedLanguage = tag
                                prefs.edit().putString("language", tag).apply()
                                val locale = Locale.forLanguageTag(tag)
                                val ttsResult = tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
                                status = if (ttsResult >= TextToSpeech.LANG_AVAILABLE) {
                                    "Selected $label. Speech recognition still depends on the phone's installed offline language model."
                                } else {
                                    "Selected $label for recognition. This phone has no matching text-to-speech voice installed."
                                }
                                languageMenu = false
                            }
                        )
                    }
                }
            }
            Text("Language selection requests this locale from Android. Recognition and speech output are available only if the device has a compatible language pack/voice installed.", style = MaterialTheme.typography.labelSmall)
            Text("You said: $transcript", style = MaterialTheme.typography.bodyMedium)
            Text("Companion: $reply", style = MaterialTheme.typography.bodyMedium)
            Text(if (speaking) "Speaking reply…" else "Speech output is idle.", style = MaterialTheme.typography.labelSmall)
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (recognizer == null) {
                            status = "Offline recognition is not available. Install an offline speech pack or use a supported device."
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            try {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage)
                                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                                }
                                recognitionSessionActive = true
                                recognizer?.startListening(intent)
                                listening = true
                                status = "Listening on device. Say Help me for emergency assistance."
                            } catch (_: Exception) {
                                recognitionSessionActive = false
                                listening = false
                                status = "Could not start speech recognition."
                            }
                        } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    enabled = !listening,
                    modifier = Modifier.weight(1f)
                ) { Text(if (listening) "Listening…" else "Listen") }
                OutlinedButton(
                    onClick = { speakReply(reply) },
                    modifier = Modifier.weight(1f)
                ) { Text("Speak reply") }
            }
            OutlinedButton(
                onClick = {
                    recognitionSessionActive = false
                    try { recognizer?.cancel() } catch (_: Exception) { }
                    activeUtteranceId = null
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
