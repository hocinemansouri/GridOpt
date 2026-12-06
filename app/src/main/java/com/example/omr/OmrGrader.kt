package com.example.omr

import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.data.model.ScoringMode
import kotlin.math.roundToInt

data class GradedQuestionBreakdown(
    val questionNumber: Int,
    val questionType: QuestionType,
    val customTypeName: String? = null,
    val validOptions: List<String> = emptyList(),
    val allowMultiple: Boolean = true,
    val studentAnswers: List<String>,
    val correctAnswers: List<String>,
    val studentText: String = "",
    val expectedText: String = "",
    val earnedPoints: Double,
    val maxPoints: Double,
    val status: QuestionGradeStatus
)

enum class QuestionGradeStatus {
    CORRECT,
    PARTIAL,
    WRONG,
    BLANK
}

data class GradedEvaluation(
    val score: Double,
    val maxScore: Double,
    val percentage: Double,
    val correctCount: Int,
    val partialCount: Int,
    val wrongCount: Int,
    val blankCount: Int,
    val questionScores: Map<String, Double>,
    val breakdowns: List<GradedQuestionBreakdown>
)

object OmrGrader {
    fun grade(
        quiz: QuizTemplate,
        detectedAnswers: Map<Int, List<String>>,
        textAnswers: Map<Int, String> = emptyMap()
    ): GradedEvaluation {
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
        val mode = quiz.scoringModeEnum()
        val pts = quiz.pointsPerQuestion.coerceAtLeast(0.25)

        var totalScore = 0.0
        var correctCount = 0
        var partialCount = 0
        var wrongCount = 0
        var blankCount = 0
        val questionScores = linkedMapOf<String, Double>()
        val breakdowns = ArrayList<GradedQuestionBreakdown>(qCount)

        for (q in 1..qCount) {
            val key = q.toString()
            val fmt = quiz.resolveQuestionFormat(q)
            val qType = quiz.typeFor(q)

            if (fmt.isTextAnswer) {
                val expectedRaw = quiz.textAnswerKeys[key].orEmpty().trim()
                val studentRaw = textAnswers[q].orEmpty().trim()
                // Only "|" separates accepted alternatives (as the editor and spreadsheet say).
                // A comma belongs to the answer, e.g. the decimal "3,5".
                val acceptedVariants = expectedRaw
                    .split('|')
                    .map { normalizeText(it) }
                    .filter { it.isNotEmpty() }
                val normalizedStudent = normalizeText(studentRaw)

                // The teacher types the student's answer during review, so it must match an
                // accepted answer exactly (after normalizing). No credit for partial overlap:
                // with key "4", the answer "14" is wrong.
                val (earned, status) = when {
                    normalizedStudent.isEmpty() -> {
                        blankCount++
                        0.0 to QuestionGradeStatus.BLANK
                    }
                    acceptedVariants.isNotEmpty() && normalizedStudent in acceptedVariants -> {
                        correctCount++
                        pts to QuestionGradeStatus.CORRECT
                    }
                    else -> {
                        wrongCount++
                        0.0 to QuestionGradeStatus.WRONG
                    }
                }

                totalScore += earned
                questionScores[key] = earned
                breakdowns.add(
                    GradedQuestionBreakdown(
                        questionNumber = q,
                        questionType = qType,
                        customTypeName = fmt.customType?.name,
                        validOptions = emptyList(),
                        allowMultiple = false,
                        studentAnswers = emptyList(),
                        correctAnswers = emptyList(),
                        studentText = studentRaw,
                        expectedText = expectedRaw,
                        earnedPoints = earned,
                        maxPoints = pts,
                        status = status
                    )
                )
                continue
            }

            val validOptionsList = fmt.options
            val validOptions = validOptionsList.toSet()
            val defaultAns = setOf(validOptionsList.firstOrNull() ?: "A")

            val correctSet = quiz.answerKey[key]
                .orEmpty()
                .map { it.trim().uppercase() }
                .filter { it in validOptions }
                .toSet()
                .ifEmpty { defaultAns }

            val markedList = detectedAnswers[q]
                .orEmpty()
                .map { it.trim().uppercase() }
                .filter { it in validOptions }
                .distinct()
                .sorted()
            val markedSet = markedList.toSet()

            val (earned, status) = when {
                markedSet.isEmpty() -> {
                    blankCount++
                    0.0 to QuestionGradeStatus.BLANK
                }
                markedSet == correctSet -> {
                    correctCount++
                    pts to QuestionGradeStatus.CORRECT
                }
                fmt.allowMultiple && mode == ScoringMode.PARTIAL_CREDIT -> {
                    val hits = markedSet.intersect(correctSet).size
                    val falsePositives = markedSet.subtract(correctSet).size
                    val fraction = ((hits - falsePositives).toDouble() / correctSet.size.toDouble())
                        .coerceIn(0.0, 1.0)
                    val earnedPts = round2(pts * fraction)
                    if (earnedPts > 0.0) {
                        partialCount++
                        earnedPts to QuestionGradeStatus.PARTIAL
                    } else {
                        wrongCount++
                        0.0 to QuestionGradeStatus.WRONG
                    }
                }
                mode == ScoringMode.PENALTY_WRONG -> {
                    wrongCount++
                    round2(-0.25 * pts) to QuestionGradeStatus.WRONG
                }
                else -> {
                    wrongCount++
                    0.0 to QuestionGradeStatus.WRONG
                }
            }

            totalScore += earned
            questionScores[key] = earned
            breakdowns.add(
                GradedQuestionBreakdown(
                    questionNumber = q,
                    questionType = qType,
                    customTypeName = fmt.customType?.name,
                    validOptions = validOptionsList,
                    allowMultiple = fmt.allowMultiple,
                    studentAnswers = markedList,
                    correctAnswers = correctSet.sorted(),
                    earnedPoints = earned,
                    maxPoints = pts,
                    status = status
                )
            )
        }

        val maxScore = round2(qCount * pts)
        val clampedTotal = round2(totalScore.coerceAtLeast(0.0))
        val percentage = if (maxScore > 0.0) {
            round2(((clampedTotal / maxScore) * 100.0).coerceIn(0.0, 100.0))
        } else {
            0.0
        }

        return GradedEvaluation(
            score = clampedTotal,
            maxScore = maxScore,
            percentage = percentage,
            correctCount = correctCount,
            partialCount = partialCount,
            wrongCount = wrongCount,
            blankCount = blankCount,
            questionScores = questionScores,
            breakdowns = breakdowns
        )
    }

