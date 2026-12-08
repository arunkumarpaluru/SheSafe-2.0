package com.shesafe.app

import android.content.Context
import android.location.Location
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocationSessionStorageInstrumentedTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun location(): Location = Location("test").apply {
        latitude = 14.4426
        longitude = 79.9865
        time = System.currentTimeMillis()
        accuracy = 12f
    }

    @Test
    fun callbackCannotRecreateLocationHistoryAfterClear() {
        val prefs = SecureStorage.preferences(context)
        assertTrue(LocationSessionStorage.clear(context))
        prefs.edit().putBoolean("location_session_active", true).commit()

        assertTrue(LocationSessionStorage.appendIfActive(context, location()))
        assertEquals(1, JSONArray(prefs.getString("location_session_points", "[]")).length())

        assertTrue(LocationSessionStorage.clear(context))
        assertFalse(LocationSessionStorage.appendIfActive(context, location()))
        assertFalse(prefs.getBoolean("location_session_active", false))
        assertFalse(prefs.contains("location_session_points"))
        assertFalse(prefs.contains("location_session_last_fix"))
    }

    @Test
    fun staleOrFutureLocationCallbackIsRejected() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        prefs.edit().putBoolean("location_session_active", true).commit()

        val stale = location().apply { time = System.currentTimeMillis() - LocationSnapshotPolicy.MAX_AGE_MILLIS - 1L }
        val future = location().apply { time = System.currentTimeMillis() + LocationSnapshotPolicy.MAX_FUTURE_SKEW_MILLIS + 1L }

        assertFalse(LocationSessionStorage.appendIfActive(context, stale))
        assertFalse(LocationSessionStorage.appendIfActive(context, future))
        assertFalse(prefs.contains("location_session_points"))
        LocationSessionStorage.clear(context)
    }

    @Test
    fun deactivatePreservesHistoryAndBlocksFurtherCallbacks() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        assertTrue(LocationSessionStorage.activate(context))
        assertTrue(LocationSessionStorage.appendIfActive(context, location()))
        assertTrue(LocationSessionStorage.deactivate(context))

        assertTrue(prefs.contains("location_session_points"))
        assertFalse(prefs.getBoolean("location_session_active", false))
        assertFalse(LocationSessionStorage.appendIfActive(context, location()))
        LocationSessionStorage.clear(context)
    }

    @Test
    fun inactiveSessionRejectsLocationCallback() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)

        assertFalse(LocationSessionStorage.appendIfActive(context, location()))
        assertFalse(prefs.contains("location_session_points"))
    }
}
