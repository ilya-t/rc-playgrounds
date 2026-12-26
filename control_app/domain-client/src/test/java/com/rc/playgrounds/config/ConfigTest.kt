package com.rc.playgrounds.config

import com.rc.playgrounds.common.AudioStream
import com.rc.playgrounds.common.VideoStream
import com.rc.playgrounds.config.model.MappingZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ConfigTest {
    private val errorRaiser = { it: Throwable -> throw AssertionError(it) }
    @Test
    fun smoke() {
        val config = Config(DEFAULT_CONFIG, errorRaiser)
        Assert.assertNotNull(config.controlTuning)
        Assert.assertNotNull(config.controlTuning.pitchFactor)
        Assert.assertNotNull(config.controlTuning.pitchZone(config.env))
        Assert.assertNotNull(config.controlTuning.yawFactor)
        Assert.assertNotNull(config.controlTuning.yawZone(config.env))
        Assert.assertNotNull(config.controlTuning.steerZone(config.env))
        Assert.assertTrue(config.controlTuning.forwardLongZones(config.env).isNotEmpty())
        Assert.assertTrue(config.controlTuning.backwardLongZones(config.env).isNotEmpty())

        Assert.assertTrue(
            config.videoStream!!.localCmd(config.env).contains("port=12345"),
        )
        Assert.assertNotNull(config.stream.remoteCmd(config.env))
        Assert.assertNotNull(config.controlServer)
        Assert.assertEquals("192.168.1.101", config.mobileClient?.address(config.env))
        Assert.assertEquals(12347, config.mobileClient?.telemetryPort(config.env))
        Assert.assertEquals(12348, config.mobileClient?.audioPort(config.env))
        Assert.assertEquals(
            VideoStream(height = 360, frameRate = 30, rotation = 180, bitrate = 2_000_000),
            config.resolvedVideoStream(),
        )
        Assert.assertEquals(AudioStream(32), config.resolvedAudioStream())
        val remoteCmd = config.stream.remoteCmd(config.env)
        Assert.assertTrue(remoteCmd.contains("udp://192.168.1.101:12345"))
        Assert.assertTrue(remoteCmd.contains("--width 640"))
        Assert.assertTrue(remoteCmd.contains("--height 360"))
        Assert.assertTrue(remoteCmd.contains("--bitrate 2000000"))
        Assert.assertNotNull(config.controlOffsets)
        Assert.assertNotNull(config.controlTuning)
    }

    @Test
    fun testRemoteStreamCmd_InvalidJson() {
        val json = "{}"
        val config = Config(json)
        Assert.assertEquals("", config.stream.remoteCmd(config.env))
    }

    @Test
    fun `long zones parsing`() {
        val json = """{
            "stream": {
                "remote_cmd": "ls",
                "quality_profiles": []
            },
            "control_server": {
                "address": "192.168.0.1", 
                "port": 8080
            },
            "stream_target": {
                "address": "192.168.0.2", 
                "port": 8181
            },
            "control_offsets": {
                "pitch": 0.0,
                "yaw": 0.0,
                "steer": 0.0,
                "long": 0.0
            },
            "gamepad_mapping": {
                "steer": {
                    "axis": "left_stick_X"
                },
                "long": {
                    "axis": "left_right_triggers"
                },
                "yaw": {
                    "axis": "right_stick_X"
                },
                "pitch": {
                    "axis": "right_stick_Y"
                }
            },
            "control_tuning": {
                "forward_long_zones": "0:0.01; 0.3:0.21; 0.7:0.4; 0.9:0.5; 1:0.7;"
            }
        }""".trimIndent()
        val config = Config(json) {
            throw it
        }
        val longZones: List<MappingZone> = config.controlTuning.forwardLongZones(config.env)
        Assert.assertEquals(4, longZones.size)

        Assert.assertEquals(0f, longZones[0].src.x)
        Assert.assertEquals(0.3f, longZones[0].src.y)
        Assert.assertEquals(0.01f, longZones[0].dst.x)
        Assert.assertEquals(0.21f, longZones[0].dst.y)

        Assert.assertEquals(0.3f, longZones[1].src.x)
        Assert.assertEquals(0.7f, longZones[1].src.y)
        Assert.assertEquals(0.21f, longZones[1].dst.x)
        Assert.assertEquals(0.4f, longZones[1].dst.y)
    }

    @Test
    fun `missing telemetry port uses the default`() {
        val json = """{
            "stream": { "remote_cmd": "ls" },
            "control_server": null,
            "mobile_client": { "address": "10.0.0.2" }
        }"""
        val config = Config(json, errorRaiser)
        Assert.assertEquals(12347, config.mobileClient?.telemetryPort(config.env))
    }

    @Test
    fun `default audio stream is 32 kbps on port 12348`() {
        val config = Config(DEFAULT_CONFIG, errorRaiser)
        Assert.assertEquals(AudioStream(32), config.resolvedAudioStream())
        Assert.assertEquals(12348, config.mobileClient?.audioPort(config.env))
    }

    @Test
    fun `zero audio bitrate disables the stream`() {
        val json = DEFAULT_CONFIG.replace(
            "\"audio_bitrate_kbps\": \"32\"",
            "\"audio_bitrate_kbps\": \"0\"",
        )
        val config = Config(json, errorRaiser)
        Assert.assertNull(config.resolvedAudioStream())
    }

    @Test
    fun `missing audio stream block disables the stream`() {
        val json = """{
            "stream": { "remote_cmd": "ls" },
            "control_server": { "address": "10.0.0.1", "port": "12346" },
            "mobile_client": { "address": "10.0.0.2", "audio_port": "12348" }
        }"""
        val config = Config(json, errorRaiser)
        Assert.assertNull(config.audioStream)
        Assert.assertNull(config.resolvedAudioStream())
    }

    @Test
    fun `audio bitrate substitutes the environment variable`() {
        val json = DEFAULT_CONFIG.replace(
            "\"audio_bitrate_kbps\": \"32\"",
            "\"audio_bitrate_kbps\": \"48\"",
        )
        val config = Config(json, errorRaiser)
        Assert.assertEquals(AudioStream(48), config.resolvedAudioStream())
    }

    @Test
    fun testControlServer_ValidJson() {
        val config = Config(MINIMAL_TEST_CONFIG)
        val server = config.controlServer
        Assert.assertNotNull(server)
        Assert.assertEquals("192.168.0.1", server!!.address(config.env))
        Assert.assertEquals(8080, server.port(config.env))
    }

    @Test
    fun testControlOffsets_DefaultValues() {
        val json = "{}"
        val config = Config(json)
        val offsets = config.controlOffsets
        Assert.assertEquals(0.0, offsets.pitch.toDouble(), 0.001)
        Assert.assertEquals(0.0, offsets.yaw.toDouble(), 0.001)
        Assert.assertEquals(0.0, offsets.steer.toDouble(), 0.001)
        Assert.assertEquals(0.0, offsets.long.toDouble(), 0.001)
    }

    private fun assertJsonEquals(parentNodeHint: String,
                                 expected: JsonElement, actual: JsonElement) {
        when {
            expected is JsonObject && actual is JsonObject -> {
                val actualKeys = actual.keys.filterNot { it.endsWith("_comment_") }.toSet()
                val expectedKeys = expected.keys.filterNot { it.endsWith("_comment_") }.toSet()
                Assert.assertEquals("Node '$parentNodeHint' keys mismatch", expectedKeys, actualKeys)
                expectedKeys.forEach { key ->
                    val expected = expected.getOrElse(key) {
                        throw AssertionError("'$parentNodeHint[$key]' missing expected element for '$key'")
                    }
                    val actual = actual.getOrElse(key) {
                        throw AssertionError("'$parentNodeHint[$key]' missing actual element for '$key'")
                    }
                    assertJsonEquals("$parentNodeHint[$key]", expected, actual)
                }
            }
            expected is JsonArray && actual is JsonArray -> {
                Assert.assertEquals("Array size mismatch", expected.size, actual.size)
                expected.zip(actual).forEachIndexed { i, (e, a) ->
                    try {
                        assertJsonEquals("$parentNodeHint[$i]", e, a)
                    } catch (t: AssertionError) {
                        throw AssertionError("Array element at index $i mismatch", t)
                    }
                }
            }
            expected is JsonPrimitive && actual is JsonPrimitive -> {
                Assert.assertEquals(
                    "Node '${parentNodeHint}' primitive value mismatch",
                    normalizePrimitive(expected),
                    normalizePrimitive(actual)
                )
            }
            else -> Assert.assertEquals("Node '${parentNodeHint}' type mismatch", expected, actual)
        }
    }

    private fun normalizePrimitive(primitive: JsonPrimitive): Any? {
        return when {
            primitive.isString -> primitive.content
            primitive.booleanOrNull != null -> primitive.boolean
            primitive.longOrNull != null -> primitive.long
            primitive.doubleOrNull != null -> primitive.double
            else -> primitive.content
        }
    }

    @Test
    fun `missing video stream block uses env and rotation 180`() {
        val config = Config(
            """
            {
              "environment_variables": {
                "height": "480",
                "framerate": "25",
                "bitrate": "1500000"
              },
              "stream": { "remote_cmd": "ls" },
              "control_server": { "address": "10.0.0.1", "port": "12346" }
            }
            """.trimIndent(),
        )

        Assert.assertEquals(
            VideoStream(height = 480, frameRate = 25, rotation = 180, bitrate = 1_500_000),
            config.resolvedVideoStream(),
        )
    }

    @Test
    fun `new fields adding`() {
        val config = Config(DEFAULT_CONFIG)
        val newConfig = config.copy(
            stream = config.stream.copy(
                defaultQualityProfile = 777,
            )
        )
        Assert.assertTrue(
            "Instead got ${newConfig.writeToJson()}",
            newConfig.writeToJson()
                .contains("\"default_quality_profile_index\": 777")
        )
    }
}

internal val MINIMAL_TEST_CONFIG = """{
            "stream": {
                "remote_cmd": "ls",
                "quality_profiles": []
            },
            "control_server": {
                "address": "192.168.0.1", 
                "port": "8080"
            },
            "stream_target": {
                "address": "192.168.0.2", 
                "port": "8181"
            },
            "gamepad_mapping": {
                "steer": {
                    "axis": "left_stick_X"
                },
                "long": {
                    "axis": "left_right_triggers"
                },
                "yaw": {
                    "axis": "right_stick_X"
                },
                "pitch": {
                    "axis": "right_stick_Y"
                }
            },
            "control_offsets": {
                "pitch": 0.0,
                "yaw": 0.1,
                "steer": 0.0,
                "long": 0.0
            }
        }""".trimIndent()
