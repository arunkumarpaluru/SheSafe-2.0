package com.shesafe.app

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Portable passphrase-encrypted backup of user safety preferences. */
object EncryptedUserBackup {
    private val MAGIC = byteArrayOf(0x53, 0x48, 0x53, 0x42, 0x4b, 0x31, 0x00, 0x01)
    private const val ITERATIONS = 310_000
    private const val MAX_BYTES = 8 * 1024 * 1024
    private val STORES = listOf("safety")
    // Never export live guardian sessions, bearer tokens, location fixes, upload state,
    // Android permission state, or transient lockout counters.
    private val BACKUP_KEYS = setOf(
        "contacts", "event_history", "medical_profile", "medical_id_include_in_sos",
        "sos_countdown_seconds", "low_battery_alerts_enabled", "history_retention_limit",
        "emergency_pin_salt", "emergency_pin_hash", "duress_pin_salt", "duress_pin_hash",
        "offline_emergency_number", "offline_emergency_resources",
        "sos_live_location_prompt_enabled", "location_session_retention", "language",
        "journey_destination", "journey_guardian_prompt_enabled"
    )

    fun create(context: Context, password: CharArray): ByteArray {
        require(password.size >= 12) { "Use a backup passphrase with at least 12 characters." }
        val stores = JSONObject()
        STORES.forEach { stores.put(it, encode(SecureStorage.preferences(context))) }
        val plain = JSONObject().put("format", 1).put("stores", stores).toString().toByteArray(Charsets.UTF_8)
        require(plain.size <= MAX_BYTES - 52) { "Backup exceeds the 8 MB safety limit." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val key = derive(password, salt)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(MAGIC)
            val encrypted = cipher.doFinal(plain)
            try {
                return ByteArrayOutputStream().use { out ->
                    out.write(MAGIC); out.write(salt); out.write(iv); out.write(encrypted); out.toByteArray()
                }
            } finally { encrypted.fill(0) }
        } finally { plain.fill(0); salt.fill(0); iv.fill(0) }
    }

    fun restore(context: Context, archive: ByteArray, password: CharArray) {
        require(password.size >= 12) { "Enter the backup passphrase (at least 12 characters)." }
        require(archive.size in (MAGIC.size + 16 + 12 + 16)..MAX_BYTES) { "Invalid backup size." }
        require(archive.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "Unsupported SheSafe backup file." }
        val salt = archive.copyOfRange(MAGIC.size, MAGIC.size + 16)
        val iv = archive.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
        val encrypted = archive.copyOfRange(MAGIC.size + 28, archive.size)
        val plain = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, derive(password, salt), GCMParameterSpec(128, iv))
            cipher.updateAAD(MAGIC)
            cipher.doFinal(encrypted)
        } catch (_: Exception) {
            throw IllegalArgumentException("Could not decrypt backup. Check the passphrase and file.")
        } finally { salt.fill(0); iv.fill(0); encrypted.fill(0) }
        try {
            val root = JSONObject(String(plain, Charsets.UTF_8))
            require(root.optInt("format", -1) == 1) { "Unsupported backup format." }
            val encoded = root.getJSONObject("stores")
            val staged = STORES.associateWith { decode(encoded.getJSONObject(it)) }
            // Validate all data before applying any store.
            staged.forEach { (name, values) ->
                val editor = SecureStorage.preferences(context).edit()
                BACKUP_KEYS.forEach { key -> editor.remove(key) }
                values.forEach { (key, value) ->
                    require(key in BACKUP_KEYS) { "Backup contains an unsupported preference." }
                    when (value) {
                        is String -> editor.putString(key, value)
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Float -> editor.putFloat(key, value)
                    }
                }
                check(editor.commit()) { "Could not restore the $name store." }
            }
        } finally { plain.fill(0) }
    }

    private fun encode(prefs: SharedPreferences): JSONObject {
        val result = JSONObject()
        prefs.all.filterKeys { it in BACKUP_KEYS }.forEach { (key, value) ->
            val item = JSONObject()
            when (value) {
                is String -> item.put("t", "s").put("v", value)
                is Boolean -> item.put("t", "b").put("v", value)
                is Int -> item.put("t", "i").put("v", value)
                is Long -> item.put("t", "l").put("v", value.toString())
                is Float -> item.put("t", "f").put("v", value.toDouble())
                else -> return@forEach
            }
            result.put(key, item)
        }
        return result
    }

    private fun decode(obj: JSONObject): Map<String, Any> {
        val result = linkedMapOf<String, Any>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            require(key.length <= 256 && key in BACKUP_KEYS) { "Backup contains an unsupported preference." }
            val item = obj.getJSONObject(key)
            result[key] = when (item.getString("t")) {
                "s" -> item.getString("v").also { require(it.length <= 100_000) }
                "b" -> item.getBoolean("v")
                "i" -> item.getInt("v")
                "l" -> item.getString("v").toLong()
                "f" -> item.getDouble("v").toFloat().also { require(it.isFinite()) }
                else -> throw IllegalArgumentException("Unsupported backup value.")
            }
        }
        return result
    }

    private fun derive(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }
}

@Composable
fun EncryptedBackupCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Your backup is encrypted before it is written. Keep the passphrase separate from the file.") }
    var busy by remember { mutableStateOf(false) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) {
            busy = true
            val secret = password.toCharArray()
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching {
                    val bytes = EncryptedUserBackup.create(context, secret)
                    try { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("Could not write backup.") }
                    finally { bytes.fill(0) }
                } }
                secret.fill('\u0000')
                status = result.fold({ "Encrypted backup created." }, { it.message ?: "Backup failed." })
                busy = false
            }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            val secret = password.toCharArray()
            scope.launch {
                val result = withContext(Dispatchers.IO) { runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            require(total <= 8 * 1024 * 1024) { "Backup exceeds the 8 MB limit." }
                            output.write(buffer, 0, n)
                        }
                        output.toByteArray()
                    } ?: error("Could not read backup.")
                    try { EncryptedUserBackup.restore(context, bytes, secret) } finally { bytes.fill(0) }
                } }
                secret.fill('\u0000')
                status = result.fold({ "Backup restored. Restart SheSafe to refresh all screens." }, { it.message ?: "Restore failed." })
                busy = false
            }
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Encrypted backup & restore", style = MaterialTheme.typography.titleLarge)
            Text("Protects emergency contacts, app settings, Medical ID and Safe Journey preferences with PBKDF2-HMAC-SHA256 and AES-256-GCM. The passphrase is never stored.", style = MaterialTheme.typography.bodySmall)
            Text("Not included: evidence files tied to this device's Keystore, imported offline maps, Firebase sessions or Android permissions. Restore replaces the included preference stores.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(value = password, onValueChange = { password = it.take(128) }, label = { Text("Backup passphrase (12+ characters)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            Button(onClick = { create.launch("shesafe-backup-" + System.currentTimeMillis() + ".shesafe") }, enabled = !busy && password.length >= 12, modifier = Modifier.fillMaxWidth()) {
                Text(if (busy) "Working…" else "Create encrypted backup")
            }
            OutlinedButton(onClick = { restore.launch(arrayOf("application/octet-stream", "*/*")) }, enabled = !busy && password.length >= 12, modifier = Modifier.fillMaxWidth()) {
                Text("Restore encrypted backup")
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
    }
}
