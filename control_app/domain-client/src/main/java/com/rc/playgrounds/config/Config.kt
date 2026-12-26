package com.rc.playgrounds.config

import com.rc.playgrounds.common.AudioStream
import com.rc.playgrounds.common.VideoStream
import com.rc.playgrounds.config.model.AudioStreamConfig
import com.rc.playgrounds.config.model.ControlOffsets
import com.rc.playgrounds.config.model.ControlTuningConfig
import com.rc.playgrounds.config.model.VideoStreamConfig
import com.rc.playgrounds.config.model.gamepad.GamepadMapping
import com.rc.playgrounds.config.model.MobileClient
import com.rc.playgrounds.config.model.NetworkTarget
import com.rc.playgrounds.config.stream.QualityProfile
import com.rc.playgrounds.config.stream.StreamConfig
import com.rc.playgrounds.presentation.quickconfig.EnvironmentOverrides
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.intellij.lang.annotations.Language

@Serializable
data class Config(
    @SerialName("environment_variables")
    private val rawEnv: Map<String, String> = emptyMap(),
    @SerialName("environment_variables_overrides")
    val envOverrides: List<EnvironmentOverrides> = emptyList(),
    @SerialName("stream")
    val stream: StreamConfig,
    @SerialName("video_stream")
    val videoStream: VideoStreamConfig? = null,
    @SerialName("audio_stream")
    val audioStream: AudioStreamConfig? = null,
    @SerialName("control_server")
    val controlServer: NetworkTarget?,
    @SerialName("mobile_client")
    val mobileClient: MobileClient? = null,
    @SerialName("control_offsets")
    val controlOffsets: ControlOffsets = ControlOffsets(
        pitch = 0f,
        yaw = 0f,
        steer = 0f,
        long = 0f,
    ),
    @SerialName("control_tuning")
    val controlTuning: ControlTuningConfig =
        ControlTuningConfig(
            pitchFactor = null,
            rawPitchZone = null,
            yawFactor = null,
            rawYawZone = null,
            rawSteerZone = null,
            rawForwardLongZones = null,
            rawBackwardLongZones = null,
            longFactor = null,
    ),

    @SerialName("gamepad_mapping")
    val gamepadMapping: GamepadMapping = GamepadMapping.DEFAULT,
) {
    val env: Map<String, String> = buildEnv(rawEnv, envOverrides)

    fun resolvedVideoStream(): VideoStream? {
        val configured = videoStream
        if (configured != null) {
            return configured.resolve(env)
        }
        return VideoStream.valid(
            height = env["height"]?.toIntOrNull() ?: return null,
            frameRate = env["framerate"]?.toIntOrNull() ?: return null,
            rotation = 180,
            bitrate = env["bitrate"]?.toIntOrNull() ?: return null,
        )
    }

    fun resolvedAudioStream(): AudioStream? {
        return audioStream?.resolve(env)
    }

    fun writeToJson(): String {
        return jsonParser.encodeToString(Config.serializer(), this)
    }

    companion object {
        private val jsonParser = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            isLenient = true
        }

        operator fun invoke(
            rawJson: String,
            errorCollector: (Throwable) -> Unit = { it.printStackTrace() },
        ): Config {
            return runCatching {
                jsonParser.decodeFromString<Config>(rawJson)
            }.onFailure(errorCollector)
                .getOrElse {
                    Config(
                        rawEnv = emptyMap(),
                        stream = StreamConfig(
                            qualityProfiles = QualityProfile.DEFAULT_PROFILES,
                            remoteCmd = "",
                        ),
                        controlServer = null,
                        controlOffsets = ControlOffsets(
                            pitch = 0f,
                            yaw = 0f,
                            steer = 0f,
                            long = 0f,
                        ),
                        controlTuning = ControlTuningConfig(
                            pitchFactor = null,
                            rawPitchZone = null,
                            yawFactor = null,
                            rawYawZone = null,
                            rawSteerZone = null,
                            rawForwardLongZones = null,
                            rawBackwardLongZones = null,
                            longFactor = null,
                        ),
                        gamepadMapping = GamepadMapping.DEFAULT,
                    )
                }
        }
    }
}

