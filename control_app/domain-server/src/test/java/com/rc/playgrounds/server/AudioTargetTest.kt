package com.rc.playgrounds.server

import com.rc.playgrounds.common.ControlSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AudioTargetTest {
    @Test
    fun `target copies address and port from the control signal`() {
        assertEquals(
            AudioTarget("10.0.0.2", 12348),
            parseAudioTarget(signal(clientAddr = "10.0.0.2", audioPort = 12348)),
        )
    }

    @Test
    fun `missing address or port does not invent a target`() {
        assertNull(parseAudioTarget(signal(audioPort = 12348)))
        assertNull(parseAudioTarget(signal(clientAddr = "10.0.0.2", audioPort = null)))
    }

    private fun signal(
        clientAddr: String = "",
        audioPort: Int? = null,
    ): ControlSignal {
        return ControlSignal(
            pitch = 0f,
            yaw = 0f,
            steer = 0f,
            long = 0f,
            streamCmd = "",
            streamCmdHash = "",
            clientAddr = clientAddr,
            audioPort = audioPort,
        )
    }
}
