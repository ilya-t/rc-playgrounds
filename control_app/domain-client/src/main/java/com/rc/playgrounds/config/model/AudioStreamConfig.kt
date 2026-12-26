package com.rc.playgrounds.config.model

import com.rc.playgrounds.common.AudioStream
import com.rc.playgrounds.config.env.applyEnv
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AudioStreamConfig(
    @SerialName("bitrate_kbps")
    private val bitrateKbps: String,
) {
    fun resolve(env: Map<String, String>): AudioStream? {
        val bitrateKbps = bitrateKbps.applyEnv(env).toIntOrNull() ?: return null
        return AudioStream.valid(bitrateKbps)
    }
}
