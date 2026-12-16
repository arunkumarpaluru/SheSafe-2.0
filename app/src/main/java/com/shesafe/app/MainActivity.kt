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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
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

private val ShePink = Color(0xFFFF4D78)
private val SheViolet = Color(0xFF9B5DE5)
private val SheBackground = Color(0xFF100B20)
private val SheSurface = Color(0xFF261B3B)
private val SheSurfaceVariant = Color(0xFF34264D)
private val SheOnSurface = Color(0xFFF8F1FF)
private val SheMuted = Color(0xFFC6B6D8)
data class EmergencyContact(val id: String, val name: String, val phone: String, val primary: Boolean)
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
                val now = System.currentTimeMillis()
                if (firstVolumeDownPressAt == 0L || now - firstVolumeDownPressAt > 4_000L) {
                    firstVolumeDownPressAt = now
                    volumeDownPressCount = 1
                } else {
                    volumeDownPressCount++
                }
                if (volumeDownPressCount >= 5 && !volumeUpHeld) {
                    volumeDownPressCount = 0
                    firstVolumeDownPressAt = 0L
                    triggerHardwareSos(now, "Five Volume Down presses detected. SOS triggered.")
                }
            }
            if (volumeUpHeld && volumeDownHeld && !volumeChordTriggered && volumeChordRunnable == null) {
                val task = Runnable {
                    if (volumeUpHeld && volumeDownHeld && !volumeChordTriggered && !isFinishing) {
                        volumeChordTriggered = true
                        triggerHardwareSos(System.currentTimeMillis(), "Volume Up + Down SOS trigger activated.")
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
        val now = System.currentTimeMillis()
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
        setContent {
            SheSafeTheme {
                SafetyHome(::readContacts, ::writeContacts, ::runHelp, ::readHistory, ::requestFeaturePermissions, ::requestBackgroundLocation, permissionRevision)
            }
        }
    }

    private fun requestFeaturePermissions() {
        val requested = mutableListOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_FINE_LOCATION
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

    private fun medicalIdSmsText(targetContext: Context): String {
        if (!MedicalIdStore.includeInSos(targetContext)) return ""
        val profile = MedicalIdStore.load(targetContext)
        return listOf(
            targetContext.getString(R.string.medical_sms_title),
            profile.bloodGroup.takeIf { it.isNotBlank() }?.let { targetContext.getString(R.string.medical_sms_blood_group, it) },
            profile.allergies.takeIf { it.isNotBlank() }?.let { targetContext.getString(R.string.medical_sms_allergies, it) },
            profile.conditions.takeIf { it.isNotBlank() }?.let { targetContext.getString(R.string.medical_sms_conditions, it) },
            profile.medications.takeIf { it.isNotBlank() }?.let { targetContext.getString(R.string.medical_sms_medications, it) },
            profile.emergencyNote.takeIf { it.isNotBlank() }?.let { targetContext.getString(R.string.medical_sms_note, it) }
        ).filterNotNull().joinToString("\n")
    }

    private fun executeHelpWithLocation(contacts: List<EmergencyContact>, freshLocation: Location?) {
        val eventId = UUID.randomUUID().toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault()).format(Date())
        val locationLine = lastKnownLocationText(freshLocation)
        val locationAndMedical = listOf(locationLine, medicalIdSmsText(this))
            .filter { it.isNotBlank() }.joinToString("\n\n")
        val primaryMessage = getString(R.string.sos_sms_body, eventId, time, locationAndMedical)
        val secondaryTag = AppLocaleManager.secondaryLanguage(this)
        val secondaryMessage = if (secondaryTag.isNotBlank() &&
            secondaryTag != AppLocaleManager.selectedLanguage(this) &&
            secondaryTag != Locale.getDefault().toLanguageTag()) {
            val secondaryContext = AppLocaleManager.contextForLanguage(this, secondaryTag)
            val secondaryLocationAndMedical = listOf(locationLine, medicalIdSmsText(secondaryContext))
                .filter { it.isNotBlank() }.joinToString("\n\n")
            secondaryContext.getString(R.string.sos_sms_body, eventId, time, secondaryLocationAndMedical)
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
                val sentIntents = ArrayList<PendingIntent>()
                val deliveryIntents = ArrayList<PendingIntent>()
                repeat(parts.size) { part ->
                    val base = eventId.hashCode() * 31 + c.phone.hashCode() * 7 + part * 2
                    val sent = Intent(this, SmsStatusReceiver::class.java).apply {
                        action = ACTION_SMS_SENT
                        data = Uri.parse("shesafe://sms-callback/${Uri.encode(eventId)}/${c.phone.hashCode()}/$part/0/sent")
                        putExtra("event_id", eventId); putExtra("phone", c.phone); putExtra("name", c.name); putExtra("part_index", part); putExtra("part_count", parts.size); putExtra("retry_attempt", 0)
                    }
                    val delivered = Intent(this, SmsStatusReceiver::class.java).apply {
                        action = ACTION_SMS_DELIVERED
                        data = Uri.parse("shesafe://sms-callback/${Uri.encode(eventId)}/${c.phone.hashCode()}/$part/0/delivered")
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
                val hasLocation = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||                    ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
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

    private fun readHistory(): List<EmergencyEvent> {
        val raw = SecureStorage.preferences(this).getString("event_history", "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                EmergencyEvent(item.optString("eventId", "Unknown event"), item.optString("time", "Unknown time"), item.optString("result", "No result recorded"), item.optInt("contactCount", 0), (0 until (item.optJSONArray("recipients")?.length() ?: 0)).map { j -> item.optJSONArray("recipients")!!.optJSONObject(j)?.let { it.optString("name") + ": SMS " + it.optString("sentStatus", "Pending") + "; delivery " + it.optString("deliveryStatus", "Awaiting report") } ?: "Recipient status unavailable" })
            }.reversed()
        } catch (_: Exception) { emptyList() }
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
            val a = JSONArray(raw)
            (0 until a.length()).map { i -> a.getJSONObject(i).let { EmergencyContact(it.getString("id"), it.getString("name"), it.getString("phone"), it.optBoolean("primary")) } }
        } catch (_: Exception) { emptyList() }
    }

    private fun writeContacts(contacts: List<EmergencyContact>) {
        val a = JSONArray()
        contacts.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone).put("primary", it.primary)) }
        SecureStorage.preferences(this).edit().putString("contacts", a.toString()).apply()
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
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ShePink,
            onPrimary = Color.White,
            secondary = SheViolet,
            background = SheBackground,
            onBackground = SheOnSurface,
            surface = SheSurface,
            onSurface = SheOnSurface,
            surfaceVariant = SheSurfaceVariant,
            onSurfaceVariant = SheMuted,
            error = Color(0xFFFF6B75)
        ),
        content = content
    )
}

