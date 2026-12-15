package com.shesafe.app
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.rememberCameraPositionState

@Composable
fun GoogleMapsPlatformCard() {
    val context = LocalContext.current
    var destination by remember { mutableStateOf("") }
    var hasLocation by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED)
    }
    val mapsKeyConfigured = remember {
        runCatching {
            context.packageManager.getApplicationInfo(
                context.packageName,
                android.content.pm.PackageManager.GET_META_DATA
            ).metaData?.getString("com.google.android.geo.API_KEY")?.isNotBlank() == true
        }.getOrDefault(false)
    }
    var status by remember {
        mutableStateOf(
            if (mapsKeyConfigured) "Map is configured. Route planning opens Google Maps."
            else "Embedded map is unavailable until MAPS_API_KEY is configured. Route planning links remain available."
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasLocation = it.values.any { granted -> granted }
        status = if (hasLocation) "Location permission granted." else "Location permission denied; route links remain available."
    }
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(LatLng(20.0, 0.0), 2.5f) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Google Maps & Safe Journey", style = MaterialTheme.typography.titleLarge)
            Text("Optional map display and user-initiated route planning. SOS and local journey reminders work without Maps.", style = MaterialTheme.typography.bodySmall)
            if (mapsKeyConfigured) {
                GoogleMap(
                    Modifier.fillMaxWidth().height(230.dp),
                    cameraPositionState = camera,
                    properties = MapProperties(isMyLocationEnabled = hasLocation)
                )
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Text("Embedded map not configured", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            OutlinedTextField(destination, { destination = it.take(180) }, modifier = Modifier.fillMaxWidth(), label = { Text("Destination") }, singleLine = true)
            Button(enabled = destination.isNotBlank(), onClick = {
                val url = "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(destination.trim())
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { status = "Could not open Google Maps or a browser." }
            }, modifier = Modifier.fillMaxWidth()) { Text("Plan route in Google Maps") }
            OutlinedButton(enabled = !hasLocation, onClick = {
                permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }, modifier = Modifier.fillMaxWidth()) { Text("Enable my location") }
            Text(status, style = MaterialTheme.typography.labelSmall)
            Text("Enable Maps SDK for Android and set an Android-restricted MAPS_API_KEY in local.properties. Never commit API keys.", style = MaterialTheme.typography.labelSmall)
        }
    }
}
