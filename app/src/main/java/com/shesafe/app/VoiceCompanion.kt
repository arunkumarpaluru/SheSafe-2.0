package com.shesafe.app

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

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
    val effectActive = remember { AtomicBoolean(false) }
    val selectedLanguageName = languages.firstOrNull { it.tag == selectedLanguage }?.label ?: "English"

    val topics = listOf(
        "I am alone" to "Walking alone",
        "My taxi ride" to "Taxi or ride",
        "I arrived home" to "Arrived home",
        "Please call my guardian" to "Contact trusted person",
        "I feel unsafe" to "Feeling unsafe",
        "I am safe" to "I am safe"
    )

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
            Text("SheSafe Safety Companion", style = MaterialTheme.typography.titleLarge)
            Text("Choose a topic for a guided check-in. Replies are preset and can be read aloud using Android text-to-speech. This feature does not use the microphone, recognize speech, or trigger SOS by voice.", style = MaterialTheme.typography.bodySmall)
            Text("Speech output language", style = MaterialTheme.typography.titleSmall)
            Box {
                OutlinedButton(
                    onClick = { languageMenu = true },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Choose speech output language" }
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
            Text("Select a check-in topic", style = MaterialTheme.typography.titleSmall)
            topics.forEach { (phrase, label) ->
                OutlinedButton(
                    onClick = {
                        selectedTopic = label
                        reply = VoiceCompanionPolicy.responseFor(phrase)
                        status = "Showing guidance for $label."
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(label) }
            }
            Text("Selected topic: $selectedTopic", style = MaterialTheme.typography.bodyMedium)
            Text("Companion: $reply", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            Text(if (speaking) "Speaking reply…" else "Speech output is idle.", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall)
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { speakReply() },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Read companion reply aloud" }
                ) { Text("Speak reply") }
                OutlinedButton(
                    onClick = {
                        activeUtteranceId = null
                        try { tts?.stop() } catch (_: Exception) { }
                        speaking = false
                        status = "Speech output stopped."
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Stop speech output" }
                ) { Text("Stop speech") }
            }
            Text("For immediate assistance, use the main SOS button. Text-to-speech availability depends on voices installed on this device.", style = MaterialTheme.typography.labelSmall)
        }
    }
}
