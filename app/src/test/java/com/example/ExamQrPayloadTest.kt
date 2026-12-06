package com.example

import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.share.Base45
import com.example.share.ExamQrPayload
import com.example.share.SharedExamError
import com.example.share.SharedExamResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExamQrPayloadTest {

    private val samples = listOf(SharedExamSamples.mixed, SharedExamSamples.noHeaders, SharedExamSamples.arabic)

    private fun decodeOne(text: String): QuizTemplate =
        (ExamQrPayload.decode(text) as SharedExamResult.Success).exams.single()

    private fun deflate(bytes: ByteArray): ByteArray {
        val d = Deflater(9, true)
        d.setInput(bytes)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    private fun codeOf(json: String) = ExamQrPayload.PREFIX + Base45.encode(deflate(json.toByteArray(Charsets.UTF_8)))

    private fun assertFailure(expected: SharedExamError, result: SharedExamResult) =
        assertEquals(SharedExamResult.Failure(expected), result)

    @Test
    fun qrRoundTripKeepsSheetAndGrades() {
        for (q in samples) {
            assertSameSheetAndGrades(q, decodeOne(ExamQrPayload.encode(q)!!))
        }
    }

    @Test
    fun arabicTitleSurvives() {
        val a = SharedExamSamples.arabic
        val back = decodeOne(ExamQrPayload.encode(a)!!)
        assertEquals(a.title, back.title)
        assertEquals(a.schoolName, back.schoolName)
        assertEquals(a.subject, back.subject)
    }

    @Test
    fun qrTextIsPlainQrAlphanumeric() {
        val allowed = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ \$%*+-./:"
        for (q in samples) {
            val text = ExamQrPayload.encode(q)!!
            assertTrue(text.startsWith("OG1:"))
            assertTrue(text.all { it in allowed })
        }
    }

    @Test
    fun typicalSixtyQuestionExamIsSmall() {
        val len = ExamQrPayload.encode(SharedExamSamples.arabic)!!.length
        println("arabic QR text length = $len")
        assertTrue("length was $len", len < 500)
    }

    @Test
    fun oversizedExamIsRefused() {
        val rnd = Random(7)
        val chars = ('a'..'z') + ('A'..'Z') + ('0'..'9')
        val big = SharedExamSamples.arabic.copy(
            questionTypes = (1..60).associate { it.toString() to QuestionType.TEXT_ANSWER.name },
            textAnswerKeys = (1..60).associate { q -> q.toString() to String(CharArray(200) { chars[rnd.nextInt(chars.size)] }) }
        )
        assertNull(ExamQrPayload.encode(big))
    }

    @Test
    fun qrLeavesOutQuestionTexts() {
        val back = decodeOne(ExamQrPayload.encode(SharedExamSamples.mixed)!!)
        assertTrue(back.questionContents.isEmpty())
        assertEquals("", back.curriculum)
    }

    @Test
    fun refusesBadCodes() {
        assertFailure(SharedExamError.NOT_AN_EXAM, ExamQrPayload.decode("HELLO"))
        assertFailure(SharedExamError.DAMAGED, ExamQrPayload.decode("OG1:" + "ab"))
        val good = ExamQrPayload.encode(SharedExamSamples.mixed)!!
        assertFailure(SharedExamError.DAMAGED, ExamQrPayload.decode(good.substring(0, good.length / 2)))
        assertFailure(SharedExamError.NEWER_VERSION, ExamQrPayload.decode(codeOf("{\"v\":2,\"i\":\"x\",\"t\":\"T\"}")))
        assertFailure(SharedExamError.DAMAGED, ExamQrPayload.decode(codeOf("{\"v\":1,\"i\":\"x\"}")))
        assertFailure(SharedExamError.DAMAGED, ExamQrPayload.decode(codeOf("[1,2]")))
        assertFailure(SharedExamError.DAMAGED, ExamQrPayload.decode(codeOf("[".repeat(100_000))))
    }

    // Neither org.json hands a non-finite number to the decoder today (Android refuses it at parse
    // time; the reference jar keeps it as a string), so this pins the outcome, whichever parser runs.
    @Test
    fun nonFiniteNumbersNeverComeThrough() {
        for (literal in listOf("\"NaN\"", "NaN", "-NaN", "1e999", "-1e999", "\"Infinity\"")) {
            for (key in listOf("p", "w")) {
                val r = ExamQrPayload.decode(codeOf("{\"v\":1,\"i\":\"x\",\"t\":\"T\",\"$key\":$literal}"))
                if (r is SharedExamResult.Success) {
                    val q = r.exams.single()
                    assertTrue("$key=$literal", q.pointsPerQuestion.isFinite() && q.omrWidthCm.isFinite())
                } else {
                    assertFailure(SharedExamError.DAMAGED, r)
                }
            }
        }
    }

    @Test
    fun refusesDecompressionBomb() {
        val code = ExamQrPayload.PREFIX + Base45.encode(deflate(ByteArray(2_000_000) { ' '.code.toByte() }))
        val start = System.nanoTime()
        assertFailure(SharedExamError.DAMAGED, ExamQrPayload.decode(code))
        assertTrue((System.nanoTime() - start) / 1_000_000 < 1000)
    }
}
