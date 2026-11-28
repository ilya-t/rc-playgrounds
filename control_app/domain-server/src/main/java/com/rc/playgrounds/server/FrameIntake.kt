package com.rc.playgrounds.server

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal class CameraFrame(
    val data: ByteArray,
    val width: Int,
    val height: Int,
)

internal class FrameIntake {
    private val pending = AtomicReference<CameraFrame?>(null)
    private val workerRunning = AtomicBoolean(false)

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile
    private var busy = false

    fun start(): Boolean {
        if (isRunning) {
            return false
        }
        isRunning = true
        return true
    }

    fun stop() {
        isRunning = false
    }

    fun hasRoom(): Boolean = !busy && pending.get() == null

    fun offer(frame: CameraFrame): Boolean = pending.getAndSet(frame) != null

    fun take(): CameraFrame? = pending.getAndSet(null)

    fun hasPending(): Boolean = pending.get() != null

    fun markBusy() {
        busy = true
    }

    fun markIdle() {
        busy = false
    }

    fun tryStartWorker(): Boolean = workerRunning.compareAndSet(false, true)

    fun finishWorker() {
        workerRunning.set(false)
    }
}
