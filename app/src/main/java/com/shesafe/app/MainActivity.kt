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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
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
    private var connectivityAssistRequested by mutableStateOf(false)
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


    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permissionRevision++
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

    private fun dismissConnectivityAssist() { connectivityAssistRequested = false }

    private fun triggerHardwareSos(now: Long, message: String) {
        if (!EmergencyTriggerPolicy.shouldTrigger(now, lastHardwareSosTrigger, HARDWARE_SOS_COOLDOWN_MS)) return
        lastHardwareSosTrigger = now
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        runHelp(readContacts())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(16, 13, 32)
        window.navigationBarColor = android.graphics.Color.rgb(16, 13, 32)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        SafetyHistoryStore.refresh(this)
        setContent {
            SheSafeTheme {
                AppPinGate(
                    onDuressTriggered = { runHelp(readContacts()) },
                    onEmergency = { runHelp(readContacts()) }
                ) {
                    var welcomeComplete by remember {
                        mutableStateOf(SecureStorage.preferences(this@MainActivity).getBoolean("welcome_complete", false))
                    }
                    if (welcomeComplete) {
                        SafetyHome(::readContacts, ::writeContacts, ::runHelp, ::readHistory, ::requestSingleFeaturePermission, ::requestBackgroundLocation, permissionRevision, connectivityAssistRequested, ::dismissConnectivityAssist)
                    } else {
                        SheSafeWelcomeScreen {
                            SecureStorage.preferences(this@MainActivity).edit().putBoolean("welcome_complete", true).apply()
                            welcomeComplete = true
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
        // SOS must never open a runtime-permission dialog or wait for system settings.
        // Permissions should be granted during setup; at trigger time, use only
        // capabilities already granted and continue every available emergency action.
        connectivityAssistRequested = false
        if (contacts.isEmpty()) {
            val message = "Add an emergency contact in advance. No alert was sent."
            SafetyResultStore.lastResult = message
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (!EmergencyTriggerPolicy.shouldStartHelpRequest(
                nowMillis = now,
                lastRequestMillis = lastHelpRequest,
                cooldownMillis = HELP_DUPLICATE_COOLDOWN_MS,
                permissionRequestPending = false
            )) {
            val message = "A recent SOS request is already being processed. Please wait before triggering again."
            SafetyResultStore.lastResult = message
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            return
        }
        lastHelpRequest = now
        executeHelp(contacts)
    }

    private fun executeHelp(contacts: List<EmergencyContact>) {
        // Never delay the emergency SMS/call while waiting for a GPS fix.
        // lastKnownLocationText(null) includes a validated cached fix with its age
        // and accuracy, or explicitly reports that location is unavailable.
        executeHelpWithLocation(contacts, null)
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
        // Optional smart escalation is scheduled only after the user has enabled it.
        runCatching { SmartSosEscalation.enqueue(this, eventId) }
        // Queue optional cloud guardian alerts for a network-connected worker; local SOS never waits.
        runCatching { GuardianAlertOutboxWorker.enqueue(this, eventId) }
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
        synchronized(EmergencyEventHistoryStorage.lock) {
    
            val prefs = SecureStorage.preferences(this)
            val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) {
                // Do not replace unreadable emergency history with an empty array.
                // SOS dispatch continues, but local event persistence is skipped.
                return
            }
            val event = JSONObject().put("eventId", eventId).put("time", time).put("message", message).put("contactCount", contacts.size)
                .put("contacts", JSONArray().also { array -> contacts.forEach { array.put(it.phone) } })
                .put("recipients", JSONArray().also { array -> recipients.forEach { array.put(it) } })
                .put("result", result)
            history.put(event)
            val retentionLimit = HistoryRetentionPolicy.normalize(prefs.getInt("history_retention_limit", 100))
            while (history.length() > retentionLimit) history.remove(0)
            prefs.edit().putString("event_history", history.toString()).commit()
        
        }
    }

    private fun markInitialSmsFailure(eventId: String, phone: String) {
        synchronized(EmergencyEventHistoryStorage.lock) {
    
            val prefs = SecureStorage.preferences(this)
            val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return }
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
    }

    private fun updateRecipientStatus(eventId: String, phone: String, field: String, status: String) {
        synchronized(EmergencyEventHistoryStorage.lock) {
    
            val prefs = SecureStorage.preferences(this)
            val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return }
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
    }

    private fun updateEmergencyEventResult(eventId: String, result: String) {
        synchronized(EmergencyEventHistoryStorage.lock) {
    
            val prefs = SecureStorage.preferences(this)
            val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return }
            for (i in 0 until history.length()) {
                val event = history.optJSONObject(i) ?: continue
                if (event.optString("eventId") == eventId) { event.put("result", result); break }
            }
            prefs.edit().putString("event_history", history.toString()).commit()
        
        }
    }

    private fun readHistory(): List<EmergencyEvent> {
        synchronized(EmergencyEventHistoryStorage.lock) {
    
            val raw = SecureStorage.preferences(this).getString("event_history", "[]") ?: "[]"
            return try {
                val array = JSONArray(raw)
                (0 until array.length()).map { i ->
                    val item = array.getJSONObject(i)
                    EmergencyEvent(item.optString("eventId", "Unknown event"), item.optString("time", "Unknown time"), item.optString("result", "No result recorded"), item.optInt("contactCount", 0), (0 until (item.optJSONArray("recipients")?.length() ?: 0)).map { j -> item.optJSONArray("recipients")!!.optJSONObject(j)?.let { it.optString("name") + ": SMS " + it.optString("sentStatus", "Pending") + "; delivery " + it.optString("deliveryStatus", "Awaiting report") } ?: "Recipient status unavailable" })
                }.reversed()
            } catch (_: Exception) { emptyList() }
        
        }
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
            val now = System.currentTimeMillis()
            // Validate each provider result before choosing the newest one. Selecting
            // the newest first could discard an older valid fix when the newest result
            // contains invalid coordinates, an implausible timestamp, or invalid accuracy.
            val best = candidates
                .filter { location ->
                    val hasAccuracy = location.hasAccuracy()
                    CachedLocationPolicy.assessment(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        timestampMillis = location.time,
                        nowMillis = now,
                        hasAccuracy = hasAccuracy,
                        accuracyMeters = if (hasAccuracy) location.accuracy else Float.NaN
                    ) != null
                }
                .maxByOrNull { it.time }
                ?: return "Location unavailable: no valid cached device location."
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
        synchronized(EmergencyEventHistoryStorage.lock) {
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
            val prefs = runCatching { SecureStorage.preferences(context) }.getOrNull() ?: return
            // A malformed history must never be replaced with an empty array by a
            // late carrier callback; preserve the stored bytes and stop this update.
            val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return }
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
            // A retry must never be scheduled from callback state that failed to
            // persist; otherwise the worker can observe stale Pending parts and
            // make a duplicate-send decision from incomplete information.
            if (!prefs.edit().putString("event_history", history.toString()).commit()) return
            if (shouldRetry) {
                try { SmsRetryWorker.enqueue(context, eventId, phone, retryNumber) }
                catch (_: Exception) {
                    updateSmsRecipient(context, eventId, phone, "sentStatus", "Failed: retry scheduler unavailable")
                }
            }
            SafetyHistoryStore.refresh(context)
        }
    }
}

private fun updateSmsRecipient(context: Context, eventId: String, phone: String, field: String, value: String) {
    synchronized(EmergencyEventHistoryStorage.lock) {
    
        val prefs = runCatching { SecureStorage.preferences(context) }.getOrNull() ?: return
        // Keep carrier-status fallback writes from erasing unreadable event history.
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return }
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
}

private object SafetyHistoryStore {
    var events by mutableStateOf<List<EmergencyEvent>>(emptyList())
    fun refresh(context: Context) {
        synchronized(EmergencyEventHistoryStorage.lock) {
    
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
    }

private object SafetyResultStore { var lastResult by mutableStateOf("No emergency action has been run in this session.") }

@Composable
private fun ConnectivityAssistCard(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("SOS connectivity assistance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("For better location sharing, turn on Location and an internet connection if available. Android requires you to confirm these system changes; SheSafe cannot switch them on silently. SOS SMS/call is not held up by this prompt.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = {
                val intent = Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                runCatching { context.startActivity(intent) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Turn on Location / GPS") }
            OutlinedButton(onClick = {
                val intent = if (android.os.Build.VERSION.SDK_INT >= 29) Intent(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                    else Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
                runCatching { context.startActivity(intent) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Turn on Internet / Wi-Fi") }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Dismiss") }
        }
    }
}

@Composable
private fun SheSafeTheme(content: @Composable () -> Unit) {
    // SheSafe visual system: fixed midnight-navy surfaces with violet and neon-pink accents.
    val colors = darkColorScheme(
        primary = Color(0xFFFF4F86),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF49205F),
        onPrimaryContainer = Color(0xFFFFD8EA),
        secondary = Color(0xFFBE63F4),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFF392052),
        onSecondaryContainer = Color(0xFFF5D9FF),
        tertiary = Color(0xFF63D8C2),
        background = Color(0xFF100D20),
        surface = Color(0xFF211A38),
        surfaceVariant = Color(0xFF302448),
        onSurface = Color(0xFFF9F1FF),
        onSurfaceVariant = Color(0xFFD1C3E5),
        outline = Color(0xFF715D8D),
        error = Color(0xFFFF5964),
        errorContainer = Color(0xFF5C1E35)
    )
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
        ),
        content = content
    )
}

@Composable
private fun SafetyHome(load: () -> List<EmergencyContact>, save: (List<EmergencyContact>) -> Unit, onHelp: (List<EmergencyContact>) -> Unit, loadHistory: () -> List<EmergencyEvent>, onRequestPermission: (String) -> Unit, onRequestBackgroundLocation: () -> Unit, permissionRevision: Int, connectivityAssistRequested: Boolean, onDismissConnectivityAssist: () -> Unit) {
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

    val pageBg = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val pink = MaterialTheme.colorScheme.primary
    val cardShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)

    Scaffold(
        containerColor = pageBg,
        bottomBar = {
            NavigationBar(containerColor = Color(0xFF17122B), tonalElevation = 0.dp) {
                listOf("Home", "Journey", "Tools", "History", "Profile").forEachIndexed { index, label ->
                    val destination = when (index) {
                        0 -> 0
                        1 -> 1
                        2 -> 7
                        3 -> 3
                        else -> 4
                    }
                    val icon = when (index) {
                        0 -> Icons.Filled.Home
                        1 -> Icons.Filled.Explore
                        2 -> Icons.Filled.Favorite
                        3 -> Icons.Filled.History
                        else -> Icons.Filled.Person
                    }
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = destination },
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(if (index == 2) 25.dp else 22.dp)
                            )
                        },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = pink,
                            selectedTextColor = pink,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(46.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("🛡", fontSize = 25.sp) }
                    }
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("SheSafe 2.0", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = ink)
                        Text("YOUR PERSONAL SAFETY COMPANION", fontSize = 9.sp, letterSpacing = 1.1.sp, color = muted)
                    }
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                        Text("♡", Modifier.padding(horizontal = 13.dp, vertical = 7.dp), color = pink, fontSize = 25.sp)
                    }
                }
            }

            item {
                val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                val greeting = when (hour) {
                    in 5..11 -> "Good morning"
                    in 12..16 -> "Good afternoon"
                    else -> "Good evening"
                }
                Column(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(greeting, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = ink)
                    Text(
                        "Review your safety setup before you head out.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = muted
                    )
                }
            }

            item { ConnectivityStatusCard() }
            if (connectivityAssistRequested) {
                item { ConnectivityAssistCard(onDismiss = onDismissConnectivityAssist) }
            }

            if (selectedTab == 0 || selectedTab == 2) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 20.dp, horizontal = 18.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(if (selectedTab == 2) "Emergency SOS" else "Your safety comes first", color = ink, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Button(
                                    onClick = { selectedTab = 10 },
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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Emergency action status", color = ink, fontWeight = FontWeight.Bold)
                        Text(result, color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (selectedTab == 0) {
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Safety services", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                                Text("DEVICE STATUS", fontSize = 9.sp, color = muted, fontWeight = FontWeight.Bold)
                            }
                            SafetyReadinessCard(SafetyReadiness.inspect(appContext, contacts.size, EmergencyContactPolicy.hasExactlyOnePrimary(contacts.size, contacts.count { it.primary })))
                            EmergencyDrillCard(contacts)
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DashboardMetric("CONTACTS", contacts.size.toString() + " / 5", Modifier.weight(1f))
                        DashboardMetric("PRIMARY", if (contacts.count { it.primary } == 1) "Set" else "Needs setup", Modifier.weight(1f))
                        DashboardMetric("EVENTS", history.size.toString(), Modifier.weight(1f))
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
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("All features", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                            Text("Open any SheSafe tool directly. Emergency SOS remains available from the SOS tab and the HELP button above.", style = MaterialTheme.typography.bodySmall, color = muted)
                            val featureDestinations = listOf(
                                "Emergency SOS" to 10,
                                "Safe Journey" to 1,
                                "Trusted Contacts" to 2,
                                "History" to 3,
                                "Profile & Settings" to 4,
                                "Safety Companion" to 5,
                                "Medical ID" to 6,
                                "Safety Tools" to 7,
                                "Offline Emergency Guide" to 8,
                                "Self-Development Coach" to 9
                            )
                            featureDestinations.chunked(2).forEach { rowItems ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowItems.forEach { (label, destination) ->
                                        OutlinedButton(
                                            onClick = { selectedTab = destination },
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                        ) {
                                            Text(label, style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("•", color = MaterialTheme.colorScheme.primary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("Review your setup", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Text("Check device permissions and trusted contacts before you need them. Readiness depends on your device and carrier.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { selectedTab = 4 }) { Text("Review") }
                        }
                    }
                }
                 item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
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

            if (selectedTab == 10) {
                item { PageHeading("Emergency SOS", "One place to prepare, activate and review your emergency response.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Need immediate help?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                            Button(
                                onClick = { confirm = true },
                                modifier = Modifier.size(176.dp).semantics { contentDescription = "Open emergency SOS confirmation" },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = pink)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("☎", fontSize = 28.sp, color = Color.White)
                                    Text("HELP", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                                    Text("SOS", fontSize = 16.sp, color = Color.White)
                                }
                            }
                            Text("After confirmation, SheSafe attempts SMS to saved contacts and calls the primary contact. Carrier and recipient response are not guaranteed.", style = MaterialTheme.typography.bodySmall, color = muted)
                            Text(result, style = MaterialTheme.typography.bodySmall, color = ink)
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Readiness and safety check", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            SafetyReadinessCard(SafetyReadiness.inspect(appContext, contacts.size, EmergencyContactPolicy.hasExactlyOnePrimary(contacts.size, contacts.count { it.primary })))
                            EmergencyDrillCard(contacts)
                            OutlinedButton(onClick = { selectedTab = 4 }, modifier = Modifier.fillMaxWidth()) { Text("Review SOS permissions and countdown settings") }
                        }
                    }
                }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Trusted emergency contacts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${contacts.size} of 5 saved · ${contacts.count { it.primary }} primary", style = MaterialTheme.typography.bodySmall, color = muted)
                            if (contacts.isEmpty()) Text("Add at least one trusted contact and choose exactly one primary contact.")
                            else contacts.forEach { contact ->
                                Text((if (contact.primary) "★ " else "• ") + contact.name + " · " + contact.phone)
                            }
                            OutlinedButton(onClick = { selectedTab = 2 }, modifier = Modifier.fillMaxWidth()) { Text("Manage trusted contacts") }
                        }
                    }
                }
                item { GuardianConnectionsCard() }
                item { GuardianSmsOptInCard() }
                item { SmartSosEscalationSettingsCard() }
                item { LiveLocationSessionCard(contacts) }
                item { OfflineEmergencyResourcesCard() }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Emergency records and response", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${history.size} saved emergency event(s). Review carrier status and any guardian response for each event.", style = MaterialTheme.typography.bodySmall, color = muted)
                            OutlinedButton(onClick = { selectedTab = 3 }, modifier = Modifier.fillMaxWidth()) { Text("Open emergency history and acknowledgements") }
                            OutlinedButton(onClick = { selectedTab = 8 }, modifier = Modifier.fillMaxWidth()) { Text("Open offline emergency guide") }
                            OutlinedButton(onClick = { selectedTab = 5 }, modifier = Modifier.fillMaxWidth()) { Text("Open voice safety companion") }
                        }
                    }
                }
            }

            if (selectedTab == 2) {
                item { PageHeading("Trusted contacts", "Add up to five people. Choose exactly one primary contact for the emergency call.") }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            contacts.forEach { c ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier.size(44.dp),
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                c.name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString(""),
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Column(
                                        Modifier.weight(1f).semantics(mergeDescendants = true) {
                                            contentDescription = "${c.name}, ${c.phone}"
                                            stateDescription = if (c.primary) "Primary contact" else "Not primary contact"
                                        },
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Text(c.name, fontWeight = FontWeight.SemiBold, color = ink)
                                        Text(c.phone, style = MaterialTheme.typography.bodySmall, color = muted)
                                        if (c.primary) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    "PRIMARY",
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        if (!c.primary) TextButton(
                                            onClick = { persist(contacts.map { it.copy(primary = it.id == c.id) }) },
                                            modifier = Modifier.semantics {
                                                contentDescription = "Make ${c.name} primary contact"
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) { Text("Set primary") }
                                        TextButton(
                                            onClick = {
                                                val left = contacts.filterNot { it.id == c.id }
                                                persist(if (left.isNotEmpty() && left.none { it.primary }) left.mapIndexed { i, v -> v.copy(primary = i == 0) } else left)
                                            },
                                            modifier = Modifier.semantics {
                                                contentDescription = "Remove ${c.name} from trusted contacts"
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                        ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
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
                item { OfflineVoiceSosCard(contacts = contacts, onHelp = onHelp) }
                item { GeminiSafetyCompanionCard() }
            }

            if (selectedTab == 9) {
                item { PageHeading("AI Self-Development", "Build confidence, habits and personal goals with private, offline coaching.") }
                item { SelfDevelopmentCoachCard() }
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
                item { FirebaseAccountCard() }
                item { GuardianConnectionsCard() }
                item { GuardianSmsOptInCard() }
                item { SmartSosEscalationSettingsCard() }
                item {
                    Card(Modifier.fillMaxWidth(), shape = cardShape, colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Permission center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = ink)
                            Text("Android controls these permissions. SheSafe cannot grant them automatically.", style = MaterialTheme.typography.bodySmall, color = muted)
                            val permissionChecks = listOf("SMS" to Manifest.permission.SEND_SMS, "Phone calls" to Manifest.permission.CALL_PHONE, "Precise location" to Manifest.permission.ACCESS_FINE_LOCATION, "Camera" to Manifest.permission.CAMERA, "Motion detection" to Manifest.permission.ACTIVITY_RECOGNITION) +
                                (if (android.os.Build.VERSION.SDK_INT >= 33) listOf("Notifications" to Manifest.permission.POST_NOTIFICATIONS) else emptyList())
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
                            Text("Permissions are requested individually when you choose them. Grant SMS and calling permissions here before an emergency; SOS never pauses to open a permission prompt.", color = muted, style = MaterialTheme.typography.bodySmall)
                            OutlinedButton(onClick = onRequestBackgroundLocation, modifier = Modifier.fillMaxWidth()) { Text("Set up background location") }
                        }
                    }
                }
                item { EmergencyPinSettingsCard() }
                item { EvidenceCaptureCard() }
                item { GoogleMapsPlatformCard() }
                item { LiveLocationSessionCard(contacts) }
                item { OfflineEmergencyResourcesCard() }
                item {
                    Text("Personal safety", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ink)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { selectedTab = 2 }, modifier = Modifier.fillMaxWidth()) { Text("Manage trusted contacts") }
                        OutlinedButton(onClick = { selectedTab = 6 }, modifier = Modifier.fillMaxWidth()) { Text("Open Medical ID") }
                        OutlinedButton(onClick = { selectedTab = 7 }, modifier = Modifier.fillMaxWidth()) { Text("Open Safety Tools") }
                        OutlinedButton(onClick = { selectedTab = 5 }, modifier = Modifier.fillMaxWidth()) { Text("Open Safety Companion") }
                        OutlinedButton(onClick = { selectedTab = 9 }, modifier = Modifier.fillMaxWidth()) { Text("Open AI Self-Development") }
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
                    Text("Privacy: emergency contacts, medical details and event history are stored locally using encrypted app storage. Offline voice SOS accesses the microphone only after you grant permission and tap Listen in Safety Companion; recognition is performed by the device's on-device speech service.", color = muted, style = MaterialTheme.typography.bodySmall)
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
        val message = "SOS cancelled because the app left the foreground. No alert was sent."
        result = message
        SafetyResultStore.lastResult = message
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
            val message = "SOS cancelled before sending. No alert was sent."
            result = message
            SafetyResultStore.lastResult = message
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
                    val message = "SOS cancelled because the app left the foreground. No alert was sent."
                    result = message
                    SafetyResultStore.lastResult = message
                }
            }
        }
    }
    LaunchedEffect(SafetyResultStore.lastResult, permissionRevision) { result = SafetyResultStore.lastResult }
}

