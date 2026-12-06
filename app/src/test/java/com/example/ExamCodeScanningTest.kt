package com.example

import com.example.share.ExamCodeScanning
import com.example.share.ExamQrCodes
import com.example.share.RejectedCodeFilter
import com.google.zxing.common.BitMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class ExamCodeScanningTest {

    /** A width x height image whose pixel (x, y) is x + 10 * y, laid out in a camera-style plane. */
    private fun plane(
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int = 1,
        lead: Int = 0,
        fullLastRow: Boolean = true,
        direct: Boolean = false,
        pixel: (Int, Int) -> Byte = { x, y -> (x + 10 * y).toByte() }
    ): ByteBuffer {
        val lastRow = if (fullLastRow) rowStride else (width - 1) * pixelStride + 1
        val size = lead + (height - 1) * rowStride + lastRow
        val buf = if (direct) ByteBuffer.allocateDirect(size) else ByteBuffer.allocate(size)
        for (i in 0 until size) buf.put(i, 0x55)
        for (y in 0 until height) for (x in 0 until width) {
            buf.put(lead + y * rowStride + x * pixelStride, pixel(x, y))
        }
        buf.position(lead)
        return buf
    }

    private fun expected(width: Int, height: Int): ByteArray =
        ByteArray(width * height) { i -> (i % width + 10 * (i / width)).toByte() }

    @Test
    fun packedRowsComeBackAsTheyAre() {
        val out = ExamCodeScanning.packLuminance(plane(4, 3, rowStride = 4), 4, 3, rowStride = 4, pixelStride = 1)
        assertEquals(expected(4, 3).toList(), out?.toList())
    }

    @Test
    fun rowPaddingIsDropped() {
        val out = ExamCodeScanning.packLuminance(plane(4, 3, rowStride = 7), 4, 3, rowStride = 7, pixelStride = 1)
        assertEquals(12, out?.size)
        assertEquals(expected(4, 3).toList(), out?.toList())
    }

    @Test
    fun aShortLastRowIsEnough() {
        // Real camera planes often end right after the last pixel, not after a full row stride.
        val buf = plane(5, 4, rowStride = 8, fullLastRow = false, direct = true)
        assertEquals(3 * 8 + 5, buf.remaining())
        val out = ExamCodeScanning.packLuminance(buf, 5, 4, rowStride = 8, pixelStride = 1)
        assertEquals(expected(5, 4).toList(), out?.toList())
    }

    @Test
    fun pixelStrideSkipsTheBytesBetweenPixels() {
        val buf = plane(3, 2, rowStride = 8, pixelStride = 2, fullLastRow = false)
        val out = ExamCodeScanning.packLuminance(buf, 3, 2, rowStride = 8, pixelStride = 2)
        assertEquals(expected(3, 2).toList(), out?.toList())
    }

    @Test
    fun readsFromThePlanePositionAndLeavesItThere() {
        val buf = plane(4, 2, rowStride = 6, lead = 3)
        val out = ExamCodeScanning.packLuminance(buf, 4, 2, rowStride = 6, pixelStride = 1)
        assertEquals(expected(4, 2).toList(), out?.toList())
        assertEquals(3, buf.position())
    }

    @Test
    fun aPlaneTooSmallForTheImageGivesNull() {
        val buf = plane(5, 4, rowStride = 8, fullLastRow = false)
        buf.limit(buf.limit() - 1)
        assertNull(ExamCodeScanning.packLuminance(buf, 5, 4, rowStride = 8, pixelStride = 1))
        assertNull(ExamCodeScanning.packLuminance(plane(4, 2, rowStride = 4), 4, 2, rowStride = 3, pixelStride = 1))
        assertNull(ExamCodeScanning.packLuminance(plane(4, 2, rowStride = 4), 0, 2, rowStride = 4, pixelStride = 1))
        assertNull(ExamCodeScanning.packLuminance(plane(4, 2, rowStride = 4), 4, 2, rowStride = 4, pixelStride = 0))
    }

    @Test
    fun aCodeInAPaddedCameraPlaneDecodes() {
        val text = "OG1:" + "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 \$%*+-./:".repeat(6)
        val matrix = ExamQrCodes.encode(text)
        for (turned in listOf(false, true)) {
            val (w, h, dark) = drawn(matrix, scale = 4, turned = turned)
            val rowStride = w + 64
            val buf = plane(w, h, rowStride, fullLastRow = false, direct = true) { x, y ->
                if (dark(x, y)) 20 else 230.toByte()
            }
            val luma = ExamCodeScanning.packLuminance(buf, w, h, rowStride, pixelStride = 1)!!
            assertEquals("turned=$turned", text, ExamQrCodes.decode(luma, w, h))
        }
    }

    /** The code at [scale] px per module with a white border, optionally turned a quarter. */
    private fun drawn(matrix: BitMatrix, scale: Int, turned: Boolean): Triple<Int, Int, (Int, Int) -> Boolean> {
        val border = 24
        val side = matrix.width * scale + border * 2
        val dark = { x: Int, y: Int ->
            val (mx, my) = if (turned) Pair(y, side - 1 - x) else Pair(x, y)
            val cx = mx - border
            val cy = my - border
            cx >= 0 && cy >= 0 && cx < matrix.width * scale && cy < matrix.height * scale &&
                matrix.get(cx / scale, cy / scale)
        }
        return Triple(side, side, dark)
    }

    @Test
    fun aRejectedTextIsHeldBackOnlyForItsWindow() {
        val filter = RejectedCodeFilter(windowMillis = 1_500)
        assertTrue(filter.shouldHandle("hello", nowMillis = 0))
        filter.rejected("hello", nowMillis = 0)
        assertFalse(filter.shouldHandle("hello", nowMillis = 1_499))
        assertTrue(filter.shouldHandle("other", nowMillis = 1_000))
        assertTrue(filter.shouldHandle("hello", nowMillis = 1_500))
    }

    @Test
    fun aNewRejectionReplacesTheOldOne() {
        val filter = RejectedCodeFilter(windowMillis = 1_500)
        filter.rejected("first", nowMillis = 0)
        filter.rejected("second", nowMillis = 100)
        assertTrue(filter.shouldHandle("first", nowMillis = 200))
        assertFalse(filter.shouldHandle("second", nowMillis = 200))
    }
}
