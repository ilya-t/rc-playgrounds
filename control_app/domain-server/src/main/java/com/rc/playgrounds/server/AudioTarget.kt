package com.rc.playgrounds.server

import com.rc.playgrounds.common.ControlSignal

data class AudioTarget(
    val host: String,
    val port: Int,
)

fun parseAudioTarget(signal: ControlSignal): AudioTarget? {
    val port = signal.audioPort ?: return null
    if (signal.clientAddr.isEmpty()) {
        return null
    }
    return AudioTarget(signal.clientAddr, port)
}