@Composable
private fun DashboardMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun PageHeading(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FeatureTile(icon: String, title: String, subtitle: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Card(
        modifier = modifier.heightIn(min = 132.dp).semantics(mergeDescendants = true) {
            contentDescription = "$title. $subtitle"
        },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (enabled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        onClick = onClick,
        enabled = enabled,
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            Modifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(icon, fontSize = 24.sp, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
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
            Text(
                when (reminderStatus) {
                    JourneyReminderStatusPolicy.Status.SCHEDULED -> "Reminder status: Scheduled"
                    JourneyReminderStatusPolicy.Status.DUE -> "Reminder status: Check-in due"
                    JourneyReminderStatusPolicy.Status.INACTIVE -> "Reminder status: Stopped"
                },
                modifier = Modifier.semantics {
                    contentDescription = "Safe Journey reminder status"
                    stateDescription = when (reminderStatus) {
                        JourneyReminderStatusPolicy.Status.SCHEDULED -> "Scheduled"
                        JourneyReminderStatusPolicy.Status.DUE -> "Due"
                        JourneyReminderStatusPolicy.Status.INACTIVE -> "Stopped"
                    }
                    liveRegion = LiveRegionMode.Polite
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (reminderStatus == JourneyReminderStatusPolicy.Status.DUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            if (!notificationsEnabled) Text("Notifications are disabled. You can still save and view the journey ETA here, but Android may not show the reminder notification.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(destination, { destination = it }, label = { Text("Destination (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("Check-in after minutes (1–1440)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            journeyMessage?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall) }
            if (active) {
                Text("Journey reminder active for: " + SafeJourneyStore.destination(context))
                Text(
                    when (reminderStatus) {
                        JourneyReminderStatusPolicy.Status.SCHEDULED -> "Check-in is scheduled for " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(SafeJourneyStore.eta(context)))
                        JourneyReminderStatusPolicy.Status.DUE -> "Scheduled check-in time has passed. Android may delay notifications; check in now or use HELP if you need assistance."
                        JourneyReminderStatusPolicy.Status.INACTIVE -> "Journey reminder is stopped."
                    },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (reminderStatus == JourneyReminderStatusPolicy.Status.DUE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                Button(onClick = {
                    val cleared = SafeJourneyStore.checkIn(context)
                    if (cleared) active = false
                    journeyMessage = if (cleared) "Journey checked in." else "Could not save check-in; reminder remains active."
                }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Mark Safe Journey as arrived" }) { Text("I'm safe — check in") }
                OutlinedButton(onClick = {
                    val cleared = SafeJourneyStore.checkIn(context)
                    if (cleared) active = false
                    journeyMessage = if (cleared) "Journey reminder cancelled." else "Journey reminder could not be cancelled; it remains active."
                }, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Cancel Safe Journey reminder" }) { Text("Cancel journey reminder") }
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
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Start Safe Journey check-in reminder" }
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

@Composable
private fun FirebaseAccountCard() {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var currentEmail by remember { mutableStateOf(FirebaseAccountRepository.currentUserEmail()) }
    var createAccount by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val validEmail = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
    val validPassword = if (createAccount) password.length >= 8 else password.length >= 6

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("SheSafe account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Optional account access for profile metadata. Your emergency contacts, Medical ID, SOS history and evidence remain on this device.", style = MaterialTheme.typography.bodySmall)
            if (currentEmail != null) {
                Text("Signed in as " + currentEmail, fontWeight = FontWeight.Medium)
                Button(onClick = {
                    busy = true
                    FirebaseAccountRepository.signOut {
                        currentEmail = null
                        password = ""
                        busy = false
                        message = "You are signed out. Local safety features remain available."
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Signing out…" else "Sign out") }
            } else {
                OutlinedTextField(email, { email = it.trim().take(254); message = null }, label = { Text("Email address") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                if (createAccount) {
                    OutlinedTextField(displayName, { displayName = it.take(80) }, label = { Text("Display name (optional)") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(password, { password = it.take(128); message = null }, label = { Text(if (createAccount) "Password (at least 8 characters)" else "Password") }, singleLine = true, enabled = !busy, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                Button(enabled = !busy && validEmail && validPassword, onClick = {
                    busy = true
                    message = null
                    val task = if (createAccount) FirebaseAccountRepository.register(email, password) else FirebaseAccountRepository.signIn(email, password)
                    task.addOnCompleteListener { result ->
                        busy = false
                        if (result.isSuccessful) {
                            currentEmail = FirebaseAccountRepository.currentUserEmail()
                            password = ""
                            if (createAccount) {
                                if (displayName.isNotBlank()) {
                                    FirebaseAccountRepository.saveDisplayName(displayName).addOnFailureListener {
                                        message = "Account created, but profile name could not be saved."
                                    }
                                }
                                FirebaseAccountRepository.sendEmailVerification().addOnCompleteListener { verification ->
                                    message = if (verification.isSuccessful) {
                                        "Account created. Verify your email before creating or accepting guardian connections. Your local safety data has not been uploaded."
                                    } else {
                                        "Account created, but the verification email could not be sent. You can retry from Trusted guardian connection."
                                    }
                                }
                            } else {
                                message = "Signed in. Your local safety data remains on this device."
                            }
                        } else {
                            message = result.exception?.localizedMessage ?: "Authentication failed. Check your connection and try again."
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Please wait…" else if (createAccount) "Create account" else "Sign in") }
                TextButton(enabled = !busy, onClick = { createAccount = !createAccount; message = null }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (createAccount) "Already have an account? Sign in" else "Create a new account")
                }
                TextButton(enabled = !busy && validEmail, onClick = {
                    busy = true
                    FirebaseAccountRepository.sendPasswordReset(email).addOnCompleteListener { result ->
                        busy = false
                        message = if (result.isSuccessful) "If an account exists for this email, a password-reset message will be sent." else result.exception?.localizedMessage ?: "Could not request a password reset."
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Forgot password? Send reset email") }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            Text("Firebase sign-in requires internet access. SOS SMS and locally stored safety information do not require an account.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}


@Composable
private fun SheSafeWelcomeScreen(onContinue: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF100D20)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 36.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    modifier = Modifier.size(148.dp),
                    shape = CircleShape,
                    color = Color(0xFF49205F)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("🛡", fontSize = 82.sp)
                    }
                }
                Text(
                    "SheSafe 2.0",
                    color = Color(0xFFFFF1FB),
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "Your Personal\\nSafety Companion",
                    color = Color(0xFFE4CBEF),
                    fontSize = 20.sp,
                    lineHeight = 27.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(Modifier.height(22.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf("Stay Safe", "Stay Connected", "Be Prepared").forEach { label ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(
                                modifier = Modifier.size(54.dp),
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                                color = Color(0xFF302044)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("✦", color = Color(0xFFE58BFF), fontSize = 25.sp)
                                }
                            }
                            Spacer(Modifier.height(7.dp))
                            Text(label, color = Color(0xFFE8D9F1), fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(36.dp))
                Button(
                    onClick = onContinue,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFFE8F4),
                        contentColor = Color(0xFF59205F)
                    )
                ) {
                    Text("Get Started  →", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
