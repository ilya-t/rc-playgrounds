package com.rc.playgrounds.config.model

import com.rc.playgrounds.common.AudioStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioStreamConfigTest {
    @Test
    fun `resolve substitutes the environment bitrate`() {
        val config = AudioStreamConfig("@{audio_bitrate_kbps}")
        assertEquals(
            AudioStream(32),
            config.resolve(mapOf("audio_bitrate_kbps" to "32")),
        )
    }

    @Test
    fun `zero bitrate disables the stream`() {
        val config = AudioStreamConfig("@{audio_bitrate_kbps}")
        assertNull(config.resolve(mapOf("audio_bitrate_kbps" to "0")))
    }

    @Test
    fun `negative and non numeric bitrates disable the stream`() {
        assertNull(AudioStreamConfig("-8").resolve(emptyMap()))
        assertNull(AudioStreamConfig("fast").resolve(emptyMap()))
        assertNull(AudioStreamConfig("@{missing}").resolve(emptyMap()))
    }
}
