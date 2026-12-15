package com.shesafe.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

private data class CachedEmergencyResource(
    val id: String,
    val name: String,
    val category: String,
    val address: String,
    val phone: String,
    val latitude: Double?,
    val longitude: Double?,
    val savedAt: Long
)

@Composable
fun OfflineEmergencyResourcesCard() {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Hospital") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var latitude by remember { mutableStateOf("") }
    var longitude by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }
    var resources by remember { mutableStateOf(loadCachedResources(prefs.getString("offline_emergency_resources", "[]"))) }

    fun persist(items: List<CachedEmergencyResource>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("category", item.category)
                    .put("address", item.address)
                    .put("phone", item.phone)
                    .put("latitude", item.latitude ?: JSONObject.NULL)
                    .put("longitude", item.longitude ?: JSONObject.NULL)
                    .put("savedAt", item.savedAt)
            )
        }
        if (prefs.edit().putString("offline_emergency_resources", array.toString()).commit()) {
            resources = items
            status = "Saved locally on this device."
        } else status = "Could not save this emergency resource."
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Offline emergency resources", style = MaterialTheme.typography.titleLarge)
            Text(
                "Save hospitals, police stations, pharmacies or trusted local services while online. SheSafe keeps these entries locally so you can view them without a connection. Verify every detail yourself before relying on it.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(name, { name = it.take(80) }, label = { Text("Service name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(category, { category = it.take(40) }, label = { Text("Category (hospital, police, pharmacy…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(address, { address = it.take(200) }, label = { Text("Address / locality") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it.take(24) }, label = { Text("Phone (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(latitude, { latitude = it.take(16) }, label = { Text("Latitude (optional)") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(longitude, { longitude = it.take(16) }, label = { Text("Longitude (optional)") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Button(
                onClick = {
                    val lat = latitude.toDoubleOrNull()
                    val lon = longitude.toDoubleOrNull()
                    val cleanName = OfflineEmergencyResourcePolicy.sanitizeText(name, 80)
                    val cleanCategory = OfflineEmergencyResourcePolicy.sanitizeText(category, 40)
                    val cleanAddress = OfflineEmergencyResourcePolicy.sanitizeText(address, 200)
                    val cleanPhone = OfflineEmergencyResourcePolicy.sanitizeText(phone, 24)
                    when {
                        cleanName.isBlank() || cleanCategory.isBlank() || cleanAddress.isBlank() -> status = "Enter a service name, category and address."
                        cleanPhone.isNotBlank() && !OfflineEmergencyResourcePolicy.isValidPhone(cleanPhone) -> status = "Enter a phone number with 7–15 digits."
                        (latitude.isNotBlank() || longitude.isNotBlank()) && (lat == null || lon == null) -> status = "Enter valid latitude and longitude together, or leave both blank."
                        !OfflineEmergencyResourcePolicy.hasValidCoordinates(lat, lon) -> status = "Coordinates must be within valid latitude and longitude ranges."
                        !OfflineEmergencyResourcePolicy.canAddEntry(resources.size) -> status = "The offline list is full (100 entries). Delete an entry before adding another."
                        else -> {
                            val item = CachedEmergencyResource(
                                java.util.UUID.randomUUID().toString(), cleanName, cleanCategory,
                                cleanAddress, cleanPhone, lat, lon, System.currentTimeMillis()
                            )
                            persist(resources + item)
                            name = ""; address = ""; phone = ""; latitude = ""; longitude = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save offline resource") }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            Text("Saved resources: ${resources.size}/100", style = MaterialTheme.typography.titleMedium)
            resources.forEach { item ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name + " • " + item.category, style = MaterialTheme.typography.titleSmall)
                    Text(item.address, style = MaterialTheme.typography.bodySmall)
                    Text("Saved locally: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.savedAt)), style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.phone.isNotBlank()) OutlinedButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(item.phone)))) }
                                .onFailure { status = "Could not open the phone dialer." }
                        }) { Text("Call") }
                        if (item.latitude != null && item.longitude != null) OutlinedButton(onClick = {
                            val uri = Uri.parse("geo:${item.latitude},${item.longitude}?q=${item.latitude},${item.longitude}(${Uri.encode(item.name)})")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                .onFailure { status = "No map application is available." }
                        }) { Text("Map") }
                        OutlinedButton(onClick = { persist(resources.filterNot { it.id == item.id }) }) { Text("Delete") }
                    }
                }
            }
            Text(
                "Offline limitation: these are user-saved records, not a downloaded map or an automatically verified directory. Phone coverage, service availability and addresses may change. No emergency service is contacted automatically.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun loadCachedResources(raw: String?): List<CachedEmergencyResource> {
    return try {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val lat = if (item.isNull("latitude")) null else
                OfflineEmergencyResourcePolicy.parseFiniteCoordinate(item.opt("latitude")) ?: return@mapNotNull null
            val lon = if (item.isNull("longitude")) null else
                OfflineEmergencyResourcePolicy.parseFiniteCoordinate(item.opt("longitude")) ?: return@mapNotNull null
            val id = OfflineEmergencyResourcePolicy.sanitizeText(item.optString("id"), 64)
            val name = OfflineEmergencyResourcePolicy.sanitizeText(item.optString("name"), 80)
            val category = OfflineEmergencyResourcePolicy.sanitizeText(item.optString("category"), 40)
            val address = OfflineEmergencyResourcePolicy.sanitizeText(item.optString("address"), 200)
            val phone = OfflineEmergencyResourcePolicy.sanitizeText(item.optString("phone"), 24)
            val savedAtValue = if (item.has("savedAt")) item.opt("savedAt") else item.opt("verifiedAt")
            val savedAt = OfflineEmergencyResourcePolicy.parseSafeIntegerTimestamp(savedAtValue)
                ?: return@mapNotNull null
            if (id.isBlank() || name.isBlank() || category.isBlank() || address.isBlank()) return@mapNotNull null
            if (phone.isNotBlank() && !OfflineEmergencyResourcePolicy.isValidPhone(phone)) return@mapNotNull null
            if (!OfflineEmergencyResourcePolicy.hasValidCoordinates(lat, lon)) return@mapNotNull null
            if (!OfflineEmergencyResourcePolicy.isValidRecordTimestamp(savedAt)) return@mapNotNull null
            CachedEmergencyResource(id, name, category, address, phone, lat, lon, savedAt)
        }.take(OfflineEmergencyResourcePolicy.MAX_ENTRIES)
    } catch (_: Exception) { emptyList() }
}
