package com.shesafe.app

import android.Manifest
import android.content.Context
import android.content.BroadcastReceiver
import android.app.PendingIntent
import android.app.AlertDialog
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

private val ShePink = Color(0xFFE91E63)
private val SheViolet = Color(0xFF673AB7)
data class EmergencyContact(val id: String, val name: String, val phone: String, val primary: Boolean)
data class EmergencyEvent(val id: String, val time: String, val result: String, val contactCount: Int, val recipients: List<String>)

class MainActivity : ComponentActivity(), SensorEventListener {
    companion object {
        private const val HARDWARE_SOS_COOLDOWN_MS = 15000L
        private const val HELP_DUPLICATE_COOLDOWN_MS = 3000L
        private const val KEY_COMPLETED_PERMISSION_REQUESTS = "completed_permission_requests"
    }
    private var permissionRevision by androidx.compose.runtime.mutableIntStateOf(0)
    private var sensorManager: SensorManager? = null
    private var shakeTimes = ArrayDeque<Long>()
    private var lastShakePeak = 0L
    private var lastShakeTrigger = 0L
    private val volumeDownPresses = ArrayDeque<Long>()
    private var lastVolumeTrigger = 0L
    private var lastHardwareSosTrigger = 0L
    private var lastHelpRequest = 0L

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && event?.repeatCount == 0) {
            val now = android.os.SystemClock.elapsedRealtime()
            while (volumeDownPresses.isNotEmpty() && now - volumeDownPresses.first() > 4000L) {
                volumeDownPresses.removeFirst()
            }
            volumeDownPresses.addLast(now)
            if (volumeDownPresses.size >= 5) {
                val firstPress = volumeDownPresses.first()
                volumeDownPresses.clear()
                if (EmergencyTriggerPolicy.shouldTriggerGesture(
                        eventCount = 5,
                        firstEventMillis = firstPress,
                        nowMillis = now,
                        requiredEventCount = 5,
                        windowMillis = 4000L,
                        lastTriggerMillis = lastVolumeTrigger,
                        cooldownMillis = 20000L
                    )) {
                    lastVolumeTrigger = now
                    triggerHardwareSos(now, "Volume SOS trigger activated.")
                }
            }
            return super.onKeyDown(keyCode, event)
        }
        return super.onKeyDown(keyCode, event)
    }


    private var pendingHelp: (() -> Unit)? = null
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permissionRevision++
        // Clear the one-shot action before invoking it so exceptions cannot leave SOS locked.
        val helpAfterPermissionRequest = pendingHelp
        pendingHelp = null
        helpAfterPermissionRequest?.invoke()
        val deniedPermissions = grants.keys.filter { permission ->
            ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED
        }
        val permanentDenialLabels = mutableListOf<String>()
        deniedPermissions.forEach { deniedPermission ->
            val label = when (deniedPermission) {
                Manifest.permission.SEND_SMS -> "SMS"
                Manifest.permission.CALL_PHONE -> "Phone call"
                Manifest.permission.ACCESS_FINE_LOCATION -> "Precise location"
                Manifest.permission.CAMERA -> "Camera"
                Manifest.permission.ACTIVITY_RECOGNITION -> "Motion detection"
                Manifest.permission.POST_NOTIFICATIONS -> "Notifications"
                Manifest.permission.BLUETOOTH_SCAN -> "Bluetooth scan"
                Manifest.permission.BLUETOOTH_CONNECT -> "Bluetooth connect"
                else -> "Requested"
            }
            val wasRequestedBefore = permissionRequestPreferences()
                .getStringSet(KEY_COMPLETED_PERMISSION_REQUESTS, emptySet())
                ?.contains(deniedPermission) == true
            val permanentlyDenied = EmergencyPermissionPolicy.shouldOfferAppSettingsRecovery(
                permissionGranted = ContextCompat.checkSelfPermission(this, deniedPermission) == PackageManager.PERMISSION_GRANTED,
                wasRequestedBefore = wasRequestedBefore,
                shouldShowRationale = shouldShowRequestPermissionRationale(deniedPermission)
            )
            val recoveryMessage = if (
                deniedPermission == Manifest.permission.SEND_SMS ||
                deniedPermission == Manifest.permission.CALL_PHONE
            ) {
                EmergencyPermissionPolicy.permissionRecoveryMessage(label)
            } else {
                "$label permission was denied. You can review it later in Profile & settings > Permission center."
            }
            Toast.makeText(this, recoveryMessage, Toast.LENGTH_LONG).show()
            if (permanentlyDenied) permanentDenialLabels += label
        }
        recordCompletedPermissionRequests(grants.keys)
        if (permanentDenialLabels.isNotEmpty()) showPermissionSettingsRecovery(permanentDenialLabels.distinct())
    }

    override fun onResume() {
        super.onResume()
        // Permissions can change in Android Settings while this activity is paused.
        // Bump the snapshot so the permission center recomposes with current grants.
        permissionRevision++
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    override fun onPause() {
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
        if (shakeTimes.size >= 3) {
            val firstPeak = shakeTimes.first()
            shakeTimes.clear()
            if (EmergencyTriggerPolicy.shouldTriggerGesture(
                    eventCount = 3,
                    firstEventMillis = firstPeak,
                    nowMillis = now,
                    requiredEventCount = 3,
                    windowMillis = 2500L,
                    lastTriggerMillis = lastShakeTrigger,
                    cooldownMillis = 15000L
                )) {
                lastShakeTrigger = now
                runOnUiThread { triggerHardwareSos(now, "Shake SOS triggered. Sending emergency alert.") }
            }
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
                AppPinGate(
                    onDuressTriggered = { runHelp(readContacts()) },
                    onEmergency = { runHelp(readContacts()) }
                ) {
                    SafetyHome(::readContacts, ::writeContacts, ::runHelp, ::readHistory, ::requestSingleFeaturePermission, ::requestBackgroundLocation, permissionRevision)
                }
            }
        }
    }

    private fun permissionRequestPreferences() = getSharedPreferences("permission_request_history", MODE_PRIVATE)

    private fun recordCompletedPermissionRequests(permissions: Collection<String>) {
        val existing = permissionRequestPreferences()
            .getStringSet(KEY_COMPLETED_PERMISSION_REQUESTS, emptySet())
            .orEmpty()
            .toMutableSet()
        existing.addAll(permissions)
        permissionRequestPreferences().edit()
            .putStringSet(KEY_COMPLETED_PERMISSION_REQUESTS, existing)
            .apply()
    }

    private fun showPermissionSettingsRecovery(permissionLabels: List<String>) {
        val intent = Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:" + packageName)
        )
        AlertDialog.Builder(this)
            .setTitle("Permission needs attention")
            .setMessage(
                permissionLabels.joinToString(" and ") +
                    " permission is still denied. Android is not offering another permission prompt. Open app settings and enable it under Permissions."
            )
            .setNegativeButton("Not now", null)
            .setPositiveButton("Open app settings") { _, _ ->
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this, "Open Android Settings > Apps > SheSafe > Permissions.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun requestSingleFeaturePermission(permission: String) {
        val supported = when (permission) {
            Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.CAMERA,
            Manifest.permission.ACTIVITY_RECOGNITION -> true
            Manifest.permission.POST_NOTIFICATIONS -> android.os.Build.VERSION.SDK_INT >= 33
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT -> android.os.Build.VERSION.SDK_INT >= 31
            else -> false
        }
        if (!supported) {
            Toast.makeText(this, "This permission is not available on this Android version.", Toast.LENGTH_LONG).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Permission is already granted.", Toast.LENGTH_SHORT).show()
            return
        }
        permissionLauncher.launch(arrayOf(permission))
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
        if (contacts.isEmpty()) { Toast.makeText(this, "Add an emergency contact first.", Toast.LENGTH_LONG).show(); return }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!EmergencyTriggerPolicy.shouldStartHelpRequest(
                nowMillis = now,
                lastRequestMillis = lastHelpRequest,
                cooldownMillis = HELP_DUPLICATE_COOLDOWN_MS,
                permissionRequestPending = pendingHelp != null
            )) {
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
        if (needed.isNotEmpty()) {
            pendingHelp = {
                val latestContacts = readContacts()
                if (latestContacts.isEmpty()) {
                    Toast.makeText(this, "No emergency contacts are currently saved; no alert was sent.", Toast.LENGTH_LONG).show()
                } else {
                    executeHelp(latestContacts)
                }
            }
            permissionLauncher.launch(needed.toTypedArray())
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
        val message = "SHESAFE EMERGENCY ALERT\nEvent: " + eventId + "\nTime: " + time + "\n" + locationLine + "\nPlease contact me and arrange help."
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
            results += "SMS permission unavailable; no SMS attempted."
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
        Toast.makeText(this, "Emergency actions attempted. SMS status will update when the carrier responds.", Toast.LENGTH_LONG).show()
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
                return "${freshLabel} (recorded ${Date(freshLocation.time)})\\n${accuracy}\\nhttps://maps.google.com/?q=${freshLocation.latitude},${freshLocation.longitude}"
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
            "$label (recorded ${Date(best.time)}; age ${ageMinutes} min)\\n$accuracy\\nhttps://maps.google.com/?q=${best.latitude},${best.longitude}"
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
                if (SmsRetryPolicy.shouldRetryAfterCallback(
                        isDelivery = isDelivery,
                        success = success,
                        retryCount = currentAttempt,
                        maxRetries = SmsRetryWorker.MAX_RETRIES
                    )) {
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
    MaterialTheme(
        colorScheme = if (dark) darkColorScheme(primary = Color(0xFFFF80AB), secondary = Color(0xFFB39DDB), background = Color(0xFF1B1028))
        else lightColorScheme(primary = ShePink, secondary = SheViolet, background = Color(0xFFFFF7FB)),
        content = content
    )
}

@Composable
private fun SafetyHome(load: () -> List<EmergencyContact>, save: (List<EmergencyContact>) -> Unit, onHelp: (List<EmergencyContact>) -> Unit, loadHistory: () -> List<EmergencyEvent>, onRequestPermission: (String) -> Unit, onRequestBackgroundLocation: () -> Unit, permissionRevision: Int) {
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

    val pageBg = Color(0xFFFFF5F8)
    val ink = Color(0xFF351326)
    val muted = Color(0xFF684B5A)
    val pink = Color(0xFFE91E63)
    val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)

    Scaffold(
        containerColor = pageBg,
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 10.dp) {
                listOf("Home", "Journey", "SOS", "History", "Profile").forEachIndexed { index, label ->
                    val icon = when (index) {
                        0 -> "⌂"
                        1 -> "⌖"
                        2 -> "♥"                        3 -> "◷"
                        else -> "♙"
                    }
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            Text(
                                icon,
                                
                                fontSize = if (index == 2) 22.sp else 20.sp,                                fontWeight = FontWeight.Bold
                            )                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },                        colors = NavigationBarItemDefaults.colors(selectedIconColor = pink, selectedTextColor = pink, indicatorColor = Color(0xFFFFE0EB))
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
                        Text("YOUR PERSONAL SAFETY COMPANION", fontSize = 9.sp, letterSpacing = 1.1.sp, color = muted)
                    }
                    Surface(shape = CircleShape, color = Color.White) {
                        Text("♡", Modifier.padding(horizontal = 13.dp, vertical = 7.dp), color = pink, fontSize = 25.sp)
                    }
                }
            }

            if (selectedTab == 0 || selectedTab == 2) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE3ED))) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 18.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(if (selectedTab == 2) "Emergency SOS" else "Your safety comes first", color = ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Button(
                                    onClick = { confirm = true },
                                    modifier = Modifier.size(if (selectedTab == 2) 176.dp else 154.dp).semantics { contentDescription = "Open emergency SOS confirmation. If confirmed, SheSafe attempts SMS to all saved contacts and calls the primary contact." },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = pink),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("☎", fontSize = 28.sp, color = Color.White)
                                        Text("HELP", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                                        Text("SOS", fontSize = 16.sp, color = Color.White)
                                    }
                                }
                                Text("Sends an emergency SMS to your saved contacts and calls your primary contact.", style = MaterialTheme.typography.bodySmall, color = muted)
                                Text("Shake trigger works while the app is open.", style = MaterialTheme.typography.labelSmall, color = muted)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                        contentDescription = "Emergency action status"
                        stateDescription = result
                        liveRegion = LiveRegionMode.Polite
                    },
                    shape = cardShape,
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Emergency action status", color = ink, fontWeight = FontWeight.Bold)
                        Text(result, color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color.White)) {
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
                            FeatureTile("⌖", "Safe Journey", "Check-in timer", Modifier.weight(1f)) { selectedTab = 1 }
                            FeatureTile("♥", "Medical ID", "Health details", Modifier.weight(1f)) { selectedTab = 6 }
                            FeatureTile("♧", "Trusted Contacts", contacts.size.toString() + " saved", Modifier.weight(1f)) { selectedTab = 2 }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeatureTile("✦", "Safety Tools", "Alarm & torch", Modifier.weight(1f)) { selectedTab = 7 }
                            FeatureTile("◉", "Safety Companion", "Guided voice check-in", Modifier.weight(1f)) { selectedTab = 5 }
                            FeatureTile("⚙", "Permissions", "Device access", Modifier.weight(1f)) { selectedTab = 4 }
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color(0xFFF0FAF2))) {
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
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Trusted contacts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                                    Text(contacts.size.toString() + " of 5 saved", color = muted, style = MaterialTheme.typography.bodySmall)
                                }
                                TextButton(onClick = { selectedTab = 2 }) { Text("Manage") }
                            }
                            if (contacts.isEmpty()) Text("Add someone you trust so they can receive an emergency alert.", color = muted, style = MaterialTheme.typography.bodySmall)
                            else contacts.forEach { c -> Text((if (c.primary) "★  " else "•  ") + c.name + "  ·  " + c.phone, color = ink) }
                        }
                    }
                }
            }

            if (selectedTab == 1) {
                item { PageHeading("Safe Journey", "Set an arrival check-in reminder.") }
                item { SafeJourneyCard() }
            }

            if (selectedTab == 2) {
                item { PageHeading("Trusted contacts", "Add up to five people. Choose exactly one primary contact for the emergency call.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            contacts.forEach { c ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(
                                        Modifier.weight(1f).semantics(mergeDescendants = true) {
                                            contentDescription = "${c.name}, ${c.phone}"
                                            stateDescription = if (c.primary) "Primary contact" else "Not primary contact"
                                        }
                                    ) {
                                        Text(c.name, fontWeight = FontWeight.Bold, color = ink)
                                        Text(c.phone, style = MaterialTheme.typography.bodySmall, color = muted)
                                        if (c.primary) Text("PRIMARY CONTACT", color = pink, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (!c.primary) TextButton(
                                        onClick = { persist(contacts.map { it.copy(primary = it.id == c.id) }) },
                                        modifier = Modifier.semantics {
                                            contentDescription = "Make ${c.name} primary contact"
                                        }
                                    ) { Text("Make primary") }
                                    TextButton(
                                        onClick = {
                                            val left = contacts.filterNot { it.id == c.id }
                                            persist(if (left.isNotEmpty() && left.none { it.primary }) left.mapIndexed { i, v -> v.copy(primary = i == 0) } else left)
                                        },
                                        modifier = Modifier.semantics {
                                            contentDescription = "Remove ${c.name} from trusted contacts"
                                        }
                                    ) { Text("Remove") }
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
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color.White)) {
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
                item { Text("Medical ID is stored locally and is not automatically included in emergency SMS messages.", color = muted, style = MaterialTheme.typography.bodySmall) }
            }

            if (selectedTab == 7) {
                item { PageHeading("Safety Tools", "Use attention and exit tools when appropriate. Test these in a safe setting.") }
                item { SafetyToolsCard() }
            }

            if (selectedTab == 4) {
                item { PageHeading("Profile & settings", "Manage device permissions, medical details and safety tools.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Permission center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                            Text("Android controls these permissions. SheSafe cannot grant them automatically.", style = MaterialTheme.typography.bodySmall, color = muted)
                            val permissionChecks = listOf("SMS" to Manifest.permission.SEND_SMS, "Phone calls" to Manifest.permission.CALL_PHONE, "Precise location" to Manifest.permission.ACCESS_FINE_LOCATION, "Camera" to Manifest.permission.CAMERA, "Motion detection" to Manifest.permission.ACTIVITY_RECOGNITION) +
                                (if (android.os.Build.VERSION.SDK_INT >= 33) listOf("Notifications" to Manifest.permission.POST_NOTIFICATIONS) else emptyList()) +
                                (if (android.os.Build.VERSION.SDK_INT >= 31) listOf("Bluetooth scan" to Manifest.permission.BLUETOOTH_SCAN, "Bluetooth connect" to Manifest.permission.BLUETOOTH_CONNECT) else emptyList())
                            permissionChecks.forEach { (label, permission) ->
                                val granted = ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(
                                        Modifier.weight(1f).semantics(mergeDescendants = true) {
                                            contentDescription = "$label permission"
                                            stateDescription = if (granted) "Granted" else "Not granted"
                                        }
                                    ) {
                                        Text(label, color = ink)
                                        Text(if (granted) "Granted" else "Not granted", color = if (granted) Color(0xFF16833C) else Color(0xFFD34A62), style = MaterialTheme.typography.labelMedium)
                                    }
                                    if (!granted) {
                                        TextButton(
                                            onClick = { onRequestPermission(permission) },
                                            modifier = Modifier.semantics {
                                                contentDescription = "Request $label permission"
                                            }
                                        ) { Text("Request") }
                                    }
                                }
                            }
                            Text("Permissions are requested individually, when you choose them. SOS requests SMS and calling permissions only when you confirm an SOS.", color = muted, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onRequestBackgroundLocation, modifier = Modifier.fillMaxWidth()) { Text("Set up background location") }
                        }
                    }
                }
                item { EmergencyPinSettingsCard() }
                item { EvidenceCaptureCard() }
                item { WearableBleSetupCard() }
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
                        privacyMessage?.let { Text(it, color = muted, style = MaterialTheme.typography.bodySmall) }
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
        title = { Text("Send emergency alert?") },
        text = { Text("This attempts carrier SMS to every saved contact and calls your primary contact. Use test numbers only until fully tested.") },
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
        }) { Text(if (countdownSeconds == 0) "Send now" else "Start countdown") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    fun cancelCountdown() {
        countdownActive = false
        countdownRemaining = 0
        result = "SOS cancelled because the app left the foreground. No alert was sent."
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP && countdownActive) {
                cancelCountdown()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (countdownActive) AlertDialog(
        onDismissRequest = { cancelCountdown() },
        title = { Text("SOS starts in $countdownRemaining seconds", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
        text = { Text("Cancel now if this was accidental. No SMS or call has been started yet.") },
        confirmButton = { TextButton(onClick = {
            countdownActive = false
            countdownRemaining = 0
            result = "SOS cancelled before sending. No alert was sent."
        }) { Text("Cancel SOS") } },
        dismissButton = {}
    )
    LaunchedEffect(countdownActive) {
        if (countdownActive) {
            while (countdownRemaining > 0) {
                kotlinx.coroutines.delay(1000)
                countdownRemaining -= 1
            }
            if (countdownActive) {
                val mayDispatch = EmergencyTriggerPolicy.shouldDispatchCountdownSos(
                    countdownActive = countdownActive,
                    appStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                )
                countdownActive = false
                if (mayDispatch) {
                    onHelp(contacts)
                    result = SafetyResultStore.lastResult
                    SafetyHistoryStore.refresh(appContext)
                } else {
                    result = "SOS cancelled because the app left the foreground. No alert was sent."
                }
            }
        }
    }
    LaunchedEffect(SafetyResultStore.lastResult, permissionRevision) { result = SafetyResultStore.lastResult }
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color(0xFF351326))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Color(0xFF684B5A))
    }
}

