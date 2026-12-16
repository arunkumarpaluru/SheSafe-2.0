package com.shesafe.app

/**
 * Bounds locally retained SOS history. A lower limit removes the oldest events first.
 */
internal object HistoryRetentionPolicy {
    val supportedLimits = listOf(10, 25, 50, 100)
    const val DEFAULT_LIMIT = 100

    fun normalize(requested: Int): Int =
        requested.takeIf { it in supportedLimits } ?: DEFAULT_LIMIT

    fun shouldRemoveOldest(currentCount: Int, requestedLimit: Int): Boolean =
        currentCount > 0 && currentCount > normalize(requestedLimit)
}
