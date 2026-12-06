package com.example

import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import com.example.omr.OmrGrader
import com.example.omr.OmrSheetGeometry
import com.example.omr.SheetSpec
import org.junit.Assert.assertEquals

/** Exams shared by the file and QR tests. */
object SharedExamSamples {

    val mixed = QuizTemplate(
        id = "mixed-1",
        title = "Mixed exam",
        schoolName = "Green School",
        subject = "Science",
        curriculum = "Unit 4",
        examTime = "45 min",
        questionCount = 12L,
        choicesPerQuestion = 4L,
        columnsCount = 3L,
        templateCode = "QG-1001-A",
        answerKey = mapOf(
            "1" to listOf("A"), "2" to listOf("B", "C"), "3" to listOf("D"), "4" to listOf("C"),
            "5" to listOf("Y"), "6" to listOf("B"), "7" to listOf("A", "B", "C"),
            "9" to listOf("D"), "10" to listOf("A"), "11" to listOf("B"), "12" to listOf("C")
        ),
        questionTypes = mapOf(
            "1" to "SINGLE_CHOICE", "4" to "CUSTOM:likert", "5" to "YES_NO",
            "7" to "MULTI_CHOICE_3", "8" to "TEXT_ANSWER"
        ),
        textAnswerKeys = mapOf("8" to "Paris|باريس"),
        customTypeDefs = mapOf(
            "likert" to CustomQuestionType(
                id = "likert",
                name = "Likert",
                optionLabels = listOf("A", "B", "C", "D"),
                allowMultiple = false
            )
        ),
        questionContents = mapOf(
            "1" to ExamQuestionContent("Pick one", mapOf("A" to "First", "B" to "Second")),
            "8" to ExamQuestionContent("Capital of France?")
        ),
        examPageCount = 2,
        examColumnCount = 2,
        labelPlacements = QuizTemplate.sanitizeLabelPlacements(mapOf(ExamLabelId.SCHOOL_NAME to ExamLabelZone.HIDDEN)),
        omrWidthCm = 9.0f,
        omrPlacement = "BOTTOM_LEFT",
        studentCount = 5L
    )

    val noHeaders = QuizTemplate(
        id = "no-headers-1",
        title = "No headers",
        questionCount = 20L,
        choicesPerQuestion = 5L,
        columnsCount = 2L,
        answerKey = (1..20).associate { it.toString() to listOf("ABCD"[it % 4].toString()) },
        omrFieldConfig = OmrFieldConfig(showColumnHeaders = false, showScoreBox = true)
    )

    val arabic = QuizTemplate(
        id = "arabic-1",
        title = "اختبار الرياضيات",
        schoolName = "مدرسة النور",
        subject = "الرياضيات",
        examTime = "ساعة",
        questionCount = 60L,
        choicesPerQuestion = 4L,
        columnsCount = 3L,
        scoringMode = ScoringMode.PARTIAL_CREDIT.name,
        pointsPerQuestion = 0.5,
        answerKey = (1..60).associate {
            it.toString() to if (it % 5 == 0) listOf("A", "C") else listOf("ABCD"[it % 4].toString())
        }
    )

    /** A fixed mix of right, wrong and blank answers. */
    fun marks(quiz: QuizTemplate): Map<Int, List<String>> {
        val out = linkedMapOf<Int, List<String>>()
        for (q in 1..quiz.questionCount.toInt()) {
            val fmt = quiz.resolveQuestionFormat(q)
            if (fmt.isTextAnswer) continue
            val key = quiz.answerKey[q.toString()].orEmpty()
            out[q] = when (q % 3) {
                0 -> key
                1 -> fmt.options.filter { it !in key }.take(1)
                else -> emptyList()
            }
        }
        return out
    }

    /** One right and one wrong text answer, where the quiz has text questions. */
    fun textAnswers(quiz: QuizTemplate): Map<Int, String> {
        val textQs = (1..quiz.questionCount.toInt()).filter { quiz.resolveQuestionFormat(it).isTextAnswer }
        val out = linkedMapOf<Int, String>()
        textQs.getOrNull(0)?.let { out[it] = quiz.textAnswerKeys[it.toString()].orEmpty().substringBefore('|') }
        textQs.getOrNull(1)?.let { out[it] = "definitely wrong" }
        return out
    }
}

/** Same printed sheet and same grading, which is what a received exam must give. */
fun assertSameSheetAndGrades(expected: QuizTemplate, actual: QuizTemplate) {
    val a = SheetSpec.fromQuiz(expected)
    val b = SheetSpec.fromQuiz(actual)
    assertEquals(OmrSheetGeometry.computeBubblePositions(a), OmrSheetGeometry.computeBubblePositions(b))
    assertEquals(a.stripDimensionsCm, b.stripDimensionsCm)
    assertEquals(a.headerLabels, b.headerLabels)
    assertEquals(a.gridChoiceColumns, b.gridChoiceColumns)

    val marks = SharedExamSamples.marks(expected)
    val texts = SharedExamSamples.textAnswers(expected)
    val ge = OmrGrader.grade(expected, marks, texts)
    val ga = OmrGrader.grade(actual, marks, texts)
    assertEquals(ge.score, ga.score, 0.0)
    assertEquals(ge.maxScore, ga.maxScore, 0.0)
    assertEquals(ge.breakdowns.map { it.status }, ga.breakdowns.map { it.status })
}
