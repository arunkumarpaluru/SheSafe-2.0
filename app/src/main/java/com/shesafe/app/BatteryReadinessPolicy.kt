package com.shesafe.app

data class BatteryReadiness(val label: String, val detail: String)

object BatteryReadinessPolicy {
    fun assess(rawPercent: Int): BatteryReadiness = when {
        rawPercent !in 0..100 -> BatteryReadiness("Unknown", "Android did not report a valid battery percentage")
        rawPercent <= 15 -> BatteryReadiness("$rawPercent% · Critical", "Battery is critically low; connect a charger when safe")
        rawPercent <= 30 -> BatteryReadiness("$rawPercent% · Low", "Battery is low; consider charging before relying on background reminders")
        else -> BatteryReadiness("$rawPercent%", "Battery level reported by Android")
    }
}

data class PowerSaverReadiness(val label: String, val detail: String)

object PowerSaverReadinessPolicy {
    fun assess(active: Boolean): PowerSaverReadiness = if (active) {
        PowerSaverReadiness("Active", "Power saving is enabled and may defer background reminders or activity")
    } else {
        PowerSaverReadiness("Off", "Android power saver is not currently enabled")
    }
}
