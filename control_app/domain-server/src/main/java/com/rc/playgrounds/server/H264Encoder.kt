package com.rc.playgrounds.server

import android.media.MediaCodec
import android.media.MediaCodec.BufferInfo
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.util.Log
import java.nio.ByteBuffer

internal class H264Encoder {
    private val bufferInfo = BufferInfo()
    private var codec: MediaCodec? = null
    private var requestedWidth = 0
    private var requestedHeight = 0
    private var configuredBitrate = 0
    private var configuredFrameRate = 0
    private var frameCount = 0L
    private var header: ByteArray? = null
    private var scaled = ByteArray(0)

    var encodedWidth: Int = 0
        private set
    var encodedHeight: Int = 0
        private set
    var replaced: Boolean = false
        private set
    var opened: Boolean = false
        private set

    val isActive: Boolean
        get() = codec != null

    fun prepare(width: Int, height: Int, bitrate: Int, frameRate: Int): MediaCodec? {
        replaced = false
        opened = false
        val current = codec
        if (current != null &&
            requestedWidth == width &&
            requestedHeight == height &&
            configuredBitrate == bitrate &&
            configuredFrameRate == frameRate
        ) {
            return current
        }
        if (current != null) {
            replaced = true
        }
        release()
        return try {
            val created = createEncoder(width, height, bitrate, frameRate)
            codec = created.codec
            requestedWidth = width
            requestedHeight = height
            encodedWidth = created.width
            encodedHeight = created.height
            configuredBitrate = bitrate
            configuredFrameRate = frameRate
            frameCount = 0
            header = null
            opened = true
            created.codec
        } catch (e: Exception) {
            Log.e(SERVER_VIDEO_TAG, "encoder ${width}x${height}", e)
            null
        }
    }

    fun scale(frame: CameraFrame, rotation: Int): Int {
        val size = encodedWidth * encodedHeight * 3 / 2
        if (scaled.size < size) {
            scaled = ByteArray(size)
        }
        return scaleNv21ToNv12(
            src = frame.data,
            srcWidth = frame.width,
            srcHeight = frame.height,
            dst = scaled,
            dstWidth = encodedWidth,
            dstHeight = encodedHeight,
            rotation = rotation,
        )
    }

    fun queue(
        active: MediaCodec,
        frame: CameraFrame,
        size: Int,
        rotation: Int,
        bitrate: Int,
        frameRate: Int,
    ): Boolean {
        val index = active.dequeueInputBuffer(ENQUEUE_TIMEOUT_US)
        if (index < 0) {
            return false
        }
        val buffer = active.getInputBuffer(index) ?: return false
        buffer.clear()
        buffer.put(scaled, 0, size)
        if (frameCount == 0L) {
            Log.i(
                SERVER_VIDEO_TAG,
                "frame ${frame.width}x${frame.height} rot=$rotation -> " +
                    "${encodedWidth}x${encodedHeight} ${bitrate}bps ${frameRate}fps",
            )
        }
        val pts = frameCount * 1_000_000L / frameRate
        frameCount++
        active.queueInputBuffer(index, 0, size, pts, 0)
        if (frameCount % SYNC_FRAME_INTERVAL == 0L) {
            requestSyncFrame(active)
        }
        return true
    }

