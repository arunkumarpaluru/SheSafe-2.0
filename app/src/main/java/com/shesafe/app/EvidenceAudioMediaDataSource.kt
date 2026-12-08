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
    private var closed = false

    @Synchronized
    override fun getSize(): Long = if (closed) -1L else audioBytes.size.toLong()

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (closed || position < 0L || offset < 0 || size < 0 || offset > buffer.size - size) {
            return -1
        }
        if (size == 0) return 0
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
        if (closed) return
        audioBytes.fill(0)
        closed = true
    }
}
