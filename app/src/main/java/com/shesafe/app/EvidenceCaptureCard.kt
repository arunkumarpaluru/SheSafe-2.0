package com.shesafe.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun EvidenceCaptureCard() {
    val context = LocalContext.current
    var items by remember { mutableStateOf(EvidenceVault.list(context)) }
    var preview by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var temporaryAudio by remember { mutableStateOf<File?>(null) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var activeAudioFile by remember { mutableStateOf<File?>(null) }
    var audioLoading by remember { mutableStateOf(false) }
    var retentionLimit by remember { mutableIntStateOf(EvidenceVault.retentionLimit(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        EvidenceVault.cleanupTemporaryFiles(context)
        items = EvidenceVault.list(context)
    }
    val latestAudioPlayer by rememberUpdatedState(audioPlayer)

    fun stopAudioPlayback() {
        val activePlayer = audioPlayer
        audioPlayer = null
        activeAudioFile = null
        audioLoading = false
        if (activePlayer != null) {
            runCatching { activePlayer.reset() }
            runCatching { activePlayer.release() }
        }
    }

    fun playAudio(item: EvidenceVault.EvidenceItem) {
        stopAudioPlayback()
        val decrypted = EvidenceVault.loadAudio(context, item.file)
        if (decrypted == null) {
            status = "This audio could not be decrypted. Check device security state."
            return
        }
        val newPlayer = MediaPlayer()
        try {
            newPlayer.setDataSource(EvidenceAudioMediaDataSource(decrypted))
            audioPlayer = newPlayer
            activeAudioFile = item.file
            audioLoading = true
            newPlayer.setOnPreparedListener { prepared ->
                if (audioPlayer === prepared && activeAudioFile == item.file) {
                    audioLoading = false
                    prepared.start()
                    status = "Playing private audio evidence on this device."
                } else {
                    runCatching { prepared.release() }
                }
            }
            newPlayer.setOnCompletionListener { completed ->
                if (audioPlayer === completed) {
                    audioPlayer = null
                    activeAudioFile = null
                    audioLoading = false
                    runCatching { completed.release() }
                    status = "Audio playback finished."
                }
            }
            newPlayer.setOnErrorListener { failed, _, _ ->
                if (audioPlayer === failed) {
                    audioPlayer = null
                    activeAudioFile = null
                    audioLoading = false
                    runCatching { failed.release() }
                    status = "Audio playback failed. The encrypted evidence file was not changed."
                }
                true
            }
            newPlayer.prepareAsync()
        } catch (_: Exception) {
            runCatching { newPlayer.release() }
            if (audioPlayer === newPlayer) {
                audioPlayer = null
                activeAudioFile = null
                audioLoading = false
            }
            status = "Could not play this audio evidence on the device."
        }
    }

    fun stopAudioCapture(save: Boolean) {
        val activeRecorder = recorder
        recorder = null
        if (activeRecorder != null) {
            try {
                activeRecorder.stop()
                activeRecorder.reset()
                activeRecorder.release()
                val file = temporaryAudio
                if (save && file != null && file.exists()) {
                    val bytes = file.readBytes()
                    val saved = EvidenceVault.saveAudio(context, bytes)
                    bytes.fill(0)
                    val retentionApplied = if (saved) {
                        EvidenceVault.applyRetention(context, retentionLimit)
                    } else {
                        false
                    }
                    items = EvidenceVault.list(context)
                    status = when {
                        !saved -> "Could not encrypt or save audio. The temporary recording was discarded."
                        retentionApplied -> "Audio evidence encrypted and saved privately on this device."
                        else -> "Audio evidence was saved encrypted, but the selected retention limit could not be fully applied. Review saved evidence and available storage."
                    }
                }
            } catch (_: Exception) {
                status = "Recording ended before a valid audio clip was available."
                runCatching { activeRecorder.release() }
            }
        }
        temporaryAudio?.delete()
        temporaryAudio = null
        recording = false
    }

    fun startAudioCapture() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            status = "Microphone permission is required before recording."
            return
        }
        var pendingRecorder: MediaRecorder? = null
        try {
            val file = File(context.cacheDir, "evidence_audio_${System.currentTimeMillis()}.m4a")
            val newRecorder = MediaRecorder()
            pendingRecorder = newRecorder
            newRecorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            newRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            newRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            newRecorder.setOutputFile(file.absolutePath)
            newRecorder.prepare()
            newRecorder.start()
            temporaryAudio = file
            recorder = newRecorder
            pendingRecorder = null
            recording = true
            status = "Recording audio. Keep this screen visible; tap Stop to encrypt and save."
        } catch (_: Exception) {
            runCatching { pendingRecorder?.release() }
            temporaryAudio?.delete()
            temporaryAudio = null
            recording = false
            status = "Could not start microphone recording on this device."
        }
    }

    val audioPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startAudioCapture() else status = "Microphone permission denied. Audio recording remains off."
    }

    DisposableEffect(lifecycleOwner, recording) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (recording) {
                    stopAudioCapture(save = true)
                    status = "Recording stopped when SheSafe left the foreground."
                }
                if (latestAudioPlayer != null) {
                    stopAudioPlayback()
                    status = "Audio playback stopped when SheSafe left the foreground."
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (recording) stopAudioCapture(save = false)
            stopAudioPlayback()
        }
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap == null) {
            status = "No photo was captured."
        } else if (EvidenceVault.savePhoto(context, bitmap)) {
            preview = bitmap
            val retentionApplied = EvidenceVault.applyRetention(context, retentionLimit)
            items = EvidenceVault.list(context)
            status = if (retentionApplied) {
                "Photo encrypted and saved privately on this device."
            } else {
                "Photo was saved encrypted, but the selected retention limit could not be fully applied. Review saved evidence and available storage."
            }
        } else {
            status = "Could not encrypt or save the photo. It was not retained by SheSafe."
        }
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
            Text("Evidence capture", style = MaterialTheme.typography.titleLarge)
            Text(
                "Capture photos or audio only when you choose to. Both are encrypted with an Android Keystore key and stored in this app's private, non-backed-up storage. Nothing is uploaded or sent to contacts.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { capture.launch(null) }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Capture an evidence photo" }) {
                Text("Capture evidence photo")
            }
            preview?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Most recently captured evidence photo",
                    modifier = Modifier.fillMaxWidth().size(180.dp)
                )
            }
            Button(
                onClick = {
                    if (recording) stopAudioCapture(save = true)
                    else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        startAudioCapture()
                    } else audioPermission.launch(Manifest.permission.RECORD_AUDIO)
                },
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = "Audio evidence recording"
                    stateDescription = if (recording) "Recording" else "Not recording"
                }
            ) {
                Text(if (recording) "Stop and save audio" else "Record audio evidence")
            }
            if (recording) {
                Text(
                    "● RECORDING — microphone active",
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleSmall
                )
            }
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall) }
            Text("Evidence retention", style = MaterialTheme.typography.titleMedium)
            Text("Keep the newest encrypted items. Older items are deleted when the limit is applied.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 25, 50, 100).forEach { limit ->
                    OutlinedButton(
                        onClick = {
                            if (EvidenceVault.setRetentionLimit(context, limit)) {
                                retentionLimit = limit
                                items = EvidenceVault.list(context)
                                status = "Evidence retention set to the newest $limit items."
                            } else status = "Could not apply evidence retention. Some older files may remain."
                        },
                        modifier = Modifier.weight(1f).semantics {
                            contentDescription = "Keep newest $limit evidence items"
                            stateDescription = if (retentionLimit == limit) "Selected" else "Not selected"
                        }
                    ) { Text("$limit", maxLines = 1) }
                }
            }
            Text("Saved evidence: ${items.size} / $retentionLimit", style = MaterialTheme.typography.titleMedium)
            items.forEach { item ->
                val isAudio = item.file.name.startsWith("evidence_audio_")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${if (isAudio) "Audio" else "Photo"} • " +
                            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.capturedAt)),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (isAudio) {
                        OutlinedButton(
                            onClick = { if (activeAudioFile == item.file) stopAudioPlayback() else playAudio(item) },
                            modifier = Modifier.semantics {
                                contentDescription = if (activeAudioFile == item.file) {
                                    if (audioLoading) "Loading audio evidence" else "Stop audio evidence playback"
                                } else "Play audio evidence"
                            }
                        ) {
                            Text(
                                when {
                                    activeAudioFile == item.file && audioLoading -> "Loading…"
                                    activeAudioFile == item.file -> "Stop"
                                    else -> "Play"
                                }
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                preview = EvidenceVault.loadPhoto(context, item.file)
                                status = if (preview == null) "This photo could not be decrypted. Check device security state." else "Private photo opened."
                            },
                            modifier = Modifier.semantics { contentDescription = "View evidence photo" }
                        ) { Text("View") }
                    }
                    OutlinedButton(
                        onClick = {
                        if (activeAudioFile == item.file) stopAudioPlayback()
                        if (EvidenceVault.delete(context, item.file)) {
                            items = EvidenceVault.list(context)
                            if (items.none { it.file == item.file }) status = "Evidence item deleted."
                        } else status = "Could not delete this evidence item."
                    },
                        modifier = Modifier.semantics { contentDescription = "Delete evidence item" }
                    ) { Text("Delete") }
                }
            }
            Text(
                "Photos and audio are captured only after an explicit user action and stored encrypted in app-private, non-backed-up storage. Audio playback decrypts only into memory and stops when the app leaves the foreground. Nothing is uploaded or sent. This is not a guarantee of legal admissibility; follow local recording laws and prioritize personal safety.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
