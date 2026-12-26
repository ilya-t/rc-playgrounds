package com.rc.playgrounds.server

internal object AudioPackets {
    const val HEADER_SIZE = 12

    fun packet(sequence: Int, timestampUs: Long, frame: ByteArray): ByteArray {
        val packet = ByteArray(HEADER_SIZE + frame.size)
        packet[0] = (sequence ushr 24).toByte()
        packet[1] = (sequence ushr 16).toByte()
        packet[2] = (sequence ushr 8).toByte()
        packet[3] = sequence.toByte()
        packet[4] = (timestampUs ushr 56).toByte()
        packet[5] = (timestampUs ushr 48).toByte()
        packet[6] = (timestampUs ushr 40).toByte()
        packet[7] = (timestampUs ushr 32).toByte()
        packet[8] = (timestampUs ushr 24).toByte()
        packet[9] = (timestampUs ushr 16).toByte()
        packet[10] = (timestampUs ushr 8).toByte()
        packet[11] = timestampUs.toByte()
        System.arraycopy(frame, 0, packet, HEADER_SIZE, frame.size)
        return packet
    }
}
