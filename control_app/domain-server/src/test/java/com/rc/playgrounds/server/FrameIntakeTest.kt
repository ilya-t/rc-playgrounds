package com.rc.playgrounds.server

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameIntakeTest {
    private val intake = FrameIntake()

    @Test
    fun `idle intake accepts a frame`() {
        assertTrue(intake.hasRoom())
        val frame = frame()
        assertFalse(intake.offer(frame))
        assertSame(frame, intake.take())
        assertNull(intake.take())
    }

    @Test
    fun `busy intake does not accept a frame`() {
        intake.markBusy()
        assertFalse(intake.hasRoom())
        intake.markIdle()
        assertTrue(intake.hasRoom())
    }

    @Test
    fun `intake holding a frame does not accept another until it is taken`() {
        intake.offer(frame())
        assertFalse(intake.hasRoom())
        intake.take()
        assertTrue(intake.hasRoom())
    }

    @Test
    fun `offer replaces the waiting frame`() {
        val first = frame()
        val second = frame()
        assertFalse(intake.offer(first))
        assertTrue(intake.offer(second))
        assertSame(second, intake.take())
        assertFalse(intake.hasPending())
    }

    @Test
    fun `worker starts once until it is finished`() {
        assertTrue(intake.tryStartWorker())
        assertFalse(intake.tryStartWorker())
        intake.finishWorker()
        assertTrue(intake.tryStartWorker())
    }

    @Test
    fun `start is ignored while already running`() {
        assertTrue(intake.start())
        assertTrue(intake.isRunning)
        assertFalse(intake.start())
        intake.stop()
        assertFalse(intake.isRunning)
    }

    private fun frame() = CameraFrame(byteArrayOf(1, 2, 3), 2, 2)
}
