package com.example

import com.example.share.ExamQrCodes
import com.example.share.ExamQrPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.google.zxing.common.BitMatrix

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExamQrCodesTest {

    private val scale = 6
    private val border = 40

    private fun render(matrix: BitMatrix): Triple<ByteArray, Int, Int> {
        val w = matrix.width * scale + border * 2
        val h = matrix.height * scale + border * 2
        val px = ByteArray(w * h) { 255.toByte() }
        for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
            if (!matrix.get(x, y)) continue
            for (dy in 0 until scale) for (dx in 0 until scale) {
                px[(border + y * scale + dy) * w + border + x * scale + dx] = 0
            }
        }
        return Triple(px, w, h)
    }

    private fun blur(px: ByteArray, w: Int, h: Int): ByteArray = ByteArray(w * h) { i ->
        val x = i % w
        val y = i / w
        var sum = 0
        var n = 0
        for (dy in -1..1) for (dx in -1..1) {
            val xx = x + dx
            val yy = y + dy
            if (xx in 0 until w && yy in 0 until h) {
                sum += px[yy * w + xx].toInt() and 0xFF
                n++
            }
        }
        (sum / n).toByte()
    }

    private fun turn90(px: ByteArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = px[y * w + x]
        return out
    }

    private val text get() = ExamQrPayload.encode(SharedExamSamples.arabic)!!

    @Test
    fun codeReadsBackFromAnImage() {
        val (px, w, h) = render(ExamQrCodes.encode(text))
        assertEquals(text, ExamQrCodes.decode(px, w, h))
    }

    @Test
    fun codeReadsBackWhenBlurredAndTurned() {
        val (px, w, h) = render(ExamQrCodes.encode(text))
        // after the turn the image is h wide and w tall
        assertEquals(text, ExamQrCodes.decode(turn90(blur(px, w, h), w, h), h, w))
    }

    @Test
    fun limitSizeIsVersionTwentyOrLess() {
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ \$%*+-./:"
        fun text(n: Int) = String(CharArray(n) { alphabet[(it * 7 + it / 45) % alphabet.length] })
        assertTrue(ExamQrCodes.versionFor(text(ExamQrPayload.MAX_CHARS)) <= 20)
        assertTrue(ExamQrCodes.versionFor(text(ExamQrPayload.MAX_CHARS + 1)) > 20)
    }

    @Test
    fun plainPaperHasNoCode() {
        val px = ByteArray(300 * 300) { 255.toByte() }
        assertNull(ExamQrCodes.decode(px, 300, 300))
    }
}
