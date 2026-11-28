package com.rc.playgrounds.common

data class VideoStream(
    val height: Int,
    val frameRate: Int,
    val rotation: Int,
    val bitrate: Int,
) {
    companion object {
        private val ROTATIONS = setOf(0, 90, 180, 270)

        fun valid(height: Int, frameRate: Int, rotation: Int, bitrate: Int): VideoStream? {
            if (height <= 0 || frameRate <= 0 || bitrate <= 0 || rotation !in ROTATIONS) {
                return null
            }
            return VideoStream(height, frameRate, rotation, bitrate)
        }
    }
}