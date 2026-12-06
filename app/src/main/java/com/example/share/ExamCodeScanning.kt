package com.example.share

import java.nio.ByteBuffer

/** The pure parts of the exam-code scanner, kept apart from the camera so they can be tested. */
object ExamCodeScanning {
    /**
     * The [width] x [height] grey image of a camera plane as exactly width*height bytes, the shape
     * [ExamQrCodes.decode] needs. Rows start [rowStride] bytes apart and pixels [pixelStride] apart;
     * the last row may end right after its last pixel. Reads from the plane's position without
     * moving it. Null when the plane is too small for the image.
     */
    fun packLuminance(plane: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int): ByteArray? {
        if (width <= 0 || height <= 0 || pixelStride <= 0) return null
        val rowSpan = (width - 1).toLong() * pixelStride + 1
        if (rowStride < rowSpan) return null
        val needed = (height - 1).toLong() * rowStride + rowSpan
        if (plane.remaining() < needed) return null

        // A duplicate shares the bytes but has its own position, so the plane's isn't moved.
        val src = plane.duplicate()
        if (pixelStride == 1) {
            val raw = ByteArray(needed.toInt())
            src.get(raw)
            if (rowStride == width) return raw
            val out = ByteArray(width * height)
            for (y in 0 until height) System.arraycopy(raw, y * rowStride, out, y * width, width)
            return out
        }
        val base = src.position()
        val out = ByteArray(width * height)
        for (y in 0 until height) {
            val row = base + y * rowStride
            for (x in 0 until width) out[y * width + x] = src.get(row + x * pixelStride)
        }
        return out
    }
}

/**
 * The camera sees the same code many times a second. A text the scanner turned down is held back
 * for [windowMillis], so it isn't handled again on every frame. Used from the main thread only.
 */
class RejectedCodeFilter(private val windowMillis: Long) {
    private var lastText: String? = null
    private var lastAtMillis = 0L

    fun shouldHandle(text: String, nowMillis: Long): Boolean =
        text != lastText || nowMillis - lastAtMillis >= windowMillis

    fun rejected(text: String, nowMillis: Long) {
        lastText = text
        lastAtMillis = nowMillis
    }
}
