package com.rc.playgrounds.common

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ControlSignalTest {
    @Test
    fun `round trip keeps axes and stream fields`() {
        val signal = ControlSignal(
            pitch = 0.5f,
            yaw = -1f,
            steer = 1f,
            long = 0f,
            streamCmd = "udp://10.0.0.2:5000",
            streamCmdHash = "abc",
            clientAddr = "10.0.0.2",
            telemetryPort = 12347,
        )

        val decoded = ControlSignal.fromJson(signal.toJson())

        assertEquals(signal, decoded)
    }

    @Test
    fun `missing axis is zero`() {
        val json = JSONObject()
            .put("pitch", 0.25)
            .put("steer", -0.5)
            .put("long", 0.5)

        val decoded = ControlSignal.fromJson(json)

        assertEquals(
            ControlSignal(
                pitch = 0.25f,
                yaw = 0f,
                steer = -0.5f,
                long = 0.5f,
                streamCmd = "",
                streamCmdHash = "",
            ),
            decoded,
        )
    }

    @Test
    fun `out of range axis is rejected`() {
        val json = JSONObject()
            .put("pitch", 0)
            .put("yaw", 0)
            .put("steer", 1.1)
            .put("long", 0)

        assertNull(ControlSignal.fromJson(json))
    }

    @Test
    fun `round trip keeps video stream`() {
        val signal = ControlSignal(
            pitch = 0f,
            yaw = 0f,
            steer = 0f,
            long = 0f,
            streamCmd = "udp://10.0.0.2:5000",
            streamCmdHash = "abc",
            videoStream = VideoStream(
                height = 600,
                frameRate = 30,
                rotation = 180,
                bitrate = 6000,
            ),
        )

        val decoded = ControlSignal.fromJson(signal.toJson())

        assertEquals(signal, decoded)
        assertEquals(600, decoded?.videoStream?.height)
        assertEquals(30, decoded?.videoStream?.frameRate)
        assertEquals(180, decoded?.videoStream?.rotation)
        assertEquals(6000, decoded?.videoStream?.bitrate)
    }

    @Test
    fun `missing video stream stays null`() {
        val json = JSONObject()
            .put("pitch", 0)
            .put("yaw", 0)
            .put("steer", 0)
            .put("long", 0)

        assertNull(ControlSignal.fromJson(json)?.videoStream)
    }

    @Test
    fun `invalid video stream does not reject the signal`() {
        val json = JSONObject()
            .put("pitch", 0)
            .put("yaw", 0)
            .put("steer", 0)
            .put("long", 0)
            .put(
                "video_stream",
                JSONObject()
                    .put("height", 600)
                    .put("frame_rate", 30)
                    .put("rotation", 45)
                    .put("bitrate", 6000),
            )

        val decoded = ControlSignal.fromJson(json)

        assertEquals(0f, decoded?.pitch)
        assertNull(decoded?.videoStream)
    }

    @Test
    fun `round trip keeps audio port and audio stream`() {
        val signal = ControlSignal(
            pitch = 0f,
            yaw = 0f,
            steer = 0f,
            long = 0f,
            streamCmd = "udp://10.0.0.2:5000",
            streamCmdHash = "abc",
            clientAddr = "10.0.0.2",
            audioPort = 12348,
            audioStream = AudioStream(bitrateKbps = 32),
        )

        val decoded = ControlSignal.fromJson(signal.toJson())

        assertEquals(signal, decoded)
        assertEquals(12348, decoded?.audioPort)
        assertEquals(32, decoded?.audioStream?.bitrateKbps)
    }

    @Test
    fun `invalid audio stream does not reject the signal`() {
        val json = JSONObject()
            .put("pitch", 0)
            .put("yaw", 0)
            .put("steer", 0)
            .put("long", 0)
            .put("audio_port", 12348)
            .put(
                "audio_stream",
                JSONObject()
                    .put("bitrate_kbps", "loud"),
            )

        val decoded = ControlSignal.fromJson(json)

        assertEquals(0f, decoded?.pitch)
        assertEquals(12348, decoded?.audioPort)
        assertNull(decoded?.audioStream)
    }

    @Test
    fun `non numeric axis is rejected`() {
        val json = JSONObject()
            .put("pitch", "fast")
            .put("yaw", 0)
            .put("steer", 0)
            .put("long", 0)

        assertNull(ControlSignal.fromJson(json))
    }
}
