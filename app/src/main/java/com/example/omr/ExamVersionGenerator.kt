package com.example.omr

import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.ExamQuestionContent
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import kotlin.random.Random

object ExamVersionGenerator {

    private val VERSION_LABELS = listOf("A", "B", "C", "D", "E", "F")
    private val VERSION_SUFFIX_REGEX = Regex("""\s*\((?:Version|نموذج)\s+[A-F]\)\s*$""")
    private val CODE_SUFFIX_REGEX = Regex("""-[A-F]$""")

    fun generateVersions(
        baseQuiz: QuizTemplate,
        versionCount: Int,
        keepVersionAOriginal: Boolean = true,
        shuffleOptions: Boolean = false,
        isArabic: Boolean = false,
        random: Random = Random.Default
    ): List<QuizTemplate> {
        val count = versionCount.coerceIn(2, 6)
        val qCount = baseQuiz.questionCount.toInt().coerceIn(1, 60)

        val cleanTitle = baseQuiz.title.replace(VERSION_SUFFIX_REGEX, "").trim()
            .ifBlank { if (isArabic) "اختبار" else "Exam" }
        val cleanCode = baseQuiz.templateCode.replace(CODE_SUFFIX_REGEX, "").trim()
            .ifBlank { "QG-1001" }

        val usedPermutations = mutableSetOf<List<Int>>()
        val baseOrder = (1..qCount).toList()

        val result = ArrayList<QuizTemplate>(count)
        for (idx in 0 until count) {
            val versionTag = VERSION_LABELS[idx]
            val order = if (idx == 0 && keepVersionAOriginal) {
                baseOrder
            } else {
                nextDistinctPermutation(qCount, usedPermutations, random)
            }
            usedPermutations.add(order)

            val newTypes = linkedMapOf<String, String>()
            val newContents = linkedMapOf<String, ExamQuestionContent>()
            val newAnswerKey = linkedMapOf<String, List<String>>()
            val newTextKeys = linkedMapOf<String, String>()

            order.forEachIndexed { newIdx, oldQ ->
                val newQ = newIdx + 1
                val oldKey = oldQ.toString()
                val newKey = newQ.toString()

                val rawType = baseQuiz.questionTypes[oldKey] ?: QuestionType.MULTI_CHOICE.name
                newTypes[newKey] = rawType

                val fmt = baseQuiz.resolveQuestionFormat(oldQ)
                val oldContent = baseQuiz.questionContents[oldKey]
                val oldAnswers = baseQuiz.answerKey[oldKey].orEmpty()

                val canShuffleOptions = shuffleOptions &&
                    !fmt.isTextAnswer &&
                    !fmt.isYesNo &&
                    fmt.options.size >= 2 &&
                    (!rawType.startsWith(CUSTOM_QUESTION_TYPE_PREFIX) ||
                        fmt.options == fmt.options)

                if (canShuffleOptions && fmt.baseType != null) {
                    val opts = fmt.options
                    val permOpts = opts.shuffled(random)
                    // Map old option letter -> new option position letter
                    // i.e., new letter opts[pos] holds text of permOpts[pos]
                    val newOptTexts = linkedMapOf<String, String>()
                    val oldToNewLetter = linkedMapOf<String, String>()
                    opts.forEachIndexed { pos, targetLetter ->
                        val srcLetter = permOpts[pos]
                        oldToNewLetter[srcLetter] = targetLetter
                        val txt = oldContent?.optionTexts?.get(srcLetter).orEmpty()
                        if (txt.isNotBlank()) {
                            newOptTexts[targetLetter] = txt
                        }
                    }
                    val mappedAnswers = oldAnswers.mapNotNull { oldToNewLetter[it] }.distinct()
                    newAnswerKey[newKey] = mappedAnswers
                    if (oldContent != null || newOptTexts.isNotEmpty()) {
                        newContents[newKey] = ExamQuestionContent(
                            prompt = oldContent?.prompt.orEmpty(),
                            optionTexts = newOptTexts
                        )
                    }
                } else {
                    if (oldAnswers.isNotEmpty()) {
                        newAnswerKey[newKey] = oldAnswers
                    }
                    if (oldContent != null) {
                        newContents[newKey] = oldContent
                    }
                }

                val oldTextKey = baseQuiz.textAnswerKeys[oldKey]
                if (!oldTextKey.isNullOrBlank()) {
                    newTextKeys[newKey] = oldTextKey
                }
            }

            val versionTitle = if (isArabic) {
                "$cleanTitle (نموذج $versionTag)"
            } else {
                "$cleanTitle (Version $versionTag)"
            }
            val versionCode = "${cleanCode.take(12)}-$versionTag"

            val cleanedTypes = QuizTemplate.sanitizeQuestionTypes(newTypes, qCount, baseQuiz.customTypeDefs)
            val cleanedAnswerKey = QuizTemplate.sanitizeAnswerKey(
                raw = newAnswerKey,
                questionCount = qCount,
                validOptions = baseQuiz.optionLetters(),
                questionTypes = cleanedTypes,
                customTypeDefs = baseQuiz.customTypeDefs
            )
            val cleanedTextKeys = QuizTemplate.sanitizeTextAnswerKeys(newTextKeys, qCount, cleanedTypes)
            val cleanedContents = QuizTemplate.sanitizeQuestionContents(newContents, qCount)

            val now = System.currentTimeMillis() + idx
            result.add(
                baseQuiz.copy(
                    id = if (idx == 0 && keepVersionAOriginal && baseQuiz.id.isNotBlank()) baseQuiz.id else "",
                    title = versionTitle.take(80),
                    templateCode = versionCode,
                    questionTypes = cleanedTypes,
                    answerKey = cleanedAnswerKey,
                    textAnswerKeys = cleanedTextKeys,
                    questionContents = cleanedContents,
                    studentCount = if (idx == 0 && keepVersionAOriginal && baseQuiz.id.isNotBlank()) baseQuiz.studentCount else 0L,
                    updatedAtMillis = now,
                    createdAtMillis = if (idx == 0 && keepVersionAOriginal && baseQuiz.id.isNotBlank()) baseQuiz.createdAtMillis else now
                )
            )
        }
        return result
    }

    private fun nextDistinctPermutation(
        qCount: Int,
        used: Set<List<Int>>,
        random: Random
    ): List<Int> {
        if (qCount <= 1) return listOf(1)
        val base = (1..qCount).toList()
        var candidate = base
        for (attempt in 0 until 24) {
            val list = base.toMutableList()
            for (i in list.lastIndex downTo 1) {
                val j = random.nextInt(i + 1)
                val tmp = list[i]
                list[i] = list[j]
                list[j] = tmp
            }
            candidate = list
            if (candidate !in used) return candidate
        }
        // Deterministic fallback rotation if random collided on tiny qCount
        return (1 until qCount).map { shift ->
            base.drop(shift) + base.take(shift)
        }.firstOrNull { it !in used } ?: candidate
    }
}
