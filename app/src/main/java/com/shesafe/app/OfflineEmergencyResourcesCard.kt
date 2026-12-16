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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
            status = context.getString(R.string.offline_saved)
        } else status = context.getString(R.string.offline_save_failed)
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.offline_resources_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.offline_resources_intro),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(name, { name = it.take(80) }, label = { Text(stringResource(R.string.offline_service_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(category, { category = it.take(40) }, label = { Text(stringResource(R.string.offline_category)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(address, { address = it.take(200) }, label = { Text(stringResource(R.string.offline_address)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it.take(24) }, label = { Text(stringResource(R.string.offline_phone)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(latitude, { latitude = it.take(16) }, label = { Text(stringResource(R.string.offline_latitude)) }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(longitude, { longitude = it.take(16) }, label = { Text(stringResource(R.string.offline_longitude)) }, modifier = Modifier.weight(1f), singleLine = true)
            }
            Button(
                onClick = {
                    val lat = latitude.toDoubleOrNull()
                    val lon = longitude.toDoubleOrNull()
                    when {
                        name.isBlank() || category.isBlank() || address.isBlank() -> status = context.getString(R.string.offline_invalid_fields)
                        phone.isNotBlank() && phone.any { !(it.isDigit() || it in "+- ()") } -> status = context.getString(R.string.offline_invalid_phone)
                        (latitude.isNotBlank() || longitude.isNotBlank()) && (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) -> status = context.getString(R.string.offline_invalid_coordinates)
                        resources.size >= 100 -> status = context.getString(R.string.offline_limit)
                        else -> {
                            val item = CachedEmergencyResource(
                                java.util.UUID.randomUUID().toString(), name.trim(), category.trim(),
                                address.trim(), phone.trim(), lat, lon, System.currentTimeMillis()
                            )
                            persist(resources + item)
                            name = ""; address = ""; phone = ""; latitude = ""; longitude = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.offline_save)) }
            status?.let { Text(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            Text(stringResource(R.string.offline_saved_count, resources.size), style = MaterialTheme.typography.titleMedium)
            resources.forEach { item ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.name + " • " + item.category, style = MaterialTheme.typography.titleSmall)
                    Text(item.address, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.offline_saved_date, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.savedAt))), style = MaterialTheme.typography.labelSmall)
                    when (EmergencyResourceFreshnessPolicy.assess(item.savedAt, System.currentTimeMillis())) {
                        EmergencyResourceFreshness.STALE -> Text(stringResource(R.string.offline_stale), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        EmergencyResourceFreshness.UNKNOWN -> Text(stringResource(R.string.offline_unknown_date), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        EmergencyResourceFreshness.RECENT -> Unit
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.phone.isNotBlank()) OutlinedButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(item.phone)))) }
                                .onFailure { status = context.getString(R.string.offline_dialer_failed) }
                        }) { Text(stringResource(R.string.offline_call)) }
                        if (item.latitude != null && item.longitude != null) OutlinedButton(onClick = {
                            val uri = Uri.parse("geo:${item.latitude},${item.longitude}?q=${item.latitude},${item.longitude}(${Uri.encode(item.name)})")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                .onFailure { status = context.getString(R.string.offline_map_failed) }
                        }) { Text(stringResource(R.string.offline_map)) }
                        OutlinedButton(onClick = { persist(resources.filterNot { it.id == item.id }) }) { Text(stringResource(R.string.offline_delete)) }
                    }
                }
            }
            Text(
                stringResource(R.string.offline_limitations),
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
            val lat = if (item.isNull("latitude")) null else item.optDouble("latitude").takeIf { it.isFinite() && it in -90.0..90.0 }
            val lon = if (item.isNull("longitude")) null else item.optDouble("longitude").takeIf { it.isFinite() && it in -180.0..180.0 }
            CachedEmergencyResource(
                item.optString("id"), item.optString("name"), item.optString("category"),
                item.optString("address"), item.optString("phone"), lat, lon,
                item.optLong("savedAt", item.optLong("verifiedAt"))
            )
        }
    } catch (_: Exception) { emptyList() }
}
