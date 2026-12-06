package com.example

import com.example.backup.QuizJsonCodec
import com.example.data.model.CustomQuestionType
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuizTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuizJsonCodecTest {

    private fun sample() = QuizTemplate(
        id = "quiz-1",
        title = "اختبار الرياضيات",
        schoolName = "School",
        subject = "Math",
        curriculum = "Unit 3",
        examTime = "45 min",
        questionCount = 12L,
        choicesPerQuestion = 4L,
        columnsCount = 3L,
        answerKey = mapOf("1" to listOf("A"), "2" to listOf("B", "C")),
        questionTypes = mapOf("3" to "TEXT", "4" to "custom-1"),
        textAnswerKeys = mapOf("3" to "Paris|باريس"),
        customTypeDefs = mapOf(
            "custom-1" to CustomQuestionType(
                id = "custom-1",
                name = "Likert",
                optionLabels = listOf("A", "B", "C"),
                allowMultiple = false,
                createdAtMillis = 5L
            )
        ),
        omrFieldConfig = OmrFieldConfig(showColumnHeaders = false, showScoreBox = true),
        studentCount = 7L,
        createdAtMillis = 1_000L,
        updatedAtMillis = 2_000L
    )

    @Test
    fun encodeWithStatsWritesEveryBackupKey() {
        val keys = QuizJsonCodec.encode(sample(), includeLocalStats = true).keys().asSequence().toSet()
        val expected = setOf(
            "id", "title", "schoolName", "subject", "curriculum", "examTime", "questionCount",
            "choicesPerQuestion", "columnsCount", "scoringMode", "pointsPerQuestion", "templateCode",
            "answerKeyJson", "questionTypesJson", "textAnswerKeysJson", "customTypeDefsJson",
            "questionContentsJson", "examPageCount", "examColumnCount", "labelPlacementsJson",
            "omrWidthCm", "omrPlacement", "omrFieldConfig", "studentCount", "createdAtMillis",
            "updatedAtMillis"
        )
        assertEquals(26, expected.size)
        assertEquals(expected, keys)
    }

    @Test
    fun encodeWithoutStatsLeavesOutLocalFields() {
        val obj = QuizJsonCodec.encode(sample(), includeLocalStats = false)
        assertFalse(obj.has("studentCount"))
        assertFalse(obj.has("createdAtMillis"))
        assertFalse(obj.has("updatedAtMillis"))
        assertTrue(obj.has("answerKeyJson"))
        assertEquals(23, obj.length())
    }

    @Test
    fun decodeOfEncodeGivesTheSameExam() {
        val q = sample()
        val back = QuizJsonCodec.decode(QuizJsonCodec.encode(q, includeLocalStats = true), 0L)!!
        // JsonMapCodec doesn't store a custom type's own creation time, so it is re-stamped on decode.
        val def = q.customTypeDefs.getValue("custom-1")
        val backDef = back.customTypeDefs.getValue("custom-1")
        assertEquals(def.copy(createdAtMillis = backDef.createdAtMillis), backDef)
        assertEquals(q, back.copy(customTypeDefs = q.customTypeDefs))
    }

    @Test
    fun decodeWithoutStatsUsesNow() {
        val q = QuizJsonCodec.decode(QuizJsonCodec.encode(sample(), includeLocalStats = false), 99L)!!
        assertEquals(0L, q.studentCount)
        assertEquals(99L, q.createdAtMillis)
        assertEquals(99L, q.updatedAtMillis)
    }

    @Test
    fun decodeRefusesBlankIdOrTitle() {
        val noId = QuizJsonCodec.encode(sample(), true).put("id", "  ")
        val noTitle = QuizJsonCodec.encode(sample(), true).put("title", "")
        assertNull(QuizJsonCodec.decode(noId, 0L))
        assertNull(QuizJsonCodec.decode(noTitle, 0L))
    }

    @Test
    fun decodeClampsOutOfRangeNumbers() {
        val obj = QuizJsonCodec.encode(sample(), true).put("questionCount", 500).put("columnsCount", 9)
        val q = QuizJsonCodec.decode(obj, 0L)!!
        assertEquals(60L, q.questionCount)
        assertEquals(3L, q.columnsCount)
    }
}
