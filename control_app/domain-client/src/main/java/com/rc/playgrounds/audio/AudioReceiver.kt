package com.rc.playgrounds.audio

import android.util.Log
import com.rc.playgrounds.config.ActiveConfigProvider
import com.rc.playgrounds.config.Config
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.StandardProtocolFamily
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.DatagramChannel

class AudioReceiver(
    scope: CoroutineScope,
    config: ActiveConfigProvider,
) {
    init {
        scope.launch(Dispatchers.IO) {
            var listenJob: Job? = null
            try {
                config.configFlow
                    .map { listenTarget(it) }
                    .distinctUntilChanged()
                    .collect { target ->
                        listenJob?.cancelAndJoin()
                        listenJob = null
                        if (target == null) {
                            return@collect
                        }
                        listenJob = this@launch.launch { listen(target.port) }
                    }
            } finally {
                listenJob?.cancelAndJoin()
            }
        }
    }

    private suspend fun listen(port: Int) {
        val player = OpusPlayer()
        if (!player.start()) {
            return
        }
        val socket = try {
            ipv4Socket(port)
        } catch (e: Exception) {
            Log.e(TAG, "bind $port", e)
            player.release()
            return
        }
        Log.i(TAG, "udp 0.0.0.0:$port")
        val buffer = ByteArray(BUFFER_SIZE)
        val packet = DatagramPacket(buffer, buffer.size)
        try {
            coroutineScope {
                launch {
                    try {
                        awaitCancellation()
                    } finally {
                        socket.close()
                    }
                }
                while (isActive) {
                    try {
                        packet.length = buffer.size
                        socket.receive(packet)
                        val frame = parsePacket(packet) ?: continue
                        player.play(frame.opus, frame.timestampUs)
                    } catch (_: SocketTimeoutException) {
                    } catch (e: SocketException) {
                        if (isActive && !socket.isClosed) {
                            Log.e(TAG, "receive", e)
                        }
                        return@coroutineScope
                    } catch (e: Exception) {
                        if (e is CancellationException) {
                            throw e
                        }
                        Log.e(TAG, "receive", e)
                    }
                }
            }
        } finally {
            socket.close()
            player.release()
        }
    }

    private fun ipv4Socket(port: Int): DatagramSocket {
        val channel = DatagramChannel.open(StandardProtocolFamily.INET)
        channel.configureBlocking(true)
        val socket = channel.socket()
        socket.reuseAddress = true
        channel.bind(InetSocketAddress(InetAddress.getByName(IPV4_WILDCARD), port))
        socket.soTimeout = TIMEOUT_MS
        return socket
    }

    private companion object {
        const val TAG = "Audio"
        const val IPV4_WILDCARD = "0.0.0.0"
        const val BUFFER_SIZE = 2048
        const val TIMEOUT_MS = 250
    }
}

private data class AudioListenTarget(
    val port: Int,
    val bitrateKbps: Int,
)

private const val HEADER_SIZE = 12

internal data class AudioFrame(
    val timestampUs: Long,
    val opus: ByteArray,
)

private fun listenTarget(config: Config): AudioListenTarget? {
    val stream = config.resolvedAudioStream() ?: return null
    val port = config.mobileClient?.audioPort(config.env) ?: return null
    if (port !in 1..65535) {
        return null
    }
    return AudioListenTarget(port = port, bitrateKbps = stream.bitrateKbps)
}

internal fun parsePacket(packet: DatagramPacket): AudioFrame? {
    if (packet.length < HEADER_SIZE) {
        return null
    }
    val buffer = ByteBuffer.wrap(packet.data, packet.offset, packet.length)
        .order(ByteOrder.BIG_ENDIAN)
    buffer.int
    val timestampUs = buffer.long
    val opusSize = packet.length - HEADER_SIZE
    if (opusSize <= 0) {
        return null
    }
    val opus = ByteArray(opusSize)
    buffer.get(opus)
    return AudioFrame(timestampUs = timestampUs, opus = opus)
}
