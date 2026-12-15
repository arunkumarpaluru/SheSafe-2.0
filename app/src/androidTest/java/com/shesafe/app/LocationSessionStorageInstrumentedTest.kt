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
        assertTrue(LocationSessionStorage.activate(context))

        assertTrue(LocationSessionStorage.appendIfActive(context, location()))
        assertEquals(1, JSONArray(prefs.getString("location_session_points", "[]")).length())

        assertTrue(LocationSessionStorage.clear(context))
        assertFalse(LocationSessionStorage.appendIfActive(context, location()))
        assertFalse(prefs.getBoolean("location_session_active", false))
        assertFalse(prefs.contains("location_session_points"))
        assertFalse(prefs.contains("location_session_last_fix"))
    }

    @Test
    fun corruptStoredHistoryIsPreservedAndCallbackIsRejected() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        val corrupt = "{not-valid-json"
        assertTrue(prefs.edit().putBoolean("location_session_active", true).putString("location_session_points", corrupt).commit())

        assertFalse(LocationSessionStorage.appendIfActive(context, location()))
        assertEquals(corrupt, prefs.getString("location_session_points", null))
        assertFalse(prefs.contains("location_session_last_fix"))
        LocationSessionStorage.clear(context)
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
    fun updateRetentionTrimsOldestPointsAndClampsRequestedLimit() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        prefs.edit().putBoolean("location_session_active", true).commit()
        repeat(12) { index ->
            val point = location().apply {
                latitude = 20.0 + index
                time = System.currentTimeMillis() - index
            }
            assertTrue(LocationSessionStorage.appendIfActive(context, point))
        }

        assertTrue(LocationSessionStorage.updateRetention(context, 10))
        val points = JSONArray(prefs.getString("location_session_points", "[]"))
        assertEquals(10, points.length())
        assertEquals(22.0, points.getJSONObject(0).getDouble("latitude"), 0.0)
        assertEquals(31.0, points.getJSONObject(9).getDouble("latitude"), 0.0)
        assertEquals(10, prefs.getInt("location_session_retention", -1))

        assertTrue(LocationSessionStorage.updateRetention(context, 1))
        assertEquals(10, prefs.getInt("location_session_retention", -1))
        LocationSessionStorage.clear(context)
        prefs.edit().remove("location_session_retention").commit()
    }

    @Test
    fun updateRetentionPreservesCorruptHistoryAndExistingRetention() {
        val prefs = SecureStorage.preferences(context)
        val corrupt = "{invalid-location-history"
        prefs.edit()
            .putString("location_session_points", corrupt)
            .putInt("location_session_retention", 25)
            .commit()

        assertFalse(LocationSessionStorage.updateRetention(context, 10))
        assertEquals(corrupt, prefs.getString("location_session_points", null))
        assertEquals(25, prefs.getInt("location_session_retention", -1))
        prefs.edit().remove("location_session_points").remove("location_session_retention").commit()
    }

    @Test
    fun inactiveSessionRejectsLocationCallback() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)

        assertFalse(LocationSessionStorage.appendIfActive(context, location()))
        assertFalse(prefs.contains("location_session_points"))
    }
    @Test
    fun invalidCoordinatesAreRejectedWithoutChangingStoredHistory() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        prefs.edit().putBoolean("location_session_active", true).commit()

        val invalidLocations = listOf(
            location().apply { latitude = Double.NaN },
            location().apply { longitude = Double.POSITIVE_INFINITY },
            location().apply { latitude = 90.01 },
            location().apply { longitude = -180.01 }
        )
        invalidLocations.forEach { invalid ->
            assertFalse(LocationSessionStorage.appendIfActive(context, invalid))
        }
        assertFalse(prefs.contains("location_session_points"))
        assertFalse(prefs.contains("location_session_last_fix"))
        LocationSessionStorage.clear(context)
    }

    @Test
    fun invalidAccuracyIsStoredAsUnknownRatherThanPersisted() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        assertTrue(LocationSessionStorage.activate(context))

        val invalidAccuracy = location().apply { accuracy = Float.NaN }
        assertTrue(LocationSessionStorage.appendIfActive(context, invalidAccuracy))

        val point = JSONArray(prefs.getString("location_session_points", "[]")).getJSONObject(0)
        assertTrue(point.isNull("accuracyMeters"))
        LocationSessionStorage.clear(context)
    }

    @Test
    fun appendEnforcesConfiguredRetentionLimitAndKeepsNewestPoints() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        prefs.edit()
            .putBoolean("location_session_active", true)
            .putInt("location_session_retention", 10)
            .commit()

        repeat(12) { index ->
            val point = location().apply {
                latitude = 10.0 + index
                time = System.currentTimeMillis() - index
            }
            assertTrue(LocationSessionStorage.appendIfActive(context, point))
        }

        val points = JSONArray(prefs.getString("location_session_points", "[]"))
        assertEquals(10, points.length())
        assertEquals(12.0, points.getJSONObject(0).getDouble("latitude"), 0.0)
        assertEquals(21.0, points.getJSONObject(9).getDouble("latitude"), 0.0)
        LocationSessionStorage.clear(context)
        prefs.edit().remove("location_session_retention").commit()
    }

    @Test
    fun appendNeverExceedsAbsoluteMaximumRetention() {
        val prefs = SecureStorage.preferences(context)
        LocationSessionStorage.clear(context)
        prefs.edit().putBoolean("location_session_active", true)
            .putInt("location_session_retention", Int.MAX_VALUE).commit()

        repeat(LocationSessionStorage.MAX_POINTS + 3) { index ->
            val point = location().apply {
                latitude = 5.0 + index
                time = System.currentTimeMillis() - index
            }
            assertTrue(LocationSessionStorage.appendIfActive(context, point))
        }

        val points = JSONArray(prefs.getString("location_session_points", "[]"))
        assertEquals(LocationSessionStorage.MAX_POINTS, points.length())
        assertEquals(8.0, points.getJSONObject(0).getDouble("latitude"), 0.0)
        LocationSessionStorage.clear(context)
        prefs.edit().remove("location_session_retention").commit()
    }

}
