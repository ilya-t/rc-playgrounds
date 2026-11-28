package com.rc.playgrounds.server

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Nv21ScalerTest {
    @Test
    fun `180 degrees turns a 2 by 2 frame around and swaps chroma`() {
        val src = byteArrayOf(
            1, 2,
            3, 4,
            9, 8,
        )
        val dst = ByteArray(6)
        val written = scaleNv21ToNv12(src, 2, 2, dst, 2, 2, rotation = 180)
        assertEquals(6, written)
        assertArrayEquals(byteArrayOf(4, 3, 2, 1, 8, 9), dst)
    }

    @Test
    fun `90 degrees maps a known luma and chroma sample`() {
        val src = byteArrayOf(
            10, 11, 12, 13,
            20, 21, 22, 23,
            1, 2, 3, 4,
        )
        val dst = ByteArray(2 * 4 * 3 / 2)
        scaleNv21ToNv12(src, 4, 2, dst, 2, 4, rotation = 90)
        assertArrayEquals(
            byteArrayOf(
                20, 10,
                21, 11,
                22, 12,
                23, 13,
                2, 1,
                4, 3,
            ),
            dst,
        )
    }

    @Test
    fun `270 degrees maps the first pixel from the opposite source row`() {
        val src = byteArrayOf(
            10, 11, 12, 13,
            20, 21, 22, 23,
            1, 2, 3, 4,
        )
        val dst = ByteArray(2 * 4 * 3 / 2)
        scaleNv21ToNv12(src, 4, 2, dst, 2, 4, rotation = 270)
        assertEquals(13.toByte(), dst[0])
    }

    @Test
    fun `0 degrees keeps nearest luma and swaps nv21 chroma`() {
        val src = byteArrayOf(
            10, 11, 12, 13,
            20, 21, 22, 23,
            30, 40, 50, 60,
        )
        val dst = ByteArray(2 * 2 * 3 / 2 + 2) { 7 }
        val written = scaleNv21ToNv12(src, 4, 2, dst, 2, 2, rotation = 0)
        assertEquals(6, written)
        assertArrayEquals(byteArrayOf(10, 12, 20, 22, 40, 30), dst.copyOf(written))
        assertEquals(7.toByte(), dst[written])
    }

    @Test
    fun `scaled frames match the oriented sample for every rotation`() {
        val srcWidth = 8
        val srcHeight = 6
        val src = ByteArray(srcWidth * srcHeight * 3 / 2) { index -> (index * 17 + 3).toByte() }
        val cases = listOf(
            0 to (4 to 4),
            180 to (6 to 4),
            90 to (4 to 6),
            270 to (4 to 6),
            360 to (4 to 4),
            -90 to (4 to 6),
        )
        for ((rotation, size) in cases) {
            val (dstWidth, dstHeight) = size
            val dst = ByteArray(dstWidth * dstHeight * 3 / 2)
            scaleNv21ToNv12(src, srcWidth, srcHeight, dst, dstWidth, dstHeight, rotation)
            assertArrayEquals(
                expectedNv12(src, srcWidth, srcHeight, dstWidth, dstHeight, rotation),
                dst,
            )
        }
    }

    @Test
    fun `one hundred 1080p frames scale to 240p within two seconds`() {
        val srcWidth = 1920
        val srcHeight = 1080
        val src = ByteArray(srcWidth * srcHeight * 3 / 2) { index -> (index and 0xFF).toByte() }
        val size = outputSize(srcWidth, srcHeight, rotation = 180, targetHeight = 240)
        assertEquals(OutputSize(426, 240), size)
        val dst = ByteArray(size.width * size.height * 3 / 2)
        val once = ByteArray(dst.size)
        scaleNv21ToNv12(src, srcWidth, srcHeight, once, size.width, size.height, rotation = 180)
        var checksum = 0
        val started = System.nanoTime()
        repeat(100) {
            scaleNv21ToNv12(src, srcWidth, srcHeight, dst, size.width, size.height, rotation = 180)
            checksum += dst[100]
        }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("scaled 100 frames in ${elapsedMs}ms", elapsedMs < 2_000)
        assertEquals(once[100].toInt() * 100, checksum)
    }
}

private fun expectedNv12(
    src: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    dstWidth: Int,
    dstHeight: Int,
    rotation: Int,
): ByteArray {
    val turn = ((rotation % 360) + 360) % 360
    val swaps = turn == 90 || turn == 270
    val orientedWidth = if (swaps) srcHeight else srcWidth
    val orientedHeight = if (swaps) srcWidth else srcHeight
    val dst = ByteArray(dstWidth * dstHeight * 3 / 2)
    var dstIndex = 0
    for (row in 0 until dstHeight) {
        val oy = (row.toLong() * orientedHeight / dstHeight).toInt()
        for (col in 0 until dstWidth) {
            val ox = (col.toLong() * orientedWidth / dstWidth).toInt()
            val (sx, sy) = source(turn, ox, oy, srcWidth, srcHeight)
            dst[dstIndex++] = src[sy * srcWidth + sx]
        }
    }
    val chroma = srcWidth * srcHeight
    for (row in 0 until dstHeight / 2) {
        val oy = ((row * 2L) * orientedHeight / dstHeight).toInt()
        for (col in 0 until dstWidth / 2) {
            val ox = ((col * 2L) * orientedWidth / dstWidth).toInt()
            val (sx, sy) = source(turn, ox, oy, srcWidth, srcHeight)
            val cx = (sx / 2).coerceIn(0, srcWidth / 2 - 1)
            val cy = (sy / 2).coerceIn(0, srcHeight / 2 - 1)
            val srcIndex = chroma + cy * srcWidth + cx * 2
            dst[dstIndex++] = src[srcIndex + 1]
            dst[dstIndex++] = src[srcIndex]
        }
    }
    return dst
}

private fun source(
    rotation: Int,
    ox: Int,
    oy: Int,
    srcWidth: Int,
    srcHeight: Int,
): Pair<Int, Int> {
    return when (rotation) {
        90 -> oy to (srcHeight - 1 - ox)
        180 -> (srcWidth - 1 - ox) to (srcHeight - 1 - oy)
        270 -> (srcWidth - 1 - oy) to ox
        else -> ox to oy
    }
}
