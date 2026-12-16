package com.shesafe.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("NewApi")
@Composable
fun VoiceCompanionCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("voice_companion", Context.MODE_PRIVATE) }
    val languages = VoiceCompanionLanguagePolicy.languages
    var selectedLanguage by remember {
        mutableStateOf(VoiceCompanionLanguagePolicy.resolveSelection(prefs.getString("language", "en-IN")))
    }
    var languageMenu by remember { mutableStateOf(false) }
    var selectedTopic by remember { mutableStateOf("Choose a topic to begin your check-in.") }
    var reply by remember { mutableStateOf("This companion provides preset safety guidance. It does not listen to or recognize speech.") }
    var status by remember { mutableStateOf("Text-to-speech is initializing.") }
    var speaking by remember { mutableStateOf(false) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var utteranceSequence by remember { mutableIntStateOf(0) }
    var activeUtteranceId by remember { mutableStateOf<String?>(null) }
    var transcript by remember { mutableStateOf("") }
    var speechStatus by remember { mutableStateOf("Speech recognition is off until you start it.") }
    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }
    var speechStartRequested by remember { mutableStateOf(false) }
    val effectActive = remember { AtomicBoolean(false) }
    val selectedLanguageName = languages.firstOrNull { it.tag == selectedLanguage }?.label ?: "English"

    val topics = listOf(
        "I am alone" to stringResource(R.string.voice_topic_alone),
        "My taxi ride" to stringResource(R.string.voice_topic_ride),
        "I arrived home" to stringResource(R.string.voice_topic_home),
        "Please call my guardian" to stringResource(R.string.voice_topic_contact),
        "I feel unsafe" to stringResource(R.string.voice_topic_unsafe),
        "I am safe" to stringResource(R.string.voice_topic_safe)
    )


    val speechPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) speechStartRequested = true
        else speechStatus = "Microphone permission was not granted. No audio was recorded."
    }

    @SuppressLint("NewApi")
    fun startOfflineRecognition() {
        if (!OfflineSpeechRecognitionPolicy.isApiSupported(Build.VERSION.SDK_INT)) {
            speechStatus = "Offline speech recognition requires Android 12 or newer."
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            speechPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            speechStatus = "Offline speech recognition requires Android 12 or newer."
            return
        }
        val available = runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        if (!OfflineSpeechRecognitionPolicy.canStart(Build.VERSION.SDK_INT, true, available)) {
            speechStatus = "No on-device speech recognition service is available for this device. Install an offline language pack or continue using text."
            return
        }
        try {
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { speechStatus = "Listening on this device. Speak now." }
                override fun onBeginningOfSpeech() { speechStatus = "Listening…" }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { speechStatus = "Processing speech on this device…" }
                override fun onError(error: Int) {
                    speechStatus = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech was recognized. Try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was heard. Try again."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "The selected language is not available offline on this device."
                        else -> "Offline speech recognition stopped (error " + error + "). You can still use text."
                    }
                }
                override fun onResults(results: Bundle?) {
                    val recognized = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (recognized.isNotBlank()) {
                        transcript = recognized
                        speechStatus = "Speech transcribed locally. Nothing was sent or saved."
                    } else {
                        speechStatus = "No speech was recognized. Try again."
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, selectedLanguage)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
            speechStatus = "Starting on-device speech recognition…"
        } catch (_: Exception) {
            speechStatus = "Could not start the on-device recognizer. Continue using text."
        }
    }

    LaunchedEffect(speechStartRequested) {
        if (speechStartRequested) {
            speechStartRequested = false
            startOfflineRecognition()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.destroy() }
        }
    }

    fun speakReply() {
        val engine = tts
        if (!ttsReady || engine == null) {
            status = "Text-to-speech is not ready on this device. You can still read the guidance."
            return
        }
        val id = "shesafe_guidance_${++utteranceSequence}"
        activeUtteranceId = id
        val result = engine.speak(reply, TextToSpeech.QUEUE_FLUSH, null, id)
        if (result == TextToSpeech.ERROR) {
            activeUtteranceId = null
            speaking = false
            status = "Text-to-speech could not play the reply."
        } else {
            speaking = true
            status = "Reading the selected safety guidance aloud."
        }
    }

    LaunchedEffect(ttsReady, selectedLanguage) {
        if (ttsReady) {
            val result = tts?.setLanguage(Locale.forLanguageTag(selectedLanguage)) ?: TextToSpeech.LANG_NOT_SUPPORTED
            status = if (result >= TextToSpeech.LANG_AVAILABLE) {
                "Text-to-speech is ready in $selectedLanguageName."
            } else {
                "No matching text-to-speech voice is installed for $selectedLanguageName. Guidance remains available as text."
            }
        }
    }

    DisposableEffect(Unit) {
        effectActive.set(true)
        val engine = TextToSpeech(context) { result ->
            if (effectActive.get()) {
                ttsReady = result == TextToSpeech.SUCCESS
                if (result != TextToSpeech.SUCCESS) status = "Text-to-speech could not initialize. Guidance remains available as text."
            }
        }
        tts = engine
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                if (effectActive.get() && utteranceId == activeUtteranceId) speaking = true
            }
            override fun onDone(utteranceId: String?) {
                if (effectActive.get() && utteranceId == activeUtteranceId) {
                    activeUtteranceId = null
                    speaking = false
                    status = "Finished reading the safety guidance."
                }
            }
            @Deprecated("Deprecated in Android API")
            override fun onError(utteranceId: String?) {
                if (effectActive.get() && utteranceId == activeUtteranceId) {
                    activeUtteranceId = null
                    speaking = false
                    status = "Text-to-speech stopped before the reply finished."
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (effectActive.get() && utteranceId == activeUtteranceId) {
                    activeUtteranceId = null
                    speaking = false
                    status = "Text-to-speech could not finish the reply (code $errorCode)."
                }
            }
        })
        onDispose {
            effectActive.set(false)
            try { engine.stop(); engine.shutdown() } catch (_: Exception) { }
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
            Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.voice_intro), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.voice_language), style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(
                    onClick = { languageMenu = true },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = context.getString(R.string.voice_choose_language) }
                ) { Text(selectedLanguageName + "  ·  " + selectedLanguage) }
                DropdownMenu(expanded = languageMenu, onDismissRequest = { languageMenu = false }) {
                    languages.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                selectedLanguage = option.tag
                                prefs.edit().putString("language", option.tag).apply()
                                languageMenu = false
                            }
                        )
                    }
                }
            }
            Text(stringResource(R.string.voice_select_topic), style = MaterialTheme.typography.titleSmall)
            topics.forEach { (phrase, label) ->
                OutlinedButton(
                    onClick = {
                        selectedTopic = label
                        reply = context.getString(VoiceCompanionPolicy.responseResourceFor(phrase))
                        status = "Showing guidance for $label."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(label) }
            }
            Text(stringResource(R.string.voice_selected_topic, selectedTopic), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.voice_reply, reply), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            Text(if (speaking) stringResource(R.string.voice_speaking) else stringResource(R.string.voice_idle), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall)
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { speakReply() },
                    modifier = Modifier.weight(1f).semantics { contentDescription = context.getString(R.string.voice_speak_description) }
                ) { Text(stringResource(R.string.voice_speak)) }
                OutlinedButton(
                    onClick = {
                        activeUtteranceId = null
                        try { tts?.stop() } catch (_: Exception) { }
                        speaking = false
                        status = "Speech output stopped."
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = context.getString(R.string.voice_stop_description) }
                ) { Text(stringResource(R.string.voice_stop)) }
            }

            HorizontalDivider()
            Text("Offline voice input", style = MaterialTheme.typography.titleMedium)
            Text("Uses Android's on-device speech recognizer when the device has an offline language model. Microphone access starts only when you tap the button. Audio is not uploaded by this feature.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { startOfflineRecognition() }, modifier = Modifier.fillMaxWidth()) {
                Text("Start offline voice input")
            }
            if (transcript.isNotBlank()) {
                Text("Recognized text: " + transcript, style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { transcript = "" }, modifier = Modifier.fillMaxWidth()) {
                    Text("Clear transcript")
                }
            }
            Text(speechStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.voice_immediate_help), style = MaterialTheme.typography.labelSmall)
        }
    }
}