private fun buildEnv(rawEnv: Map<String, String>,
                     overrides: List<EnvironmentOverrides>
): Map<String, String> {
    val env = rawEnv.toMutableMap()
    overrides.forEach {
        val lastActiveIndex = it.lastActiveIndex ?: return@forEach
        if (lastActiveIndex < 0) {
            return@forEach
        }

        val overrideProfiles = it.profiles.subList(
            fromIndex = 0,
            toIndex = lastActiveIndex.coerceIn(0, it.profiles.lastIndex) + 1
        )
        overrideProfiles.forEach { profile ->
            env.putAll(profile.env)
        }
    }

    return env
}


@Language("Json")
internal const val DEFAULT_CONFIG = """
{
    "environment_variables": {
        "mobile_client_port": "12345",
        "audio_client_port": "12348",
        "audio_bitrate_kbps": "32",
        "forward_long_zones": "0.28:0.01; 0.5:0.2; 0.9:0.5; 1.0:0.6;",
        "backward_long_zones": "0.0:0.01; 0.9:0.5;",
        "long_factor": "1",
        "pitch_factor": "1",
        "pitch_zone": "0..0.5",
        "yaw_factor": "1.0",
        "yaw_zone": "0..0.7",
        "steer_zone": "-0.47..0.5",
        "steer_mode": "exponent",
        "steer_exponent_factor": "4.4"
    },
    "environment_variables_overrides": [
        {
            "name": "stream quality",
            "last_active_index": 3,
            "override_profiles": [
                {
                    "name": "320x240 (0.8mb)",
                    "environment_variables": {
                        "width": "320",
                        "height": "240",
                        "framerate": "30",
                        "bitrate": "800000"
                    }
                },
                {
                    "name": "480x270 (1.1mb)",
                    "environment_variables": {
                        "width": "480",
                        "height": "270",
                        "framerate": "30",
                        "bitrate": "1100000"
                    }
                },
                {
                    "name": "480x360 (1.5mb)",
                    "environment_variables": {
                        "width": "480",
                        "height": "360",
                        "framerate": "30",
                        "bitrate": "1500000"
                    }
                },
                {
                    "name": "640x360 (2mb)",
                    "environment_variables": {
                        "width": "640",
                        "height": "360",
                        "framerate": "30",
                        "bitrate": "2000000"
                    }
                },
                {
                    "name": "960x540 (2.5mb)",
                    "environment_variables": {
                        "width": "960",
                        "height": "540",
                        "framerate": "30",
                        "bitrate": "2500000"
                    }
                },
                {
                    "name": "1280x720 (3.2mb)",
                    "environment_variables": {
                        "width": "1280",
                        "height": "720",
                        "framerate": "30",
                        "bitrate": "3200000"
                    }
                },
                {
                    "name": "1920x1080 (4mb)",
                    "environment_variables": {
                        "width": "1920",
                        "height": "1080",
                        "framerate": "30",
                        "bitrate": "4000000"
                    }
                }
            ]
        },
        {
            "name": "control",
            "last_active_index": 0,
            "override_profiles": [
                {
                    "name": "balanced",
                    "environment_variables": {
                        "forward_long_zones": "0.28:0.01; 0.5:0.2; 0.9:0.5; 1.0:0.6;"
                    }
                },
                {
                    "name": "crawling",
                    "environment_variables": {
                        "forward_long_zones": "0.28:0.01; 0.5:0.1; 0.9:0.15; 1.0:0.25;",
                        "backward_long_zones": "0.0:0.01; 0.8:0.15; 1.0:0.20;"
                    }
                },
                {
                    "name": "maximum long",
                    "environment_variables": {
                        "forward_long_zones": "0.28:0.01; 0.5:0.1; 0.9:0.5; 1.0:1.0;",
                        "backward_long_zones": "0.0:0.01; 1.0:1.0;"
                    }
                }
            ]
        },
        {
            "name": "network",
            "last_active_index": 2,
            "override_profiles": [
                {
                    "name": "mobile",
                    "environment_variables": {
                        "fpv_car_server": "192.168.255.10",
                        "mobile_client_addr": "192.168.2.5"
                    }
                },
                {
                    "name": "fpv_access_point",
                    "environment_variables": {
                        "fpv_car_server": "192.168.4.1",
                        "mobile_client_addr": "192.168.4.13"
                    }
                },
                {
                    "name": "home_wifi",
                    "environment_variables": {
                        "fpv_car_server": "192.168.1.138",
                        "mobile_client_addr": "192.168.1.101"
                    }
                }
            ]
        }
    ],
    "stream": {
        "remote_cmd": "rpicam-vid -t 0 -n --codec libav --libav-video-codec h264_v4l2m2m --libav-format h264 --denoise cdn_off --width @{width} --height @{height} --bitrate @{bitrate} --framerate @{framerate} --rotation 180 -o 'udp:\/\/@{mobile_client_addr}:@{mobile_client_port}?pkt_size=1200'"
    },
    "video_stream": {
        "height": "@{height}",
        "frame_rate": "@{framerate}",
        "rotation": "180",
        "bitrate": "@{bitrate}",
        "local_cmd": "udpsrc port=@{mobile_client_port} caps=\"video\/x-h264,stream-format=(string)byte-stream\" ! h264parse ! decodebin ! videoconvert ! autovideosink sync=false"
    },
    "audio_stream": {
        "bitrate_kbps": "@{audio_bitrate_kbps}"
    },
    "_stream_on_mjpeg_sample": {
        "remote_cmd": "rpicam-vid -t 0 --codec mjpeg --denoise cdn_off --flush 1 -o udp://@{mobile_client_addr}:@{mobile_client_port} -n --segment 16000 -q 20 --width @{width} --height @{height} -b @{bitrate} --framerate @{framerate} --rotation 180",
        "video_stream": {
            "local_cmd": "udpsrc port=@{mobile_client_port} ! jpegparse ! jpegdec ! autovideosink"
        }
    },
    "_stream_on_libcamera-vid_sample_comment_": {
        "remote_cmd": "libcamera-vid --profile baseline --flush --intra 1 --width @{width} --height @{height} --nopreview --framerate @{framerate} --timeout 0 -o - | gst-launch-1.0 fdsrc ! h264parse ! rtph264pay ! udpsink host=@{mobile_client_addr} port=@{mobile_client_port} ",
        "video_stream": {
            "local_cmd": "udpsrc port=@{mobile_client_port} caps=\"application/x-rtp, media=video, encoding-name=H264, payload=96\" ! rtph264depay ! h264parse ! decodebin ! videoconvert ! autovideosink"
        }
    },
    "gamepad_mapping": {
        "_comment_": "Gamepad controls mapping to controls of rc-car. 'axis' available values: 'left_right_triggers' , 'left_stick_X' , 'left_stick_Y' , 'right_stick_X' , 'right_stick_Y'",    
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
    "control_server": {
        "address": "@{fpv_car_server}",
        "port": "12346"
    },
    "mobile_client": {
        "address": "@{mobile_client_addr}",
        "telemetry_port": "12347",
        "audio_port": "@{audio_client_port}"
    },
    "control_offsets": {
        "pitch": 0.0,
        "yaw": 0.0,
        "steer": 0.08,
        "long": 0.18
    },
    "control_tuning": {
        "name": "default",
        "long_factor": "@{long_factor}",
        "pitch_factor": "@{pitch_factor}",
        "pitch_zone": "@{pitch_zone}",
        "yaw_factor": "@{yaw_factor}",
        "yaw_zone": "@{yaw_zone}",
        "steer_zone": "@{steer_zone}",
        "_steer_mode_comment_": "available modes 'steer_limit_at_trigger' and 'exponent'",
        "steer_mode": "@{steer_mode}",
        "steer_exponent_factor": "@{steer_exponent_factor}",
        "_steer_limit_at_trigger_comment_": "Mapping of trigger value to maximum steer value. Should be sorted in ascending order. Format: 'trigger0:long0;trigger1:long1;'",
        "steer_limit_at_trigger": "0.0:1; 0.01:0.2; 0.7:0.3; 1.0:0.5;",
        "_forward_long_zones_comment_": "Mapping of trigger value to long. Should be sorted in ascending order. Format: 'trigger0:long0;trigger1:long1;'",
        "forward_long_zones": "@{forward_long_zones}",
        "_backward_long_zones_comment_": "Mapping of trigger value to long. Should be sorted in ascending order. Format: 'trigger0:long0;trigger1:long1;'",
        "backward_long_zones": "@{backward_long_zones}"
    }
}
"""
