package com.shesafe.app

import android.Manifest
import android.content.Context
import android.content.BroadcastReceiver
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationListener
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.os.Bundle
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.telephony.SmsManager
import android.widget.Toast
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val ShePink = Color(0xFFD81B60)
private val SheViolet = Color(0xFF6C4CE3)
private val SheInk = Color(0xFF211A2B)
private val SheMuted = Color(0xFF777184)
private val SheCanvas = Color(0xFFF6F3F8)
private val SheBorder = Color(0xFFECE6F0)
data class EmergencyEvent(val id: String, val time: String, val result: String, val contactCount: Int, val recipients: List<String>)

class MainActivity : ComponentActivity(), SensorEventListener {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrap(newBase))
    }

    companion object {
        private const val HARDWARE_SOS_COOLDOWN_MS = 15000L
        private const val HELP_DUPLICATE_COOLDOWN_MS = 3000L
    }
    private var permissionRevision by androidx.compose.runtime.mutableIntStateOf(0)
    private var sensorManager: SensorManager? = null
    private var shakeTimes = ArrayDeque<Long>()
    private var lastShakePeak = 0L
    private var lastShakeTrigger = 0L
    private var volumeUpHeld = false
    private var volumeDownHeld = false
    private var volumeChordTriggered = false
    private var volumeDownPressCount = 0
    private var firstVolumeDownPressAt = 0L
    private val volumeChordHandler = Handler(Looper.getMainLooper())
    private var volumeChordRunnable: Runnable? = null
    private var lastHardwareSosTrigger = 0L
    private var lastHelpRequest = 0L

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event?.repeatCount == 0 &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) volumeUpHeld = true
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                volumeDownHeld = true
                val now = android.os.SystemClock.elapsedRealtime()
                val sequence = VolumeDownGesturePolicy.recordPress(
                    now, firstVolumeDownPressAt, volumeDownPressCount, volumeUpHeld
                )
                firstVolumeDownPressAt = sequence.firstPressAt
                volumeDownPressCount = sequence.pressCount
                if (sequence.shouldTrigger) {
                    triggerHardwareSos(now, "Five Volume Down presses detected. SOS triggered.")
                }
            }
            if (volumeUpHeld && volumeDownHeld && !volumeChordTriggered && volumeChordRunnable == null) {
                volumeDownPressCount = 0
                firstVolumeDownPressAt = 0L
                val task = Runnable {
                    if (volumeUpHeld && volumeDownHeld && !volumeChordTriggered && !isFinishing) {
                        volumeChordTriggered = true
                        triggerHardwareSos(android.os.SystemClock.elapsedRealtime(), "Volume Up + Down SOS trigger activated.")
                    }
                    volumeChordRunnable = null
                }
                volumeChordRunnable = task
                volumeChordHandler.postDelayed(task, 5_000L)
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) volumeUpHeld = false
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) volumeDownHeld = false
            if (!volumeUpHeld || !volumeDownHeld) {
                volumeChordRunnable?.let(volumeChordHandler::removeCallbacks)
                volumeChordRunnable = null
                volumeChordTriggered = false
            }
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun cancelVolumeChord() {
        volumeChordRunnable?.let(volumeChordHandler::removeCallbacks)
        volumeChordRunnable = null
        volumeUpHeld = false
        volumeDownHeld = false
        volumeChordTriggered = false
        volumeDownPressCount = 0
        firstVolumeDownPressAt = 0L
    }


    private var pendingHelp: (() -> Unit)? = null
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val smsGranted = grants[Manifest.permission.SEND_SMS] == true || ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val callGranted = grants[Manifest.permission.CALL_PHONE] == true || ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        permissionRevision++
        pendingHelp?.invoke()
        pendingHelp = null
        if (!smsGranted) Toast.makeText(this, "SMS permission denied.", Toast.LENGTH_LONG).show()
        if (!callGranted) Toast.makeText(this, "Call permission denied.", Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
        cancelVolumeChord()
        sensorManager?.unregisterListener(this)
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val magnitude = kotlin.math.sqrt(
            event.values[0] * event.values[0] +
            event.values[1] * event.values[1] +
            event.values[2] * event.values[2]
        )
        val now = android.os.SystemClock.elapsedRealtime()
        if (magnitude < 16.5f || now - lastShakePeak < 350L) return
        lastShakePeak = now
        while (shakeTimes.isNotEmpty() && now - shakeTimes.first() > 2500L) shakeTimes.removeFirst()
        shakeTimes.addLast(now)
        if (shakeTimes.size >= 3 && now - lastShakeTrigger > 15000L) {
            lastShakeTrigger = now
            shakeTimes.clear()
            runOnUiThread { triggerHardwareSos(now, "Shake SOS triggered. Sending emergency alert.") }
        }
    }

    private fun triggerHardwareSos(now: Long, message: String) {
        if (!EmergencyTriggerPolicy.shouldTrigger(now, lastHardwareSosTrigger, HARDWARE_SOS_COOLDOWN_MS)) return
        lastHardwareSosTrigger = now
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        runHelp(readContacts())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SafetyHistoryStore.refresh(this)
        PrivacyControls.removeRetiredFeatureData(this)
        GuardianShareRevocationScheduler.restorePending(this)
        setContent {
            SheSafeTheme {
                SafetyHome(::readContacts, ::writeContacts, ::runHelp, ::requestFeaturePermissions, ::requestBackgroundLocation, permissionRevision)
            }
        }
    }

    private fun requestFeaturePermissions() {
        val requested = mutableListOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.CAMERA
        )
        if (android.os.Build.VERSION.SDK_INT >= 33) requested += Manifest.permission.POST_NOTIFICATIONS
        val missing = requested.distinct().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) Toast.makeText(this, "All requested feature permissions are already granted.", Toast.LENGTH_LONG).show()
        else permissionLauncher.launch(missing.toTypedArray())
    }

    private fun requestBackgroundLocation() {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Grant foreground location first.", Toast.LENGTH_LONG).show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            Toast.makeText(this, "Choose Allow all the time on the next Android permission screen if available.", Toast.LENGTH_LONG).show()
            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName))
            startActivity(intent)
        } else {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
        }
    }

    private fun runHelp(contacts: List<EmergencyContact>) {
        // Every SOS path also sounds a local audible and vibration alarm.
        SosAlarmController.start(this)
        if (contacts.isEmpty()) { Toast.makeText(this, "Add an emergency contact first.", Toast.LENGTH_LONG).show(); return }
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastHelpRequest != 0L && !EmergencyTriggerPolicy.shouldTrigger(now, lastHelpRequest, HELP_DUPLICATE_COOLDOWN_MS)) {
            Toast.makeText(this, "A recent SOS request is already being processed. Please wait before triggering again.", Toast.LENGTH_LONG).show()
            return
        }
        lastHelpRequest = now
        val needed = EmergencyPermissionPolicy.missingCriticalPermissions(
            smsGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED,
            callGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED,
            smsPermission = Manifest.permission.SEND_SMS,
            callPermission = Manifest.permission.CALL_PHONE
        )
        // Location is requested alongside SOS permissions, but denying it never blocks the alert.
        val locationPermissionMissing =
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED
        val requestedPermissions = (needed.toList() +
            if (locationPermissionMissing) listOf(Manifest.permission.ACCESS_FINE_LOCATION) else emptyList()).distinct()
        if (requestedPermissions.isNotEmpty()) {
            pendingHelp = {
                val latestContacts = readContacts()
                if (latestContacts.isEmpty()) {
                    Toast.makeText(this, "No emergency contacts are currently saved; no alert was sent.", Toast.LENGTH_LONG).show()
                } else {
                    executeHelp(latestContacts)
                }
            }
            permissionLauncher.launch(requestedPermissions.toTypedArray())
        } else executeHelp(contacts)
    }

    private fun executeHelp(contacts: List<EmergencyContact>) {
        acquireFreshLocation { freshLocation ->
            executeHelpWithLocation(contacts, freshLocation)
        }
    }

    /** Request a bounded foreground fix; SMS/call proceeds with cached or unavailable location on timeout. */
    private fun acquireFreshLocation(onComplete: (Location?) -> Unit) {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            onComplete(null)
            return
        }
        val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = if (fine) listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            else listOf(LocationManager.NETWORK_PROVIDER)
        val handler = Handler(Looper.getMainLooper())
        val listeners = mutableListOf<LocationListener>()
        var best: Location? = null
        var completed = false
        lateinit var timeout: Runnable
        fun finish(location: Location?) {
            if (completed) return
            completed = true
            handler.removeCallbacks(timeout)
            listeners.forEach { listener ->
                try { manager.removeUpdates(listener) } catch (_: Exception) { }
            }
            onComplete(location)
        }
        timeout = Runnable { finish(best) }
        val now = System.currentTimeMillis()
        providers.forEach { provider ->
            try {
                if (!manager.isProviderEnabled(provider)) return@forEach
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (completed) return
                        val valid = FreshLocationPolicy.assessment(
                            location.latitude, location.longitude, location.time, System.currentTimeMillis(),
                            location.hasAccuracy(), if (location.hasAccuracy()) location.accuracy else Float.NaN
                        ) ?: return
                        val current = best
                        if (current == null ||
                            (location.hasAccuracy() && (!current.hasAccuracy() || location.accuracy < current.accuracy)) ||
                            (location.time > current.time && (!current.hasAccuracy() || !location.hasAccuracy() || location.accuracy <= current.accuracy))) {
                            best = location
                        }
                        if (location.hasAccuracy() && location.accuracy <= 30f) finish(best)
                    }
                    override fun onProviderEnabled(provider: String) = Unit
                    override fun onProviderDisabled(provider: String) = Unit
                    @Deprecated("Deprecated by Android")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
                }
                listeners += listener
                manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
            } catch (_: SecurityException) {
                // Permission can be revoked while a request is being started.
            } catch (_: Exception) {
                // Continue with another provider or the cached fallback.
            }
        }
        if (listeners.isEmpty()) {
            finish(null)
        } else {
            handler.postDelayed(timeout, 5_000L)
        }
    }

    private fun executeHelpWithLocation(contacts: List<EmergencyContact>, freshLocation: Location?) {
        val eventId = UUID.randomUUID().toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault()).format(Date())
        val locationLine = lastKnownLocationText(freshLocation)
        val medicalLine = if (MedicalIdStore.includeInSos(this)) {
            val profile = MedicalIdStore.load(this)
            listOf(
                "MEDICAL ID",
                profile.bloodGroup.takeIf { it.isNotBlank() }?.let { "Blood group: $it" },
                profile.allergies.takeIf { it.isNotBlank() }?.let { "Allergies: $it" },
                profile.conditions.takeIf { it.isNotBlank() }?.let { "Conditions: $it" },
                profile.medications.takeIf { it.isNotBlank() }?.let { "Medications: $it" },
                profile.emergencyNote.takeIf { it.isNotBlank() }?.let { "Medical note: $it" }
            ).filterNotNull().joinToString("\n")
        } else ""
        val locationAndMedical = listOf(locationLine, medicalLine).filter { it.isNotBlank() }.joinToString("\n\n")
        val primaryMessage = getString(R.string.sos_sms_body, eventId, time, locationAndMedical)
        val secondaryTag = AppLocaleManager.secondaryLanguage(this)
        val secondaryMessage = if (secondaryTag.isNotBlank() &&
            secondaryTag != AppLocaleManager.selectedLanguage(this) &&
            secondaryTag != Locale.getDefault().toLanguageTag()) {
            AppLocaleManager.contextForLanguage(this, secondaryTag)
                .getString(R.string.sos_sms_body, eventId, time, locationAndMedical)
        } else ""
        val message = if (secondaryMessage.isNotBlank()) "$primaryMessage\n\n$secondaryMessage" else primaryMessage
        val smsAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val callAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val results = mutableListOf<String>()
        val recipientStates = contacts.map { c -> JSONObject().put("name", c.name).put("phone", c.phone).put("retryCount", 0).put("sentStatus", if (smsAllowed) "Pending" else "Not attempted").put("deliveryStatus", "Awaiting carrier report") }
        saveEmergencyEvent(eventId, time, contacts, message, "SMS queued for submission; carrier callbacks pending.", recipientStates)
        if (smsAllowed) contacts.forEach { c ->
            try {
                @Suppress("DEPRECATION")
                val manager = getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
                val parts = manager.divideMessage(message)
                if (parts.isEmpty() || parts.size > 255) {
                    markInitialSmsFailure(eventId, c.phone)
                    updateRecipientStatus(eventId, c.phone, "sentStatus", "Failed: message exceeds the supported multipart segment limit")
                    results += "SMS not submitted to " + c.name + "; message exceeds the supported segment limit."
                    return@forEach
                }
                val sentIntents = ArrayList<PendingIntent>()
                val deliveryIntents = ArrayList<PendingIntent>()
                repeat(parts.size) { part ->
                    val base = eventId.hashCode() * 31 + c.phone.hashCode() * 7 + part * 2
                    val sent = Intent(this, SmsStatusReceiver::class.java).apply {
                        action = ACTION_SMS_SENT
                        data = Uri.parse(SmsIdentityPolicy.callbackData(eventId, c.phone, part, 0, "sent"))
                        putExtra("event_id", eventId); putExtra("phone", c.phone); putExtra("name", c.name); putExtra("part_index", part); putExtra("part_count", parts.size); putExtra("retry_attempt", 0)
                    }
                    val delivered = Intent(this, SmsStatusReceiver::class.java).apply {
                        action = ACTION_SMS_DELIVERED
                        data = Uri.parse(SmsIdentityPolicy.callbackData(eventId, c.phone, part, 0, "delivered"))
                        putExtra("event_id", eventId); putExtra("phone", c.phone); putExtra("name", c.name); putExtra("part_index", part); putExtra("part_count", parts.size); putExtra("retry_attempt", 0)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    sentIntents += PendingIntent.getBroadcast(this, base, sent, flags)
                    deliveryIntents += PendingIntent.getBroadcast(this, base + 1, delivered, flags)                }
                manager.sendMultipartTextMessage(c.phone, null, parts, sentIntents, deliveryIntents)
                results += "SMS submitted to " + c.name + "; waiting for carrier status."
            } catch (e: Exception) {
                markInitialSmsFailure(eventId, c.phone)
                try { SmsRetryWorker.enqueue(this, eventId, c.phone, 0) } catch (_: Exception) {
                    updateRecipientStatus(eventId, c.phone, "sentStatus", "Failed: retry scheduler unavailable")
                }
                results += "SMS submission failed for " + c.name + "; bounded retry queued if Android permits."
            }
        } else {
            results += "Direct SMS permission unavailable; opening the messaging app for user-confirmed sending."
            val opened = openSmsComposer(contacts, message)
            if (opened) {
                contacts.forEach { updateRecipientStatus(eventId, it.phone, "sentStatus", "Composer opened; awaiting user to tap Send") }
                results += "SMS composer opened for saved emergency contacts. The user must review and tap Send; no message was sent automatically."
            } else {
                contacts.forEach { updateRecipientStatus(eventId, it.phone, "sentStatus", "Not sent: SMS permission unavailable and no messaging app found") }
                results += "No compatible messaging app found; no SMS was sent."
            }
        }
        val primary = contacts.firstOrNull { it.primary }
        if (primary != null && callAllowed) {
            try { startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(primary.phone)))); results += "Call initiated to primary contact " + primary.name + "." }
            catch (e: Exception) { results += "Primary call failed: " + (e.message ?: "unknown error") }
        } else if (primary != null) results += "Call permission unavailable; no call placed."
        val summary = results.joinToString("\n")
        SafetyResultStore.lastResult = summary
        updateEmergencyEventResult(eventId, summary)
        SafetyHistoryStore.refresh(this)
        offerSosLiveLocationShare()
        Toast.makeText(this, "Emergency actions attempted. SMS status will update when the carrier responds.", Toast.LENGTH_LONG).show()
    }

    /** Ask separately after SOS actions; the emergency call/SMS path is never delayed by remote-share consent. */
    private fun offerSosLiveLocationShare() {
        val prefs = SecureStorage.preferences(this)
        if (!prefs.getBoolean("sos_live_location_prompt_enabled", false)) return
        if (isFinishing || isDestroyed) return
        if (prefs.getBoolean("remote_location_sharing_active", false) &&
            !prefs.getString("remote_location_session_id", null).isNullOrBlank()) {
            Toast.makeText(this, "An existing guardian location session is already active. SOS actions were attempted; no second share was started.", Toast.LENGTH_LONG).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Share live location with trusted contacts?")
            .setMessage("SOS has already been triggered. If you agree, SheSafe will create a temporary private guardian link and upload the latest location while the visible location service runs. You choose whether to send the link by SMS. Sharing expires automatically and can be stopped in Profile & settings.")
            .setNegativeButton("Not now", null)
            .setPositiveButton("Start live sharing") { _, _ ->
                val hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (!hasLocation) {
                    Toast.makeText(this, "Grant location permission before starting live sharing.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                FirebaseLocationSharing.createSession(this, "SOS", 60) { result ->
                    result.onSuccess { session ->
                        prefs.edit().putString("remote_location_session_id", session.sessionId)
                            .putString("remote_location_share_url", session.shareUrl)
                            .putString("remote_location_purpose", "SOS")
                            .putBoolean("remote_location_sharing_active", true).commit()
                        runCatching { LocationSharingService.start(this, session.sessionId, "SOS") }
                            .onSuccess {
                                val currentContacts = readContacts()
                                val message = "Temporary SheSafe SOS live location link (expires automatically): " + session.shareUrl
                                if (currentContacts.isNotEmpty() && openSmsComposer(currentContacts, message)) {
                                    Toast.makeText(this, "Guardian link SMS composer opened. Review recipients and tap Send.", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(this, "Live sharing started. Open Profile & settings to review or share the guardian link.", Toast.LENGTH_LONG).show()
                                }
                            }
                            .onFailure {
                                FirebaseLocationSharing.stopSession(session.sessionId)
                                prefs.edit().remove("remote_location_session_id").remove("remote_location_share_url")
                                    .remove("remote_location_purpose").putBoolean("remote_location_sharing_active", false).commit()
                                Toast.makeText(this, "Could not start live location service; guardian link revoked.", Toast.LENGTH_LONG).show()
                            }
                    }.onFailure {
                        Toast.makeText(this, "Live location sharing unavailable: " + (it.message ?: "Firebase not configured"), Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    /**
     * Opens the user's messaging app as a permission-safe fallback. ACTION_SENDTO with
     * an smsto: URI does not require SEND_SMS; the user must review and press Send.
     */
    private fun openSmsComposer(contacts: List<EmergencyContact>, message: String): Boolean {
        val recipients = contacts.map { it.phone }.distinct()
        if (recipients.isEmpty()) return false
        val uri = Uri.parse("smsto:" + recipients.joinToString(";") { Uri.encode(it) })
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", message)
        }
        return try {
            if (intent.resolveActivity(packageManager) == null) false
            else {
                startActivity(intent)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun saveEmergencyEvent(eventId: String, time: String, contacts: List<EmergencyContact>, message: String, result: String, recipients: List<JSONObject>) {
        val prefs = SecureStorage.preferences(this)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val event = JSONObject().put("eventId", eventId).put("time", time).put("message", message).put("contactCount", contacts.size)
            .put("contacts", JSONArray().also { array -> contacts.forEach { array.put(it.phone) } })
            .put("recipients", JSONArray().also { array -> recipients.forEach { array.put(it) } })
            .put("result", result)
        history.put(event)
        val retentionLimit = HistoryRetentionPolicy.normalize(prefs.getInt("history_retention_limit", 100))
        while (history.length() > retentionLimit) history.remove(0)
        prefs.edit().putString("event_history", history.toString()).commit()
    }

    private fun markInitialSmsFailure(eventId: String, phone: String) {
        val prefs = SecureStorage.preferences(this)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        for (i in 0 until history.length()) {
            val event = history.optJSONObject(i) ?: continue
            if (event.optString("eventId") != eventId) continue
            val parts = try {
                @Suppress("DEPRECATION")
                (getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()).divideMessage(event.optString("message"))
            } catch (_: Exception) { emptyList<String>() }
            val recipients = event.optJSONArray("recipients") ?: JSONArray()
            for (j in 0 until recipients.length()) {
                val recipient = recipients.optJSONObject(j) ?: continue
                if (recipient.optString("phone") == phone) {
                    recipient.put("sentParts", JSONArray().also { a -> parts.indices.forEach { _ -> a.put("FAILED") } })
                    recipient.put("sentStatus", "Failed: initial submission rejected; retry queued")
                    break
                }
            }
            event.put("recipients", recipients)
            break
        }
        prefs.edit().putString("event_history", history.toString()).commit()
    }

    private fun updateRecipientStatus(eventId: String, phone: String, field: String, status: String) {
        val prefs = SecureStorage.preferences(this)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        for (i in 0 until history.length()) {
            val event = history.optJSONObject(i) ?: continue
            if (event.optString("eventId") != eventId) continue
            val recipients = event.optJSONArray("recipients") ?: JSONArray()
            for (j in 0 until recipients.length()) {
                val recipient = recipients.optJSONObject(j) ?: continue
                if (recipient.optString("phone") == phone) {
                    recipient.put(field, status)
                    break
                }
            }
            event.put("recipients", recipients)
            break
        }
        prefs.edit().putString("event_history", history.toString()).commit()
    }

    private fun updateEmergencyEventResult(eventId: String, result: String) {
        val prefs = SecureStorage.preferences(this)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        for (i in 0 until history.length()) {
            val event = history.optJSONObject(i) ?: continue
            if (event.optString("eventId") == eventId) { event.put("result", result); break }
        }
        prefs.edit().putString("event_history", history.toString()).commit()
    }

    private fun lastKnownLocationText(freshLocation: Location? = null): String {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return "Location unavailable: permission not granted."
        if (freshLocation != null) {
            val freshLabel = FreshLocationPolicy.assessment(
                freshLocation.latitude, freshLocation.longitude, freshLocation.time, System.currentTimeMillis(),
                freshLocation.hasAccuracy(), if (freshLocation.hasAccuracy()) freshLocation.accuracy else Float.NaN
            )
            if (freshLabel != null) {
                val accuracy = if (freshLocation.hasAccuracy()) "Accuracy: approximately ${freshLocation.accuracy.toInt()} m" else "Accuracy: unknown"
                return "${freshLabel} (recorded ${Date(freshLocation.time)})\n${accuracy}\nhttps://maps.google.com/?q=${freshLocation.latitude},${freshLocation.longitude}"
            }
        }
        return try {
            val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val candidates = mutableListOf<Location>()
            val providers = if (fine) listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER) else listOf(LocationManager.NETWORK_PROVIDER)
            providers.forEach { provider ->
                try { manager.getLastKnownLocation(provider)?.let { candidates.add(it) } } catch (_: SecurityException) { }
            }
            val best = candidates.maxByOrNull { it.time }
                ?: return "Location unavailable: no cached device location."
            val now = System.currentTimeMillis()
            val hasAccuracy = best.hasAccuracy()
            val label = CachedLocationPolicy.assessment(
                latitude = best.latitude,
                longitude = best.longitude,
                timestampMillis = best.time,
                nowMillis = now,
                hasAccuracy = hasAccuracy,
                accuracyMeters = if (hasAccuracy) best.accuracy else Float.NaN
            ) ?: return "Location unavailable: cached coordinates or timestamp are invalid."
            val ageMinutes = CachedLocationPolicy.ageMinutes(best.time, now)
            val accuracy = if (hasAccuracy) "Accuracy: approximately ${best.accuracy.toInt()} m" else "Accuracy: unknown"
            "$label (recorded ${Date(best.time)}; age ${ageMinutes} min)\n$accuracy\nhttps://maps.google.com/?q=${best.latitude},${best.longitude}"
        } catch (_: SecurityException) {
            "Location unavailable: permission denied."
        } catch (_: Exception) {
            "Location unavailable on this device."
        }
    }

    private fun readContacts(): List<EmergencyContact> {
        val raw = SecureStorage.preferences(this).getString("contacts", "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            val stored = (0 until minOf(array.length(), EmergencyContactPolicy.MAX_STORED_CANDIDATES)).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                EmergencyContact(
                    item.optString("id"),
                    item.optString("name"),
                    item.optString("phone"),
                    item.optBoolean("primary", false)
                )
            }
            val safe = EmergencyContactPolicy.normalizeStoredContacts(stored)
            if (safe != stored) writeContacts(safe)
            safe
        } catch (_: Exception) { emptyList() }
    }

    private fun writeContacts(contacts: List<EmergencyContact>) {
        val safe = EmergencyContactPolicy.normalizeStoredContacts(contacts)
        val array = JSONArray()
        safe.forEach { contact ->
            array.put(
                JSONObject().put("id", contact.id).put("name", contact.name)
                    .put("phone", contact.phone).put("primary", contact.primary)
            )
        }
        SecureStorage.preferences(this).edit().putString("contacts", array.toString()).apply()
    }
}

internal const val ACTION_SMS_SENT = "com.shesafe.app.SMS_SENT"
private const val ACTION_SMS_DELIVERED = "com.shesafe.app.SMS_DELIVERED"

class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val eventId = intent.getStringExtra("event_id") ?: return
        val phone = intent.getStringExtra("phone") ?: return
        val isDelivery = intent.action == ACTION_SMS_DELIVERED
        if (!isDelivery && intent.action != ACTION_SMS_SENT) return
        val partIndex = intent.getIntExtra("part_index", -1)
        val partCount = intent.getIntExtra("part_count", 0)
        val callbackAttempt = intent.getIntExtra("retry_attempt", -1)
        if (!SmsRetryPolicy.isValidCallback(partIndex, partCount, callbackAttempt)) return
        val partKey = if (isDelivery) "deliveryParts" else "sentParts"
        val success = resultCode == android.app.Activity.RESULT_OK
        val prefs = SecureStorage.preferences(context)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        var shouldRetry = false
        var retryNumber = callbackAttempt
        for (i in 0 until history.length()) {
            val event = history.optJSONObject(i) ?: continue
            if (event.optString("eventId") != eventId) continue
            val recipients = event.optJSONArray("recipients") ?: JSONArray()
            for (j in 0 until recipients.length()) {
                val recipient = recipients.optJSONObject(j) ?: continue
                if (recipient.optString("phone") != phone) continue
                val currentAttempt = recipient.optInt("retryCount", 0)
                val expectedPartCount = recipient.optInt("partCount", 0).takeIf { it > 0 }
                    ?: try {
                        @Suppress("DEPRECATION")
                        SmsManager.getDefault().divideMessage(event.optString("message")).size
                    } catch (_: Exception) { 0 }
                if (!SmsRetryPolicy.isValidCallback(
                        partIndex, partCount, callbackAttempt, currentAttempt, expectedPartCount
                    )) break
                val partStatuses = recipient.optJSONArray(partKey) ?: JSONArray()
                val attemptKey = if (isDelivery) "deliveryPartAttempts" else "sentPartAttempts"
                val partAttempts = recipient.optJSONArray(attemptKey) ?: JSONArray()
                while (partStatuses.length() < partCount) partStatuses.put("Pending")
                while (partAttempts.length() < partCount) partAttempts.put(-1)
                val previousStatus = partStatuses.optString(partIndex, "Pending")
                val previousAttempt = partAttempts.optInt(partIndex, -1)
                if (!SmsRetryPolicy.shouldApplyCallback(previousStatus, previousAttempt, callbackAttempt)) break
                partStatuses.put(partIndex, if (success) "OK" else "FAILED")
                partAttempts.put(partIndex, callbackAttempt)
                recipient.put(partKey, partStatuses)
                recipient.put(attemptKey, partAttempts)
                val values = (0 until partCount).map { partStatuses.optString(it, "Pending") }
                val aggregate = SmsStatusPolicy.aggregate(values, isDelivery)
                recipient.put(if (isDelivery) "deliveryStatus" else "sentStatus", aggregate)
                if (!isDelivery && !success && currentAttempt < SmsRetryWorker.MAX_RETRIES) {
                    shouldRetry = true
                    retryNumber = currentAttempt
                }
                break
            }
            event.put("recipients", recipients)
            break
        }
        prefs.edit().putString("event_history", history.toString()).commit()
        if (shouldRetry) {
            try { SmsRetryWorker.enqueue(context, eventId, phone, retryNumber) }
            catch (_: Exception) {
                updateSmsRecipient(context, eventId, phone, "sentStatus", "Failed: retry scheduler unavailable")
            }
        }
        SafetyHistoryStore.refresh(context)
    }
}

private fun updateSmsRecipient(context: Context, eventId: String, phone: String, field: String, value: String) {
    val prefs = SecureStorage.preferences(context)
    val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
    for (i in 0 until history.length()) {
        val event = history.optJSONObject(i) ?: continue
        if (event.optString("eventId") != eventId) continue
        val recipients = event.optJSONArray("recipients") ?: JSONArray()
        for (j in 0 until recipients.length()) {
            val recipient = recipients.optJSONObject(j) ?: continue
            if (recipient.optString("phone") == phone) { recipient.put(field, value); break }
        }
        event.put("recipients", recipients)
        break
    }
    prefs.edit().putString("event_history", history.toString()).commit()
}

private object SafetyHistoryStore {
    var events by mutableStateOf<List<EmergencyEvent>>(emptyList())
    fun refresh(context: Context) {
        val prefs = SecureStorage.preferences(context)
        val raw = prefs.getString("event_history", "[]") ?: "[]"
        events = try {
            val array = JSONArray(raw)
            val retentionLimit = HistoryRetentionPolicy.normalize(prefs.getInt("history_retention_limit", 100))
            var trimmed = false
            while (array.length() > retentionLimit) { array.remove(0); trimmed = true }
            if (trimmed) prefs.edit().putString("event_history", array.toString()).commit()
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val recipients = item.optJSONArray("recipients")
                EmergencyEvent(item.optString("eventId", "Unknown event"), item.optString("time", "Unknown time"), item.optString("result", "No result recorded"), item.optInt("contactCount", 0),
                    (0 until (recipients?.length() ?: 0)).map { j -> recipients?.optJSONObject(j)?.let { it.optString("name") + ": SMS " + it.optString("sentStatus", "Pending") + "; delivery " + it.optString("deliveryStatus", "Awaiting report") } ?: "Recipient status unavailable" })
            }.reversed()
        } catch (_: Exception) { emptyList() }
    }
}

private object SafetyResultStore { var lastResult by mutableStateOf("No emergency action has been run in this session.") }

@Composable
private fun SheSafeTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) {
        darkColorScheme(
            primary = Color(0xFFFF8FB7),
            secondary = Color(0xFFC3B2FF),
            background = Color(0xFF15121C),
            surface = Color(0xFF211D2A),
            onSurface = Color(0xFFF5F0F8),
            onBackground = Color(0xFFF5F0F8)
        )
    } else {
        lightColorScheme(
            primary = ShePink,
            secondary = SheViolet,
            background = SheCanvas,
            surface = Color.White,
            onSurface = SheInk,
            onBackground = SheInk,
            outline = SheBorder
        )
    }
    val premiumTypography = Typography(
        displayLarge = TextStyle(fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.1).sp),
        headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.7).sp),
        headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.45).sp),
        headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold),
        titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    )
    MaterialTheme(colorScheme = colors, typography = premiumTypography, content = content)
}

