package com.shesafe.app

/** Pure validation for user-maintained offline emergency-service entries. */
object OfflineEmergencyResourcePolicy {
    fun validationError(
        name: String,
        category: String,
        address: String,
        phone: String,
        latitude: String,
        longitude: String,
        existingCount: Int
    ): String? {
        if (name.isBlank() || category.isBlank() || address.isBlank()) {
            return "Enter a service name, category and address."
        }
        if (phone.isNotBlank() && phone.any { !(it in '0'..'9' || it in "+- ()") }) {
            return "Check the phone number format."
        }
        if (latitude.isNotBlank() || longitude.isNotBlank()) {
            val lat = latitude.toDoubleOrNull()
            val lon = longitude.toDoubleOrNull()
            if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite() ||
                lat !in -90.0..90.0 || lon !in -180.0..180.0
            ) {
                return "Enter valid latitude and longitude together, or leave both blank."
            }
        }
        if (existingCount < 0) {
            return "The offline resource count is invalid. Reload the list and try again."
        }
        if (existingCount >= MAX_RESOURCES) {
            return "The offline list is full (100 entries). Delete an entry before adding another."
        }
        return null
    }

    const val MAX_RESOURCES = 100
}
