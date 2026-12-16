package com.shesafe.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat

data class ReadinessItem(val label: String, val state: String, val detail: String)

object SafetyReadiness {
    fun inspect(context: Context, contactCount: Int, primaryConfigured: Boolean = contactCount > 0): List<ReadinessItem> {
        val sms = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        val call = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val locationPermission =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val locationEnabled = try {
            val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        } catch (_: Exception) { false }
        val networkStatus = try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val active = manager.activeNetwork
            val capabilities = active?.let { manager.getNetworkCapabilities(it) }
            NetworkReadinessPolicy.assess(
                hasInternetCapability = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
                isValidated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                isCaptivePortal = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true
            )
        } catch (_: Exception) { NetworkReadinessPolicy.Status.UNAVAILABLE }
        val battery = try {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        } catch (_: Exception) { -1 }
        val messagingHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING)
        val callingHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING)
        val airplaneMode: Boolean? = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
        } catch (_: Exception) { null }
        val cellularStatus = CellularReadinessPolicy.assess(airplaneMode, messagingHardware, callingHardware)
        val accelerometer = try { (context.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager).getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) != null } catch (_: Exception) { false }
        val microphone = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val appNotificationsEnabled = try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Exception) { false }
        val notificationPermissionGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val notifications = appNotificationsEnabled && notificationPermissionGranted
        val notificationDetail = when {
            !appNotificationsEnabled -> "App notifications are disabled in Android settings"
            !notificationPermissionGranted -> "Notification permission is not granted"
            else -> "Notifications are available for optional local alerts and visible location sessions"
        }
        val batterySaver = try {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
        } catch (_: Exception) { false }
        val batteryStatus = BatteryReadinessPolicy.assess(battery)
        val powerStatus = PowerSaverReadinessPolicy.assess(batterySaver)
        return listOf(
            ReadinessItem("Emergency contacts", if (contactCount > 0 && primaryConfigured) "Ready" else "Action needed", "$contactCount of 5 saved; " + if (primaryConfigured) "primary contact configured" else "choose exactly one primary contact"),
            ReadinessItem("SMS permission", if (sms) "Granted" else "Action needed", if (sms) "App can request carrier SMS submission" else "Grant SMS permission before an emergency"),
            ReadinessItem("Call permission", if (call) "Granted" else "Action needed", if (call) "Primary-contact call permission granted" else "Primary-contact call permission is not granted"),
            ReadinessItem("Location", if (locationPermission && locationEnabled) "Available" else "Limited", when {
                !locationPermission -> "Location permission not granted"
                !locationEnabled -> "Location provider is disabled"
                else -> "Provider enabled; a fresh fix is not guaranteed"
            }),
            ReadinessItem("Internet", networkStatus.label, networkStatus.detail),
            ReadinessItem("Cellular readiness", cellularStatus.label, cellularStatus.detail),
            ReadinessItem("Calling hardware", if (callingHardware) "Available" else "Unavailable", if (callingHardware) "Device advertises telephony calling support" else "No telephony calling feature detected; emergency calls may not work"),
            ReadinessItem("Shake trigger", if (accelerometer) "Available" else "Unavailable", if (accelerometer) "Accelerometer detected; shake trigger is active only while the app is foregrounded" else "No accelerometer detected; shake SOS is unavailable"),
            ReadinessItem("Audio evidence", if (microphone) "Granted" else "Not granted", if (microphone) "Microphone permission is available for user-started audio evidence capture" else "Grant only if you plan to record audio evidence"),
            ReadinessItem("Camera", if (camera) "Granted" else "Not granted", if (camera) "Camera permission granted for optional safety tools" else "Grant only if you plan to use camera features"),
            ReadinessItem("Notifications", if (notifications) "Available" else "Action needed", notificationDetail),
            ReadinessItem("Battery saver", powerStatus.label, powerStatus.detail),
            ReadinessItem("Battery", batteryStatus.label, batteryStatus.detail)
        )
    }
}

@Composable
fun SafetyReadinessCard(items: List<ReadinessItem>) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(23.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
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