@Composable
private fun SafetyHome(load: () -> List<EmergencyContact>, save: (List<EmergencyContact>) -> Unit, onHelp: (List<EmergencyContact>) -> Unit, loadHistory: () -> List<EmergencyEvent>, onRequestPermissions: () -> Unit, onRequestBackgroundLocation: () -> Unit, permissionRevision: Int) {
    var contacts by remember { mutableStateOf(load()) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var contactError by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf(SafetyResultStore.lastResult) }
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var countdownSeconds by remember { mutableIntStateOf(runCatching { SecureStorage.preferences(appContext).getInt("sos_countdown_seconds", 0) }.getOrDefault(0)) }
    var lowBatteryAlertsEnabled by remember { mutableStateOf(runCatching { SecureStorage.preferences(appContext).getBoolean("low_battery_alerts_enabled", false) }.getOrDefault(false)) }
    var historyRetentionLimit by remember { mutableIntStateOf(runCatching { HistoryRetentionPolicy.normalize(SecureStorage.preferences(appContext).getInt("history_retention_limit", 100)) }.getOrDefault(100)) }
    var countdownInput by remember { mutableStateOf(countdownSeconds.toString()) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var countdownActive by remember { mutableStateOf(false) }
    var clearPersonalDataConfirm by remember { mutableStateOf(false) }
    var privacyMessage by remember { mutableStateOf<String?>(null) }
    var contactsExpanded by remember { mutableStateOf(true) }
    var historyExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val history = SafetyHistoryStore.events
    fun persist(list: List<EmergencyContact>) { contacts = list; save(list) }

    val pageBg = SheBackground
    val ink = SheOnSurface
    val muted = SheMuted
    val pink = ShePink
    val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)

    Scaffold(
        containerColor = pageBg,
        bottomBar = {
            NavigationBar(containerColor = SheSurface, tonalElevation = 10.dp) {
                listOf("Home", "Journey", "Tools", "History", "Profile").forEachIndexed { index, label ->
                    val icon = when (index) {
                        0 -> "⌂"
                        1 -> "⌖"
                        2 -> "✦"                        3 -> "◷"
                        else -> "♙"
                    }
                    NavigationBarItem(
                        selected = selectedTab == if (index == 2) 7 else index,
                        onClick = { selectedTab = if (index == 2) 7 else index },
                        icon = {
                            Text(
                                icon,
                                
                                fontSize = if (index == 2) 22.sp else 20.sp,                                fontWeight = FontWeight.Bold
                            )                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },                        colors = NavigationBarItemDefaults.colors(selectedIconColor = pink, selectedTextColor = pink, indicatorColor = SheSurfaceVariant)
                    )                }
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = Color(0xFFFFD7E5), modifier = Modifier.size(46.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("🛡", fontSize = 25.sp) }
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("SheSafe 2.0", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = ink)
                        Text("Your personal safety companion", fontSize = 11.sp, letterSpacing = 0.2.sp, color = muted)
                    }
                    Surface(shape = CircleShape, color = Color.White) {
                        Text("♡", Modifier.padding(horizontal = 13.dp, vertical = 7.dp), color = pink, fontSize = 25.sp)
                    }
                }
            }

            if (selectedTab == 0 || selectedTab == 2) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurfaceVariant)) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 18.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(if (selectedTab == 2) stringResource(R.string.emergency_sos) else "Hello! You’re not alone.", color = ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                Button(
                                    onClick = { confirm = true },
                                    modifier = Modifier.size(if (selectedTab == 2) 176.dp else 154.dp).semantics { contentDescription = "Open emergency SOS confirmation. If confirmed, SheSafe attempts SMS to all saved contacts and calls the primary contact." },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = pink),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("☎", fontSize = 28.sp, color = Color.White)
                                        Text(stringResource(R.string.help_action), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                                        Text("SOS", fontSize = 16.sp, color = Color.White)
                                    }
                                }
                                Text(stringResource(R.string.home_sos_description), style = MaterialTheme.typography.bodySmall, color = muted)
                                Text(stringResource(R.string.home_shake_description), style = MaterialTheme.typography.labelSmall, color = muted)
                            }
                        }
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.home_safety_services), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                                Text(stringResource(R.string.home_device_status), fontSize = 9.sp, color = muted, fontWeight = FontWeight.Bold)
                            }
                            SafetyReadinessCard(SafetyReadiness.inspect(appContext, contacts.size, EmergencyContactPolicy.hasExactlyOnePrimary(contacts.size, contacts.count { it.primary })))
                        }
                    }
                }
                item {
                    Text(stringResource(R.string.home_safety_tools), modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeatureTile("⌖", "Safe Journey", "Check-in timer", Modifier.weight(1f)) { selectedTab = 1 }
                            FeatureTile("♥", "Medical ID", "Health details", Modifier.weight(1f)) { selectedTab = 6 }
                            FeatureTile("♧", "Trusted Contacts", contacts.size.toString() + " saved", Modifier.weight(1f)) { selectedTab = 9 }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeatureTile("✦", "Loud Alarm", "Deter & attract help", Modifier.weight(1f)) { selectedTab = 7 }
                            FeatureTile("▣", "Flashlight", "SOS torch control", Modifier.weight(1f)) { selectedTab = 7 }
                            FeatureTile("◉", "Safety Companion", "Guided voice check-in", Modifier.weight(1f)) { selectedTab = 5 }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeatureTile("●", "Record Evidence", "Audio / video capture", Modifier.weight(1f)) { selectedTab = 10 }
                            FeatureTile("⌖", "Live Location", "Share with guardians", Modifier.weight(1f)) { selectedTab = 11 }
                            FeatureTile("⚙", "Permissions", "Device access", Modifier.weight(1f)) { selectedTab = 4 }
                        }                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurface)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("✓", color = Color(0xFF52D6A1), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text(stringResource(R.string.home_readiness_check), fontWeight = FontWeight.Bold, color = SheOnSurface)
                                Text(stringResource(R.string.home_readiness_description), color = SheMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { selectedTab = 4 }) { Text(stringResource(R.string.review_action)) }
                        }
                    }
                }
                 item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurfaceVariant)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.trusted_contacts_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                                    Text(stringResource(R.string.contacts_saved_count, contacts.size), color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { selectedTab = 9 }) { Text(stringResource(R.string.manage_action)) }
                            }
                            if (contacts.isEmpty()) Text(stringResource(R.string.trusted_contacts_empty), color = muted, style = MaterialTheme.typography.bodySmall)
                            else contacts.forEach { c -> Text((if (c.primary) "★  " else "•  ") + c.name + "  ·  " + c.phone, color = ink) }
                        }
                    }
                }
            }

            if (selectedTab == 1) {
                item { PageHeading("Safe Journey", "Set an arrival check-in reminder.") }
                item { SafeJourneyCard() }
            }

            if (selectedTab == 9) {
                item { PageHeading("Trusted contacts", "Add up to five people. Choose exactly one primary contact for the emergency call.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurfaceVariant)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            contacts.forEach { c ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(c.name, fontWeight = FontWeight.Bold, color = ink)
                                        Text(c.phone, style = MaterialTheme.typography.bodySmall, color = muted)
                                        if (c.primary) Text(stringResource(R.string.primary_contact_label), color = pink, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (!c.primary) TextButton(onClick = { persist(contacts.map { it.copy(primary = it.id == c.id) }) }) { Text(stringResource(R.string.make_primary_action)) }
                                    TextButton(onClick = {
                                        val left = contacts.filterNot { it.id == c.id }
                                        persist(if (left.isNotEmpty() && left.none { it.primary }) left.mapIndexed { i, v -> v.copy(primary = i == 0) } else left)
                                    }) { Text(stringResource(R.string.remove_action)) }
                                }
                                HorizontalDivider(color = SheSurfaceVariant)
                            }
                            if (contacts.size < 5) {
                                OutlinedTextField(name, { name = it.take(60); contactError = null }, label = { Text(stringResource(R.string.contact_name_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(phone, { phone = it.take(24); contactError = null }, label = { Text(stringResource(R.string.contact_phone_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                                ) { Text(stringResource(R.string.add_trusted_contact_action)) }
                                contactError?.let { Text(it, color = Color(0xFFD34A62), style = MaterialTheme.typography.bodySmall) }
                            } else Text(stringResource(R.string.contact_limit_reached), color = muted)
                        }
                    }
                }
                item { Text(stringResource(R.string.sos_contact_delivery_note), color = muted, style = MaterialTheme.typography.bodySmall) }
            }

            if (selectedTab == 10) {
                item { PageHeading("Evidence Vault", "Capture and manage evidence on this device.") }
                item { EvidenceCaptureCard() }
            }

            if (selectedTab == 11) {
                item { PageHeading("Live Location Sharing", "Share a temporary location link with trusted contacts.") }
                item { SosLiveLocationConsentCard() }
                item { LiveLocationSessionCard(contacts) }
            }

            if (selectedTab == 3) {
                item { PageHeading("Emergency history", "Review previous SOS events and carrier status reports.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurfaceVariant)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(history.size.toString() + " recorded events", color = muted)
                            if (history.isEmpty()) Text("No emergency events recorded yet.", color = muted)
                            history.forEach { event ->
                                HorizontalDivider(color = SheSurface)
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

            if (selectedTab == 8) {
                item { PageHeading("Offline Emergency Guide", "Essential safety steps remain available without an internet connection.") }
                item { OfflineEmergencyGuideCard() }
            }

            if (selectedTab == 5) {
                item { PageHeading("Safety Companion", "Choose a guided check-in topic and hear a preset safety response. Use the SOS control separately if you need help.") }
                item { VoiceCompanionCard() }
            }

            if (selectedTab == 6) {
                item { PageHeading("Emergency Medical ID", "Keep essential medical information available on this device.") }
                item { MedicalIdCard() }
                item { Text(stringResource(R.string.medical_id_sms_disclaimer), color = muted, style = MaterialTheme.typography.bodySmall) }
            }

            if (selectedTab == 7) {
                item { PageHeading("Safety Tools", "Use attention and exit tools when appropriate. Test these in a safe setting.") }
                item { SafetyToolsCard() }
                item { OfflineRoadRoutingCard() }
            }

            if (selectedTab == 4) {
                item { PageHeading("Profile & settings", "Manage device permissions, medical details and safety tools.") }
                item { AppLanguageSettingsCard() }
                item { EncryptedBackupCard() }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = SheSurfaceVariant)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.permission_center_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                            Text(stringResource(R.string.permission_center_description), style = MaterialTheme.typography.bodySmall, color = muted)
                            val permissionChecks = listOf("SMS" to Manifest.permission.SEND_SMS, "Phone calls" to Manifest.permission.CALL_PHONE, "Precise location" to Manifest.permission.ACCESS_FINE_LOCATION, "Microphone" to Manifest.permission.RECORD_AUDIO) +
                                (if (android.os.Build.VERSION.SDK_INT >= 33) listOf("Notifications" to Manifest.permission.POST_NOTIFICATIONS) else emptyList())
                            permissionChecks.forEach { (label, permission) ->
                                val granted = ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(label, color = ink)
                                    Text(if (granted) "Granted" else "Not granted", color = if (granted) Color(0xFF16833C) else Color(0xFFD34A62), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = pink)) { Text(stringResource(R.string.permission_request)) }
                            OutlinedButton(onClick = onRequestBackgroundLocation, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.permission_background_location)) }
                        }
                    }
                }
                item { EvidenceCaptureCard() }
                item { SosLiveLocationConsentCard() }
                item { LiveLocationSessionCard(contacts) }
                item { OfflineEmergencyResourcesCard() }
                item {
                    Text("Personal safety", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { selectedTab = 2 }, modifier = Modifier.fillMaxWidth()) { Text("Manage trusted contacts") }
                        OutlinedButton(onClick = { selectedTab = 6 }, modifier = Modifier.fillMaxWidth()) { Text("Open Medical ID") }
                        OutlinedButton(onClick = { selectedTab = 7 }, modifier = Modifier.fillMaxWidth()) { Text("Open Safety Tools") }
                        OutlinedButton(onClick = { selectedTab = 5 }, modifier = Modifier.fillMaxWidth()) { Text("Open Safety Companion") }
                        OutlinedButton(onClick = { selectedTab = 8 }, modifier = Modifier.fillMaxWidth()) { Text("Open Offline Emergency Guide") }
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
                                if (seconds != null && seconds in 0..30) {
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
                        Text("Current limit: $historyRetentionLimit events. This setting affects only local history; it does not change SMS delivery or active Safe Journey reminders.", color = muted, style = MaterialTheme.typography.bodySmall)
                        Text("Privacy and data controls", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                        Text("Delete locally stored emergency contacts, medical details, event history and Safe Journey reminder data. This cannot be undone.", style = MaterialTheme.typography.bodySmall, color = muted)
                        OutlinedButton(onClick = { clearPersonalDataConfirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete all local safety data") }
                        privacyMessage?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = muted, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                item {
                    Text("Privacy: emergency contacts, medical details and event history are stored locally using encrypted app storage. The guided companion uses optional text-to-speech only; it does not access the microphone or listen for speech.", color = muted, style = MaterialTheme.typography.bodySmall)
                }
            } else { Unit }
            item { Text("SheSafe 2.0  •  Your safety comes first", color = muted, style = MaterialTheme.typography.labelSmall) }
        }
    }

    if (clearPersonalDataConfirm) AlertDialog(
        onDismissRequest = { clearPersonalDataConfirm = false },
        title = { Text("Delete all local safety data?") },
        text = { Text("This permanently deletes saved emergency contacts, Medical ID, emergency history and Safe Journey details on this device. Pending journey reminders will be cancelled. This does not contact anyone.") },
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
        title = { Text(stringResource(R.string.sos_confirm_title)) },
        text = { Text(stringResource(R.string.sos_confirm_body)) },
        confirmButton = { TextButton(onClick = {
            confirm = false
            if (countdownSeconds <= 0) {
                onHelp(contacts)
                result = SafetyResultStore.lastResult
                SafetyHistoryStore.refresh(appContext)
            } else {
                countdownRemaining = countdownSeconds
                countdownActive = true
            }
        }) { Text(if (countdownSeconds == 0) stringResource(R.string.send_now_action) else stringResource(R.string.start_countdown_action)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel_action)) } }
    )
    if (countdownActive) AlertDialog(
        onDismissRequest = { countdownActive = false; countdownRemaining = 0 },
        title = { Text(stringResource(R.string.sos_countdown_title, countdownRemaining), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        text = { Text(stringResource(R.string.sos_countdown_body)) },
        confirmButton = { TextButton(onClick = { countdownActive = false; countdownRemaining = 0; result = "SOS cancelled before sending. No alert was sent." }) { Text(stringResource(R.string.cancel_sos_action)) } },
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = SheOnSurface)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SheMuted)
    }
}

@Composable
private fun FeatureTile(icon: String, title: String, subtitle: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Card(
        modifier = modifier.heightIn(min = 112.dp).semantics(mergeDescendants = true) {
            contentDescription = "$title. $subtitle"
        },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (enabled) SheSurface else SheSurfaceVariant),
        onClick = onClick,
        enabled = enabled,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(icon, fontSize = 27.sp, color = ShePink, fontWeight = FontWeight.Bold)
            Text(title, fontWeight = FontWeight.Bold, color = SheOnSurface, style = MaterialTheme.typography.labelMedium)
            Text(subtitle, color = SheMuted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun OfflineEmergencyGuideCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var emergencyNumber by remember { mutableStateOf(prefs.getString("offline_emergency_number", "") ?: "") }
    var storedEmergencyNumber by remember { mutableStateOf(prefs.getString("offline_emergency_number", "") ?: "") }
    var saved by remember { mutableStateOf(false) }
    val numberDigits = emergencyNumber.filter(Char::isDigit)
    val validEmergencyNumber = emergencyNumber.trim().matches(Regex("^\\+?[0-9][0-9 -]{1,22}$")) && numberDigits.length in 3..15
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Your local emergency number", style = MaterialTheme.typography.titleLarge)
            Text("Save a number verified for your current area. SheSafe does not guess emergency numbers, and this guide does not place calls automatically.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = emergencyNumber,
                onValueChange = { emergencyNumber = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' }.take(24); saved = false },
                label = { Text("Verified local emergency number") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val normalized = (if (emergencyNumber.trim().startsWith("+")) "+" else "") + numberDigits
                    saved = prefs.edit().putString("offline_emergency_number", normalized).commit()
                    if (saved) storedEmergencyNumber = normalized
                },
                enabled = validEmergencyNumber,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save emergency number on this device") }
            if (saved) Text("Saved securely on this device.", color = MaterialTheme.colorScheme.primary)
            if (storedEmergencyNumber.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        saved = prefs.edit().remove("offline_emergency_number").commit()
                        if (saved) {
                            emergencyNumber = ""
                            storedEmergencyNumber = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Clear saved emergency number") }
            }
            OutlinedButton(
                onClick = {
                    val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(emergencyNumber.trim())))
                    try { context.startActivity(dialIntent) } catch (_: Exception) { saved = false }
                },
                enabled = validEmergencyNumber,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Open phone dialer") }
            HorizontalDivider()
            Text("If you feel unsafe", style = MaterialTheme.typography.titleMedium)
            Text("1. Move toward a populated, well-lit place or a staffed public location when it is safe to do so.")
            Text("2. Call your saved local emergency number or ask a nearby trusted person to call.")
            Text("3. Contact a trusted person and tell them your location, direction of travel and a clear landmark.")
            Text("4. Keep your phone available; reduce screen brightness and conserve battery if power is low.")
            Text("5. Avoid confronting a threatening person. Follow instructions from local emergency responders.")
            Text("6. If mobile data is unavailable, a normal carrier voice call or SMS may still work when cellular service and your plan allow it.")
            HorizontalDivider()
            Text("Limitations", style = MaterialTheme.typography.titleMedium)
            Text("This guide is stored in the app and works offline. Emergency-number accuracy, cellular coverage, SIM availability and device permissions are not guaranteed. Do not rely on the app as your only way to get help.", style = MaterialTheme.typography.bodySmall)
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
            Text(stringResource(R.string.sos_location_consent_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.sos_location_consent_body), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sos_location_consent_toggle))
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
private fun SafeJourneyCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var destination by remember { mutableStateOf(SafeJourneyStore.destination(context)) }
    var minutes by remember { mutableStateOf("30") }
    var active by remember { mutableStateOf(SafeJourneyStore.active(context)) }
    var notifyGuardian by remember { mutableStateOf(SafeJourneyStore.guardianPromptEnabled(context)) }
    var shareJourneyLocation by remember { mutableStateOf(false) }
    var creatingJourneyShare by remember { mutableStateOf(false) }
    var journeyMessage by remember { mutableStateOf<String?>(null) }
    var journeyShareUrl by remember { mutableStateOf(SecureStorage.preferences(context).getString("remote_location_share_url", null).takeIf { SecureStorage.preferences(context).getString("remote_location_purpose", null) == "JOURNEY" }) }
    val journeyLocationPermissionGranted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val reminderStatus = JourneyReminderStatusPolicy.assess(active, SafeJourneyStore.eta(context), System.currentTimeMillis())
    fun notificationsEnabledNow(): Boolean {
        val appEnabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        val permissionGranted = android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelImportance = if (android.os.Build.VERSION.SDK_INT >= 26) {
            manager.getNotificationChannel("safe_journey_checkin")?.importance
        } else null
        return JourneyNotificationPolicy.notificationsAvailable(appEnabled, permissionGranted, channelImportance)
    }
    val notificationsEnabled = notificationsEnabledNow()
    fun startJourneyWithRemoteSession(session: FirebaseLocationSharing.ShareSession?) {
        val value = minutes.toIntOrNull() ?: return
        if (session != null) {
            SecureStorage.preferences(context).edit()
                .putString("remote_location_session_id", session.sessionId)
                .putString("remote_location_share_url", session.shareUrl)
                .putString("remote_location_purpose", "JOURNEY")
                .putBoolean("remote_location_sharing_active", true)
                .commit()
            journeyShareUrl = session.shareUrl
            runCatching { LocationSharingService.start(context, session.sessionId, "JOURNEY") }
                .onFailure {                    FirebaseLocationSharing.stopSession(session.sessionId)
                    SecureStorage.preferences(context).edit().remove("remote_location_session_id")
                        .remove("remote_location_share_url").remove("remote_location_purpose")
                        .putBoolean("remote_location_sharing_active", false).commit()
                    journeyMessage = "Could not start location service; guardian link revoked."
                    return
                }
        }
        active = SafeJourneyStore.start(context, destination.ifBlank { "your destination" }, value, notifyGuardian)
        if (!active && session != null) {
            FirebaseLocationSharing.stopSession(session.sessionId)
            LocationSharingService.stop(context)
            SecureStorage.preferences(context).edit().remove("remote_location_session_id")
                .remove("remote_location_share_url").remove("remote_location_purpose")
                .putBoolean("remote_location_sharing_active", false).commit()
            journeyShareUrl = null
        }
        journeyMessage = JourneyNotificationPolicy.startMessage(active, notificationsEnabledNow()) +
            if (active && session != null) " Live location sharing is on until you check in, cancel, or the link expires." else ""
    }
    fun scheduleJourney() {
        val value = minutes.toIntOrNull()
        if (value == null || value !in 1..1440) {
            journeyMessage = "Enter a check-in time between 1 and 1440 minutes."
            return
        }
        if (shareJourneyLocation) {
            if (SecureStorage.preferences(context).getBoolean("remote_location_sharing_active", false) &&
                !SecureStorage.preferences(context).getString("remote_location_session_id", null).isNullOrBlank()) {
                journeyMessage = "Another guardian location session is already active. Stop it before starting Safe Journey sharing."
                return
            }
            if (!journeyLocationPermissionGranted) {
                journeyMessage = "Grant foreground location permission in Profile & settings before enabling live journey sharing."
                return
            }
            creatingJourneyShare = true
            FirebaseLocationSharing.createSession(
                context, "JOURNEY", (value + 15).coerceIn(5, 1440)
            ) { result ->
                creatingJourneyShare = false
                result.onSuccess { startJourneyWithRemoteSession(it) }
                    .onFailure { journeyMessage = "Could not create live journey share: " + (it.message ?: "Firebase unavailable") }
            }
        } else startJourneyWithRemoteSession(null)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        // A denied notification permission must not prevent saving an in-app journey reminder.
        scheduleJourney()
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.journey_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.journey_description), style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.journey_guardian_prompt))
                    Text(stringResource(R.string.journey_guardian_details), style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    modifier = Modifier.semantics {
                        contentDescription = "Offer guardian notification if check-in is missed"
                        stateDescription = if (notifyGuardian) "On" else "Off"
                    },
                    checked = notifyGuardian,
                    onCheckedChange = { notifyGuardian = it },
                    enabled = !active
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.journey_live_location))
                    Text(
                        if (!journeyLocationPermissionGranted) stringResource(R.string.journey_location_permission_required)
                        else stringResource(R.string.journey_location_details),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = shareJourneyLocation,
                    onCheckedChange = { shareJourneyLocation = it },
                    enabled = !active && !creatingJourneyShare && journeyLocationPermissionGranted
                )
            }
            if (creatingJourneyShare) Text(stringResource(R.string.journey_creating_link), style = MaterialTheme.typography.bodySmall)
            if (!notificationsEnabled) Text(stringResource(R.string.journey_notifications_disabled), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(destination, { destination = it }, label = { Text(stringResource(R.string.journey_destination)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text(stringResource(R.string.journey_checkin_minutes)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            journeyMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (active) {
                Text(stringResource(R.string.journey_active_for, SafeJourneyStore.destination(context)))
                if (!journeyShareUrl.isNullOrBlank() && SecureStorage.preferences(context).getString("remote_location_purpose", null) == "JOURNEY") {
                    Text(stringResource(R.string.journey_live_sharing_active), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "My temporary SheSafe Safe Journey location link: " + journeyShareUrl)
                        runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share guardian location link")) }
                            .onFailure { journeyMessage = "Could not open share options: " + (it.message ?: "unknown error") }
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.journey_share_link)) }
                }
                when (reminderStatus) {
                    JourneyReminderStatusPolicy.Status.SCHEDULED -> Text(stringResource(R.string.journey_scheduled_for, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(SafeJourneyStore.eta(context)))), style = MaterialTheme.typography.bodySmall)
                    JourneyReminderStatusPolicy.Status.DUE -> Text(stringResource(R.string.journey_checkin_due), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    JourneyReminderStatusPolicy.Status.INACTIVE -> Unit
                }
                Button(onClick = {
                    val cleared = SafeJourneyStore.checkIn(context)
                    if (cleared) { active = false; journeyShareUrl = null }
                    journeyMessage = if (cleared) context.getString(R.string.journey_checked_in) else context.getString(R.string.journey_checkin_failed)
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.journey_safe_checkin)) }
                OutlinedButton(onClick = {
                    val cleared = SafeJourneyStore.checkIn(context)
                    if (cleared) { active = false; journeyShareUrl = null }
                    journeyMessage = if (cleared) context.getString(R.string.journey_cancelled) else context.getString(R.string.journey_cancel_failed)
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.journey_cancel)) }
            } else {
                Button(
                    onClick = {
                        val value = minutes.toIntOrNull()
                        if (value != null && value in 1..1440) {
                            if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                scheduleJourney()
                            }
                        }
                    },
                    enabled = minutes.toIntOrNull()?.let { it in 1..1440 } == true,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.journey_start)) }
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
            Text(stringResource(R.string.medical_id_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.medical_id_description), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.medical_id_include_sos))
                    Text(stringResource(R.string.medical_id_include_warning), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = includeInSos, onCheckedChange = {
                    includeInSos = it
                    MedicalIdStore.setIncludeInSos(context, it)
                })
            }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) stringResource(R.string.medical_hide_details) else stringResource(R.string.medical_edit_details)) }
            if (expanded) {
                OutlinedTextField(blood, { blood = it }, label = { Text(stringResource(R.string.medical_blood_group)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(allergies, { allergies = it }, label = { Text(stringResource(R.string.medical_allergies)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(conditions, { conditions = it }, label = { Text(stringResource(R.string.medical_conditions)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(medications, { medications = it }, label = { Text(stringResource(R.string.medical_medications)) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.medical_note)) }, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    MedicalIdStore.save(context, MedicalProfile(blood, allergies, conditions, medications, note))
                    saved = true
                }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.medical_save)) }
                if (saved) Text(stringResource(R.string.medical_saved_local), color = MaterialTheme.colorScheme.primary)
            } else {
                val profile = MedicalIdStore.load(context)
                Text(stringResource(R.string.medical_blood_group_value, profile.bloodGroup.ifBlank { stringResource(R.string.not_provided) }))
                Text(stringResource(R.string.medical_allergies_value, profile.allergies.ifBlank { stringResource(R.string.not_provided) }))
                Text(stringResource(R.string.medical_conditions_value, profile.conditions.ifBlank { stringResource(R.string.not_provided) }))
            }
        }
    }
}