package com.rc.playgrounds.server

internal fun scaleNv21ToNv12(
    src: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    dst: ByteArray,
    dstWidth: Int,
    dstHeight: Int,
    rotation: Int,
): Int {
    when (normalizedRotation(rotation)) {
        90 -> scale90(src, srcWidth, srcHeight, dst, dstWidth, dstHeight)
        180 -> scale180(src, srcWidth, srcHeight, dst, dstWidth, dstHeight)
        270 -> scale270(src, srcWidth, srcHeight, dst, dstWidth, dstHeight)
        else -> scale0(src, srcWidth, srcHeight, dst, dstWidth, dstHeight)
    }
    return dstWidth * dstHeight * 3 / 2
}

private fun scale0(
    src: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    dst: ByteArray,
    dstWidth: Int,
    dstHeight: Int,
) {
    var dstIndex = 0
    for (row in 0 until dstHeight) {
        val srcRow = (row.toLong() * srcHeight / dstHeight).toInt() * srcWidth
        for (col in 0 until dstWidth) {
            val sx = (col.toLong() * srcWidth / dstWidth).toInt()
            dst[dstIndex++] = src[srcRow + sx]
        }
    }
    val chroma = srcWidth * srcHeight
    val maxCx = srcWidth / 2 - 1
    val maxCy = srcHeight / 2 - 1
    for (row in 0 until dstHeight / 2) {
        val sy = ((row * 2L) * srcHeight / dstHeight).toInt()
        val cy = (sy / 2).coerceIn(0, maxCy)
        val srcRow = chroma + cy * srcWidth
        for (col in 0 until dstWidth / 2) {
            val sx = ((col * 2L) * srcWidth / dstWidth).toInt()
            val cx = (sx / 2).coerceIn(0, maxCx)
            val srcIndex = srcRow + cx * 2
            dst[dstIndex++] = src[srcIndex + 1]
            dst[dstIndex++] = src[srcIndex]
        }
    }
}

private fun scale180(
    src: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    dst: ByteArray,
    dstWidth: Int,
    dstHeight: Int,
) {
    var dstIndex = 0
    val lastX = srcWidth - 1
    val lastY = srcHeight - 1
    for (row in 0 until dstHeight) {
        val sy = lastY - (row.toLong() * srcHeight / dstHeight).toInt()
        val srcRow = sy * srcWidth
        for (col in 0 until dstWidth) {
            val sx = lastX - (col.toLong() * srcWidth / dstWidth).toInt()
            dst[dstIndex++] = src[srcRow + sx]
        }
    }
    val chroma = srcWidth * srcHeight
    val maxCx = srcWidth / 2 - 1
    val maxCy = srcHeight / 2 - 1
    for (row in 0 until dstHeight / 2) {
        val oy = ((row * 2L) * srcHeight / dstHeight).toInt()
        val sy = lastY - oy
        val cy = (sy / 2).coerceIn(0, maxCy)
        val srcRow = chroma + cy * srcWidth
        for (col in 0 until dstWidth / 2) {
            val ox = ((col * 2L) * srcWidth / dstWidth).toInt()
            val sx = lastX - ox
            val cx = (sx / 2).coerceIn(0, maxCx)
            val srcIndex = srcRow + cx * 2
            dst[dstIndex++] = src[srcIndex + 1]
            dst[dstIndex++] = src[srcIndex]
        }
    }
}

private fun scale90(
    src: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    dst: ByteArray,
    dstWidth: Int,
    dstHeight: Int,
) {
    var dstIndex = 0
    val lastY = srcHeight - 1
    for (row in 0 until dstHeight) {
        val sx = (row.toLong() * srcWidth / dstHeight).toInt()
        for (col in 0 until dstWidth) {
            val sy = lastY - (col.toLong() * srcHeight / dstWidth).toInt()
            dst[dstIndex++] = src[sy * srcWidth + sx]
        }
    }
    val chroma = srcWidth * srcHeight
    val maxCx = srcWidth / 2 - 1
    val maxCy = srcHeight / 2 - 1
    for (row in 0 until dstHeight / 2) {
        val oy = ((row * 2L) * srcWidth / dstHeight).toInt()
        val sx = oy
        val cx = (sx / 2).coerceIn(0, maxCx)
        for (col in 0 until dstWidth / 2) {
            val ox = ((col * 2L) * srcHeight / dstWidth).toInt()
            val sy = lastY - ox
            val cy = (sy / 2).coerceIn(0, maxCy)
            val srcIndex = chroma + cy * srcWidth + cx * 2
            dst[dstIndex++] = src[srcIndex + 1]
            dst[dstIndex++] = src[srcIndex]
        }
    }
}

private fun scale270(
    src: ByteArray,
    srcWidth: Int,
    srcHeight: Int,
    dst: ByteArray,
    dstWidth: Int,
    dstHeight: Int,
) {
    var dstIndex = 0
    val lastX = srcWidth - 1
    for (row in 0 until dstHeight) {
        val sx = lastX - (row.toLong() * srcWidth / dstHeight).toInt()
        for (col in 0 until dstWidth) {
            val sy = (col.toLong() * srcHeight / dstWidth).toInt()
            dst[dstIndex++] = src[sy * srcWidth + sx]
        }
    }
    val chroma = srcWidth * srcHeight
    val maxCx = srcWidth / 2 - 1
    val maxCy = srcHeight / 2 - 1
    for (row in 0 until dstHeight / 2) {
        val oy = ((row * 2L) * srcWidth / dstHeight).toInt()
        val sx = lastX - oy
        val cx = (sx / 2).coerceIn(0, maxCx)
        for (col in 0 until dstWidth / 2) {
            val ox = ((col * 2L) * srcHeight / dstWidth).toInt()
            val sy = ox
            val cy = (sy / 2).coerceIn(0, maxCy)
            val srcIndex = chroma + cy * srcWidth + cx * 2
            dst[dstIndex++] = src[srcIndex + 1]
            dst[dstIndex++] = src[srcIndex]
        }
    }
}