    fun toScanResult(
        quiz: QuizTemplate,
        studentName: String,
        studentCode: String,
        answers: Map<Int, List<String>>,
        confidence: Double,
        textAnswers: Map<Int, String> = emptyMap(),
        sheetImagePath: String = "",
        existingId: String = "",
        classId: String = "",
        className: String = "",
        studentId: String = ""
    ): ScanResult {
        val eval = grade(quiz, answers, textAnswers)
        val qCount = quiz.questionCount.toInt()
        val stringAnswers = (1..qCount).associate { q ->
            q.toString() to answers[q].orEmpty().distinct().sorted()
        }
        val cleanTextAnswers = linkedMapOf<String, String>()
        for (q in 1..qCount) {
            if (quiz.resolveQuestionFormat(q).isTextAnswer) {
                val txt = textAnswers[q]?.trim().orEmpty()
                if (txt.isNotEmpty()) cleanTextAnswers[q.toString()] = txt
            }
        }
        return ScanResult(
            id = existingId,
            quizId = quiz.id,
            quizTitle = quiz.title,
            classId = classId.trim(),
            className = className.trim(),
            studentId = studentId.trim(),
            studentName = studentName.trim().ifBlank { "Student" },
            studentCode = studentCode.trim(),
            score = eval.score,
            maxScore = eval.maxScore,
            percentage = eval.percentage,
            correctCount = eval.correctCount.toLong(),
            partialCount = eval.partialCount.toLong(),
            wrongCount = eval.wrongCount.toLong(),
            blankCount = eval.blankCount.toLong(),
            answers = stringAnswers,
            textAnswers = cleanTextAnswers,
            questionScores = eval.questionScores,
            confidence = confidence.coerceIn(0.0, 1.0),
            sheetImagePath = sheetImagePath
        )
    }

    private fun normalizeText(input: String): String =
        input.trim()
            .lowercase()
            .replace(Regex("\\s+"), " ")
            .map(::westernDigit)
            .joinToString("")
            // Normalize Arabic alef/teh marbuta forms for resilient Arabic text grading
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace('ة', 'ه')

    /** Maps Arabic-Indic (٠-٩) and Persian (۰-۹) digits to 0-9 so "١٢" matches "12". */
    private fun westernDigit(c: Char): Char = when (c) {
        in '٠'..'٩' -> '0' + (c - '٠')
        in '۰'..'۹' -> '0' + (c - '۰')
        else -> c
    }

    private fun round2(value: Double): Double = (value * 100.0).roundToInt() / 100.0
}
