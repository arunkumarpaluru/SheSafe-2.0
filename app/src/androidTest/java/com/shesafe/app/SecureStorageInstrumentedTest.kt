package com.shesafe.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecureStorageInstrumentedTest {
    @Test
    fun migratesStringSetPreferencesBeforeClearingLegacyStore() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val legacy = context.getSharedPreferences("safety_local", android.content.Context.MODE_PRIVATE)
        val encrypted = SecureStorage.preferences(context)
        val key = "secure_migration_string_set_test"
        val expected = setOf("alpha", "beta", "gamma")

        assertTrue(legacy.edit().putStringSet(key, expected).commit())
        try {
            val migrated = SecureStorage.preferences(context).getStringSet(key, emptySet())
            assertEquals(expected, migrated)
            assertFalse("Legacy preferences should be cleared only after successful copy", legacy.contains(key))
        } finally {
            encrypted.edit().remove(key).commit()
            legacy.edit().remove(key).commit()
        }
    }
}
