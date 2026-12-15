package com.shesafe.app

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Cryptographic primitives and deterministic lockout policy for local emergency PINs.
 * Callers must persist the returned salt/hash only in SecureStorage; never persist a PIN.
 */
object EmergencyPinSecurity {
    const val MIN_PIN_LENGTH = 6
    const val MAX_PIN_LENGTH = 12
    const val PBKDF2_ITERATIONS = 210_000
    const val HASH_BITS = 256

    data class PinVerifier(val salt: ByteArray, val hash: ByteArray)

    fun validate(pin: CharArray): Boolean =
        pin.size in MIN_PIN_LENGTH..MAX_PIN_LENGTH && pin.all { it in '0'..'9' }

    /** Fail closed if secure preferences cannot be read; SOS remains a separate gate action. */
    fun shouldUnlockWithoutPin(secureStorageAvailable: Boolean, pinConfigured: Boolean): Boolean =
        secureStorageAvailable && !pinConfigured

    fun createVerifier(pin: CharArray, salt: ByteArray = randomSalt()): PinVerifier {
        require(validate(pin)) { "PIN must contain 6–12 digits." }
        require(salt.size >= 16) { "Salt must contain at least 128 bits." }
        return PinVerifier(salt.copyOf(), derive(pin, salt))
    }

    fun verify(pin: CharArray, verifier: PinVerifier): Boolean {
        if (!validate(pin) || verifier.salt.size < 16 || verifier.hash.size != HASH_BITS / 8) return false
        val candidate = derive(pin, verifier.salt)
        return try {
            MessageDigest.isEqual(candidate, verifier.hash)
        } finally {
            candidate.fill(0)
        }
    }

    fun randomSalt(): ByteArray = ByteArray(16).also(SecureRandom()::nextBytes)

    private fun derive(pin: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin, salt, PBKDF2_ITERATIONS, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

/** Five failures cause a 30-second delay; repeated failures extend it up to 15 minutes. */
object EmergencyPinLockoutPolicy {
    const val FAILURE_THRESHOLD = 5
    const val BASE_LOCKOUT_MS = 30_000L
    const val MAX_LOCKOUT_MS = 15 * 60_000L

    data class State(val failures: Int, val lockedUntilMillis: Long)

    /** Normalize corrupt persisted values without weakening a valid future lockout. */
    fun normalize(state: State): State {
        val failures = state.failures.coerceAtLeast(0)
        val deadline = state.lockedUntilMillis.coerceAtLeast(0L)
        // A threshold-level failure count with a missing deadline is inconsistent.
        // Fail closed rather than interpreting a damaged record as an expired lockout.
        val safeDeadline = if (failures >= FAILURE_THRESHOLD && deadline == 0L) {
            Long.MAX_VALUE
        } else {
            deadline
        }
        return State(failures, safeDeadline)
    }

    fun recordFailure(state: State, nowMillis: Long): State {
        val failures = (state.failures.toLong() + 1L).coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        if (failures < FAILURE_THRESHOLD) return State(failures, state.lockedUntilMillis)
        val tier = (failures - FAILURE_THRESHOLD).coerceAtMost(5)
        val duration = (BASE_LOCKOUT_MS shl tier).coerceAtMost(MAX_LOCKOUT_MS)
        // A negative wall-clock value is invalid. Do not let it turn a required\n        // lockout into an apparently unlocked state.\n        val lockoutEnd = when {\n            nowMillis < 0L -> Long.MAX_VALUE\n            nowMillis > Long.MAX_VALUE - duration -> Long.MAX_VALUE\n            else -> nowMillis + duration\n        }
        return State(failures, maxOf(state.lockedUntilMillis, lockoutEnd))
    }

    fun remainingLockoutMillis(state: State, nowMillis: Long): Long =
        if (state.lockedUntilMillis <= nowMillis) 0L
        else if (nowMillis < 0L && state.lockedUntilMillis > Long.MAX_VALUE + nowMillis) Long.MAX_VALUE
        else state.lockedUntilMillis - nowMillis

    /** Ceiling division without overflowing when remainingMillis is Long.MAX_VALUE. */
    fun remainingLockoutSeconds(state: State, nowMillis: Long): Long {
        val remaining = remainingLockoutMillis(state, nowMillis)
        return remaining / 1_000L + if (remaining % 1_000L == 0L) 0L else 1L
    }

    fun recordSuccess(): State = State(0, 0L)
}
