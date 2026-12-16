package com.shesafe.app

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * App-private encrypted preferences. Existing plaintext values are migrated once
 * into the encrypted store and removed from the legacy file after a successful copy.
 * If Android Keystore/encryption is unavailable, callers receive an exception rather
 * than silently writing sensitive values in plaintext.
 */
object SecureStorage {
    private const val LEGACY_FILE = "safety_local"
    private const val ENCRYPTED_FILE = "safety_local_encrypted"

    @Synchronized
    fun preferences(context: Context): SharedPreferences {
        val appContext = context.applicationContext
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val encrypted = EncryptedSharedPreferences.create(
            appContext,
            ENCRYPTED_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        migrateLegacy(appContext, encrypted)
        return encrypted
    }

    private fun migrateLegacy(context: Context, encrypted: SharedPreferences) {
        val legacy = context.getSharedPreferences(LEGACY_FILE, Context.MODE_PRIVATE)
        val legacyValues = legacy.all
        if (legacyValues.isEmpty()) return

        val editor = encrypted.edit()
        var allValuesSupported = true
        legacyValues.forEach { (key, value) ->
            if (!encrypted.contains(key)) {
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> {
                        if (value.all { it is String }) {
                            @Suppress("UNCHECKED_CAST")
                            editor.putStringSet(key, value as Set<String>)
                        } else {
                            allValuesSupported = false
                        }
                    }
                    else -> allValuesSupported = false
                }
            }
        }

        // Never erase the plaintext source while any value remains uncopied.
        // A later app launch can retry after the unsupported value is handled.
        if (editor.commit() && allValuesSupported) {
            legacy.edit().clear().commit()
        }
    }
}

internal object SecureStorageMigrationPolicy {
    fun isSupportedValue(value: Any?): Boolean = when (value) {
        is String, is Boolean, is Int, is Long, is Float -> true
        is Set<*> -> value.all { it is String }
        else -> false
    }
}
