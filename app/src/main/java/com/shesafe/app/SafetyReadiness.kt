package com.shesafe.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

data class ReadinessItem(val label: String, val state: String, val detail: String)

object SafetyReadiness {
    fun inspect(context: Context, contactCount: Int): List<ReadinessItem> {
        val sms = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val call = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val locationPermission =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val locationEnabled = try {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { false }
        val network = try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = manager.activeNetwork
            val capabilities = active?.let { manager.getNetworkCapabilities(it) }
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        } catch (_: Exception) { false }
        val battery = try {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        } catch (_: Exception) { -1 }
        return listOf(
            ReadinessItem("Emergency contacts", if (contactCount > 0) "Ready" else "Action needed", "$contactCount of 5 saved; configure exactly one primary contact"),
            ReadinessItem("SMS permission", if (sms) "Granted" else "Action needed", if (sms) "App can request carrier SMS submission" else "Grant SMS permission before an emergency"),
            ReadinessItem("Call permission", if (call) "Granted" else "Action needed", if (call) "Primary-contact call permission granted" else "Primary-contact call permission is not granted"),
            ReadinessItem("Location", if (locationPermission && locationEnabled) "Available" else "Limited", when {
                !locationPermission -> "Location permission not granted"
                !locationEnabled -> "Location provider is disabled"
                else -> "Provider enabled; a fresh fix is not guaranteed"
            }),
            ReadinessItem("Internet", if (network) "Connected" else "Unavailable", if (network) "Internet connection detected; carrier SMS does not require internet" else "No validated internet connection; carrier SMS may still work"),
            ReadinessItem("Battery", if (battery >= 0) "$battery%" else "Unknown", if (battery in 0..15) "Low battery; charge the device" else "Battery level reported by Android")
        )
    }
}

@Composable
fun SafetyReadinessCard(items: List<ReadinessItem>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Emergency readiness", style = MaterialTheme.typography.titleLarge)
            Text("A device check, not a guarantee that an emergency action will succeed.", style = MaterialTheme.typography.bodySmall)
            items.forEach { item ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(item.label, style = MaterialTheme.typography.bodyMedium)
                    Text(item.state, style = MaterialTheme.typography.labelLarge, color = if (item.state == "Ready" || item.state == "Granted" || item.state == "Available" || item.state == "Connected") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
                Text(item.detail, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
