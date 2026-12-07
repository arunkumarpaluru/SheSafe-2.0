package com.shesafe.app

import android.Manifest
import android.content.Context
import android.content.BroadcastReceiver
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.telephony.SmsManager
import android.widget.Toast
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
    private var permissionRevision by androidx.compose.runtime.mutableIntStateOf(0)
    private var sensorManager: SensorManager? = null
    private var shakeTimes = ArrayDeque<Long>()
    private var lastShakePeak = 0L
    private var lastShakeTrigger = 0L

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
            runOnUiThread {
                Toast.makeText(this, "Shake SOS triggered. Sending emergency alert.", Toast.LENGTH_LONG).show()
                runHelp(readContacts())
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SafetyHistoryStore.refresh(this)
        setContent { SheSafeTheme { SafetyHome(::readContacts, ::writeContacts, ::runHelp, ::readHistory, ::requestFeaturePermissions, ::requestBackgroundLocation, permissionRevision) } }
    }

    private fun requestFeaturePermissions() {
        val requested = mutableListOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CAMERA,
            Manifest.permission.ACTIVITY_RECOGNITION
        )
        if (android.os.Build.VERSION.SDK_INT >= 33) requested += Manifest.permission.POST_NOTIFICATIONS
        if (android.os.Build.VERSION.SDK_INT >= 31) requested += Manifest.permission.BLUETOOTH_CONNECT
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
        if (contacts.isEmpty()) { Toast.makeText(this, "Add an emergency contact first.", Toast.LENGTH_LONG).show(); return }
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.SEND_SMS
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.CALL_PHONE
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) needed += Manifest.permission.ACCESS_FINE_LOCATION
        if (needed.isNotEmpty()) { pendingHelp = { executeHelp(contacts) }; permissionLauncher.launch(needed.toTypedArray()) }
        else executeHelp(contacts)
    }

    private fun executeHelp(contacts: List<EmergencyContact>) {
        val eventId = UUID.randomUUID().toString()
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault()).format(Date())
        val locationLine = lastKnownLocationText()
        val message = "SHESAFE EMERGENCY ALERT\nEvent: " + eventId + "\nTime: " + time + "\n" + locationLine + "\nPlease contact me and arrange help."
        val smsAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val callAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val results = mutableListOf<String>()
        val recipientStates = contacts.map { c -> JSONObject().put("name", c.name).put("phone", c.phone).put("sentStatus", if (smsAllowed) "Pending" else "Not attempted").put("deliveryStatus", "Awaiting carrier report") }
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
                        putExtra("event_id", eventId); putExtra("phone", c.phone); putExtra("name", c.name); putExtra("part_index", part); putExtra("part_count", parts.size)
                    }
                    val delivered = Intent(this, SmsStatusReceiver::class.java).apply {
                        action = ACTION_SMS_DELIVERED
                        putExtra("event_id", eventId); putExtra("phone", c.phone); putExtra("name", c.name); putExtra("part_index", part); putExtra("part_count", parts.size)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    sentIntents += PendingIntent.getBroadcast(this, base, sent, flags)
                    deliveryIntents += PendingIntent.getBroadcast(this, base + 1, delivered, flags)
                }
                manager.sendMultipartTextMessage(c.phone, null, parts, sentIntents, deliveryIntents)
                results += "SMS submitted to " + c.name + "; waiting for carrier status."
            } catch (e: Exception) {
                markInitialSmsFailure(eventId, c.phone)
                try { SmsRetryWorker.enqueue(this, eventId, c.phone, 0) } catch (_: Exception) {
                    updateRecipientStatus(eventId, c.phone, "sentStatus", "Failed: retry scheduler unavailable")
                }
                results += "SMS submission failed for " + c.name + "; bounded retry queued if Android permits."
            }
        } else results += "SMS permission unavailable; no SMS attempted."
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
        while (history.length() > 100) history.remove(0)
        prefs.edit().putString("event_history", history.toString()).apply()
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
        prefs.edit().putString("event_history", history.toString()).apply()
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
        prefs.edit().putString("event_history", history.toString()).apply()
    }

    private fun updateEmergencyEventResult(eventId: String, result: String) {
        val prefs = SecureStorage.preferences(this)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        for (i in 0 until history.length()) {
            val event = history.optJSONObject(i) ?: continue
            if (event.optString("eventId") == eventId) { event.put("result", result); break }
        }
        prefs.edit().putString("event_history", history.toString()).apply()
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

    private fun lastKnownLocationText(): String {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return "Location unavailable: permission not granted."
        return try {
            val manager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val candidates = mutableListOf<Location>()
            val providers = if (fine) listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER) else listOf(LocationManager.NETWORK_PROVIDER)
            providers.forEach { provider ->
                try { manager.getLastKnownLocation(provider)?.let { candidates.add(it) } } catch (_: SecurityException) { }
            }
            val best = candidates.maxByOrNull { it.time }
                ?: return "Location unavailable: no cached device location."
            val ageMinutes = ((System.currentTimeMillis() - best.time).coerceAtLeast(0L) / 60000L)
            val label = if (ageMinutes > 2L) "LAST KNOWN LOCATION — MAY BE OUTDATED" else "Last known device location"
            val accuracy = if (best.hasAccuracy()) "Accuracy: approximately ${best.accuracy.toInt()} m" else "Accuracy: unknown"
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
        val partIndex = intent.getIntExtra("part_index", 0)
        val partCount = intent.getIntExtra("part_count", 1).coerceAtLeast(1)
        val callbackAttempt = intent.getIntExtra("retry_attempt", 0)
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
                if (!isDelivery && callbackAttempt < currentAttempt) break
                val partStatuses = recipient.optJSONArray(partKey) ?: JSONArray()
                while (partStatuses.length() < partCount) partStatuses.put("Pending")
                if (partIndex in 0 until partCount) partStatuses.put(partIndex, if (success) "OK" else "FAILED")
                recipient.put(partKey, partStatuses)
                val values = (0 until partCount).map { partStatuses.optString(it, "Pending") }
                val aggregate = when {
                    values.all { it == "OK" } && isDelivery -> "Delivered to recipient device (not human acknowledgment)"
                    values.all { it == "OK" } -> "Sent to carrier"
                    values.any { it == "FAILED" } && isDelivery -> "Delivery report unavailable for one or more parts"
                    values.any { it == "FAILED" } -> "Failed: one or more SMS parts"
                    else -> "Pending: " + values.count { it == "OK" } + " of " + partCount + " parts confirmed"
                }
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
        prefs.edit().putString("event_history", history.toString()).apply()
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
    prefs.edit().putString("event_history", history.toString()).apply()
}

private object SafetyHistoryStore {
    var events by mutableStateOf<List<EmergencyEvent>>(emptyList())
    fun refresh(context: Context) {
        val raw = SecureStorage.preferences(context).getString("event_history", "[]") ?: "[]"
        events = try {
            val array = JSONArray(raw)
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
private fun SafetyHome(load: () -> List<EmergencyContact>, save: (List<EmergencyContact>) -> Unit, onHelp: (List<EmergencyContact>) -> Unit, loadHistory: () -> List<EmergencyEvent>, onRequestPermissions: () -> Unit, onRequestBackgroundLocation: () -> Unit, permissionRevision: Int) {
    var contacts by remember { mutableStateOf(load()) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var result by remember { mutableStateOf(SafetyResultStore.lastResult) }
    var confirm by remember { mutableStateOf(false) }
    var contactsExpanded by remember { mutableStateOf(true) }
    var historyExpanded by remember { mutableStateOf(false) }
    val history = SafetyHistoryStore.events
    val appContext = androidx.compose.ui.platform.LocalContext.current
    fun persist(list: List<EmergencyContact>) { contacts = list; save(list) }
    Surface(Modifier.fillMaxSize(), color = Color(0xFFFFF7FA)) {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("SheSafe", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF311329))
                        Text("YOUR PERSONAL SAFETY SPACE", fontSize = 10.sp, letterSpacing = 1.4.sp, color = Color(0xFF8B657D))
                    }
                    Surface(shape = CircleShape, color = Color(0xFFFCE4EC)) { Text("♥", Modifier.padding(horizontal = 14.dp, vertical = 9.dp), color = ShePink, fontSize = 20.sp) }
                }
            }
            item {
                Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(26.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE7EF))) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Your safety comes first", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color(0xFF4A1831))
                        Button(onClick = { confirm = true }, modifier = Modifier.size(142.dp), shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = ShePink)) { Text("HELP", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Color.White) }
                        Text("Alert all trusted contacts and call your primary contact.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF75485F))
                        Text("Shake 3 times while the app is open to trigger SOS.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF9B536D))
                    }
                }
            }
            item { Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.padding(12.dp)) { SafetyReadinessCard(SafetyReadiness.inspect(appContext, contacts.size)) }
            } }
            item {
                Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text("Trusted contacts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFF311329)); Text(contacts.size.toString() + " of 5 saved", style = MaterialTheme.typography.bodySmall, color = Color(0xFF8B657D)) }
                            TextButton(onClick = { contactsExpanded = !contactsExpanded }) { Text(if (contactsExpanded) "Hide" else "Manage") }
                        }
                        if (contactsExpanded) {
                            contacts.forEach { c ->
                                Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp), color = Color(0xFFFFF5F8)) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(shape = CircleShape, color = Color(0xFFFCE4EC)) { Text(c.name.take(1).uppercase(), Modifier.padding(10.dp), color = ShePink, fontWeight = FontWeight.Bold) }
                                        Column(Modifier.weight(1f).padding(start = 10.dp)) { Text(c.name, fontWeight = FontWeight.SemiBold); Text(c.phone, style = MaterialTheme.typography.bodySmall); if (c.primary) Text("PRIMARY", fontSize = 9.sp, color = ShePink, fontWeight = FontWeight.Bold) }
                                        if (!c.primary) TextButton(onClick = { persist(contacts.map { it.copy(primary = it.id == c.id) }) }) { Text("Primary") }
                                        TextButton(onClick = { val left = contacts.filterNot { it.id == c.id }; persist(if (left.isNotEmpty() && left.none { it.primary }) left.mapIndexed { i, v -> v.copy(primary = i == 0) } else left) }) { Text("Remove") }
                                    }
                                }
                            }
                            if (contacts.size < 5) {
                                OutlinedTextField(name, { name = it }, label = { Text("Contact name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                OutlinedTextField(phone, { phone = it }, label = { Text("Phone with country code") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                                Button(onClick = { val p = phone.trim().replace(" ", ""); if (name.isNotBlank() && p.matches(Regex("^\\+?[0-9]{7,15}$"))) { persist(contacts + EmergencyContact(UUID.randomUUID().toString(), name.trim(), p, contacts.isEmpty())); name = ""; phone = "" } }, enabled = name.isNotBlank() && phone.trim().replace(" ", "").matches(Regex("^\\+?[0-9]{7,15}$")), modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) { Text("＋  Add trusted contact") }
                            }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Permission center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFF311329))
                        Text("Permission status • refreshes after Android permission dialogs", style = MaterialTheme.typography.bodySmall, color = Color(0xFF8B657D))
                        val refreshMarker = permissionRevision
                        val permissionChecks = listOf("SMS" to Manifest.permission.SEND_SMS, "Phone calls" to Manifest.permission.CALL_PHONE, "Precise location" to Manifest.permission.ACCESS_FINE_LOCATION, "Microphone" to Manifest.permission.RECORD_AUDIO, "Camera" to Manifest.permission.CAMERA, "Motion detection" to Manifest.permission.ACTIVITY_RECOGNITION) + (if (android.os.Build.VERSION.SDK_INT >= 33) listOf("Notifications" to Manifest.permission.POST_NOTIFICATIONS) else emptyList()) + (if (android.os.Build.VERSION.SDK_INT >= 31) listOf("Bluetooth" to Manifest.permission.BLUETOOTH_CONNECT) else emptyList())
                        permissionChecks.forEach { (label, permission) ->
                            val granted = ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, style = MaterialTheme.typography.bodyMedium); Text(if (granted) "Granted" else "Not granted", style = MaterialTheme.typography.labelMedium, color = if (granted) Color(0xFF27834A) else Color(0xFF9B536D)) }
                        }
                        Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) { Text("Request feature permissions") }
                        OutlinedButton(onClick = onRequestBackgroundLocation, modifier = Modifier.fillMaxWidth()) { Text("Set up background location") }
                        Text("Microphone, camera, motion and Bluetooth access are optional and used only when their features are enabled. Some special access must be enabled in Android Settings.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF8B657D))
                    }
                }
            }
            item { SafetyToolsCard() }
            item { SafeJourneyCard() }
            item { MedicalIdCard() }
            item {
                Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("Emergency history", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text(history.size.toString() + " recorded events", style = MaterialTheme.typography.bodySmall, color = Color(0xFF8B657D)) }; TextButton(onClick = { historyExpanded = !historyExpanded }) { Text(if (historyExpanded) "Hide" else "View") } }
                        if (historyExpanded) {
                            if (history.isEmpty()) Text("No emergency events yet.")
                            history.forEach { event -> HorizontalDivider(); Text(event.time, fontWeight = FontWeight.SemiBold); Text("Event ID: " + event.id, style = MaterialTheme.typography.labelSmall); Text("Contacts: " + event.contactCount); Text(event.result, style = MaterialTheme.typography.bodySmall); event.recipients.forEach { Text(it, style = MaterialTheme.typography.bodySmall) } }
                            Text("Carrier delivery reports do not confirm that a person read the message.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF8B657D))
                        }
                    }
                }
            }
            item { Text(result, style = MaterialTheme.typography.bodySmall, color = Color(0xFF8B657D), modifier = Modifier.fillMaxWidth()); Text("SheSafe 2.0 • Offline-first safety tools", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB18A9C)) }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Send emergency alert?") }, text = { Text("This attempts carrier SMS to every saved contact and calls your primary contact. Use test numbers only until fully tested.") }, confirmButton = { TextButton(onClick = { confirm = false; onHelp(contacts); result = SafetyResultStore.lastResult; SafetyHistoryStore.refresh(appContext) }) { Text("Continue") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    LaunchedEffect(SafetyResultStore.lastResult) { result = SafetyResultStore.lastResult }
}

