package com.shesafe.app

import android.media.MediaDataSource

/**
 * Read-only in-memory source for decrypted evidence audio.
 *
 * Audio bytes are held only in memory for the lifetime of playback. Closing the
 * source clears the byte buffer so decrypted audio is not retained after playback.
 */
class EvidenceAudioMediaDataSource(
    private val audioBytes: ByteArray
) : MediaDataSource() {

    @Synchronized
    override fun getSize(): Long = audioBytes.size.toLong()

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0L || offset < 0 || size < 0 || offset > buffer.size - size) {
            return -1
        }
        if (position >= audioBytes.size) return -1

        val start = position.toInt()
        val count = minOf(size, audioBytes.size - start)
        audioBytes.copyInto(
            destination = buffer,
            destinationOffset = offset,
            startIndex = start,
            endIndex = start + count
        )
        return count
    }

    @Synchronized
    override fun close() {
        audioBytes.fill(0)
    }
}
