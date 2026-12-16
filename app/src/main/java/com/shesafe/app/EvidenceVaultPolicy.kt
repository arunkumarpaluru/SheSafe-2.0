package com.shesafe.app

/** Size limits for encrypted evidence files, checked before allocating file contents. */
internal object EvidenceVaultPolicy {
    const val MAX_PLAINTEXT_BYTES = 48L * 1024L * 1024L
    const val MAX_ENCRYPTED_BYTES = 50L * 1024L * 1024L
    private const val MIN_ENCRYPTED_BYTES = 29L // one-byte IV length + 12-byte IV + 16-byte GCM tag

    fun isAllowedPlaintextSize(size: Long): Boolean =
        size in 1L..MAX_PLAINTEXT_BYTES

    fun isAllowedEncryptedFileSize(size: Long): Boolean =
        size in MIN_ENCRYPTED_BYTES..MAX_ENCRYPTED_BYTES
}