@Composable
private fun SafeJourneyCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var destination by remember { mutableStateOf(SafeJourneyStore.destination(context)) }
    var minutes by remember { mutableStateOf("30") }
    var active by remember { mutableStateOf(SafeJourneyStore.active(context)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted || android.os.Build.VERSION.SDK_INT < 33) {
            val value = minutes.toIntOrNull()?.coerceIn(1, 1440) ?: 30
            SafeJourneyStore.start(context, destination.ifBlank { "your destination" }, value)
            active = true
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Safe Journey", style = MaterialTheme.typography.titleLarge)
            Text("Set an arrival check-in reminder. This reminder does not automatically contact guardians or emergency services.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(destination, { destination = it }, label = { Text("Destination (optional)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(4) }, label = { Text("Check-in after minutes (1–1440)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (active) {
                Text("Journey reminder active for: " + SafeJourneyStore.destination(context))
                Button(onClick = { SafeJourneyStore.checkIn(context); active = false }, modifier = Modifier.fillMaxWidth()) { Text("I'm safe — check in") }
                OutlinedButton(onClick = { SafeJourneyStore.checkIn(context); active = false }, modifier = Modifier.fillMaxWidth()) { Text("Cancel journey reminder") }
            } else {
                Button(
                    onClick = {
                        val value = minutes.toIntOrNull()
                        if (value != null && value in 1..1440) {
                            if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                SafeJourneyStore.start(context, destination.ifBlank { "your destination" }, value)
                                active = true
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
