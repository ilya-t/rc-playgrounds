package com.rc.playgrounds.server

import android.media.MediaCodec
import android.media.MediaCodec.BufferInfo
import android.media.MediaFormat
import android.util.Log

internal class OpusEncoder {
    private val bufferInfo = BufferInfo()
    private var codec: MediaCodec? = null
    private var configuredBitrate = 0

    val isActive: Boolean
        get() = codec != null

    fun prepare(bitrateBps: Int): MediaCodec? {
        val current = codec
        if (current != null && configuredBitrate == bitrateBps) {
            return current
        }
        release()
        return try {
            val created = createEncoder(bitrateBps)
            codec = created
            configuredBitrate = bitrateBps
            created
        } catch (e: Exception) {
            Log.e(SERVER_AUDIO_TAG, "encoder ${bitrateBps}bps", e)
            null
        }
    }

    fun queue(active: MediaCodec, pcm: ByteArray, size: Int, timestampUs: Long): Boolean {
        val index = active.dequeueInputBuffer(ENQUEUE_TIMEOUT_US)
        if (index < 0) {
            return false
        }
        val buffer = active.getInputBuffer(index) ?: return false
        buffer.clear()
        buffer.put(pcm, 0, size)
        active.queueInputBuffer(index, 0, size, timestampUs, 0)
        return true
    }

    fun drain(active: MediaCodec, sink: UdpAudioSink, sequence: Sequence) {
        while (true) {
            val index = active.dequeueOutputBuffer(bufferInfo, 0)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                }
                index >= 0 -> {
                    val buffer = active.getOutputBuffer(index)
                    val config = bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (buffer != null && bufferInfo.size > 0 && !config) {
                        val frame = ByteArray(bufferInfo.size)
                        buffer.position(bufferInfo.offset)
                        buffer.limit(bufferInfo.offset + bufferInfo.size)
                        buffer.get(frame)
                        sink.send(AudioPackets.packet(sequence.next(), bufferInfo.presentationTimeUs, frame))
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
        configuredBitrate = 0
        try {
            active.stop()
        } catch (_: Exception) {
        }
        active.release()
    }

    private fun createEncoder(bitrateBps: Int): MediaCodec {
        val created = MediaCodec.createEncoderByType(MIME)
        try {
            created.configure(
                format(bitrateBps),
                null,
                null,
                MediaCodec.CONFIGURE_FLAG_ENCODE,
            )
            created.start()
            return created
        } catch (e: Exception) {
            created.release()
            throw e
        }
    }

    private fun format(bitrateBps: Int): MediaFormat {
        return MediaFormat.createAudioFormat(MIME, SAMPLE_RATE, CHANNELS).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAME_BYTES)
        }
    }

    companion object {
        const val SAMPLE_RATE = 48_000
        const val CHANNELS = 1
        const val FRAME_SAMPLES = 960
        const val FRAME_BYTES = FRAME_SAMPLES * 2
        const val FRAME_DURATION_US = 20_000L
        private const val MIME = MediaFormat.MIMETYPE_AUDIO_OPUS
        private const val ENQUEUE_TIMEOUT_US = 10_000L
    }
}

internal class Sequence {
    private var value = 0

    fun next(): Int {
        val current = value
        value += 1
        return current
    }

    fun reset() {
        value = 0
    }
}
