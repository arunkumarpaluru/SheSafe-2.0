package com.shesafe.app

/** Conservative size limits for encrypted, locally retained evidence media. */
internal object EvidenceVaultPolicy {
    const val MAX_PHOTO_BYTES = 12 * 1024 * 1024
    const val MAX_AUDIO_BYTES = 20 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION = 4096
    const val MAX_TOTAL_STORAGE_BYTES = 100L * 1024L * 1024L
    const val ENCRYPTED_FILE_OVERHEAD_BYTES = 64
    const val MAX_ENCRYPTED_FILE_BYTES = MAX_AUDIO_BYTES + ENCRYPTED_FILE_OVERHEAD_BYTES

    fun isValidPhotoDimensions(width: Int, height: Int): Boolean =
        width in 1..MAX_IMAGE_DIMENSION && height in 1..MAX_IMAGE_DIMENSION

    fun isValidPhotoBytes(size: Int): Boolean = size in 1..MAX_PHOTO_BYTES
    fun isValidAudioBytes(size: Int): Boolean = size in 1..MAX_AUDIO_BYTES

    fun isValidEncryptedFileSize(size: Long): Boolean =
        size > ENCRYPTED_FILE_OVERHEAD_BYTES && size <= MAX_ENCRYPTED_FILE_BYTES.toLong()

    fun isValidEncryptedPhotoFileSize(size: Long): Boolean =
        size > ENCRYPTED_FILE_OVERHEAD_BYTES &&
            size <= MAX_PHOTO_BYTES.toLong() + ENCRYPTED_FILE_OVERHEAD_BYTES

    fun isValidEncryptedAudioFileSize(size: Long): Boolean =
        size > ENCRYPTED_FILE_OVERHEAD_BYTES &&
            size <= MAX_AUDIO_BYTES.toLong() + ENCRYPTED_FILE_OVERHEAD_BYTES

    fun isValidIvSize(size: Int): Boolean = size in 12..16

    fun isTemporaryAudioFileName(name: String): Boolean =
        name.length <= 128 &&
            Regex("^evidence_audio_[0-9]{1,19}\\.m4a$").matches(name)

    fun isEncryptedAudioFileName(name: String): Boolean =
        Regex("^evidence_audio_[0-9]{1,19}_[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}\\.enc$")
            .matches(name)

    fun isEncryptedPhotoFileName(name: String): Boolean =
        Regex("^evidence_[0-9]{1,19}_[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-4[0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}\\.enc$")
            .matches(name)

    fun isEncryptedEvidenceFileName(name: String): Boolean =
        isEncryptedAudioFileName(name) || isEncryptedPhotoFileName(name)

    fun isValidEncryptedEvidenceFile(name: String, size: Long): Boolean = when {
        isEncryptedPhotoFileName(name) -> isValidEncryptedPhotoFileSize(size)
        isEncryptedAudioFileName(name) -> isValidEncryptedAudioFileSize(size)
        else -> false
    }

    fun canStoreAdditionalBytes(existingBytes: Long, incomingBytes: Long): Boolean =
        existingBytes >= 0L && incomingBytes > 0L &&
            existingBytes <= MAX_TOTAL_STORAGE_BYTES - incomingBytes
}
