package com.example.analytics

import com.example.data.model.QuestionAnalytics
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.data.model.ScoreBucket
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

object AnalyticsCalculator {

    fun compute(quiz: QuizTemplate, results: List<ScanResult>): QuizAnalytics {
        val quizResults = results.filter { it.quizId == quiz.id }
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)

        if (quizResults.isEmpty()) {
            return QuizAnalytics(
                totalStudents = 0,
                meanPercentage = 0.0,
                medianPercentage = 0.0,
                highestPercentage = 0.0,
                lowestPercentage = 0.0,
                stdDeviation = 0.0,
                passRate = 0.0,
                buckets = listOf(
                    ScoreBucket("0-19%", 0),
                    ScoreBucket("20-39%", 0),
                    ScoreBucket("40-59%", 0),
                    ScoreBucket("60-79%", 0),
                    ScoreBucket("80-100%", 0)
                ),
                questionStats = (1..qCount).map { q ->
                    val fmt = quiz.resolveQuestionFormat(q)
                    val qType = quiz.typeFor(q)
                    val opts = fmt.options
                    val corr = if (fmt.isTextAnswer) {
                        listOfNotNull(quiz.textAnswerKeys[q.toString()])
                    } else {
                        quiz.answerKey[q.toString()].orEmpty()
                    }
                    QuestionAnalytics(
                        questionNumber = q,
                        questionType = qType,
                        customTypeName = fmt.customType?.name,
                        correctOptions = corr,
                        correctRate = 0.0,
                        optionCounts = opts.associateWith { 0 },
                        blankCount = 0,
                        topDistractor = null
                    )
                },
                hardestQuestions = emptyList()
            )
        }

        val percentages = quizResults.map { it.percentage }.sorted()
        val mean = percentages.average()
        val median = if (percentages.size % 2 == 1) {
            percentages[percentages.size / 2]
        } else {
            (percentages[percentages.size / 2 - 1] + percentages[percentages.size / 2]) / 2.0
        }
        val variance = percentages.sumOf { (it - mean).pow(2) } / percentages.size
        val stdDev = sqrt(variance)
        val passCount = percentages.count { it >= 60.0 }
        val passRate = (passCount.toDouble() / percentages.size) * 100.0

        val b0 = percentages.count { it < 20.0 }
        val b1 = percentages.count { it >= 20.0 && it < 40.0 }
        val b2 = percentages.count { it >= 40.0 && it < 60.0 }
        val b3 = percentages.count { it >= 60.0 && it < 80.0 }
        val b4 = percentages.count { it >= 80.0 }

        val buckets = listOf(
            ScoreBucket("0-19%", b0),
            ScoreBucket("20-39%", b1),
            ScoreBucket("40-59%", b2),
            ScoreBucket("60-79%", b3),
            ScoreBucket("80-100%", b4)
        )

        val questionStats = (1..qCount).map { q ->
            val key = q.toString()
            val fmt = quiz.resolveQuestionFormat(q)
            val qType = quiz.typeFor(q)
            val opts = fmt.options
            val correctOptions = when {
                fmt.isTextAnswer -> listOfNotNull(quiz.textAnswerKeys[key]?.takeIf { it.isNotBlank() })
                else -> quiz.answerKey[key].orEmpty().ifEmpty { listOfNotNull(opts.firstOrNull()) }
            }
            val correctSet = correctOptions.toSet()
            val optionCounts = opts.associateWith { 0 }.toMutableMap()
            var blankCount = 0
            var exactOrCreditSum = 0.0

            for (res in quizResults) {
                if (fmt.isTextAnswer) {
                    val txt = res.textAnswers[key]?.trim().orEmpty()
                    if (txt.isEmpty()) blankCount++
                } else {
                    val chosen = res.answers[key].orEmpty()
                    if (chosen.isEmpty()) {
                        blankCount++
                    } else {
                        for (opt in chosen) {
                            if (opt in optionCounts) {
                                optionCounts[opt] = (optionCounts[opt] ?: 0) + 1
                            }
                        }
                    }
                }
                val ptsEarned = res.questionScores[key] ?: 0.0
                if (quiz.pointsPerQuestion > 0.0) {
                    exactOrCreditSum += (ptsEarned / quiz.pointsPerQuestion).coerceIn(0.0, 1.0)
                }
            }

            val correctRate = ((exactOrCreditSum / quizResults.size) * 100.0).coerceIn(0.0, 100.0)
            val topDistractor = if (fmt.isTextAnswer) {
                null
            } else {
                optionCounts
                    .filterKeys { it !in correctSet }
                    .maxByOrNull { it.value }
                    ?.takeIf { it.value > 0 }
                    ?.key
            }

            QuestionAnalytics(
                questionNumber = q,
                questionType = qType,
                customTypeName = fmt.customType?.name,
                correctOptions = correctOptions,
                correctRate = round1(correctRate),
                optionCounts = optionCounts,
                blankCount = blankCount,
                topDistractor = topDistractor
            )
        }

        val hardest = questionStats.sortedBy { it.correctRate }.take(5)

        return QuizAnalytics(
            totalStudents = quizResults.size,
            meanPercentage = round1(mean),
            medianPercentage = round1(median),
            highestPercentage = round1(percentages.last()),
            lowestPercentage = round1(percentages.first()),
            stdDeviation = round1(stdDev),
            passRate = round1(passRate),
            buckets = buckets,
            questionStats = questionStats,
            hardestQuestions = hardest
        )
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0
}
