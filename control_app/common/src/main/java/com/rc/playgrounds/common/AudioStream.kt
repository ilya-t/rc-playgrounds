package com.rc.playgrounds.common

data class AudioStream(
    val bitrateKbps: Int,
) {
    companion object {
        fun valid(bitrateKbps: Int): AudioStream? {
            if (bitrateKbps <= 0) {
                return null
            }
            return AudioStream(bitrateKbps)
        }
    }
}
