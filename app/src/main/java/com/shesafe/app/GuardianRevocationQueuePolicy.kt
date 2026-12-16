package com.shesafe.app

/** Pure bounded queue semantics for deferred remote guardian-share revocations. */
internal object GuardianRevocationQueuePolicy {
    const val MAX_PENDING = 100

    fun isValidQueueSize(size: Int): Boolean = size in 0..MAX_PENDING

    fun isValidSessionId(value: String): Boolean =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")
            .matches(value)

    fun normalize(sessionIds: List<String>): List<String> =
        sessionIds.filter { isValidSessionId(it) }
            .distinct()
            .take(MAX_PENDING)

    fun add(sessionIds: List<String>, sessionId: String): List<String>? {
        if (!isValidSessionId(sessionId)) return null
        val safe = normalize(sessionIds)
        if (sessionId in safe) return safe
        if (safe.size >= MAX_PENDING) return null
        return safe + sessionId
    }

    fun remove(sessionIds: List<String>, sessionId: String): List<String> =
        normalize(sessionIds).filterNot { it == sessionId }
}
