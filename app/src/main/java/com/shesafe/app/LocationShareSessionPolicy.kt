package com.shesafe.app

import java.net.URI

/** Validates the server-issued temporary guardian link before it is exposed to the UI. */
internal object LocationShareSessionPolicy {
    private const val MAX_EXPIRY_SKEW_MS = 5 * 60 * 1000L

    fun parseExpiryMillis(value: Any?): Long? {
        if (value !is Number) return null
        return value.toString()
            .takeIf { it.matches(Regex("^[0-9]+$")) }
            ?.toLongOrNull()
    }

    fun isValid(
        sessionId: String,
        shareUrl: String,
        expiresAtMillis: Long,
        nowMillis: Long,
        requestedExpiryMinutes: Int
    ): Boolean {
        if (!GuardianRevocationQueuePolicy.isValidSessionId(sessionId)) return false
        if (nowMillis <= 0L || expiresAtMillis <= nowMillis) return false
        if (requestedExpiryMinutes !in 5..1440) return false
        val maxDuration = requestedExpiryMinutes.toLong() * 60_000L
        if (nowMillis > Long.MAX_VALUE - maxDuration - MAX_EXPIRY_SKEW_MS) return false
        if (expiresAtMillis > nowMillis + maxDuration + MAX_EXPIRY_SKEW_MS) return false
        val uri = try { URI(shareUrl) } catch (_: Exception) { return false }
        return uri.scheme.equals("https", ignoreCase = true) &&
            !uri.host.isNullOrBlank() && uri.userInfo == null
    }
}
