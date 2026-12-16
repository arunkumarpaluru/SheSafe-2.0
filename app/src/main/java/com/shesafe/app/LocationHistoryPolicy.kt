package com.shesafe.app

/**
 * Prevents delayed or duplicate provider callbacks from moving the locally
 * retained journey trail backwards in time.
 */
object LocationHistoryPolicy {
    fun accepts(previousCapturedAtMillis: Long?, nextCapturedAtMillis: Long): Boolean =
        nextCapturedAtMillis > 0L &&
            (previousCapturedAtMillis == null || nextCapturedAtMillis > previousCapturedAtMillis)
}