@Composable
private fun SafetyHome(load: () -> List<EmergencyContact>, save: (List<EmergencyContact>) -> Unit, onHelp: (List<EmergencyContact>) -> Unit, onRequestPermissions: () -> Unit, onRequestBackgroundLocation: () -> Unit, permissionRevision: Int) {
    var contacts by remember { mutableStateOf(load()) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var contactError by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf(SafetyResultStore.lastResult) }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var countdownSeconds by remember { mutableIntStateOf(runCatching { SosCountdownPolicy.normalize(SecureStorage.preferences(appContext).getInt("sos_countdown_seconds", 0)) }.getOrDefault(SosCountdownPolicy.INVALID_VALUE_FALLBACK_SECONDS)) }
    var lowBatteryAlertsEnabled by remember { mutableStateOf(runCatching { SecureStorage.preferences(appContext).getBoolean("low_battery_alerts_enabled", false) }.getOrDefault(false)) }
    var historyRetentionLimit by remember { mutableIntStateOf(runCatching { HistoryRetentionPolicy.normalize(SecureStorage.preferences(appContext).getInt("history_retention_limit", 100)) }.getOrDefault(100)) }
    var countdownInput by remember { mutableStateOf(countdownSeconds.toString()) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var countdownActive by remember { mutableStateOf(false) }
    var clearPersonalDataConfirm by remember { mutableStateOf(false) }
    var privacyMessage by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val history = SafetyHistoryStore.events
    fun persist(list: List<EmergencyContact>) { contacts = list; save(list) }

    val dark = isSystemInDarkTheme()
    val pageBg = if (dark) Color(0xFF15121C) else SheCanvas
    val ink = if (dark) Color(0xFFF5F0F8) else SheInk
    val muted = if (dark) Color(0xFFB8B0C3) else SheMuted
    val pink = ShePink
    val cardSurface = if (dark) Color(0xFF211D2A) else Color.White
    val cardBorder = if (dark) Color(0xFF393242) else SheBorder
    val cardShape = RoundedCornerShape(26.dp)

    Scaffold(
        containerColor = pageBg,
        bottomBar = {
            NavigationBar(
                containerColor = cardSurface,
                tonalElevation = 0.dp,
                windowInsets = NavigationBarDefaults.windowInsets
            ) {
                listOf(
                    Triple(0, stringResource(R.string.nav_home), Icons.Outlined.Home),
                    Triple(2, stringResource(R.string.nav_sos), Icons.Outlined.FavoriteBorder),
                    Triple(3, stringResource(R.string.nav_history), Icons.Outlined.History),
                    Triple(4, stringResource(R.string.nav_profile), Icons.Outlined.PersonOutline)
                ).forEach { (tab, label, image) ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = { Icon(image, contentDescription = null, modifier = Modifier.size(22.dp)) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = pink,
                            selectedTextColor = pink,
                            unselectedIconColor = Color(0xFF9B95A4),
                            unselectedTextColor = Color(0xFF8D8796),
                            indicatorColor = Color(0xFFFFE7EF)
                        )
                    )
                }
            }
        }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 22.dp)
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(17.dp),
                        color = Color(0xFF2A1B35),
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Shield, contentDescription = null, tint = Color(0xFFFFB3CE), modifier = Modifier.size(27.dp))
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("SheSafe", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = ink, letterSpacing = (-0.7).sp)
                        Text("PERSONAL SAFETY, REIMAGINED", fontSize = 9.sp, letterSpacing = 1.35.sp, color = muted, fontWeight = FontWeight.SemiBold)
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = cardSurface,
                        border = BorderStroke(1.dp, cardBorder)
                    ) {
                        Row(Modifier.padding(horizontal = 11.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(7.dp).background(Color(0xFF26A269), CircleShape))
                            Text("ON DEVICE", fontSize = 9.sp, color = ink, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                        }
                    }
                }
            }

            if (selectedTab == 0 || selectedTab == 2) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(30.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A1B35)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                    ) {
                        Box(
                            Modifier.fillMaxWidth().background(
                                Brush.linearGradient(listOf(Color(0xFF25172F), Color(0xFF49233F), Color(0xFF72294D)))
                            )
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("EMERGENCY ASSISTANCE", color = Color(0xFFFFD4E3), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.45.sp, modifier = Modifier.weight(1f))
                                    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.12f)) {
                                        Text("USER CONTROLLED", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                                    }
                                }
                                Text(
                                    if (selectedTab == 2) "Emergency help.\nOne decisive action." else "Your safety.\nOne tap away.",
                                    color = Color.White,
                                    style = MaterialTheme.typography.headlineMedium,
                                    lineHeight = 31.sp
                                )
                                Text(
                                    "Alert your trusted contacts and call your primary contact.",
                                    color = Color.White.copy(alpha = 0.78f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(17.dp)
                                ) {
                                    Button(
                                        onClick = { confirm = true },
                                        modifier = Modifier.size(112.dp).semantics {
                                            contentDescription = "Open emergency SOS confirmation. If confirmed, SheSafe attempts SMS to all saved contacts and calls the primary contact."
                                        },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFB31552)),
                                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 7.dp)
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Icon(Icons.Outlined.Phone, contentDescription = null, modifier = Modifier.size(27.dp))
                                            Text("SOS", fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.4.sp)
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                        Text("CONFIRM BEFORE SEND", color = Color(0xFFFFD4E3), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                                        Text("SMS to all saved contacts. A call to your primary contact.", color = Color.White, style = MaterialTheme.typography.bodySmall)
                                        Text("Manual SOS requires confirmation. Shake and volume-key triggers depend on foreground and device support.", color = Color.White.copy(alpha = 0.68f), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = cardSurface), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Safety services", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                                Text("DEVICE STATUS", fontSize = 9.sp, color = muted, fontWeight = FontWeight.Bold)
                            }
                            SafetyReadinessCard(SafetyReadiness.inspect(appContext, contacts.size, EmergencyContactPolicy.hasExactlyOnePrimary(contacts.size, contacts.count { it.primary })))
                        }
                    }
                }
                item {
                    Text("Your safety tools", modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeatureTile("♥", "Medical ID", "Health details", Modifier.weight(1f)) { selectedTab = 6 }
                            FeatureTile("♧", "Trusted Contacts", contacts.size.toString() + " saved", Modifier.weight(1f)) { selectedTab = 9 }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeatureTile("✦", "Safety Tools", "Alarm & torch", Modifier.weight(1f)) { selectedTab = 7 }
                            FeatureTile("⚙", "Permissions", "Device access", Modifier.weight(1f)) { selectedTab = 4 }
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = cardSurface), border = BorderStroke(1.dp, if (dark) Color(0xFF315C45) else Color(0xFFDDEFE4)), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("✓", color = Color(0xFF16833C), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("Readiness check", fontWeight = FontWeight.Bold, color = Color(0xFF176B35))
                                Text("Review permissions and emergency contacts before you need them.", color = Color(0xFF477454), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { selectedTab = 4 }) { Text("Review") }
                        }
                    }
                }
                 item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = cardSurface), border = BorderStroke(1.dp, cardBorder), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Trusted contacts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                                    Text(contacts.size.toString() + " of 5 saved", color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { selectedTab = 9 }) { Text("Manage") }
                            }
                            if (contacts.isEmpty()) Text("Add someone you trust so they can receive an emergency alert.", color = muted, style = MaterialTheme.typography.bodySmall)
                            else contacts.forEach { c -> Text((if (c.primary) "★  " else "•  ") + c.name + "  ·  " + c.phone, color = ink) }
                        }
                    }
                }
            }

            if (selectedTab == 9) {
                item { PageHeading("Trusted contacts", "Add up to five people. Choose exactly one primary contact for the emergency call.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = cardSurface), border = BorderStroke(1.dp, cardBorder), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            contacts.forEach { c ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(c.name, fontWeight = FontWeight.Bold, color = ink)
                                        Text(c.phone, style = MaterialTheme.typography.bodySmall, color = muted)
                                        if (c.primary) Text("PRIMARY CONTACT", color = pink, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (!c.primary) TextButton(onClick = { persist(contacts.map { it.copy(primary = it.id == c.id) }) }) { Text("Make primary") }
                                    TextButton(onClick = {
                                        val left = contacts.filterNot { it.id == c.id }
                                        persist(if (left.isNotEmpty() && left.none { it.primary }) left.mapIndexed { i, v -> v.copy(primary = i == 0) } else left)
                                    }) { Text("Remove") }
                                }
                                HorizontalDivider(color = Color(0xFFF4DCE6))
                            }
                            if (contacts.size < 5) {
                                OutlinedTextField(name, { name = it.take(60); contactError = null }, label = { Text("Contact name (max 60 characters)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(phone, { phone = it.take(24); contactError = null }, label = { Text("Phone with country code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        val validation = EmergencyContactPolicy.validate(name, phone, contacts.map { it.phone })
                                        if (validation.error != null) {
                                            contactError = validation.error
                                        } else {
                                            persist(contacts + EmergencyContact(UUID.randomUUID().toString(), validation.name, validation.phone, contacts.isEmpty()))
                                            name = ""; phone = ""; contactError = null
                                        }
                                    },
                                    enabled = EmergencyContactPolicy.validate(name, phone, contacts.map { it.phone }).error == null,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = pink)
                                ) { Text("＋  Add trusted contact") }
                                contactError?.let { Text(it, color = Color(0xFFD34A62), style = MaterialTheme.typography.bodySmall) }
                            } else Text("You have reached the five-contact limit.", color = muted)
                        }
                    }
                }
                item { Text("Emergency SMS is sent to all saved contacts. The phone call is placed only to the primary contact.", color = muted, style = MaterialTheme.typography.bodySmall) }
            }

            if (selectedTab == 3) {
                item { PageHeading("Emergency history", "Review previous SOS events and carrier status reports.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = cardSurface), border = BorderStroke(1.dp, cardBorder), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(history.size.toString() + " recorded events", color = muted)
                            if (history.isEmpty()) Text("No emergency events recorded yet.", color = muted)
                            history.forEach { event ->
                                HorizontalDivider(color = Color(0xFFF4DCE6))
                                Text(event.time, fontWeight = FontWeight.Bold, color = ink)
                                Text("Event ID: " + event.id, style = MaterialTheme.typography.labelSmall, color = muted)
                                Text("Contacts: " + event.contactCount)
                                Text(event.result, style = MaterialTheme.typography.bodySmall)
                                event.recipients.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                                GuardianAcknowledgementCard(event.id)
                            }
                            Text("Carrier delivery reports do not confirm that a person read the message.", style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                }
            }

            if (selectedTab == 6) {
                item { PageHeading("Emergency Medical ID", "Keep essential medical information available on this device.") }
                item { MedicalIdCard() }
                item { Text("Medical ID is stored locally and is not automatically included in emergency SMS messages.", color = muted, style = MaterialTheme.typography.bodySmall) }
            }

            if (selectedTab == 7) {
                item { PageHeading("Safety Tools", "Use attention and exit tools when appropriate. Test these in a safe setting.") }
                item { SafetyToolsCard() }
            }

            if (selectedTab == 4) {
                item { PageHeading("Profile & settings", "Manage device permissions, medical details and safety tools.") }
                item { AppLanguageSettingsCard() }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = cardSurface), border = BorderStroke(1.dp, cardBorder), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Permission center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                            Text("Android controls these permissions. SheSafe cannot grant them automatically.", style = MaterialTheme.typography.bodySmall, color = muted)
                            val permissionChecks = listOf("SMS" to Manifest.permission.SEND_SMS, "Phone calls" to Manifest.permission.CALL_PHONE, "Precise location" to Manifest.permission.ACCESS_FINE_LOCATION, "Camera" to Manifest.permission.CAMERA) +
                                (if (android.os.Build.VERSION.SDK_INT >= 33) listOf("Notifications" to Manifest.permission.POST_NOTIFICATIONS) else emptyList())
                            permissionChecks.forEach { (label, permission) ->
                                val granted = ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, color = ink)
                                    Text(if (granted) "Granted" else "Not granted", color = if (granted) Color(0xFF16833C) else Color(0xFFD34A62), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = pink)) { Text("Request feature permissions") }
                            OutlinedButton(onClick = onRequestBackgroundLocation, modifier = Modifier.fillMaxWidth()) { Text("Set up background location") }
                        }
                    }
                }
                item { EvidenceCaptureCard() }
                item { SosLiveLocationConsentCard() }
                item { LiveLocationSessionCard(contacts) }
                item {
                    Text("Personal safety", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { selectedTab = 9 }, modifier = Modifier.fillMaxWidth()) { Text("Manage trusted contacts") }
                        OutlinedButton(onClick = { selectedTab = 6 }, modifier = Modifier.fillMaxWidth()) { Text("Open Medical ID") }
                        OutlinedButton(onClick = { selectedTab = 7 }, modifier = Modifier.fillMaxWidth()) { Text("Open Safety Tools") }
                        HorizontalDivider()
                        Text("Low-battery warning", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                        Text("Show a local notification when Android reports a low battery. This never sends an SOS or contacts anyone.", style = MaterialTheme.typography.bodySmall, color = muted)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Enable low-battery alerts", color = ink)
                            Switch(
                                modifier = Modifier.semantics {
                                    contentDescription = "Enable low-battery alerts"
                                    stateDescription = if (lowBatteryAlertsEnabled) "On" else "Off"
                                },
                                checked = lowBatteryAlertsEnabled,
                                onCheckedChange = { enabled ->
                                    val saved = runCatching { SecureStorage.preferences(appContext).edit().putBoolean("low_battery_alerts_enabled", enabled).commit() }.getOrDefault(false)
                                    if (saved) {
                                        lowBatteryAlertsEnabled = enabled
                                        if (!enabled) runCatching { androidx.core.app.NotificationManagerCompat.from(appContext).cancel(4301) }
                                        privacyMessage = if (enabled) "Low-battery alerts enabled." else "Low-battery alerts disabled."
                                    } else privacyMessage = "Could not save low-battery alert setting."
                                }
                            )
                        }
                        HorizontalDivider()
                        Text("SOS countdown", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                        Text("Add a short cancellation window before a manual SOS sends messages or places the primary-contact call. Hardware triggers remain immediate.", style = MaterialTheme.typography.bodySmall, color = muted)
                        OutlinedTextField(
                            value = countdownInput,
                            onValueChange = { countdownInput = it.filter(Char::isDigit).take(2) },
                            label = { Text("Countdown seconds (0–30)") },
                            supportingText = { Text("0 sends immediately; choose 5–30 seconds for a cancellation window.") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                val seconds = countdownInput.toIntOrNull()
                                if (seconds != null && SosCountdownPolicy.isValid(seconds)) {
                                    val saved = runCatching { SecureStorage.preferences(appContext).edit().putInt("sos_countdown_seconds", seconds).commit() }.getOrDefault(false)
                                    if (saved) {
                                        countdownSeconds = seconds
                                        privacyMessage = "SOS countdown saved."
                                    } else privacyMessage = "Could not save SOS countdown."
                                } else privacyMessage = "Enter a value from 0 to 30 seconds."
                            },
                            enabled = countdownInput.toIntOrNull()?.let { it in 0..30 } == true,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Save SOS countdown") }
                        Text("Emergency history retention", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                        Text("Choose the maximum number of recent SOS events kept on this device. Older entries are deleted when the limit is reduced.", style = MaterialTheme.typography.bodySmall, color = muted)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(10, 25, 50, 100).forEach { limit ->
                                FilterChip(
                                    selected = historyRetentionLimit == limit,
                                    onClick = {
                                        val saved = runCatching { SecureStorage.preferences(appContext).edit().putInt("history_retention_limit", limit).commit() }.getOrDefault(false)
                                        if (saved) {
                                            historyRetentionLimit = limit
                                            SafetyHistoryStore.refresh(appContext)
                                            privacyMessage = "Emergency history retention set to $limit events."
                                        } else privacyMessage = "Could not save history retention setting."
                                    },
                                    label = { Text(limit.toString()) }
                                )
                            }
                        }
                        Text("Current limit: $historyRetentionLimit events. This setting affects only local history; it does not change SMS delivery or live-location sharing.", color = muted, style = MaterialTheme.typography.bodySmall)
                        Text("Privacy and data controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                        Text("Delete locally stored emergency contacts, medical details and event history. This cannot be undone.", style = MaterialTheme.typography.bodySmall, color = muted)
                        OutlinedButton(onClick = { clearPersonalDataConfirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete all local safety data") }
                        privacyMessage?.let { Text(it, color = muted, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    Text("Privacy: emergency contacts, medical details and event history are stored locally using encrypted app storage. Audio evidence capture requires an explicit user action and microphone permission.", color = muted, style = MaterialTheme.typography.bodySmall)
                }
            } else { Unit }
            item { Text("SheSafe 2.0  •  Your safety comes first", color = muted, style = MaterialTheme.typography.labelSmall) }
        }
    }

    if (clearPersonalDataConfirm) AlertDialog(
        onDismissRequest = { clearPersonalDataConfirm = false },
        title = { Text("Delete all local safety data?") },
        text = { Text("This permanently deletes saved emergency contacts, Medical ID, emergency history and locally stored evidence on this device. This does not contact anyone.") },
        confirmButton = {            TextButton(onClick = {
                clearPersonalDataConfirm = false
                if (PrivacyControls.clearAllPersonalData(appContext)) {                    persist(emptyList())
                    SafetyHistoryStore.refresh(appContext)
                    privacyMessage = "Local safety data deleted from this device."
                    result = "Local safety data deleted."
                } else {                    privacyMessage = "Could not confirm deletion. Please try again."
                }
            }) { Text("Delete data") }
        },
        dismissButton = { TextButton(onClick = { clearPersonalDataConfirm = false }) { Text("Cancel") } }
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Send emergency alert?") },
        text = { Text("This attempts carrier SMS to every saved contact and calls your primary contact. Use test numbers only until fully tested.") },
        confirmButton = { TextButton(onClick = {
            confirm = false
            if (SosCountdownPolicy.sendsImmediately(countdownSeconds)) {
                onHelp(contacts)
                result = SafetyResultStore.lastResult
                SafetyHistoryStore.refresh(appContext)
            } else {
                countdownRemaining = countdownSeconds
                countdownActive = true
            }
        }) { Text(if (countdownSeconds == 0) "Send now" else "Start countdown") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
    if (countdownActive) AlertDialog(
        onDismissRequest = { countdownActive = false; countdownRemaining = 0 },
        title = { Text("SOS starts in $countdownRemaining seconds", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        text = { Text("Cancel now if this was accidental. No SMS or call has been started yet.") },
        confirmButton = { TextButton(onClick = { countdownActive = false; countdownRemaining = 0; result = "SOS cancelled before sending. No alert was sent." }) { Text("Cancel SOS") } },
        dismissButton = {}
    )
    LaunchedEffect(countdownActive) {
        if (countdownActive) {
            while (countdownRemaining > 0) {
                kotlinx.coroutines.delay(1000)
                countdownRemaining -= 1
            }
            if (countdownActive) {
                countdownActive = false
                onHelp(contacts)
                result = SafetyResultStore.lastResult
                SafetyHistoryStore.refresh(appContext)
            }
        }
    }
    LaunchedEffect(SafetyResultStore.lastResult, permissionRevision) { result = SafetyResultStore.lastResult }
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("SHESAFE 2.0  /  SAFETY CENTER", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, letterSpacing = 1.25.sp)
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FeatureTile(icon: String, title: String, subtitle: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Card(
        modifier = modifier.heightIn(min = 126.dp).semantics(mergeDescendants = true) {
            contentDescription = "$title. $subtitle"
        },
        shape = RoundedCornerShape(23.dp),
        colors = CardDefaults.cardColors(containerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        onClick = onClick,
        enabled = enabled,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(15.dp), color = Color(0xFFFFEDF3), modifier = Modifier.size(43.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(icon, fontSize = 22.sp, color = ShePink, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = Color(0xFFAAA3B1), modifier = Modifier.size(19.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SosLiveLocationConsentCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("sos_live_location_prompt_enabled", false)) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("SOS live-location consent", style = MaterialTheme.typography.titleLarge)
            Text("When enabled, SheSafe asks after an SOS has already been triggered whether you want to start a temporary live-location share. It never starts remote sharing without your confirmation, and the guardian SMS is always reviewed and sent by you.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Offer live sharing after SOS")
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        val saved = prefs.edit().putBoolean("sos_live_location_prompt_enabled", it).commit()
                        if (saved) enabled = it
                    }
                )
            }
        }
    }
}

@Composable
private fun MedicalIdCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var blood by remember { mutableStateOf("") }
    var allergies by remember { mutableStateOf("") }
    var conditions by remember { mutableStateOf("") }
    var medications by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var includeInSos by remember { mutableStateOf(MedicalIdStore.includeInSos(context)) }
    LaunchedEffect(Unit) {
        val profile = MedicalIdStore.load(context)
        blood = profile.bloodGroup
        allergies = profile.allergies
        conditions = profile.conditions
        medications = profile.medications
        note = profile.emergencyNote
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Emergency Medical ID", style = MaterialTheme.typography.titleLarge)
            Text("Optional health information stored locally on this device.", style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Include Medical ID in SOS SMS")
                    Text("Off by default. When enabled, these details are shared with every saved emergency contact.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = includeInSos, onCheckedChange = {
                    includeInSos = it
                    MedicalIdStore.setIncludeInSos(context, it)
                })
            }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide medical details" else "Edit medical details") }
            if (expanded) {
                OutlinedTextField(blood, { blood = it }, label = { Text("Blood group") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(allergies, { allergies = it }, label = { Text("Allergies") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(conditions, { conditions = it }, label = { Text("Medical conditions") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(medications, { medications = it }, label = { Text("Current medications") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text("Emergency medical note") }, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    MedicalIdStore.save(context, MedicalProfile(blood, allergies, conditions, medications, note))
                    saved = true
                }, modifier = Modifier.fillMaxWidth()) { Text("Save Medical ID") }
                if (saved) Text("Saved on this device.", color = MaterialTheme.colorScheme.primary)
            } else {
                val profile = MedicalIdStore.load(context)
                Text("Blood group: " + profile.bloodGroup.ifBlank { "Not provided" })
                Text("Allergies: " + profile.allergies.ifBlank { "Not provided" })
                Text("Conditions: " + profile.conditions.ifBlank { "Not provided" })
            }
        }
    }
}
