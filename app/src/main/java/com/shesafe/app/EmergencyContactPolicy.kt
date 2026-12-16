package com.shesafe.app

data class EmergencyContact(val id: String, val name: String, val phone: String, val primary: Boolean)

data class ContactValidationResult(
    val name: String,
    val phone: String,
    val error: String?
)

object EmergencyContactPolicy {
    const val MAX_STORED_CANDIDATES = 100

    fun validate(name: String, phone: String, existingPhones: List<String>): ContactValidationResult {
        val normalizedName = buildString {
            name.codePoints().forEach { codePoint ->
                when {
                    Character.getType(codePoint) == Character.FORMAT.toInt() &&
                        codePoint !in setOf(0x200C, 0x200D) -> append(' ')
                    Character.isISOControl(codePoint) -> append(' ')
                    else -> appendCodePoint(codePoint)
                }
            }
        }.trim().replace(Regex("\\s+"), " ")
        val rawPhone = phone.trim()
        val digits = rawPhone.filter { it in '0'..'9' }
        val validFormat = rawPhone.matches(Regex("^\\+?[0-9 ()-]{7,24}$"))
        val normalizedPhone = (if (rawPhone.startsWith("+")) "+" else "") + digits
        val error = when {
            normalizedName.isBlank() -> "Enter a contact name."
            normalizedName.codePointCount(0, normalizedName.length) > 60 -> "Contact name must be 60 characters or fewer."
            !validFormat || digits.length !in 7..15 -> "Enter 7–15 digits with an optional leading +; spaces, hyphens and parentheses are allowed."
            existingPhones.any { existing -> existing.filter { it in '0'..'9' } == digits } -> "This phone number is already saved."
            else -> null
        }
        return ContactValidationResult(normalizedName, normalizedPhone, error)
    }

    /** Repairs legacy contact data without allowing malformed entries to block the valid ones. */
    fun normalizeStoredContacts(contacts: List<EmergencyContact>): List<EmergencyContact> {
        val normalized = mutableListOf<EmergencyContact>()
        contacts.take(MAX_STORED_CANDIDATES).forEach { candidate ->
            if (normalized.size >= 5) return@forEach
            if (!candidate.id.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$"))) return@forEach
            val normalizedId = candidate.id.lowercase()
            if (normalized.any { it.id == normalizedId }) return@forEach
            val result = validate(candidate.name, candidate.phone, normalized.map { it.phone })
            if (result.error != null) return@forEach
            normalized += EmergencyContact(
                normalizedId,
                result.name,
                result.phone,
                candidate.primary && normalized.none { it.primary }
            )
        }
        return normalized
    }

    fun hasExactlyOnePrimary(contactCount: Int, primaryCount: Int): Boolean =
        contactCount in 1..5 && primaryCount == 1
}
