package com.shesafe.app

/** Pure bounded queue semantics for deferred remote guardian-share revocations. */
internal object GuardianRevocationQueuePolicy {
    const val MAX_PENDING = 100

    fun normalize(sessionIds: List<String>): List<String> =
        sessionIds.filter { GuardianShareRevocationScheduler.isValidSessionId(it) }
            .distinct()
            .take(MAX_PENDING)

    fun add(sessionIds: List<String>, sessionId: String): List<String>? {
        if (!GuardianShareRevocationScheduler.isValidSessionId(sessionId)) return null
        val safe = normalize(sessionIds)
        if (sessionId in safe) return safe
        if (safe.size >= MAX_PENDING) return null
        return safe + sessionId
    }

    fun remove(sessionIds: List<String>, sessionId: String): List<String> =
        normalize(sessionIds).filterNot { it == sessionId }
}
