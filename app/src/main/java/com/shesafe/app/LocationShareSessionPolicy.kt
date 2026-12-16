package com.shesafe.app

import java.net.URI

/** Validates the server-issued temporary guardian link before it is exposed to the UI. */
internal object LocationShareSessionPolicy {
    private const val MAX_EXPIRY_SKEW_MS = 5 * 60 * 1000L

    fun isExpired(expiresAtMillis: Long, nowMillis: Long): Boolean =
        expiresAtMillis <= 0L || nowMillis <= 0L || expiresAtMillis <= nowMillis

    fun hasUsableLocalMetadata(sessionId: String?, expiresAtMillis: Long, nowMillis: Long): Boolean =
        sessionId != null &&
            sessionId.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")) &&
            !isExpired(expiresAtMillis, nowMillis)

    fun parseExpiryMillis(value: Any?): Long? = when (value) {
        is Double -> value.takeIf {
            it.isFinite() && it >= 0.0 && it < Long.MAX_VALUE.toDouble() && it % 1.0 == 0.0
        }?.toLong()
        is Number -> value.toString()
            .takeIf { it.matches(Regex("^[0-9]+$")) }
            ?.toLongOrNull()
        else -> null
    }

    fun isValid(
        sessionId: String,
        shareUrl: String,
        expiresAtMillis: Long,
        nowMillis: Long,
        requestedExpiryMinutes: Int,
        expectedHost: String
    ): Boolean {
        if (!GuardianRevocationQueuePolicy.isValidSessionId(sessionId)) return false
        if (nowMillis <= 0L || expiresAtMillis <= nowMillis) return false
        if (requestedExpiryMinutes !in 5..1440) return false
        val maxDuration = requestedExpiryMinutes.toLong() * 60_000L
        if (nowMillis > Long.MAX_VALUE - maxDuration - MAX_EXPIRY_SKEW_MS) return false
        if (expiresAtMillis > nowMillis + maxDuration + MAX_EXPIRY_SKEW_MS) return false
        val uri = try { URI(shareUrl) } catch (_: Exception) { return false }
        val fragment = uri.rawFragment ?: return false
        return uri.scheme?.equals("https", ignoreCase = true) == true &&
            expectedHost.isNotBlank() && uri.host?.equals(expectedHost, ignoreCase = true) == true &&
            uri.rawPath == "/share.html" && uri.rawQuery == null && uri.userInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            fragment.matches(Regex("^[A-Za-z0-9_-]{43}$"))
    }
}
