package com.shesafe.app

import android.media.MediaDataSource

/**
 * Read-only in-memory source for decrypted evidence audio.
 *
 * Audio bytes are held only in memory for the lifetime of playback. This avoids
 * writing decrypted evidence to a plaintext cache or shared-storage file.
 */
class EvidenceAudioMediaDataSource(
    private val audioBytes: ByteArray
) : MediaDataSource() {

    override fun getSize(): Long = audioBytes.size.toLong()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0L || offset < 0 || size < 0 || offset > buffer.size - size) {
            return -1
        }
        if (position >= audioBytes.size) return -1

        val available = audioBytes.size - position.toInt()
        val count = minOf(size, available)
        audioBytes.copyInto(
            destination = buffer,
            destinationOffset = offset,
            startIndex = position.toInt(),
            endIndex = position.toInt() + count
        )
        return count
    }

    override fun close() = Unit
}
