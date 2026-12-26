package com.rc.playgrounds.server

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.core.content.ContextCompat
import com.rc.playgrounds.common.AudioStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

internal const val SERVER_AUDIO_TAG = "ServerAudio"

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidServerAudioSender(
    private val context: Context,
    private val target: StateFlow<AudioTarget?>,
    private val stream: StateFlow<AudioStream?>,
    private val controls: StateFlow<ServerControlState>,
    private val scope: CoroutineScope,
) : ServerAudioSender {
    private val encoder = OpusEncoder()
    private val sink = UdpAudioSink(target)
    private val sequence = Sequence()
    private val encodeDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val pcm = ByteArray(OpusEncoder.FRAME_BYTES)

    @Volatile
    private var running = false

    private val workerRunning = AtomicBoolean(false)

    @Volatile
    private var recorder: AudioRecord? = null

    override fun start() {
        if (running) {
            return
        }
        running = true
        schedule()
    }

    override fun stop() {
        running = false
        haltRecorder()
        schedule()
    }

    private fun schedule() {
        if (!tryStartWorker()) {
            return
        }
        scope.launch(encodeDispatcher) {
            try {
                pump()
            } finally {
                workerRunning.set(false)
                val stopping = !running && (sink.isOpen || encoder.isActive || recorder != null)
                if (running || stopping) {
                    schedule()
                }
            }
        }
    }

    private suspend fun pump() {
        while (running) {
            if (!shouldCapture()) {
                shutdown()
                delay(IDLE_MS)
                continue
            }
            sink.open()
            val active = recorder ?: openRecorder()
            if (active == null) {
                shutdown()
                delay(IDLE_MS)
                continue
            }
            recorder = active
            try {
                capture(active)
            } catch (e: Exception) {
                Log.e(SERVER_AUDIO_TAG, "capture", e)
            }
            if (running && shouldCapture()) {
                shutdown()
                delay(IDLE_MS)
            }
        }
        shutdown()
    }

    private fun capture(active: AudioRecord) {
        var filled = 0
        var timestampUs = 0L
        while (running && shouldCapture()) {
            val params = stream.value ?: return
            val codec = encoder.prepare(params.bitrateKbps * 1_000)
            if (codec == null) {
                return
            }
            encoder.drain(codec, sink, sequence)
            val read = active.read(pcm, filled, pcm.size - filled)
            if (read < 0) {
                Log.e(SERVER_AUDIO_TAG, "read $read")
                haltRecorder()
                return
            }
            filled += read
            if (filled < pcm.size) {
                continue
            }
            val queued = encoder.queue(codec, pcm, filled, timestampUs)
            filled = 0
            if (!queued) {
                continue
            }
            timestampUs += OpusEncoder.FRAME_DURATION_US
            encoder.drain(codec, sink, sequence)
        }
    }

    private fun shouldCapture(): Boolean {
        if (!running || !controls.value.live) {
            return false
        }
        val params = stream.value
        if (params == null || params.bitrateKbps <= 0) {
            return false
        }
        if (target.value == null) {
            return false
        }
        return hasMicPermission()
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openRecorder(): AudioRecord? {
        val minBuffer = AudioRecord.getMinBufferSize(
            OpusEncoder.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            Log.e(SERVER_AUDIO_TAG, "buffer $minBuffer")
            return null
        }
        val created = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                OpusEncoder.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer.coerceAtLeast(OpusEncoder.FRAME_BYTES * 2),
            )
        } catch (e: Exception) {
            Log.e(SERVER_AUDIO_TAG, "record", e)
            return null
        }
        if (created.state != AudioRecord.STATE_INITIALIZED) {
            created.release()
            Log.e(SERVER_AUDIO_TAG, "record uninitialized")
            return null
        }
        return try {
            created.startRecording()
            if (created.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                created.release()
                Log.e(SERVER_AUDIO_TAG, "record start")
                null
            } else {
                Log.i(SERVER_AUDIO_TAG, "mic ${OpusEncoder.SAMPLE_RATE}Hz mono")
                created
            }
        } catch (e: Exception) {
            created.release()
            Log.e(SERVER_AUDIO_TAG, "record start", e)
            null
        }
    }

    private fun haltRecorder() {
        val active = recorder ?: return
        try {
            active.stop()
        } catch (_: Exception) {
        }
    }

    private fun shutdown() {
        val active = recorder
        recorder = null
        if (active != null) {
            try {
                active.stop()
            } catch (_: Exception) {
            }
            active.release()
        }
        encoder.release()
        sink.close()
        sequence.reset()
    }

    private fun tryStartWorker(): Boolean = workerRunning.compareAndSet(false, true)

    private companion object {
        const val IDLE_MS = 20L
    }
}
