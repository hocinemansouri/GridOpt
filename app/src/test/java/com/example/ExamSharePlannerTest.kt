package com.example

import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamQuestionContent
import com.example.data.model.QuizTemplate
import com.example.share.ExamImportChoice
import com.example.share.ExamSharePlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExamSharePlannerTest {
    private fun quiz(id: String, code: String) = QuizTemplate(id = id, title = id, templateCode = code)

    @Test
    fun versionsComeInLetterOrder() {
        val b = quiz("b", "MATH-B")
        val c = quiz("c", "MATH-C")
        val a = quiz("a", "MATH-A")
        val other = quiz("x", "BIO-A")
        val result = ExamSharePlanner.versionsFor(c, listOf(c, a, other, b))
        assertEquals(listOf("a", "b", "c"), result.map { it.id })
    }

    @Test
    fun examWithoutVersionsTravelsAlone() {
        val q = quiz("q", "QG-1001")
        val result = ExamSharePlanner.versionsFor(q, listOf(q, quiz("r", "QG-1002")))
        assertEquals(listOf("q"), result.map { it.id })
    }

    @Test
    fun alreadyHereFindsTwoOfThree() {
        val incoming = listOf(quiz("1", "M-A"), quiz("2", "M-B"), quiz("3", "M-C"))
        val existing = listOf(quiz("3", "M-C"), quiz("9", "Z"), quiz("1", "M-A"))
        assertEquals(listOf("1", "3"), ExamSharePlanner.alreadyHere(incoming, existing).map { it.id })
    }

    @Test
    fun replaceKeepsIds() {
        val incoming = listOf(quiz("1", "M-A"), quiz("2", "M-B"))
        val result = ExamSharePlanner.resolve(incoming, setOf("1"), ExamImportChoice.REPLACE) { "new" }
        assertEquals(incoming, result)
    }

    @Test
    fun keepBothRenamesOnlyTheClashes() {
        val incoming = listOf(quiz("a", "M-A"), quiz("b", "M-B"), quiz("c", "M-C"))
        var n = 0
        val result = ExamSharePlanner.resolve(incoming, setOf("a", "b"), ExamImportChoice.KEEP_BOTH) { "new${++n}" }
        assertEquals(listOf("new1", "new2", "c"), result.map { it.id })
        assertEquals(listOf("M-A", "M-B", "M-C"), result.map { it.templateCode })
    }

    @Test
    fun keepPaperLayoutKeepsTheSixFieldsAndNothingElse() {
        val existing = QuizTemplate(
            id = "exam-1",
            title = "Old title",
            subject = "Old subject",
            curriculum = "Unit 4",
            questionCount = 3L,
            choicesPerQuestion = 4L,
            answerKey = mapOf("1" to listOf("A"), "2" to listOf("B"), "3" to listOf("C")),
            questionContents = mapOf(
                "1" to ExamQuestionContent("Pick one", mapOf("A" to "First", "B" to "Second")),
                "3" to ExamQuestionContent("Capital of France?")
            ),
            examPageCount = 2,
            examColumnCount = 2,
            labelPlacements = QuizTemplate.sanitizeLabelPlacements(mapOf(ExamLabelId.SCHOOL_NAME to ExamLabelZone.HIDDEN)),
            omrPlacement = "BOTTOM_LEFT",
            studentCount = 7L
        )
        // What a code carries: sheet and grading fields, nothing of the exam paper.
        val incoming = QuizTemplate(
            id = "exam-1",
            title = "New title",
            subject = "New subject",
            questionCount = 3L,
            choicesPerQuestion = 5L,
            columnsCount = 1L,
            templateCode = "QG-2002",
            answerKey = mapOf("1" to listOf("E"), "2" to listOf("D"), "3" to listOf("A", "B")),
            questionTypes = mapOf("3" to "MULTI_CHOICE")
        )
        // The six fields really differ, so the test can tell where each came from.
        assertNotEquals(existing.questionContents, incoming.questionContents)
        assertNotEquals(existing.curriculum, incoming.curriculum)
        assertNotEquals(existing.labelPlacements, incoming.labelPlacements)
        assertNotEquals(existing.examPageCount, incoming.examPageCount)
        assertNotEquals(existing.examColumnCount, incoming.examColumnCount)
        assertNotEquals(existing.omrPlacement, incoming.omrPlacement)

        val kept = ExamSharePlanner.keepPaperLayout(incoming, existing)
        val expected = incoming.copy(
            questionContents = existing.questionContents,
            curriculum = existing.curriculum,
            labelPlacements = existing.labelPlacements,
            examPageCount = existing.examPageCount,
            examColumnCount = existing.examColumnCount,
            omrPlacement = existing.omrPlacement
        )
        assertEquals(expected, kept)
        assertEquals(incoming.answerKey, kept.answerKey)
        assertEquals(incoming.questionTypes, kept.questionTypes)
        assertEquals("New title", kept.title)
        assertEquals(5L, kept.choicesPerQuestion)
        assertEquals(0L, kept.studentCount)
    }

    @Test
    fun keepPaperLayoutWhenTheCodeHasMoreQuestions() {
        val existing = QuizTemplate(
            id = "exam-2",
            title = "Short",
            questionCount = 2L,
            answerKey = mapOf("1" to listOf("A"), "2" to listOf("B")),
            questionContents = mapOf("1" to ExamQuestionContent("One"), "2" to ExamQuestionContent("Two"))
        )
        val incoming = QuizTemplate(
            id = "exam-2",
            title = "Longer",
            questionCount = 4L,
            answerKey = (1..4).associate { it.toString() to listOf("C") }
        )
        val kept = ExamSharePlanner.keepPaperLayout(incoming, existing)
        assertEquals(4L, kept.questionCount)
        assertEquals(incoming.answerKey, kept.answerKey)
        // Questions 3 and 4 simply have no text yet; 1 and 2 keep theirs.
        assertEquals(existing.questionContents, kept.questionContents)
    }
}
