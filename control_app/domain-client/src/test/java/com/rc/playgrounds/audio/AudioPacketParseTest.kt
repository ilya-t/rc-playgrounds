package com.rc.playgrounds.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.DatagramPacket
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
class AudioPacketParseTest {
    @Test
    fun `parse reads timestamp and opus frame after the header`() {
        val timestampUs = 0x0102030405060708L
        val opus = byteArrayOf(0x11, 0x22, 0x33)
        val bytes = packetBytes(sequence = 0x01020304, timestampUs = timestampUs, opus = opus)

        val frame = parsePacket(DatagramPacket(bytes, bytes.size))

        assertEquals(timestampUs, frame?.timestampUs)
        assertArrayEquals(opus, frame?.opus)
    }

    @Test
    fun `short packets and header only packets are rejected`() {
        assertNull(parsePacket(DatagramPacket(ByteArray(11), 11)))
        assertNull(parsePacket(DatagramPacket(ByteArray(12), 12)))
    }

    private fun packetBytes(sequence: Int, timestampUs: Long, opus: ByteArray): ByteArray {
        val bytes = ByteArray(12 + opus.size)
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(sequence)
        buffer.putLong(timestampUs)
        buffer.put(opus)
        return bytes
    }
}
