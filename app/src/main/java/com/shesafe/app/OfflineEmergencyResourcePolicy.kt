package com.shesafe.app

/** Pure validation for user-maintained offline emergency-service entries. */
object OfflineEmergencyResourcePolicy {
    const val MAX_RESOURCES = 100
    const val MAX_NAME_LENGTH = 80
    const val MAX_CATEGORY_LENGTH = 40
    const val MAX_ADDRESS_LENGTH = 200
    const val MAX_PHONE_LENGTH = 24

    fun validationError(
        name: String,
        category: String,
        address: String,
        phone: String,
        latitude: String,
        longitude: String,
        existingCount: Int
    ): String? {
        val cleanName = name.trim()
        val cleanCategory = category.trim()
        val cleanAddress = address.trim()
        val cleanPhone = phone.trim()
        if (cleanName.isBlank() || cleanCategory.isBlank() || cleanAddress.isBlank()) {
            return "Enter a service name, category and address."
        }
        if (cleanName.length > MAX_NAME_LENGTH || cleanCategory.length > MAX_CATEGORY_LENGTH ||
            cleanAddress.length > MAX_ADDRESS_LENGTH
        ) {
            return "Service name, category or address exceeds its allowed length."
        }
        if (listOf(cleanName, cleanCategory, cleanAddress).any { value ->
                value.any { Character.isISOControl(it) || it in '\\u202A'..'\\u202E' || it in '\\u2066'..'\\u2069' }
            }
        ) {
            return "Remove unsupported control characters from the service details."
        }
        if (cleanPhone.length > MAX_PHONE_LENGTH ||
            (cleanPhone.isNotEmpty() && (
                cleanPhone.any { !(it in '0'..'9' || it in "+- ()") } ||
                    cleanPhone.count { it in '0'..'9' } !in 7..15
                ))
        ) {
            return "Enter 7–15 phone digits with optional +, spaces, hyphens or parentheses."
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
}
