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
import androidx.compose.ui.res.stringResource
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
    var aiPrompt by remember { mutableStateOf("") }
    var aiStatus by remember { mutableStateOf("AI check-ins are optional and require your explicit consent before text is sent to an external AI service.") }
    var aiConversation by remember { mutableStateOf(emptyList<FirebaseAiCompanion.Message>()) }
    var aiConsent by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }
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
            Text("Optional AI safety check-in", style = MaterialTheme.typography.titleMedium)
            Text(
                "This is supportive guidance, not emergency services. If you are in immediate danger, use HELP/SOS or call local emergency services. AI cannot call anyone or trigger SOS.",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "The message you submit and earlier messages in this check-in are sent to SheSafe's Firebase function and an external AI provider. Your location, contacts, Medical ID and evidence are not attached. Do not include names, phone numbers, addresses, passwords or medical records. The app does not save this prompt as chat history.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = aiPrompt,
                onValueChange = { if (it.length <= 1200) aiPrompt = it },
                label = { Text("What would you like help thinking through?") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked = aiConsent, onCheckedChange = { aiConsent = it })
                Text("I agree to send this message and earlier messages in this check-in to the external AI service.", style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = {
                    val submitted = aiConversation + FirebaseAiCompanion.Message("user", aiPrompt.trim())
                    aiConversation = submitted
                    aiPrompt = ""
                    aiConsent = false
                    aiBusy = true
                    aiStatus = "Connecting to the safety companion…"
                    FirebaseAiCompanion.send(context, submitted) { result ->
                        result.onSuccess { reply ->
                            aiConversation = submitted + FirebaseAiCompanion.Message("assistant", reply)
                            aiStatus = "Reply received. You can continue this check-in."
                        }.onFailure { error ->
                            aiStatus = error.message ?: "AI check-in is unavailable. Use HELP/SOS for urgent assistance."
                        }
                        aiBusy = false
                    }
                },
                enabled = aiConsent && !aiBusy && aiPrompt.isNotBlank() && aiConversation.size < 8,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (aiBusy) "Waiting for reply…" else "Send message")
            }
            OutlinedButton(
                onClick = {
                    aiConversation = emptyList()
                    aiStatus = "New check-in started. Nothing from the previous conversation was saved by the app."
                },
                enabled = !aiBusy && aiConversation.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Start new check-in") }
            aiConversation.forEach { message ->
                Text(
                    (if (message.role == "user") "You: " else "Safety Companion: ") + message.content,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Text(aiStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelSmall)
            Text("AI replies may be wrong or incomplete. Verify important information with a trusted person or qualified professional. This feature does not replace SOS.", style = MaterialTheme.typography.labelSmall)
            Text(stringResource(R.string.voice_immediate_help), style = MaterialTheme.typography.labelSmall)
        }
    }
}
