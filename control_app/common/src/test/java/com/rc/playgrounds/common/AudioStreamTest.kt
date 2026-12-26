package com.rc.playgrounds.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioStreamTest {
    @Test
    fun `positive bitrate is kept`() {
        assertEquals(AudioStream(32), AudioStream.valid(32))
    }

    @Test
    fun `zero and negative bitrates disable the stream`() {
        assertNull(AudioStream.valid(0))
        assertNull(AudioStream.valid(-1))
    }
}
