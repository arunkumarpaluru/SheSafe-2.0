package com.shesafe.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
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

class MainActivity : ComponentActivity() {
    private var pendingHelp: (() -> Unit)? = null
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val smsGranted = grants[Manifest.permission.SEND_SMS] == true || ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val callGranted = grants[Manifest.permission.CALL_PHONE] == true || ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        pendingHelp?.invoke()
        pendingHelp = null
        if (!smsGranted) Toast.makeText(this, "SMS permission denied.", Toast.LENGTH_LONG).show()
        if (!callGranted) Toast.makeText(this, "Call permission denied.", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SheSafeTheme { SafetyHome(::readContacts, ::writeContacts, ::runHelp) } }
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
        val message = "SHESAFE EMERGENCY ALERT\nEvent: $eventId\nTime: $time\n$locationLine\nPlease contact me and arrange help."
        val smsAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val callAllowed = ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val results = mutableListOf<String>()
        if (smsAllowed) contacts.forEach { c ->
            try {
                @Suppress("DEPRECATION")
                val manager = getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
                val parts = manager.divideMessage(message)
                if (parts.size > 1) manager.sendMultipartTextMessage(c.phone, null, parts, null, null)
                else manager.sendTextMessage(c.phone, null, message, null, null)
                results += "SMS submitted to ${c.name} (${c.phone})"
            } catch (e: Exception) { results += "SMS failed for ${c.name}: ${e.message ?: "unknown error"}" }
        } else results += "SMS permission unavailable; no SMS attempted."
        val primary = contacts.firstOrNull { it.primary }
        if (primary != null && callAllowed) {
            try { startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(primary.phone)}"))); results += "Call initiated to primary contact ${primary.name}." }
            catch (e: Exception) { results += "Primary call failed: ${e.message ?: "unknown error"}" }
        } else if (primary != null) results += "Call permission unavailable; no call placed."
        val summary = results.joinToString("\n")
        SafetyResultStore.lastResult = summary
        saveEmergencyEvent(eventId, time, contacts, summary)
        Toast.makeText(this, "Emergency actions attempted. Review results.", Toast.LENGTH_LONG).show()
    }

    private fun saveEmergencyEvent(
        eventId: String,
        time: String,
        contacts: List<EmergencyContact>,
        result: String
    ) {
        val prefs = getSharedPreferences("safety_local", Context.MODE_PRIVATE)
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val event = JSONObject()
            .put("eventId", eventId)
            .put("time", time)
            .put("contactCount", contacts.size)
            .put("contacts", JSONArray().also { array -> contacts.forEach { array.put(it.phone) } })
            .put("result", result)
        history.put(event)
        while (history.length() > 100) history.remove(0)
        prefs.edit().putString("event_history", history.toString()).apply()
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
        val raw = getSharedPreferences("safety_local", Context.MODE_PRIVATE).getString("contacts", "[]") ?: "[]"
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { i -> a.getJSONObject(i).let { EmergencyContact(it.getString("id"), it.getString("name"), it.getString("phone"), it.optBoolean("primary")) } }
        } catch (_: Exception) { emptyList() }
    }

    private fun writeContacts(contacts: List<EmergencyContact>) {
        val a = JSONArray()
        contacts.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone).put("primary", it.primary)) }
        getSharedPreferences("safety_local", Context.MODE_PRIVATE).edit().putString("contacts", a.toString()).apply()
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
private fun SafetyHome(load: () -> List<EmergencyContact>, save: (List<EmergencyContact>) -> Unit, onHelp: (List<EmergencyContact>) -> Unit) {
    var contacts by remember { mutableStateOf(load()) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var result by remember { mutableStateOf(SafetyResultStore.lastResult) }
    var confirm by remember { mutableStateOf(false) }
    fun persist(list: List<EmergencyContact>) { contacts = list; save(list) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("SheSafe 2.0", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("Personal safety • Offline-first", color = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.height(20.dp))
                Button(onClick = { confirm = true }, modifier = Modifier.size(164.dp), shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = ShePink)) {
                    Text("HELP", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
                Text("Attempts SMS to every contact and calls the primary only.", style = MaterialTheme.typography.bodySmall)
            }
            item {
                HorizontalDivider()
                Text("Emergency contacts (${contacts.size}/5)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedTextField(name, { name = it }, label = { Text("Contact name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = it }, label = { Text("Phone number with country code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(
                    onClick = {
                        val p = phone.trim().replace(" ", "")
                        if (name.isNotBlank() && p.matches(Regex("^\\+?[0-9]{7,15}$")) && contacts.size < 5) {
                            persist(contacts + EmergencyContact(UUID.randomUUID().toString(), name.trim(), p, contacts.isEmpty()))
                            name = ""; phone = ""
                        }
                    },
                    enabled = contacts.size < 5 && name.isNotBlank() && phone.trim().replace(" ", "").matches(Regex("^\\+?[0-9]{7,15}$")),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Add contact") }
            }
            items(contacts, key = { it.id }) { c ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(c.name, fontWeight = FontWeight.Bold); Text(c.phone)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = c.primary, onCheckedChange = { checked -> if (checked) persist(contacts.map { it.copy(primary = it.id == c.id) }) })
                            Text("Primary")
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = {
                                val remaining = contacts.filterNot { it.id == c.id }
                                persist(if (remaining.isNotEmpty() && remaining.none { it.primary }) remaining.mapIndexed { i, v -> v.copy(primary = i == 0) } else remaining)
                            }) { Text("Remove") }
                        }
                    }
                }
            }
            item {
                HorizontalDivider()
                Text("Latest action result", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(result, style = MaterialTheme.typography.bodySmall)
                Text("Not yet implemented: GPS, background monitoring, voice verification, multilingual speech, AI companion and other advanced modules.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Send emergency alert?") },
        text = { Text("This attempts carrier SMS to every saved contact and calls your primary contact. Use test numbers only until fully tested.") },
        confirmButton = { TextButton(onClick = { confirm = false; onHelp(contacts); result = SafetyResultStore.lastResult }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
    )
    LaunchedEffect(SafetyResultStore.lastResult) { result = SafetyResultStore.lastResult }
}
