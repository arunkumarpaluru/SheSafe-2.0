package com.shesafe.app

import java.util.concurrent.TimeUnit

/** Bounds persisted Safe Journey labels and validates ETA arithmetic before scheduling. */
internal object SafeJourneyInputPolicy {
    const val MAX_DESTINATION_LENGTH = 80
    const val MIN_DURATION_MINUTES = 1
    const val MAX_DURATION_MINUTES = 1440

    data class Schedule(val destination: String, val etaMillis: Long)

    fun normalizeDestination(value: String?): String =
        value.orEmpty().trim().ifBlank { "your destination" }.take(MAX_DESTINATION_LENGTH)

    fun schedule(destination: String?, minutes: Int, nowMillis: Long): Schedule? {
        if (minutes !in MIN_DURATION_MINUTES..MAX_DURATION_MINUTES || nowMillis < 0L) return null
        val duration = TimeUnit.MINUTES.toMillis(minutes.toLong())
        val eta = try { Math.addExact(nowMillis, duration) } catch (_: ArithmeticException) { return null }
        return Schedule(normalizeDestination(destination), eta)
    }
}
