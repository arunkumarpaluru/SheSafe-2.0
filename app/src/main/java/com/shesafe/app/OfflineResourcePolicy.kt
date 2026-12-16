package com.shesafe.app

/** Validation shared by saved offline-resource entry and cache loading. */
internal object OfflineResourcePolicy {
    fun isValidPhone(value: String): Boolean {
        if (value.isBlank()) return true
        if (!value.matches(Regex("^[+0-9 ()-]{7,24}$"))) return false
        return value.count { it in '0'..'9' } in 7..15
    }
}