    fun drain(active: MediaCodec, sink: UdpAnnexSink) {
        while (true) {
            val index = active.dequeueOutputBuffer(bufferInfo, 0)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> captureHeader(active.outputFormat)
                index >= 0 -> {
                    val buffer = active.getOutputBuffer(index)
                    if (buffer != null && bufferInfo.size > 0) {
                        val bytes = ByteArray(bufferInfo.size)
                        buffer.position(bufferInfo.offset)
                        buffer.limit(bufferInfo.offset + bufferInfo.size)
                        buffer.get(bytes)
                        val configBuffer = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        val key = bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        if (configBuffer) {
                            header = H264Packets.toAnnexB(bytes)
                            header?.let { sink.send(it, encodedWidth, encodedHeight) }
                        } else {
                            sink.send(accessUnit(bytes, key), encodedWidth, encodedHeight)
                        }
                    }
                    active.releaseOutputBuffer(index, false)
                }
                else -> return
            }
        }
    }

    fun release() {
        val active = codec ?: return
        codec = null
        requestedWidth = 0
        requestedHeight = 0
        configuredBitrate = 0
        configuredFrameRate = 0
        try {
            active.stop()
        } catch (_: Exception) {
        }
        active.release()
    }

    fun dropScaleBuffer() {
        scaled = ByteArray(0)
    }

    private fun createEncoder(
        width: Int,
        height: Int,
        bitrate: Int,
        frameRate: Int,
    ): StartedEncoder {
        val sizes = listOf(
            width to height,
            width - width % 16 to height - height % 16,
        ).distinct().filter { (candidateWidth, candidateHeight) ->
            candidateWidth >= 16 && candidateHeight >= 16
        }
        var last: Exception? = null
        for ((candidateWidth, candidateHeight) in sizes) {
            for (withProfile in booleanArrayOf(true, false)) {
                for (color in COLOR_FORMATS) {
                    val created = MediaCodec.createEncoderByType(MIME)
                    try {
                        Log.i(
                            SERVER_VIDEO_TAG,
                            "configure ${candidateWidth}x${candidateHeight} color=$color profile=$withProfile",
                        )
                        created.configure(
                            format(candidateWidth, candidateHeight, color, withProfile, bitrate, frameRate),
                            null,
                            null,
                            MediaCodec.CONFIGURE_FLAG_ENCODE,
                        )
                        created.start()
                        return StartedEncoder(created, candidateWidth, candidateHeight)
                    } catch (e: Exception) {
                        last = e
                        created.release()
                    }
                }
            }
        }
        throw last ?: IllegalStateException("h264 encoder")
    }

    private fun format(
        width: Int,
        height: Int,
        color: Int,
        withProfile: Boolean,
        bitrate: Int,
        frameRate: Int,
    ): MediaFormat {
        return MediaFormat.createVideoFormat(MIME, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, color)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setInteger(MediaFormat.KEY_PREPEND_HEADER_TO_SYNC_FRAMES, 1)
            if (withProfile) {
                setInteger(
                    MediaFormat.KEY_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline,
                )
                setInteger(
                    MediaFormat.KEY_LEVEL,
                    MediaCodecInfo.CodecProfileLevel.AVCLevel4,
                )
            }
        }
    }

    private fun requestSyncFrame(active: MediaCodec) {
        try {
            val params = Bundle()
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            active.setParameters(params)
        } catch (e: Exception) {
            Log.w(SERVER_VIDEO_TAG, "sync frame", e)
        }
    }

    private fun captureHeader(format: MediaFormat) {
        val csd0 = format.getByteBuffer("csd-0")?.toByteArray() ?: return
        val csd1 = format.getByteBuffer("csd-1")?.toByteArray()
        header = if (csd1 == null) {
            H264Packets.toAnnexB(csd0)
        } else {
            H264Packets.toAnnexB(csd0) + H264Packets.toAnnexB(csd1)
        }
    }

    private fun accessUnit(bytes: ByteArray, key: Boolean): ByteArray {
        val annex = H264Packets.toAnnexB(bytes)
        val csd = header
        val idr = key || H264Packets.nalType(annex) == H264Packets.NAL_IDR
        if (!idr || csd == null || H264Packets.nalType(annex) == H264Packets.NAL_SPS) {
            return annex
        }
        return csd + annex
    }

    private data class StartedEncoder(
        val codec: MediaCodec,
        val width: Int,
        val height: Int,
    )

    private companion object {
        const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
        const val ENQUEUE_TIMEOUT_US = 10_000L
        const val SYNC_FRAME_INTERVAL = 10L
        val COLOR_FORMATS = intArrayOf(
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
        )
    }
}

private fun ByteBuffer.toByteArray(): ByteArray {
    val duplicate = duplicate()
    val bytes = ByteArray(duplicate.remaining())
    duplicate.get(bytes)
    return bytes
}
