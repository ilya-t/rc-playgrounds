package com.rc.playgrounds.server

import android.util.Log
import kotlinx.coroutines.flow.StateFlow
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

internal class UdpAnnexSink(
    private val target: StateFlow<VideoTarget?>,
) {
    private var socket: DatagramSocket? = null
    private var address: InetAddress? = null
    private var resolvedHost: String? = null
    private var failedHost: String? = null
    private var loggedFormat = false
    private var loggedHost: String? = null
    private var loggedPort = 0

    val isOpen: Boolean
        get() = socket != null

    fun open() {
        if (socket != null) {
            return
        }
        socket = DatagramSocket()
        val current = target.value
        if (current == null) {
            Log.i(SERVER_VIDEO_TAG, "udp waiting for client")
        } else {
            Log.i(SERVER_VIDEO_TAG, "udp ${current.host}:${current.port}")
        }
    }

    fun forgetFormat() {
        loggedFormat = false
    }

    fun send(annex: ByteArray, width: Int, height: Int) {
        val udp = socket ?: return
        val current = target.value ?: return
        val destination = resolve(current.host) ?: return
        if (!loggedFormat || loggedHost != current.host || loggedPort != current.port) {
            loggedFormat = true
            loggedHost = current.host
            loggedPort = current.port
            Log.i(SERVER_VIDEO_TAG, "h264 ${width}x${height} -> ${current.host}:${current.port}")
        }
        for (chunk in H264Packets.packets(annex)) {
            udp.send(DatagramPacket(chunk, chunk.size, destination, current.port))
        }
    }

    fun close() {
        val udp = socket ?: return
        socket = null
        address = null
        resolvedHost = null
        failedHost = null
        loggedFormat = false
        loggedHost = null
        loggedPort = 0
        try {
            udp.close()
        } catch (_: Exception) {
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
            Log.w(SERVER_VIDEO_TAG, "udp $host", e)
            null
        }
    }
}
