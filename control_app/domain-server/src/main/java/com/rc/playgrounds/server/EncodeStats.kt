package com.rc.playgrounds.server

import android.util.Log
import java.util.concurrent.atomic.AtomicInteger

internal class EncodeStats {
    private val framesIn = AtomicInteger()
    private val framesDropped = AtomicInteger()
    private var framesSent = 0
    private var scaleNs = 0L
    private var codecNs = 0L
    private var encoderRecreations = 0
    private var windowStartNs = 0L

    fun arrived() {
        framesIn.incrementAndGet()
    }

    fun dropped() {
        framesDropped.incrementAndGet()
    }

    fun sent() {
        framesSent++
    }

    fun addScale(nanos: Long) {
        scaleNs += nanos
    }

    fun addCodec(nanos: Long) {
        codecNs += nanos
    }

    fun recreated() {
        encoderRecreations++
    }

    fun logIfDue(
        srcWidth: Int,
        srcHeight: Int,
        outWidth: Int,
        outHeight: Int,
        bitrate: Int,
    ) {
        val now = System.nanoTime()
        if (windowStartNs == 0L) {
            windowStartNs = now
            return
        }
        if (now - windowStartNs < 1_000_000_000L) {
            return
        }
        val sent = framesSent
        val scaleMs = scaleNs / 1_000_000
        val codecMs = codecNs / 1_000_000
        val recreates = encoderRecreations
        framesSent = 0
        scaleNs = 0
        codecNs = 0
        encoderRecreations = 0
        windowStartNs = now
        Log.i(
            SERVER_VIDEO_TAG,
            "in=${framesIn.getAndSet(0)} drop=${framesDropped.getAndSet(0)} sent=$sent " +
                "scaleMs=$scaleMs codecMs=$codecMs recreates=$recreates " +
                "src=${srcWidth}x${srcHeight} out=${outWidth}x${outHeight} bitrate=$bitrate",
        )
    }

    fun reset() {
        framesIn.set(0)
        framesDropped.set(0)
        framesSent = 0
        scaleNs = 0
        codecNs = 0
        encoderRecreations = 0
        windowStartNs = 0
    }
}
