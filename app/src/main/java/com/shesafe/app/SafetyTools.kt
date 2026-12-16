package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SafetyToolsCard() {
    val context = LocalContext.current
    var sirenOn by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var fakeCallVisible by remember { mutableStateOf(false) }
    var fakeCaller by remember { mutableStateOf("Trusted contact") }
    var fakeCallDelaySeconds by remember { mutableIntStateOf(5) }
    var fakeCallStatus by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var fallMonitoring by remember { mutableStateOf(false) }
    var fallCandidate by remember { mutableStateOf(false) }
    var fallStatus by remember { mutableStateOf("Off — no motion data is monitored.") }
    val fallPolicy = remember { FallDetectionPolicy() }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(fallMonitoring, lifecycleOwner) {
        val manager = context.getSystemService(android.content.Context.SENSOR_SERVICE) as SensorManager
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var registered = false
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type != Sensor.TYPE_ACCELEROMETER || !fallMonitoring) return
                val values = event.values
                val magnitude = kotlin.math.sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2])
                if (fallPolicy.onAcceleration(magnitude, System.currentTimeMillis())) {
                    fallCandidate = true
                    fallStatus = "Possible fall pattern detected. Please check your condition."
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        fun stopMonitoring() {
            if (registered) manager.unregisterListener(listener)
            registered = false
            fallPolicy.reset()
        }
        fun startMonitoring() {
            if (!fallMonitoring || registered || !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
            if (accelerometer == null) {
                fallMonitoring = false
                fallStatus = "This device has no accelerometer."
                return
            }
            fallPolicy.reset()
            registered = manager.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
            fallStatus = if (registered) {
                "Monitoring only while this screen is visible and the app is in the foreground. No automatic alert is sent."
            } else {
                fallMonitoring = false
                "Could not start the motion sensor."
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) startMonitoring()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) stopMonitoring()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        startMonitoring()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopMonitoring()
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            setSafetyTorch(context, true).also { success ->
                torchOn = success
                if (!success) error = "This device could not enable its camera flash."
            }
        } else {
            error = "Camera permission is needed to control the flashlight."
        }
    }

    LaunchedEffect(sirenOn) {
        if (sirenOn) {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            try {
                while (sirenOn) {
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 650)
                    delay(900)
                }
            } finally {
                tone.stopTone()
                tone.release()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            setSafetyTorch(context, false)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Safety Defense Toolkit", style = MaterialTheme.typography.titleLarge)
            Text(
                "Quick tools to attract attention or leave an uncomfortable situation.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Loud deterrent alarm", style = MaterialTheme.typography.titleMedium)
                    Text("Play a repeating alert tone", style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = { sirenOn = !sirenOn }) {
                    Text(if (sirenOn) "Stop alarm" else "Sound alarm")
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("SOS strobe flashlight", style = MaterialTheme.typography.titleMedium)
                    Text("Turn the rear camera flash on or off", style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    modifier = Modifier.semantics {
                        contentDescription = "SOS strobe flashlight"
                        stateDescription = if (torchOn) "On" else "Off"
                    },
                    checked = torchOn,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            setSafetyTorch(context, false)
                            torchOn = false
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            torchOn = setSafetyTorch(context, true)
                            if (!torchOn) error = "No compatible camera flash was found."
                        } else {
                            cameraPermission.launch(Manifest.permission.CAMERA)
                        }
                    }
                )
            }
            HorizontalDivider()
            Text("Fall detection (experimental)", style = MaterialTheme.typography.titleMedium)
            Text("Optional foreground-only motion monitoring. A possible fall pattern requires a free-fall-like movement, impact and reduced movement. It can miss real falls or flag ordinary activity.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Monitor while Safety Tools is open", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = fallMonitoring, onCheckedChange = { enabled ->
                    fallCandidate = false
                    fallMonitoring = enabled
                    if (!enabled) fallStatus = "Off — sensor monitoring stopped."
                })
            }
            Text(fallStatus, style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("Fake incoming call", style = MaterialTheme.typography.titleMedium)
            Text(
                "Shows a clearly simulated call screen as an excuse to step away. It does not place a real call.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = fakeCaller,
                onValueChange = { fakeCaller = it.take(40) },
                label = { Text("Displayed caller name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Call delay: $fakeCallDelaySeconds seconds", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = fakeCallDelaySeconds.toFloat(),
                onValueChange = { fakeCallDelaySeconds = it.toInt().coerceIn(0, 60) },
                valueRange = 0f..60f,
                steps = 11
            )
            OutlinedButton(
                onClick = {
                    fakeCallStatus = "Simulation scheduled."
                    scope.launch {
                        delay(fakeCallDelaySeconds * 1000L)
                        fakeCallVisible = true
                        fakeCallStatus = "Simulated call displayed."
                    }
                },
                enabled = fakeCaller.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (fakeCallDelaySeconds == 0) "Show simulated incoming call" else "Schedule simulated call") }
            fakeCallStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (fallCandidate) {
        AlertDialog(
            onDismissRequest = { fallCandidate = false },
            title = { Text("Possible fall detected") },
            text = { Text("This is only a motion-based prompt, not a confirmed fall. If you need help, use the app's SOS controls. No message or call has been sent.") },
            confirmButton = {
                TextButton(onClick = { fallCandidate = false; fallStatus = "User dismissed the fall prompt." }) { Text("I'm okay") }
            },
            dismissButton = {
                TextButton(onClick = { fallCandidate = false; fallStatus = "Check your condition and use SOS controls if needed." }) { Text("Check SOS options") }
            }
        )
    }

    if (fakeCallVisible) {
        AlertDialog(
            onDismissRequest = { fakeCallVisible = false },
            title = { Text("Incoming call — simulation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(fakeCaller, style = MaterialTheme.typography.headlineSmall)
                    Text("This is a simulated screen only. No phone call is connected.")
                }
            },
            confirmButton = {
                TextButton(onClick = { fakeCallVisible = false }) { Text("End simulation") }
            },
            dismissButton = {
                TextButton(onClick = { fakeCallVisible = false }) { Text("Close") }
            }
        )
    }
}

private fun setSafetyTorch(context: android.content.Context, enabled: Boolean): Boolean {
    return try {
        val manager = context.getSystemService(android.content.Context.CAMERA_SERVICE) as CameraManager
        val cameraId = manager.cameraIdList.firstOrNull { id ->
            manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: return false
        manager.setTorchMode(cameraId, enabled)
        true
    } catch (_: Exception) {
        false
    }
}
