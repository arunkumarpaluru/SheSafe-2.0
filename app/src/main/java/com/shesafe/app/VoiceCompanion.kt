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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean


private fun recognitionErrorMessage(error: Int, languageName: String): String = when (error) {
    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio could not be captured. Check microphone access and try again."
    SpeechRecognizer.ERROR_CLIENT -> "Speech recognition was interrupted by the device. Tap Listen to retry."
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing. Grant it in Android settings and retry."
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
        "The selected offline speech service could not complete recognition for $languageName. Check that its offline language pack is installed."
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
        "No clear speech was detected. Move to a quieter place and try again."
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognition is busy. Wait a moment and try again."
    SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
        "The Android speech service stopped unexpectedly. Reopen the voice check-in and try again."
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
        "The selected language ($languageName) is not available for recognition on this device. Choose another installed language pack."
    SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "The speech service is receiving too many requests. Wait before trying again."
    else -> "Speech recognition stopped (code $error). Check the microphone and selected offline language pack, then retry."
}

@Composable
fun VoiceCompanionCard(onEmergency: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var listening by remember { mutableStateOf(false) }
    var recognitionSessionActive by remember { mutableStateOf(false) }
    var recognitionGeneration by remember { mutableIntStateOf(0) }
    var speaking by remember { mutableStateOf(false) }
    var activeUtteranceId by remember { mutableStateOf<String?>(null) }
    var utteranceSequence by remember { mutableIntStateOf(0) }
    var transcript by remember { mutableStateOf("Start a voice check-in when you are ready.") }
    var reply by remember { mutableStateOf("I am here with you. Are you somewhere you feel safe?") }
    var status by remember { mutableStateOf("Voice runs only while this screen is open.") }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    val languages = VoiceCompanionLanguagePolicy.languages
    val prefs = remember { context.getSharedPreferences("voice_companion", android.content.Context.MODE_PRIVATE) }
    var selectedLanguage by remember { mutableStateOf(VoiceCompanionLanguagePolicy.resolveSelection(prefs.getString("language", "en-IN"))) }
    var languageMenu by remember { mutableStateOf(false) }
    val selectedLanguageName = languages.firstOrNull { it.tag == selectedLanguage }?.label ?: "English"
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    val voiceEffectActive = remember { AtomicBoolean(false) }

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

    fun startRecognition() {
        val sr = recognizer
        if (sr == null) {
            status = "Offline recognition is not available. Install an offline speech pack or use a supported device."
            return
        }
        recognitionGeneration += 1
        val session = recognitionGeneration
        recognitionSessionActive = true
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        sr.setRecognitionListener(object : RecognitionListener {
            private fun isCurrentSession() = session == recognitionGeneration && recognitionSessionActive
            override fun onReadyForSpeech(params: Bundle?) {
                if (isCurrentSession()) listening = true
            }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() {
                if (isCurrentSession()) listening = false
            }
            override fun onError(error: Int) {
                if (!isCurrentSession()) return
                recognitionSessionActive = false
                listening = false
                status = recognitionErrorMessage(error, selectedLanguageName)
            }
            override fun onResults(results: Bundle?) {
                if (!isCurrentSession()) return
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
        })
        try {
            sr.startListening(intent)
            listening = true
            status = "Listening on this device. Say Help me to trigger SOS."
        } catch (_: Exception) {
            recognitionSessionActive = false
            listening = false
            status = "Speech recognition could not start on this device."
        }
    }

    fun stopRecognition() {
        recognitionGeneration += 1
        recognitionSessionActive = false
        listening = false
        try { recognizer?.cancel() } catch (_: Exception) { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecognition() else status = "Microphone permission was not granted."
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
        voiceEffectActive.set(true)
        val engine = TextToSpeech(context) { result ->
            if (voiceEffectActive.get()) {
                mainHandler.post {
                    if (voiceEffectActive.get()) {
                        ttsReady = result == TextToSpeech.SUCCESS
                        if (result != TextToSpeech.SUCCESS) {
                            status = "Text-to-speech could not initialize on this device."
                        }
                    }
                }
            }
        }
        tts = engine
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (voiceEffectActive.get()) mainHandler.post {
                    if (voiceEffectActive.get() && utteranceId == activeUtteranceId) speaking = true
                }
            }

            override fun onDone(utteranceId: String?) {
                if (voiceEffectActive.get()) mainHandler.post {
                    if (voiceEffectActive.get() && utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                        speaking = false
                    }
                }
            }

            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) {
                if (voiceEffectActive.get()) mainHandler.post {
                    if (voiceEffectActive.get() && utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                        speaking = false
                        status = "Text-to-speech stopped before the reply finished."
                    }
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                if (voiceEffectActive.get()) mainHandler.post {
                    if (voiceEffectActive.get() && utteranceId == activeUtteranceId) {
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
        onDispose {
            voiceEffectActive.set(false)
            recognitionGeneration += 1
            recognitionSessionActive = false
            try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) { }
            try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
            recognitionSessionActive = false
            recognizer = null
            tts = null
            ttsReady = false
            speaking = false
            activeUtteranceId = null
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
                OutlinedButton(onClick = { languageMenu = true }, modifier = Modifier.fillMaxWidth().semantics { androidx.compose.ui.semantics.contentDescription = "Choose voice language" }) {
                    Text(selectedLanguageName + "  ·  " + selectedLanguage, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                    languages.forEach { option ->
                        val label = option.label
                        val tag = option.tag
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
            Text("You said: $transcript", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            Text("Companion: $reply", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            Text(if (speaking) "Speaking reply…" else "Speech output is idle.", style = MaterialTheme.typography.labelSmall)
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            startRecognition()
                        } else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    enabled = !listening,
                    modifier = Modifier.weight(1f).semantics { androidx.compose.ui.semantics.contentDescription = if (listening) "Speech recognition listening" else "Start voice check-in" }
                ) { Text(if (listening) "Listening…" else "Listen") }
                OutlinedButton(
                    onClick = { speakReply(reply) },
                    modifier = Modifier.weight(1f).semantics { androidx.compose.ui.semantics.contentDescription = "Read companion reply aloud" }
                ) { Text("Speak reply") }
            }
            OutlinedButton(
                onClick = {
                    stopRecognition()
                    activeUtteranceId = null
                    try { tts?.stop() } catch (_: Exception) { }
                    listening = false
                    speaking = false
                    status = "Voice session paused."
                },
                modifier = Modifier.fillMaxWidth().semantics { androidx.compose.ui.semantics.contentDescription = "Stop voice recognition and speech output" }
            ) { Text("Stop voice session") }
            Text("Safety tip: use the direct SOS button if you need immediate help; voice recognition may fail or be unavailable.", style = MaterialTheme.typography.labelSmall)
        }
    }
}
