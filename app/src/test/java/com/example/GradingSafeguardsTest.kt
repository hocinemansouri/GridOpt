package com.example

import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.ExamVersions
import com.example.omr.OmrGrader
import com.example.omr.QuestionGradeStatus
import com.example.omr.StudentMatching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Plain JVM tests (no Robolectric) for the safeguards against silently wrong grades.
 */
class GradingSafeguardsTest {

    // --- Text answers ------------------------------------------------------------

    private fun textQuiz(key: String) = QuizTemplate(
        title = "Text",
        questionCount = 1L,
        columnsCount = 1L,
        questionTypes = mapOf("1" to QuestionType.TEXT_ANSWER.name),
        textAnswerKeys = mapOf("1" to key)
    )

    private fun gradeText(key: String, student: String): QuestionGradeStatus =
        OmrGrader.grade(textQuiz(key), emptyMap(), mapOf(1 to student)).breakdowns.single().status

    @Test
    fun `a comma inside a text key is part of the answer, not a separator`() {
        // 3,5 is a decimal number in many countries: "3" alone must not get full marks.
        assertEquals(QuestionGradeStatus.WRONG, gradeText("3,5", "3"))
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("3,5", "3,5"))
        assertEquals(QuestionGradeStatus.WRONG, gradeText("Paris, France", "France"))
    }

    @Test
    fun `alternatives separated by a vertical bar are each accepted`() {
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("Paris | باريس", "paris"))
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("Paris | باريس", "باريس"))
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("Paris|Lutece", "  LUTECE "))
    }

    @Test
    fun `an answer that only contains or is contained in the key earns nothing`() {
        assertEquals(QuestionGradeStatus.WRONG, gradeText("4", "14"))
        assertEquals(QuestionGradeStatus.WRONG, gradeText("photosynthesis", "photo"))
        assertEquals(QuestionGradeStatus.WRONG, gradeText("paris", "not paris"))
    }

    @Test
    fun `eastern arabic digits match western digits`() {
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("12", "١٢"))
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("۲۰", "20"))
    }

    @Test
    fun `arabic letter variants still match`() {
        assertEquals(QuestionGradeStatus.CORRECT, gradeText("مكة", "مكه"))
    }

    // --- Questions with no answer set ----------------------------------------------

    @Test
    fun `sanitizer keeps unanswered questions empty instead of inventing an answer`() {
        val types = mapOf(
            "1" to QuestionType.MULTI_CHOICE.name,
            "2" to QuestionType.MULTI_CHOICE.name,
            "3" to QuestionType.YES_NO.name,
            "4" to QuestionType.SINGLE_CHOICE.name,
            "5" to QuestionType.MULTI_CHOICE_3.name,
            "6" to QuestionType.TEXT_ANSWER.name
        )
        val key = QuizTemplate.sanitizeAnswerKey(
            raw = mapOf("1" to listOf("b"), "2" to listOf("Z")),
            questionCount = 6,
            validOptions = listOf("A", "B", "C", "D"),
            questionTypes = types
        )
        assertEquals(listOf("B"), key["1"])
        for (q in 2..6) assertEquals("question $q", emptyList<String>(), key[q.toString()])
    }

    @Test
    fun `unkeyed questions lists choice questions without an answer and text questions without accepted text`() {
        val quiz = QuizTemplate(
            questionCount = 5L,
            questionTypes = mapOf(
                "3" to QuestionType.TEXT_ANSWER.name,
                "4" to QuestionType.TEXT_ANSWER.name
            ),
            answerKey = mapOf("1" to listOf("C"), "2" to emptyList(), "5" to listOf("A", "D")),
            textAnswerKeys = mapOf("3" to "Paris", "4" to "   ")
        )
        assertEquals(listOf(2, 4), quiz.unkeyedQuestions())
        assertEquals(emptyList<Int>(), quiz.copy(questionCount = 1L).unkeyedQuestions())
    }

    // --- Duplicate results ----------------------------------------------------------

    private fun result(id: String, quizId: String = "q1", studentId: String = "", name: String) =
        ScanResult(id = id, quizId = quizId, studentId = studentId, studentName = name)

    @Test
    fun `placeholder names never count as the same student`() {
        assertTrue(StudentMatching.isPlaceholderName("Student #4"))
        assertTrue(StudentMatching.isPlaceholderName("طالب #١٢"))
        assertTrue(StudentMatching.isPlaceholderName("  student #7 "))
        assertTrue(StudentMatching.isPlaceholderName("Student"))
        assertTrue(StudentMatching.isPlaceholderName(""))
        assertFalse(StudentMatching.isPlaceholderName("Student Council"))
        assertFalse(StudentMatching.sameStudent("", "Student #3", "", "Student #3"))
    }

    @Test
    fun `students match by roster id, or by name when an id is missing`() {
        assertTrue(StudentMatching.sameStudent("st-1", "Ali Ben", "st-1", "Ali B."))
        assertFalse(StudentMatching.sameStudent("st-1", "Sara Ali", "st-2", "Sara Ali"))
        assertTrue(StudentMatching.sameStudent("", " sara   ali ", "st-2", "Sara Ali"))
        assertFalse(StudentMatching.sameStudent("", "Sara Ali", "", "Sara Alia"))
    }

    @Test
    fun `finds an earlier result for the same student on the same exam only`() {
        val saved = listOf(
            result("r1", name = "Sara Ali"),
            result("r2", quizId = "q2", name = "Omar"),
            result("r3", name = "Student #2")
        )
        assertEquals("r1", StudentMatching.findDuplicate("q1", "", "sara ali", saved)?.id)
        assertNull(StudentMatching.findDuplicate("q1", "", "Omar", saved))
        assertNull(StudentMatching.findDuplicate("q1", "", "Student #2", saved))
        assertNull(StudentMatching.findDuplicate("q1", "", "Sara Ali", saved, ignoreResultId = "r1"))
    }

    // --- Exam versions --------------------------------------------------------------

    @Test
    fun `sibling versions share a code apart from the version letter`() {
        val a = QuizTemplate(id = "a", templateCode = "QG-1234-A")
        val b = QuizTemplate(id = "b", templateCode = "QG-1234-B")
        val other = QuizTemplate(id = "c", templateCode = "QG-9999-A")
        val plain = QuizTemplate(id = "d", templateCode = "QG-1234")
        assertEquals(listOf("b"), ExamVersions.siblings(a, listOf(a, b, other, plain)).map { it.id })
        assertEquals(emptyList<QuizTemplate>(), ExamVersions.siblings(plain, listOf(a, b, plain)))
        assertEquals("A", ExamVersions.versionLetter(a))
        assertNull(ExamVersions.versionLetter(plain))
    }

    @Test
    fun `spreadsheet rows with a blank correct answer import as unset`() {
        val csv = """
            Q#,Type,Question,Option A,Option B,Option C,Option D,Option E,Option F,Correct Answer
            1,MULTI_CHOICE,First,a,b,c,d,,,B
            2,MULTI_CHOICE,Second,a,b,c,d,,,
            3,YES_NO,Third,,,,,,,
        """.trimIndent().toByteArray()
        val imported = ExamSpreadsheetCodec.parseSpreadsheetBytes(csv, QuizTemplate(title = "Import"))
            .getOrThrow().updatedQuiz
        assertEquals(listOf("B"), imported.answerKey["1"])
        assertEquals(listOf(2, 3), imported.unkeyedQuestions())
    }
}