@Composable
private fun FeatureTile(icon: String, title: String, subtitle: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Card(
        modifier = modifier.heightIn(min = 112.dp).semantics(mergeDescendants = true) {
            contentDescription = "$title. $subtitle"
        },
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (enabled) Color.White else Color(0xFFF4EDF0)),
        onClick = onClick,
        enabled = enabled,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(icon, fontSize = 27.sp, color = Color(0xFFE91E63), fontWeight = FontWeight.Bold)
            Text(title, fontWeight = FontWeight.Bold, color = Color(0xFF351326), style = MaterialTheme.typography.labelMedium)
            Text(subtitle, color = Color(0xFF896779), style = MaterialTheme.typography.labelSmall)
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
private fun SafeJourneyCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var destination by remember { mutableStateOf(SafeJourneyStore.destination(context)) }
    var minutes by remember { mutableStateOf("30") }
    var active by remember { mutableStateOf(SafeJourneyStore.active(context)) }
    var notifyGuardian by remember { mutableStateOf(SafeJourneyStore.guardianPromptEnabled(context)) }
    var journeyMessage by remember { mutableStateOf<String?>(null) }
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
    fun scheduleJourney() {
        val value = minutes.toIntOrNull()
        if (value == null || value !in 1..1440) {
            journeyMessage = "Enter a check-in time between 1 and 1440 minutes."
            return
        }
        active = SafeJourneyStore.start(context, destination.ifBlank { "your destination" }, value, notifyGuardian)
        journeyMessage = JourneyNotificationPolicy.startMessage(active, notificationsEnabledNow())
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        // A denied notification permission must not prevent saving an in-app journey reminder.
        scheduleJourney()
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Safe Journey", style = MaterialTheme.typography.titleLarge)
            Text("Set an arrival check-in reminder. Guardian notification is optional and always requires your confirmation.", style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Offer guardian notification if check-in is missed")
                    Text("If you still have not checked in 10 minutes after the due reminder, SheSafe offers a notification with an SMS draft to your primary contact. You review and send it.", style = MaterialTheme.typography.bodySmall)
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
            if (!notificationsEnabled) Text("Notifications are disabled. You can still save and view the journey ETA here, but Android may not show the reminder notification.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(destination, { destination = it }, label = { Text("Destination (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("Check-in after minutes (1–1440)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            journeyMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (active) {
                Text("Journey reminder active for: " + SafeJourneyStore.destination(context))
                when (reminderStatus) {
                    JourneyReminderStatusPolicy.Status.SCHEDULED -> Text("Check-in is scheduled for " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(SafeJourneyStore.eta(context))), style = MaterialTheme.typography.bodySmall)
                    JourneyReminderStatusPolicy.Status.DUE -> Text("Scheduled check-in time has passed. Android may delay notifications; check in now or use HELP if you need assistance.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    JourneyReminderStatusPolicy.Status.INACTIVE -> Unit
                }
                Button(onClick = {
                    val cleared = SafeJourneyStore.checkIn(context)
                    if (cleared) active = false
                    journeyMessage = if (cleared) "Journey checked in." else "Could not save check-in; reminder remains active."
                }, modifier = Modifier.fillMaxWidth()) { Text("I'm safe — check in") }
                OutlinedButton(onClick = {
                    val cleared = SafeJourneyStore.checkIn(context)
                    if (cleared) active = false
                    journeyMessage = if (cleared) "Journey reminder cancelled." else "Could not cancel reminder; it remains active."
                }, modifier = Modifier.fillMaxWidth()) { Text("Cancel journey reminder") }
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
                ) { Text("Start journey check-in") }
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
            Text("Optional health information stored locally on this device. It is not automatically sent in SMS alerts.", style = MaterialTheme.typography.bodySmall)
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
