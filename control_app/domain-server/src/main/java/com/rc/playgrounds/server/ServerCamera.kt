package com.rc.playgrounds.server

import kotlinx.coroutines.flow.Flow

interface ServerCameraFrames {
    fun onFrame(frame: ByteArray, width: Int, height: Int)

    fun needsFrame(): Boolean = true
}

interface ServerCamera {
    val state: Flow<ServerCameraState>

    fun start()

    fun stop()

    fun setFrameListener(listener: ServerCameraFrames?)
}

enum class ServerCameraState {
    Stopped,
    Starting,
    Previewing,
    Missing,
    CameraDenied,
    Denied,
    Failed,
}
