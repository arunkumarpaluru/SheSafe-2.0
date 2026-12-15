package com.shesafe.app

import android.content.Context
import android.location.Location
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes location writes with privacy deletion so a late GPS callback cannot
 * recreate deleted points or re-enable a session after the user clears local data.
 */
object LocationSessionStorage {
    private const val MAX_POINTS = 500

    @Synchronized
    fun appendIfActive(context: Context, location: Location): Boolean {
        if (!location.latitude.isFinite() || !location.longitude.isFinite() ||
            location.latitude !in -90.0..90.0 || location.longitude !in -180.0..180.0 ||
            !LocationSnapshotPolicy.isShareable(location.time, System.currentTimeMillis())) return false
        val prefs = SecureStorage.preferences(context)
        if (!prefs.getBoolean("location_session_active", false)) return false
        // Preserve existing history on corruption; never replace unreadable data with a new empty array.
        val points = try { JSONArray(prefs.getString("location_session_points", "[]") ?: "[]") }
        catch (_: Exception) { return false }
        points.put(
            JSONObject()
                .put("latitude", location.latitude)
                .put("longitude", location.longitude)
                .put("capturedAt", location.time)
                .put(
                    "accuracyMeters",
                    if (location.hasAccuracy() && location.accuracy.isFinite() && location.accuracy >= 0f) {
                        location.accuracy.toDouble()
                    } else JSONObject.NULL
                )
        )
        val retention = prefs.getInt("location_session_retention", MAX_POINTS).coerceIn(10, MAX_POINTS)
        while (points.length() > retention) points.remove(0)
        return prefs.edit()
            .putString("location_session_points", points.toString())
            .putLong("location_session_last_fix", location.time)
            .commit()
    }

    /** Atomically enables a user-started session against concurrent privacy clearing. */
    @Synchronized
    fun activate(context: Context): Boolean =
        SecureStorage.preferences(context).edit().putBoolean("location_session_active", true).commit()

    /** Stops collection while retaining the user's already captured history. */
    @Synchronized
    fun deactivate(context: Context): Boolean =
        SecureStorage.preferences(context).edit().putBoolean("location_session_active", false).commit()

    /**
     * Updates retention and trims history in one serialized commit. If stored
     * history is corrupt, preserve it rather than replacing it with an empty list.
     */
    @Synchronized
    fun updateRetention(context: Context, requestedRetention: Int): Boolean {
        val retention = requestedRetention.coerceIn(10, MAX_POINTS)
        val prefs = SecureStorage.preferences(context)
        val points = try {
            JSONArray(prefs.getString("location_session_points", "[]") ?: "[]")
        } catch (_: Exception) {
            return false
        }
        while (points.length() > retention) points.remove(0)
        return prefs.edit()
            .putInt("location_session_retention", retention)
            .putString("location_session_points", points.toString())
            .commit()
    }

    /** Stops future callback writes before deleting retained coordinates. */
    @Synchronized
    fun clear(context: Context): Boolean =
        SecureStorage.preferences(context).edit()
            .putBoolean("location_session_active", false)
            .remove("location_session_points")
            .remove("location_session_last_fix")
            .commit()
}
