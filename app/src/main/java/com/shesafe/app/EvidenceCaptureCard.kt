package com.shesafe.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.media.MediaRecorder
import android.media.MediaPlayer
import android.media.MediaDataSource
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

/** Supplies decrypted audio directly from memory; no plaintext playback file is created. */
private class WipingAudioDataSource(private val data: ByteArray) : MediaDataSource() {
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position >= data.size) return -1
        if (position < 0 || offset < 0 || size < 0 || offset > buffer.size - size) return -1
        val count = minOf(size, data.size - position.toInt())
        System.arraycopy(data, position.toInt(), buffer, offset, count)
        return count
    }

    override fun getSize(): Long = data.size.toLong()

    override fun close() {
        data.fill(0)
    }
}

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
    var activeAudioSource by remember { mutableStateOf<WipingAudioDataSource?>(null) }
    var playingFile by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Cache audio is only a temporary recording buffer. A process death can
    // bypass the normal Stop/Dispose cleanup, so discard abandoned buffers.
    LaunchedEffect(context) {
        context.cacheDir.listFiles()
            ?.filter { it.isFile && EvidenceVaultPolicy.isTemporaryAudioFileName(it.name) }
            ?.forEach { runCatching { it.delete() } }
    }

    fun stopPlayback() {
        val player = audioPlayer
        audioPlayer = null
        playingFile = null
        val source = activeAudioSource
        activeAudioSource = null
        if (player != null) {
            runCatching { player.stop() }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
        // MediaPlayer may not close its data source on every release path.
        source?.close()
    }

    fun playAudio(file: File) {
        stopPlayback()
        val plain = EvidenceVault.loadAudio(context, file)
        if (plain == null) {
            status = "This audio could not be decrypted. Check device security state."
            return
        }
        val source = WipingAudioDataSource(plain)
        try {
            val player = MediaPlayer()
            player.setDataSource(source)
            activeAudioSource = source
            player.setOnCompletionListener {
                runCatching { it.release() }
                source.close()
                if (activeAudioSource === source) activeAudioSource = null
                if (audioPlayer === it) {
                    audioPlayer = null
                    playingFile = null
                }
                status = "Audio playback finished."
            }
            player.setOnErrorListener { mp, _, _ ->
                runCatching { mp.release() }
                source.close()
                if (activeAudioSource === source) activeAudioSource = null
                if (audioPlayer === mp) {
                    audioPlayer = null
                    playingFile = null
                }
                status = "Audio playback failed."
                true
            }
            player.prepare()
            player.start()
            audioPlayer = player
            playingFile = file.name
            status = "Playing decrypted audio from memory. No plaintext file was created."
        } catch (_: Exception) {
            source.close()
            if (activeAudioSource === source) activeAudioSource = null
            status = "Could not play this encrypted audio recording."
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
                    try {
                        status = if (EvidenceVault.saveAudio(context, bytes)) {
                            "Audio evidence encrypted and saved privately on this device."
                        } else {
                            "Could not encrypt or save audio. The temporary recording was discarded."
                        }
                    } finally {
                        bytes.fill(0)
                    }
                    items = EvidenceVault.list(context)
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
            newRecorder.setMaxFileSize((EvidenceVaultPolicy.MAX_AUDIO_BYTES - 1024 * 1024).toLong())
            newRecorder.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) {
                    stopAudioCapture(save = true)
                    status = "Audio reached the local size limit and was saved if valid."
                }
            }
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
                stopPlayback()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (recording) stopAudioCapture(save = false)
            stopPlayback()
        }
    }
    val capture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap == null) {
            status = "No photo was captured."
        } else if (EvidenceVault.savePhoto(context, bitmap)) {
            preview = bitmap
            items = EvidenceVault.list(context)
            status = "Photo encrypted and saved privately on this device."
        } else {
            status = "Could not encrypt or save the photo. It was not retained by SheSafe."
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, Color(0xFFECE6F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Evidence capture", style = MaterialTheme.typography.titleLarge)
            Text(
                "Capture photos or audio only when you choose to. Both are encrypted with an Android Keystore key and stored in this app's private, non-backed-up storage. Nothing is uploaded or sent to contacts. Limits: photos up to 12 MB and 4096×4096 pixels, audio up to 20 MB, and 100 MB total. Delete older evidence to free space.",
                style = MaterialTheme.typography.bodySmall
            )
            Button(onClick = { capture.launch(null) }, modifier = Modifier.fillMaxWidth()) {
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
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (recording) "Stop and save audio" else "Record audio evidence")
            }
            if (recording) {
                Text("● RECORDING — microphone active", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
            }
            status?.let { message ->
                Text(
                    message,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text("Saved evidence: ${items.size}", style = MaterialTheme.typography.titleMedium)
            items.forEach { item ->
                val isAudio = item.file.name.startsWith("evidence_audio_")
                val mediaLabel = if (isAudio) "Audio" else "Photo"
                val capturedAtLabel = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(item.capturedAt))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "$mediaLabel • $capturedAtLabel",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (isAudio) {
                        OutlinedButton(onClick = {
                            if (playingFile == item.file.name) stopPlayback() else playAudio(item.file)
                        }, modifier = Modifier.semantics {
                            contentDescription = "${if (playingFile == item.file.name) "Stop" else "Play"} $mediaLabel evidence recorded $capturedAtLabel"
                        }) { Text(if (playingFile == item.file.name) "Stop" else "Play") }
                    } else {
                        OutlinedButton(onClick = {
                            preview = EvidenceVault.loadPhoto(context, item.file)
                            status = if (preview == null) "This photo could not be decrypted. Check device security state." else "Private photo opened."
                        }, modifier = Modifier.semantics {
                            contentDescription = "View photo evidence recorded $capturedAtLabel"
                        }) { Text("View") }
                    }
                    OutlinedButton(onClick = {
                        if (playingFile == item.file.name) stopPlayback()
                        if (EvidenceVault.delete(context, item.file)) {
                            items = EvidenceVault.list(context)
                            if (items.none { it.file == item.file }) status = "Evidence item deleted."
                        } else status = "Could not delete this evidence item."
                    }, modifier = Modifier.semantics {
                        contentDescription = "Delete $mediaLabel evidence recorded $capturedAtLabel"
                    }) { Text("Delete") }
                }
            }
            Text(
                "Photos and audio are captured only after an explicit user action and stored encrypted in app-private, non-backed-up storage. Audio playback decrypts into memory only and stops when the app leaves the foreground. Nothing is uploaded or sent. This is not a guarantee of legal admissibility; follow local recording laws and prioritize personal safety.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
