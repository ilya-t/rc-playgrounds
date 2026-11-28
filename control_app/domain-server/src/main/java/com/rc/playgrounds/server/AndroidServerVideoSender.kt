package com.rc.playgrounds.server

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaCodec.BufferInfo
import android.os.Bundle
import android.util.Log
import com.rc.playgrounds.common.VideoStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference

class AndroidServerVideoSender(
    private val target: StateFlow<VideoTarget?>,
    private val stream: StateFlow<VideoStream?>,
    private val scope: CoroutineScope,
) : ServerVideoSender {
    private val pending = AtomicReference<CameraFrame?>(null)
    @Volatile private var running = false
    private var encoder: MediaCodec? = null
    private var requestedWidth = 0
    private var requestedHeight = 0
    private var encodedWidth = 0
    private var encodedHeight = 0
    private var configuredBitrate = 0
    private var configuredFrameRate = 0
    private var frameCount = 0L
    private var header: ByteArray? = null
    private var socket: DatagramSocket? = null
    private var address: InetAddress? = null
    private var resolvedHost: String? = null
    private var failedHost: String? = null
    private var loggedFormat = false
    private var loggedHost: String? = null
    private var loggedPort = 0

    override fun start() {
        if (running) {
            return
        }
        running = true
        scope.launch {
            socket = DatagramSocket()
            val current = target.value
            if (current == null) {
                Log.i(TAG, "udp waiting for client")
            } else {
                Log.i(TAG, "udp ${current.host}:${current.port}")
            }
        }
    }

    override fun stop() {
        running = false
        scope.launch {
            releaseEncoder()
            socket?.close()
            socket = null
            address = null
            resolvedHost = null
            failedHost = null
            loggedFormat = false
            loggedHost = null
            loggedPort = 0
        }
    }

    override fun onFrame(frame: ByteArray, width: Int, height: Int) {
        if (!running || width < 2 || height < 2 || stream.value == null) {
            return
        }
        pending.set(CameraFrame(frame, width, height))
        scope.launch {
            val next = pending.getAndSet(null) ?: return@launch
            if (!running) {
                return@launch
            }
            try {
                encode(next)
            } catch (e: Exception) {
                Log.e(TAG, "encode", e)
                releaseEncoder()
            }
        }
    }

    private fun encode(frame: CameraFrame) {
        val params = stream.value ?: return
        val (targetWidth, targetHeight) = outputSize(
            srcWidth = frame.width,
            srcHeight = frame.height,
            rotation = params.rotation,
            targetHeight = params.height,
        )
        val codec = encoderFor(targetWidth, targetHeight, params.bitrate, params.frameRate) ?: return
        val index = codec.dequeueInputBuffer(ENQUEUE_TIMEOUT_US)
        if (index < 0) {
            return
        }
        val buffer = codec.getInputBuffer(index) ?: return
        buffer.clear()
        val size = writeNv12(
            buffer = buffer,
            data = frame.data,
            srcWidth = frame.width,
            srcHeight = frame.height,
            width = encodedWidth,
            height = encodedHeight,
            rotation = params.rotation,
        )
        if (frameCount == 0L) {
            Log.i(
                TAG,
                "frame ${frame.width}x${frame.height} rot=${params.rotation} -> " +
                    "${encodedWidth}x${encodedHeight} ${params.bitrate}bps ${params.frameRate}fps",
            )
        }
        val pts = frameCount * 1_000_000L / params.frameRate
        frameCount++
        codec.queueInputBuffer(index, 0, size, pts, 0)
        if (frameCount % SYNC_FRAME_INTERVAL == 0L) {
            requestSyncFrame(codec)
        }
        drain(codec)
    }

    private fun encoderFor(
        width: Int,
        height: Int,
        bitrate: Int,
        frameRate: Int,
    ): MediaCodec? {
        if (encoder != null &&
            requestedWidth == width &&
            requestedHeight == height &&
            configuredBitrate == bitrate &&
            configuredFrameRate == frameRate
        ) {
            return encoder
        }
        releaseEncoder()
        return try {
            val created = createEncoder(width, height, bitrate, frameRate)
            encoder = created.codec
            requestedWidth = width
            requestedHeight = height
            encodedWidth = created.width
            encodedHeight = created.height
            configuredBitrate = bitrate
            configuredFrameRate = frameRate
            frameCount = 0
            header = null
            loggedFormat = false
            created.codec
        } catch (e: Exception) {
            Log.e(TAG, "encoder ${width}x${height}", e)
            null
        }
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
        ).distinct().filter { (w, h) -> w >= 16 && h >= 16 }
        var last: Exception? = null
        for ((candidateWidth, candidateHeight) in sizes) {
            for (withProfile in booleanArrayOf(true, false)) {
                for (color in COLOR_FORMATS) {
                    val codec = MediaCodec.createEncoderByType(MIME)
                    try {
                        Log.i(TAG, "configure ${candidateWidth}x${candidateHeight} color=$color profile=$withProfile")
                        codec.configure(
                            format(candidateWidth, candidateHeight, color, withProfile, bitrate, frameRate),
                            null,
                            null,
                            MediaCodec.CONFIGURE_FLAG_ENCODE,
                        )
                        codec.start()
                        return StartedEncoder(codec, candidateWidth, candidateHeight)
                    } catch (e: Exception) {
                        last = e
                        codec.release()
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

    private fun requestSyncFrame(codec: MediaCodec) {
        try {
            val params = Bundle()
            params.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0)
            codec.setParameters(params)
        } catch (e: Exception) {
            Log.w(TAG, "sync frame", e)
        }
    }

    private fun drain(codec: MediaCodec) {
        val info = BufferInfo()
        while (true) {
            val index = codec.dequeueOutputBuffer(info, 0)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> captureHeader(codec.outputFormat)
                index >= 0 -> {
                    val buffer = codec.getOutputBuffer(index)
                    if (buffer != null && info.size > 0) {
                        val bytes = ByteArray(info.size)
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        buffer.get(bytes)
                        val configBuffer = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        if (configBuffer) {
                            header = H264Packets.toAnnexB(bytes)
                            header?.let { send(it) }
                        } else {
                            send(accessUnit(bytes, key))
                        }
                    }
                    codec.releaseOutputBuffer(index, false)
                }
                else -> return
            }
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

    private fun send(annex: ByteArray) {
        val udp = socket ?: return
        val current = target.value ?: return
        val destination = resolve(current.host) ?: return
        if (!loggedFormat || loggedHost != current.host || loggedPort != current.port) {
            loggedFormat = true
            loggedHost = current.host
            loggedPort = current.port
            Log.i(TAG, "h264 ${encodedWidth}x${encodedHeight} -> ${current.host}:${current.port}")
        }
        for (chunk in H264Packets.packets(annex)) {
            udp.send(DatagramPacket(chunk, chunk.size, destination, current.port))
        }
    }

    private fun resolve(host: String): InetAddress? {
        if (resolvedHost == host) {
            return address
        }
        if (failedHost == host) {
            return null
        }
        return try {
            val resolved = InetAddress.getByName(host)
            address = resolved
            resolvedHost = host
            failedHost = null
            resolved
        } catch (e: Exception) {
            failedHost = host
            Log.w(TAG, "udp $host", e)
            null
        }
    }

    private fun releaseEncoder() {
        val codec = encoder ?: return
        encoder = null
        requestedWidth = 0
        requestedHeight = 0
        configuredBitrate = 0
        configuredFrameRate = 0
        try {
            codec.stop()
        } catch (_: Exception) {
        }
        codec.release()
    }

    private class CameraFrame(
        val data: ByteArray,
        val width: Int,
        val height: Int,
    )

    private data class StartedEncoder(
        val codec: MediaCodec,
        val width: Int,
        val height: Int,
    )

    private companion object {
        const val TAG = "ServerVideo"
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

private fun writeNv12(
    buffer: ByteBuffer,
    data: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    width: Int,
    height: Int,
    rotation: Int,
): Int {
    val (orientedWidth, orientedHeight) = orientedSize(srcWidth, srcHeight, rotation)
    val ySize = width * height
    val out = ByteArray(ySize * 3 / 2)
    for (row in 0 until height) {
        val oy = mapAxis(row, height, orientedHeight)
        val dst = row * width
        for (col in 0 until width) {
            val ox = mapAxis(col, width, orientedWidth)
            val (sx, sy) = sourcePoint(ox, oy, srcWidth, srcHeight, rotation)
            out[dst + col] = data[sy * srcWidth + sx]
        }
    }
    val chroma = srcWidth * srcHeight
    var dst = ySize
    for (row in 0 until height / 2) {
        val oy = mapAxis(row * 2, height, orientedHeight)
        for (col in 0 until width / 2) {
            val ox = mapAxis(col * 2, width, orientedWidth)
            val (sx, sy) = sourcePoint(ox, oy, srcWidth, srcHeight, rotation)
            val cx = (sx / 2).coerceIn(0, srcWidth / 2 - 1)
            val cy = (sy / 2).coerceIn(0, srcHeight / 2 - 1)
            val src = chroma + cy * srcWidth + cx * 2
            out[dst++] = data[src + 1]
            out[dst++] = data[src]
        }
    }
    buffer.put(out)
    return out.size
}

private fun mapAxis(index: Int, dstSize: Int, srcSize: Int): Int {
    if (dstSize <= 0 || srcSize <= 0) {
        return 0
    }
    return (index.toLong() * srcSize / dstSize).toInt().coerceIn(0, srcSize - 1)
}

private fun sourcePoint(
    orientedX: Int,
    orientedY: Int,
    srcWidth: Int,
    srcHeight: Int,
    rotation: Int,
): Pair<Int, Int> {
    val (x, y) = when (normalizedRotation(rotation)) {
        90 -> orientedY to (srcHeight - 1 - orientedX)
        180 -> (srcWidth - 1 - orientedX) to (srcHeight - 1 - orientedY)
        270 -> (srcWidth - 1 - orientedY) to orientedX
        else -> orientedX to orientedY
    }
    return x.coerceIn(0, srcWidth - 1) to y.coerceIn(0, srcHeight - 1)
}

private fun ByteBuffer.toByteArray(): ByteArray {
    val duplicate = duplicate()
    val bytes = ByteArray(duplicate.remaining())
    duplicate.get(bytes)
    return bytes
}
