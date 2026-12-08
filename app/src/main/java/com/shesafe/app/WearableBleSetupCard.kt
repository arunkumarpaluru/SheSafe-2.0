package com.shesafe.app

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothGattCharacteristic
import java.util.UUID
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.core.content.ContextCompat

private data class NearbyBleDevice(val device: BluetoothDevice, val label: String, val rssi: Int)

@Composable
fun WearableBleSetupCard() {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(BluetoothManager::class.java) }
    val adapter = remember { manager?.adapter }
    val nearby = remember { mutableStateListOf<NearbyBleDevice>() }
    var status by remember { mutableStateOf("Bluetooth wearable discovery is optional and has not started.") }
    var scanning by remember { mutableStateOf(false) }
    var connectedDevice by remember { mutableStateOf<String?>(null) }
    var gatt by remember { mutableStateOf<BluetoothGatt?>(null) }
    var discoveredServices by remember { mutableStateOf<List<String>>(emptyList()) }
    var batteryPercent by remember { mutableStateOf<Int?>(null) }

    fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) status = "Permissions granted. Tap Scan for wearables."
        else status = "Bluetooth permissions were not granted. Discovery remains off."
    }

    val scanCallback = remember {
        object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = try { result.device.name } catch (_: SecurityException) { null }
                    ?: result.scanRecord?.deviceName
                    ?: "Unnamed BLE device"
                val item = NearbyBleDevice(result.device, name, result.rssi)
                val existing = nearby.indexOfFirst { it.device.address == result.device.address }
                if (existing >= 0) nearby[existing] = item else nearby.add(item)
            }

            override fun onScanFailed(errorCode: Int) {
                scanning = false
                status = "Bluetooth scan failed (code $errorCode). Check Bluetooth is enabled and retry."
            }
        }
    }

    fun stopScan() {
        if (scanning) {
            runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCallback) }
            scanning = false
        }
    }

    fun startScan() {
        if (!hasPermissions()) {
            permissionLauncher.launch(requiredPermissions())
            return
        }
        if (adapter == null || !adapter.isEnabled) {
            status = "Bluetooth is unavailable or switched off."
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            status = "BLE scanning is not supported on this device."
            return
        }
        nearby.clear()
        try {
            scanner.startScan(scanCallback)
            scanning = true
            status = "Scanning nearby BLE devices. Select only a wearable you recognize."
        } catch (_: SecurityException) {
            status = "Android denied BLE scanning. Check the Bluetooth permissions in Settings."
        } catch (_: Exception) {
            status = "Could not start BLE scanning on this device."
        }
    }

    // Keep BLE discovery bounded so the scanner cannot remain active indefinitely.
    LaunchedEffect(scanning) {
        if (scanning) {
            delay(15_000L)
            if (scanning) {
                stopScan()
                status = "BLE scan stopped automatically after 15 seconds. Tap Scan to search again."
            }
        }
    }

    fun connect(item: NearbyBleDevice) {
        if (!hasPermissions()) {
            permissionLauncher.launch(requiredPermissions())
            return
        }
        stopScan()
        try {
            gatt?.close()
            connectedDevice = null
            status = "Connecting to ${item.label}…"
            gatt = item.device.connectGatt(context, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED && statusCode == BluetoothGatt.GATT_SUCCESS) {
                        connectedDevice = item.label
                        status = "Connected to ${item.label}. Discovering supported GATT services…"
                        discoveredServices = emptyList()
                        batteryPercent = null
                        try { g.discoverServices() } catch (_: SecurityException) {
                            status = "Connected, but Android denied GATT service discovery."
                        }
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        connectedDevice = null
                        status = "Wearable disconnected."
                        g.close()
                    } else if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                        connectedDevice = null
                        status = "Wearable connection failed (code $statusCode)."
                        g.close()
                    }
                }

                override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
                    if (statusCode != BluetoothGatt.GATT_SUCCESS) {
                        status = "Connected, but GATT service discovery failed (code $statusCode)."
                        return
                    }
                    val services = g.services.orEmpty()
                    discoveredServices = services.map { it.uuid.toString() }
                    val batteryService = g.getService(UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb"))
                    val batteryLevel = batteryService?.getCharacteristic(
                        UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")
                    )
                    if (batteryLevel == null) {
                        status = "Connected. Found ${services.size} GATT services; standard Battery Service is not exposed."
                    } else {
                        try {
                            if (!g.readCharacteristic(batteryLevel)) {
                                status = "Connected. Battery characteristic found, but read could not be started."
                            } else {
                                status = "Connected. Reading standard battery characteristic…"
                            }
                        } catch (_: SecurityException) {
                            status = "Connected. Battery characteristic found, but Android denied the read."
                        }
                    }
                }

                @Deprecated("Deprecated by Android; retained for API 30 compatibility")
                override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, statusCode: Int) {
                    if (characteristic.uuid == UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")) {
                        batteryPercent = if (statusCode == BluetoothGatt.GATT_SUCCESS) {
                            characteristic.value?.firstOrNull()?.toInt()?.and(0xff)?.takeIf { it in 0..100 }
                        } else null
                        status = if (batteryPercent != null) "Connected. Standard battery level read successfully."
                            else "Connected, but the wearable battery level could not be read."
                    }
                }
            }, BluetoothDevice.TRANSPORT_LE)
        } catch (_: SecurityException) {
            status = "Android denied the BLE connection. Check Bluetooth permissions."
        } catch (_: Exception) {
            status = "Could not connect to this BLE device."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopScan()
            runCatching { gatt?.disconnect(); gatt?.close() }
            gatt = null
        }
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Wearable BLE setup", style = MaterialTheme.typography.titleLarge)
            Text(
                "Discover nearby Bluetooth Low Energy devices and connect to a wearable you select. SheSafe does not pair automatically or send SOS from a generic BLE connection.",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { startScan() }, enabled = !scanning) { Text("Scan for wearables") }
                OutlinedButton(onClick = { stopScan(); status = "BLE scan stopped." }, enabled = scanning) { Text("Stop scan") }
            }
            Text(status, style = MaterialTheme.typography.bodySmall)
            connectedDevice?.let { Text("Connected: $it", color = MaterialTheme.colorScheme.primary) }
            batteryPercent?.let { Text("Wearable battery: $it%", style = MaterialTheme.typography.bodyMedium) }
            if (discoveredServices.isNotEmpty()) {
                Text("Discovered GATT services (${discoveredServices.size})", style = MaterialTheme.typography.titleSmall)
                discoveredServices.forEach { uuid -> Text(uuid, style = MaterialTheme.typography.labelSmall) }
            }
            if (nearby.isEmpty()) {
                Text("No BLE devices discovered yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                nearby.sortedByDescending { it.rssi }.forEach { item ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(item.label, style = MaterialTheme.typography.bodyMedium)
                            Text("Signal: ${item.rssi} dBm", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { connect(item) }) { Text("Connect") }
                    }
                }
            }
            Text(
                "The app now lists discovered GATT services and reads the standard Bluetooth Battery Service when the accessory exposes it. Accessory-specific SOS button/gesture decoding, secure device identity, automatic reconnect and vendor-specific battery protocols are not implemented. Test only with devices you own or have permission to connect.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
