package com.shesafe.app

/** Input bounds for the local-only simulated incoming-call screen. */
internal object FakeCallPolicy {
    fun normalizeDelaySeconds(seconds: Int): Int = seconds.coerceIn(0, 60)
    fun normalizeCallerName(name: String): String = name.trim().take(40)
}
