package com.rc.playgrounds.server

import android.util.Log
import com.rc.playgrounds.common.VideoStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal const val SERVER_VIDEO_TAG = "ServerVideo"

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidServerVideoSender(
    private val target: StateFlow<VideoTarget?>,
    private val stream: StateFlow<VideoStream?>,
    private val scope: CoroutineScope,
) : ServerVideoSender {
    private val intake = FrameIntake()
    private val encoder = H264Encoder()
    private val sink = UdpAnnexSink(target)
    private val stats = EncodeStats()
    private val encodeDispatcher = Dispatchers.Default.limitedParallelism(1)

    override fun start() {
        if (!intake.start()) {
            return
        }
        schedule()
    }

    override fun stop() {
        intake.stop()
        schedule()
    }

    override fun needsFrame(): Boolean {
        if (!intake.isRunning || stream.value == null) {
            return false
        }
        stats.arrived()
        if (!intake.hasRoom()) {
            stats.dropped()
            return false
        }
        return true
    }

    override fun onFrame(frame: ByteArray, width: Int, height: Int) {
        if (!intake.isRunning || width < 2 || height < 2 || stream.value == null) {
            stats.dropped()
            return
        }
        if (intake.offer(CameraFrame(frame, width, height))) {
            stats.dropped()
        }
        schedule()
    }

    private fun schedule() {
        if (!intake.tryStartWorker()) {
            return
        }
        scope.launch(encodeDispatcher) {
            try {
                pump()
            } finally {
                intake.finishWorker()
                val frameWaiting = intake.hasPending()
                val stopping = !intake.isRunning && (sink.isOpen || encoder.isActive)
                if (frameWaiting || stopping) {
                    schedule()
                }
            }
        }
    }

    private fun pump() {
        if (!intake.isRunning) {
            shutdown()
            return
        }
        sink.open()
        while (intake.isRunning) {
            val next = intake.take()
            if (next == null) {
                if (!intake.isRunning) {
                    shutdown()
                }
                return
            }
            intake.markBusy()
            try {
                encode(next)
            } catch (e: Exception) {
                Log.e(SERVER_VIDEO_TAG, "encode", e)
                encoder.release()
            } finally {
                intake.markIdle()
            }
        }
        shutdown()
    }

    private fun encode(frame: CameraFrame) {
        val params = stream.value
        if (params == null) {
            stats.dropped()
            return
        }
        val targetSize = outputSize(
            srcWidth = frame.width,
            srcHeight = frame.height,
            rotation = params.rotation,
            targetHeight = params.height,
        )
        val codec = encoder.prepare(
            targetSize.width,
            targetSize.height,
            params.bitrate,
            params.frameRate,
        )
        if (encoder.replaced) {
            stats.recreated()
        }
        if (encoder.opened) {
            sink.forgetFormat()
        }
        if (codec == null) {
            stats.dropped()
            stats.logIfDue(
                frame.width,
                frame.height,
                encoder.encodedWidth,
                encoder.encodedHeight,
                params.bitrate,
            )
            return
        }
        val scaleStart = System.nanoTime()
        val size = encoder.scale(frame, params.rotation)
        stats.addScale(System.nanoTime() - scaleStart)
        val codecStart = System.nanoTime()
        try {
            val queued = encoder.queue(
                codec,
                frame,
                size,
                params.rotation,
                params.bitrate,
                params.frameRate,
            )
            if (!queued) {
                stats.dropped()
                return
            }
            stats.sent()
            encoder.drain(codec, sink)
        } finally {
            stats.addCodec(System.nanoTime() - codecStart)
            stats.logIfDue(
                frame.width,
                frame.height,
                encoder.encodedWidth,
                encoder.encodedHeight,
                params.bitrate,
            )
        }
    }

    private fun shutdown() {
        encoder.release()
        encoder.dropScaleBuffer()
        sink.close()
        stats.reset()
    }
}
