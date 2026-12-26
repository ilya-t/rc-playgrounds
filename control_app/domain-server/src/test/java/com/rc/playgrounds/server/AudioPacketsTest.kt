package com.rc.playgrounds.server

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioPacketsTest {
    @Test
    fun `packet is big endian sequence timestamp and opus frame`() {
        val sequence = 0x01020304
        val timestampUs = 0x0102030405060708L
        val opus = byteArrayOf(0x11, 0x22, 0x33)

        val packet = AudioPackets.packet(sequence, timestampUs, opus)

        assertEquals(AudioPackets.HEADER_SIZE + opus.size, packet.size)
        val buffer = ByteBuffer.wrap(packet).order(ByteOrder.BIG_ENDIAN)
        assertEquals(sequence, buffer.int)
        assertEquals(timestampUs, buffer.long)
        val payload = ByteArray(opus.size)
        buffer.get(payload)
        assertArrayEquals(opus, payload)
        assertEquals(
            byteArrayOf(
                0x01, 0x02, 0x03, 0x04,
                0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08,
                0x11, 0x22, 0x33,
            ).toList(),
            packet.toList(),
        )
    }
}
