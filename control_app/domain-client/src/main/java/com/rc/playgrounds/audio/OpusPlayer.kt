package com.rc.playgrounds.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class OpusPlayer {
    private val bufferInfo = MediaCodec.BufferInfo()
    private var codec: MediaCodec? = null
    private var track: AudioTrack? = null
    private var sampleRate = SAMPLE_RATE
    private var channelCount = CHANNEL_COUNT
    private var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

    fun start(): Boolean {
        release()
        return try {
            val created = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
            created.configure(opusFormat(), null, null, 0)
            created.start()
            codec = created
            ensureTrack(SAMPLE_RATE, CHANNEL_COUNT, AudioFormat.ENCODING_PCM_16BIT)
            true
        } catch (e: Exception) {
            Log.e(TAG, "decoder", e)
            release()
            false
        }
    }

    fun play(opus: ByteArray, timestampUs: Long) {
        val active = codec ?: return
        try {
            queue(active, opus, timestampUs)
            drain(active)
        } catch (e: Exception) {
            Log.e(TAG, "play", e)
        }
    }

    fun release() {
        val active = codec
        codec = null
        if (active != null) {
            try {
                active.stop()
            } catch (_: Exception) {
            }
            active.release()
        }
        val current = track
        track = null
        if (current != null) {
            try {
                current.pause()
                current.flush()
                current.stop()
            } catch (_: Exception) {
            }
            current.release()
        }
    }

    private fun queue(active: MediaCodec, opus: ByteArray, timestampUs: Long) {
        repeat(QUEUE_ATTEMPTS) {
            val index = active.dequeueInputBuffer(INPUT_TIMEOUT_US)
            if (index >= 0) {
                val buffer = active.getInputBuffer(index) ?: return
                buffer.clear()
                if (opus.size > buffer.remaining()) {
                    Log.w(TAG, "drop opus ${opus.size}")
                    active.queueInputBuffer(index, 0, 0, timestampUs, 0)
                    return
                }
                buffer.put(opus)
                active.queueInputBuffer(index, 0, opus.size, timestampUs, 0)
                return
            }
            drain(active)
        }
        Log.w(TAG, "decoder busy")
    }

    private fun drain(active: MediaCodec) {
        while (true) {
            val index = active.dequeueOutputBuffer(bufferInfo, 0)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    applyOutputFormat(active.outputFormat)
                }
                index >= 0 -> {
                    val buffer = active.getOutputBuffer(index)
                    if (buffer != null &&
                        bufferInfo.size > 0 &&
                        bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                    ) {
                        writePcm(buffer, bufferInfo)
                    }
                    active.releaseOutputBuffer(index, false)
                }
                else -> return
            }
        }
    }

    private fun applyOutputFormat(format: MediaFormat) {
        val nextRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE, SAMPLE_RATE)
        val nextChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT, CHANNEL_COUNT)
        val nextEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        ensureTrack(nextRate, nextChannels, nextEncoding)
    }

    private fun writePcm(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        val current = track ?: return
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        val bytes = ByteArray(info.size)
        buffer.get(bytes)
        var offset = 0
        while (offset < bytes.size) {
            val written = current.write(bytes, offset, bytes.size - offset)
            if (written <= 0) {
                Log.w(TAG, "track write $written")
                return
            }
            offset += written
        }
    }

    private fun ensureTrack(rate: Int, channels: Int, encoding: Int) {
        if (track != null &&
            sampleRate == rate &&
            channelCount == channels &&
            pcmEncoding == encoding
        ) {
            return
        }
        val previous = track
        track = null
        previous?.release()
        sampleRate = rate
        channelCount = channels
        pcmEncoding = encoding
        val channelMask = if (channels == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val minBuffer = AudioTrack.getMinBufferSize(rate, channelMask, encoding)
            .coerceAtLeast(rate * channels * 2 / 10)
        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(encoding)
                    .setSampleRate(rate)
                    .setChannelMask(channelMask)
                    .build(),
            )
            .setBufferSizeInBytes(minBuffer)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        created.play()
        track = created
    }

    private companion object {
        const val TAG = "Audio"
        const val SAMPLE_RATE = 48_000
        const val CHANNEL_COUNT = 1
        const val INPUT_TIMEOUT_US = 10_000L
        const val QUEUE_ATTEMPTS = 8
    }
}

private fun opusFormat(): MediaFormat {
    val format = MediaFormat.createAudioFormat(
        MediaFormat.MIMETYPE_AUDIO_OPUS,
        48_000,
        1,
    )
    format.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
    format.setByteBuffer("csd-0", ByteBuffer.wrap(opusHead()))
    format.setByteBuffer("csd-1", nanosBuffer(312L * 1_000_000_000L / 48_000L))
    format.setByteBuffer("csd-2", nanosBuffer(80_000_000L))
    return format
}

private fun opusHead(): ByteArray {
    val header = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
    header.put("OpusHead".toByteArray(Charsets.US_ASCII))
    header.put(1)
    header.put(1)
    header.putShort(312)
    header.putInt(48_000)
    header.putShort(0)
    header.put(0)
    return header.array()
}

private fun nanosBuffer(value: Long): ByteBuffer {
    return ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(value).apply {
        rewind()
    }
}
