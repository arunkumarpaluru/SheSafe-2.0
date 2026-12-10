package com.shesafe.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EvidenceAudioMediaDataSourceInstrumentedTest {

    @Test
    fun readsRequestedRangesAndReportsEndOfStream() {
        val sourceBytes = byteArrayOf(10, 20, 30, 40, 50)
        val source = EvidenceAudioMediaDataSource(sourceBytes)
        val output = ByteArray(6)

        assertEquals(5L, source.size)
        assertEquals(3, source.readAt(1L, output, 2, 3))
        assertArrayEquals(byteArrayOf(0, 0, 20, 30, 40, 0), output)
        assertEquals(-1, source.readAt(5L, output, 0, 1))
        source.close()
        assertEquals(-1L, source.size)
        assertEquals(-1, source.readAt(0L, output, 0, 1))
    }

    @Test
    fun zeroLengthReadReturnsZeroWithoutConsumingAudio() {
        val source = EvidenceAudioMediaDataSource(byteArrayOf(7, 8, 9))
        val output = ByteArray(3)

        assertEquals(0, source.readAt(0L, output, 0, 0))
        assertEquals(3, source.readAt(0L, output, 0, 3))
        assertArrayEquals(byteArrayOf(7, 8, 9), output)
        source.close()
    }

    @Test
    fun closeClearsDecryptedAudioBuffer() {
        val sourceBytes = byteArrayOf(1, 2, 3, 4)
        val source = EvidenceAudioMediaDataSource(sourceBytes)
        source.close()
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), sourceBytes)
        assertEquals(-1, source.readAt(0L, ByteArray(4), 0, 4))
    }
}
