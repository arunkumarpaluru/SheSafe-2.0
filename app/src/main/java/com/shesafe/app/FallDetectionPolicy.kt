package com.shesafe.app

/**
 * Conservative foreground fall-candidate heuristic.
 * A candidate requires free-fall, impact, then a period of low movement.
 * It is not a medical or crash detector and never initiates SOS itself.
 */
class FallDetectionPolicy(
    private val freeFallThreshold: Float = 3.0f,
    private val impactThreshold: Float = 22.0f,
    private val freeFallWindowMs: Long = 1_500L,
    private val inactivityWindowMs: Long = 8_000L,
    private val movementDelta: Float = 3.5f
) {
    private var freeFallAt: Long? = null
    private var impactAt: Long? = null
    private var lastMovementAt: Long = 0L
    private var lastMagnitude: Float = 9.81f
    private var candidateReported = false

    fun reset() {
        freeFallAt = null
        impactAt = null
        lastMovementAt = 0L
        lastMagnitude = 9.81f
        candidateReported = false
    }

    fun onAcceleration(magnitude: Float, now: Long): Boolean {
        if (!magnitude.isFinite() || magnitude < 0f) return false
        val impact = impactAt
        if (impact == null) {
            if (magnitude < freeFallThreshold) {
                freeFallAt = now
                return false
            }
            val freeFall = freeFallAt
            if (magnitude >= impactThreshold && freeFall != null &&
                now >= freeFall && now - freeFall <= freeFallWindowMs) {
                impactAt = now
                lastMovementAt = now
                lastMagnitude = magnitude
                return false
            }
            if (freeFall != null && now - freeFall > freeFallWindowMs) freeFallAt = null
            return false
        }

        if (candidateReported) return false
        if (kotlin.math.abs(magnitude - lastMagnitude) >= movementDelta ||
            kotlin.math.abs(magnitude - 9.81f) >= movementDelta) {
            lastMovementAt = now
        }
        lastMagnitude = magnitude
        if (now >= impact && now - lastMovementAt >= inactivityWindowMs) {
            candidateReported = true
            return true
        }
        return false
    }
}
