package com.rc.playgrounds.common

import org.json.JSONObject

data class ControlSignal(
    val pitch: Float,
    val yaw: Float,
    val steer: Float,
    val long: Float,
    val streamCmd: String,
    val streamCmdHash: String,
    val clientAddr: String = "",
    val telemetryPort: Int? = null,
    val videoStream: VideoStream? = null,
) {
    fun toJson(): JSONObject {
        val json = JSONObject()
            .put("pitch", pitch)
            .put("yaw", yaw)
            .put("steer", steer)
            .put("long", long)
            .put("stream_cmd", streamCmd)
            .put("stream_cmd_hash", streamCmdHash)
            .put("client_addr", clientAddr)
        telemetryPort?.let { json.put("telemetry_port", it) }
        videoStream?.let { stream ->
            json.put(
                "video_stream",
                JSONObject()
                    .put("height", stream.height)
                    .put("frame_rate", stream.frameRate)
                    .put("rotation", stream.rotation)
                    .put("bitrate", stream.bitrate),
            )
        }
        return json
    }

    companion object {
        fun fromJson(json: JSONObject): ControlSignal? {
            val yaw = axis(json, "yaw") ?: return null
            val pitch = axis(json, "pitch") ?: return null
            val steer = axis(json, "steer") ?: return null
            val longValue = axis(json, "long") ?: return null
            if (!inRange(yaw) || !inRange(pitch) || !inRange(steer) || !inRange(longValue)) {
                return null
            }
            return ControlSignal(
                pitch = pitch.toFloat(),
                yaw = yaw.toFloat(),
                steer = steer.toFloat(),
                long = longValue.toFloat(),
                streamCmd = json.optString("stream_cmd", ""),
                streamCmdHash = json.optString("stream_cmd_hash", ""),
                clientAddr = json.optString("client_addr", ""),
                telemetryPort = telemetryPort(json),
                videoStream = videoStream(json),
            )
        }

        private fun videoStream(json: JSONObject): VideoStream? {
            if (!json.has("video_stream") || json.isNull("video_stream")) {
                return null
            }
            val stream = json.optJSONObject("video_stream") ?: return null
            val height = wholeNumber(stream, "height") ?: return null
            val frameRate = wholeNumber(stream, "frame_rate") ?: return null
            val rotation = wholeNumber(stream, "rotation") ?: return null
            val bitrate = wholeNumber(stream, "bitrate") ?: return null
            return VideoStream.valid(height, frameRate, rotation, bitrate)
        }

        private fun wholeNumber(json: JSONObject, name: String): Int? {
            if (!json.has(name) || json.isNull(name)) {
                return null
            }
            val value = json.get(name)
            val parsed = when (value) {
                is Number -> {
                    val asLong = value.toLong()
                    if (value.toDouble() != asLong.toDouble()) {
                        return null
                    }
                    asLong
                }
                is String -> value.toLongOrNull() ?: return null
                else -> return null
            }
            if (parsed !in Int.MIN_VALUE..Int.MAX_VALUE) {
                return null
            }
            return parsed.toInt()
        }

        private fun telemetryPort(json: JSONObject): Int? {
            if (!json.has("telemetry_port") || json.isNull("telemetry_port")) {
                return null
            }
            val value = json.get("telemetry_port")
            val parsed = when (value) {
                is Number -> {
                    val asLong = value.toLong()
                    if (value.toDouble() != asLong.toDouble()) {
                        return null
                    }
                    asLong
                }
                is String -> value.toLongOrNull() ?: return null
                else -> return null
            }
            if (parsed !in 1..65535) {
                return null
            }
            return parsed.toInt()
        }

        private fun axis(json: JSONObject, name: String): Double? {
            if (!json.has(name)) {
                return 0.0
            }
            if (json.isNull(name)) {
                return null
            }
            val value = json.get(name)
            if (value !is Number) {
                return null
            }
            return value.toDouble()
        }

        private fun inRange(value: Double): Boolean {
            return value in -1.0..1.0
        }
    }
}
