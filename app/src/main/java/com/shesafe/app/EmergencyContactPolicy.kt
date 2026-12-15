package com.shesafe.app

data class ContactValidationResult(
    val name: String,
    val phone: String,
    val error: String?
)

object EmergencyContactPolicy {
    fun validate(name: String, phone: String, existingPhones: List<String>): ContactValidationResult {
        val normalizedName = name.trim().replace(Regex("\\s+"), " ")
        val rawPhone = phone.trim()
        val digits = rawPhone.filter { it in '0'..'9' }
        val validFormat = rawPhone.matches(Regex("^\\+?[0-9 ()-]{7,24}$"))
        val normalizedPhone = (if (rawPhone.startsWith("+")) "+" else "") + digits
        val error = when {
            normalizedName.isBlank() -> "Enter a contact name."
            normalizedName.any { Character.isISOControl(it) || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' } -> "Contact name contains unsupported control characters."
            normalizedName.length > 60 -> "Contact name must be 60 characters or fewer."
            !validFormat || digits.length !in 7..15 -> "Enter 7–15 digits with an optional leading +; spaces, hyphens and parentheses are allowed."
            existingPhones.any { existing -> existing.filter { it in '0'..'9' } == digits } -> "This phone number is already saved."
            else -> null
        }
        return ContactValidationResult(normalizedName, normalizedPhone, error)
    }
    fun hasExactlyOnePrimary(contactCount: Int, primaryCount: Int): Boolean =
        contactCount in 1..5 && primaryCount == 1
}
