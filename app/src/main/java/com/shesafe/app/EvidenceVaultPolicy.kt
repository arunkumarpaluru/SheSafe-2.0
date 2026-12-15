package com.shesafe.app

/** Conservative size limits for encrypted, locally retained evidence media. */
internal object EvidenceVaultPolicy {
    const val MAX_PHOTO_BYTES = 12 * 1024 * 1024
    const val MAX_AUDIO_BYTES = 20 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION = 4096
    const val ENCRYPTED_FILE_OVERHEAD_BYTES = 64
    const val MAX_ENCRYPTED_FILE_BYTES = MAX_AUDIO_BYTES + ENCRYPTED_FILE_OVERHEAD_BYTES

    fun isValidPhotoDimensions(width: Int, height: Int): Boolean =
        width in 1..MAX_IMAGE_DIMENSION && height in 1..MAX_IMAGE_DIMENSION

    fun isValidPhotoBytes(size: Int): Boolean = size in 1..MAX_PHOTO_BYTES
    fun isValidAudioBytes(size: Int): Boolean = size in 1..MAX_AUDIO_BYTES

    fun isValidEncryptedFileSize(size: Long): Boolean =
        size > ENCRYPTED_FILE_OVERHEAD_BYTES && size <= MAX_ENCRYPTED_FILE_BYTES.toLong()

    fun isValidIvSize(size: Int): Boolean = size in 12..16
}
