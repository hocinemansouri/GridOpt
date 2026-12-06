package com.example

import com.example.backup.QuizJsonCodec
import com.example.data.model.QuizTemplate
import com.example.share.SharedExamCodec
import com.example.share.SharedExamError
import com.example.share.SharedExamResult
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedExamCodecTest {

    private val samples = listOf(SharedExamSamples.mixed, SharedExamSamples.noHeaders, SharedExamSamples.arabic)

    private fun decode(text: String, newId: () -> String = { "new-id" }) =
        SharedExamCodec.decodeFile(text.toByteArray(), newId)

    private fun exams(result: SharedExamResult) = (result as SharedExamResult.Success).exams

    private fun failure(result: SharedExamResult) = (result as SharedExamResult.Failure).error

    private fun fileWith(vararg exams: JSONObject, v: Int = 1) = JSONObject()
        .put("kind", "optigrade-exam").put("v", v).put("exams", JSONArray(exams.toList())).toString()

    private fun json(q: QuizTemplate) = QuizJsonCodec.encode(q, includeLocalStats = false)

    @Test
    fun fileRoundTripKeepsSheetAndGrades() {
        for (q in samples) {
            val text = SharedExamCodec.encodeFile(listOf(q))
            assertSameSheetAndGrades(q, exams(SharedExamCodec.decodeFile(text.toByteArray())).single())
        }
    }

    @Test
    fun fileKeepsQuestionTextsAndExamPaperLayout() {
        val q = SharedExamSamples.mixed
        val back = exams(decode(SharedExamCodec.encodeFile(listOf(q)))).single()
        assertEquals(q.questionContents, back.questionContents)
        assertEquals(q.labelPlacements, back.labelPlacements)
        assertEquals(q.examPageCount, back.examPageCount)
        assertEquals(q.examColumnCount, back.examColumnCount)
        assertEquals(q.omrPlacement, back.omrPlacement)
        assertEquals(q.curriculum, back.curriculum)
    }

    @Test
    fun fileNeverCarriesLocalStats() {
        val text = SharedExamCodec.encodeFile(listOf(SharedExamSamples.mixed))
        for (key in listOf("studentCount", "createdAtMillis", "updatedAtMillis")) {
            assertFalse(key, text.contains(key))
        }
        val withStats = QuizJsonCodec.encode(SharedExamSamples.mixed, includeLocalStats = true)
        withStats.put("studentCount", 7)
        val back = exams(decode(fileWith(withStats))).single()
        assertEquals(0L, back.studentCount)
    }

    @Test
    fun fileKeepsVersionOrder() {
        val three = listOf("c-3", "a-1", "b-2").map { SharedExamSamples.noHeaders.copy(id = it) }
        val back = exams(decode(SharedExamCodec.encodeFile(three)))
        assertEquals(listOf("c-3", "a-1", "b-2"), back.map { it.id })
    }

    @Test
    fun refusesNonExams() {
        assertEquals(SharedExamError.NOT_AN_EXAM, failure(decode("{not json")))
        assertEquals(SharedExamError.NOT_AN_EXAM, failure(decode("""{"kind":"other","v":1,"exams":[]}""")))
        val backup = JSONObject().put("version", 3).put("quizzes", JSONArray().put(json(SharedExamSamples.mixed)))
        assertEquals(SharedExamError.NOT_AN_EXAM, failure(decode(backup.toString())))
    }

    @Test
    fun nonJsonFilesAreNotExams() {
        val pdf = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n".toByteArray()
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        val csv = "name,score\nAli,5\n".toByteArray()
        val inputs = listOf(pdf, png, ByteArray(0), "[]".toByteArray(), csv, "[1,2]".toByteArray())
        for (bytes in inputs) {
            assertEquals(SharedExamError.NOT_AN_EXAM, failure(SharedExamCodec.decodeFile(bytes)))
        }
    }

    @Test
    fun truncatedExamFileIsDamaged() {
        val text = SharedExamCodec.encodeFile(listOf(SharedExamSamples.mixed))
        assertEquals(SharedExamError.DAMAGED, failure(decode(text.substring(0, text.length / 2))))
    }

    @Test
    fun refusesNewerVersion() {
        assertEquals(SharedExamError.NEWER_VERSION, failure(decode(fileWith(json(SharedExamSamples.mixed), v = 2))))
    }

    @Test
    fun refusesTooLarge() {
        val bytes = ByteArray(SharedExamCodec.MAX_FILE_BYTES + 1) { 'x'.code.toByte() }
        assertEquals(SharedExamError.TOO_LARGE, failure(SharedExamCodec.decodeFile(bytes)))
    }

    @Test
    fun refusesEmptyOrTooManyExams() {
        assertEquals(SharedExamError.DAMAGED, failure(decode(fileWith())))
        val many = Array(27) { json(SharedExamSamples.noHeaders.copy(id = "e$it")) }
        assertEquals(SharedExamError.TOO_MANY_EXAMS, failure(decode(fileWith(*many))))
        assertEquals(26, exams(decode(fileWith(*many.copyOf(26).requireNoNulls()))).size)
    }

    @Test
    fun refusesExamsThatIsNotAnArray() {
        assertEquals(SharedExamError.DAMAGED, failure(decode("""{"kind":"optigrade-exam","v":1,"exams":"x"}""")))
    }

    @Test
    fun oneBadExamRefusesTheFile() {
        val q = SharedExamSamples.noHeaders
        val text = fileWith(json(q.copy(id = "a")), json(q.copy(id = "b", title = " ")), json(q.copy(id = "c")))
        assertEquals(SharedExamError.DAMAGED, failure(decode(text)))
    }

    // org.json reads the string "NaN" as a number. SQLite would store NaN as NULL in a NOT NULL column.
    @Test
    fun nonFiniteNumberIsDamaged() {
        val q = SharedExamSamples.noHeaders
        assertEquals(SharedExamError.DAMAGED, failure(decode(fileWith(json(q).put("pointsPerQuestion", "NaN")))))
        assertEquals(SharedExamError.DAMAGED, failure(decode(fileWith(json(q).put("omrWidthCm", "NaN")))))
    }

    @Test
    fun oneNonFiniteExamRefusesTheWholeFile() {
        val q = SharedExamSamples.noHeaders
        val text = fileWith(json(q.copy(id = "a")), json(q.copy(id = "b")).put("pointsPerQuestion", "NaN"))
        assertEquals(SharedExamError.DAMAGED, failure(decode(text)))
    }

    @Test
    fun sanitizeIncomingRefusesNonFiniteNumbers() {
        val q = SharedExamSamples.noHeaders
        for (bad in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertEquals(null, SharedExamCodec.sanitizeIncoming(q.copy(pointsPerQuestion = bad)) { "fresh" })
        }
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertEquals(null, SharedExamCodec.sanitizeIncoming(q.copy(omrWidthCm = bad)) { "fresh" })
        }
    }

    @Test
    fun oddIdsAreReplaced() {
        val q = SharedExamSamples.noHeaders
        assertEquals("new-id", exams(decode(fileWith(json(q.copy(id = "../../etc"))))).single().id)
        assertEquals("new-id", exams(decode(fileWith(json(q).apply { remove("id") }))).single().id)
        val good = "3f2a9c1e-8b7d-4e6f-a1b2-c3d4e5f60718"
        assertEquals(good, exams(decode(fileWith(json(q.copy(id = good))))).single().id)
    }

    @Test
    fun sanitizeIncomingCleansFields() {
        val q = SharedExamSamples.mixed.copy(
            title = "  " + "t".repeat(150),
            studentCount = 9L,
            answerKey = mapOf("1" to listOf("Z"))
        )
        val clean = SharedExamCodec.sanitizeIncoming(q) { "fresh" }!!
        assertEquals(100, clean.title.length)
        assertEquals(0L, clean.studentCount)
        assertEquals(emptyList<String>(), clean.answerKey["1"])
        assertEquals(null, SharedExamCodec.sanitizeIncoming(q.copy(title = "   ")) { "fresh" })
    }

    @Test
    fun deeplyNestedJunkIsDamaged() {
        val head = """{"kind":"optigrade-exam","v":1,"exams":"""
        val deep = head + "[".repeat(500_000)
        assertTrue(deep.length < SharedExamCodec.MAX_FILE_BYTES)
        assertEquals(SharedExamError.DAMAGED, failure(decode(deep)))
        assertEquals(SharedExamError.NOT_AN_EXAM, failure(decode("{\"a\":" + "[".repeat(500_000))))
        val inField = """{"kind":"optigrade-exam","v":1,"exams":[{"id":"a","title":"t","x":""" +
            "[".repeat(500_000)
        assertEquals(SharedExamError.DAMAGED, failure(decode(inField)))
    }

    @Test
    fun deeplyNestedFieldStringIsNotAnEscapingError() {
        val exam = json(SharedExamSamples.noHeaders).put("answerKeyJson", "[".repeat(500_000))
        val r = decode(fileWith(exam))
        assertTrue(r is SharedExamResult.Failure || r is SharedExamResult.Success)
    }

    @Test
    fun fileNameIsSafe() {
        val name = SharedExamCodec.fileNameFor(
            QuizTemplate(title = "Math / Algebra: T1?", templateCode = "QG-1001-A")
        )
        for (c in "/\\:*?\"<>|") assertFalse("$c in $name", name.contains(c))
        assertTrue(name.endsWith(".optigrade"))
        assertTrue(SharedExamCodec.fileNameFor(SharedExamSamples.arabic).contains("اختبار"))
        assertEquals(
            "exam_QG-1001-A.optigrade",
            SharedExamCodec.fileNameFor(QuizTemplate(title = "  ", templateCode = "QG-1001-A"))
        )
    }
}
