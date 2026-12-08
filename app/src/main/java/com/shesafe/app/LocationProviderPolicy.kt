package com.shesafe.app

/** Chooses an available provider without claiming a session can run without one. */
object LocationProviderPolicy {
    enum class Provider { GPS, NETWORK }

    fun select(
        hasFinePermission: Boolean,
        gpsEnabled: Boolean,
        hasCoarsePermission: Boolean,
        networkEnabled: Boolean
    ): Provider? = when {
        hasFinePermission && gpsEnabled -> Provider.GPS
        hasCoarsePermission && networkEnabled -> Provider.NETWORK
        else -> null
    }
}
