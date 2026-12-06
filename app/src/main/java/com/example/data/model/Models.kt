package com.example.data.model

import androidx.compose.runtime.Immutable

enum class QuestionType(val shortCode: String) {
    SINGLE_CHOICE("MC"),
    MULTI_CHOICE_3("M3"),
    MULTI_CHOICE("M4"),
    YES_NO("Y/N"),
    TEXT_ANSWER("TXT");

    companion object {
        fun fromRaw(raw: String?): QuestionType = when (raw) {
            SINGLE_CHOICE.name -> SINGLE_CHOICE
            MULTI_CHOICE_3.name -> MULTI_CHOICE_3
            MULTI_CHOICE.name -> MULTI_CHOICE
            YES_NO.name -> YES_NO
            TEXT_ANSWER.name -> TEXT_ANSWER
            else -> MULTI_CHOICE
        }
    }
}

const val CUSTOM_QUESTION_TYPE_PREFIX = "CUSTOM:"

@Immutable
data class CustomQuestionType(
    val id: String = "",
    val name: String = "",
    val optionLabels: List<String> = listOf("A", "B", "C", "D", "E"),
    val allowMultiple: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun sanitizedOptions(): List<String> {
        val cleaned = optionLabels
            .map { it.trim().uppercase().take(3) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(6)
        return if (cleaned.size >= 2) cleaned else listOf("A", "B", "C", "D", "E")
    }
}

@Immutable
data class ResolvedQuestionFormat(
    val rawKey: String,
    val baseType: QuestionType?,
    val customType: CustomQuestionType?,
    val options: List<String>,
    val allowMultiple: Boolean,
    val isYesNo: Boolean,
    val isTextAnswer: Boolean
)

@Immutable
data class ExamQuestionContent(
    val prompt: String = "",
    val optionTexts: Map<String, String> = emptyMap()
)

enum class AppThemeMode {
    LIGHT,
    DARK,
    SYSTEM;

    companion object {
        fun fromRaw(raw: String?): AppThemeMode =
            entries.firstOrNull { it.name == raw } ?: LIGHT
    }
}

enum class ArabicNumeralStyle {
    WESTERN, // 0123456789 (default)
    EASTERN; // ٠١٢٣٤٥٦٧٨٩

    companion object {
        fun fromRaw(raw: String?): ArabicNumeralStyle =
            entries.firstOrNull { it.name == raw } ?: WESTERN
    }
}

enum class OmrBoxPlacement {
    TOP_RIGHT,
    TOP_LEFT,
    BOTTOM_RIGHT,
    BOTTOM_LEFT,
    OFF;

    companion object {
        fun fromRaw(raw: String?): OmrBoxPlacement =
            entries.firstOrNull { it.name == raw } ?: TOP_RIGHT
    }
}

enum class ExamLabelId {
    SCHOOL_NAME,
    EXAM_TITLE,
    SUBJECT,
    EXAM_TIME,
    TEMPLATE_CODE,
    STUDENT_NAME,
    STUDENT_ID,
    SCORE_BOX,
    PAGE_NUMBER;

    companion object {
        fun fromRaw(raw: String?): ExamLabelId? =
            entries.firstOrNull { it.name == raw }
    }
}

enum class ExamLabelZone(val isHeader: Boolean, val row: Int, val col: Int) {
    HEADER_TOP_LEFT(true, 0, 0),
    HEADER_TOP_CENTER(true, 0, 1),
    HEADER_TOP_RIGHT(true, 0, 2),
    HEADER_MID_LEFT(true, 1, 0),
    HEADER_MID_CENTER(true, 1, 1),
    HEADER_MID_RIGHT(true, 1, 2),
    HEADER_BOT_LEFT(true, 2, 0),
    HEADER_BOT_CENTER(true, 2, 1),
    HEADER_BOT_RIGHT(true, 2, 2),
    FOOTER_LEFT(false, 0, 0),
    FOOTER_CENTER(false, 0, 1),
    FOOTER_RIGHT(false, 0, 2),
    HIDDEN(false, -1, -1);

    companion object {
        fun fromRaw(raw: String?): ExamLabelZone? =
            entries.firstOrNull { it.name == raw }
    }
}

fun defaultExamLabelPlacements(rtl: Boolean = false): Map<ExamLabelId, ExamLabelZone> =
    if (rtl) {
        linkedMapOf(
            ExamLabelId.SCHOOL_NAME to ExamLabelZone.HEADER_TOP_RIGHT,
            ExamLabelId.SCORE_BOX to ExamLabelZone.HEADER_TOP_CENTER,
            ExamLabelId.TEMPLATE_CODE to ExamLabelZone.HEADER_TOP_LEFT,
            ExamLabelId.EXAM_TITLE to ExamLabelZone.HEADER_MID_RIGHT,
            ExamLabelId.SUBJECT to ExamLabelZone.HEADER_MID_CENTER,
            ExamLabelId.EXAM_TIME to ExamLabelZone.HEADER_MID_LEFT,
            ExamLabelId.STUDENT_NAME to ExamLabelZone.HEADER_BOT_RIGHT,
            ExamLabelId.STUDENT_ID to ExamLabelZone.HEADER_BOT_LEFT,
            ExamLabelId.PAGE_NUMBER to ExamLabelZone.FOOTER_LEFT
        )
    } else {
        linkedMapOf(
            ExamLabelId.SCHOOL_NAME to ExamLabelZone.HEADER_TOP_LEFT,
            ExamLabelId.SCORE_BOX to ExamLabelZone.HEADER_TOP_CENTER,
            ExamLabelId.TEMPLATE_CODE to ExamLabelZone.HEADER_TOP_RIGHT,
            ExamLabelId.EXAM_TITLE to ExamLabelZone.HEADER_MID_LEFT,
            ExamLabelId.SUBJECT to ExamLabelZone.HEADER_MID_CENTER,
            ExamLabelId.EXAM_TIME to ExamLabelZone.HEADER_MID_RIGHT,
            ExamLabelId.STUDENT_NAME to ExamLabelZone.HEADER_BOT_LEFT,
            ExamLabelId.STUDENT_ID to ExamLabelZone.HEADER_BOT_RIGHT,
            ExamLabelId.PAGE_NUMBER to ExamLabelZone.FOOTER_RIGHT
        )
    }

enum class ScoringMode(val label: String, val description: String) {
    ALL_OR_NOTHING(
        label = "Exact Match",
        description = "Full points only if all selected bubbles match the key."
    ),
    PARTIAL_CREDIT(
        label = "Partial Credit",
        description = "Proportional credit for multi-answer questions minus wrong selections."
    ),
    PENALTY_WRONG(
        label = "Negative Penalty",
        description = "Full points for exact match, -25% penalty for incorrect responses."
    );

    companion object {
        fun fromRaw(raw: String?): ScoringMode =
            entries.firstOrNull { it.name == raw } ?: ALL_OR_NOTHING
    }
}

@Immutable
data class OmrFieldConfig(
    val showTitle: Boolean = true,
    val showSchoolName: Boolean = true,
    val showCode: Boolean = true,
    val showSubject: Boolean = true,
    val showExamTime: Boolean = true,
    val showQuestionSummary: Boolean = true,
    val showStudentName: Boolean = true,
    val showStudentId: Boolean = true,
    val showScoreBox: Boolean = false,
    val showCurriculum: Boolean = false,
    val showColumnHeaders: Boolean = true,
    val showQuestionNumbers: Boolean = true,
    val showBubbleLetters: Boolean = true,
    val customTitleLabel: String = "",
    val customNameLabel: String = "",
    val customIdLabel: String = "",
    val customScoreLabel: String = ""
) {
    fun hasAnyTitleBand(): Boolean = showTitle || showSchoolName || showCode
    fun hasAnySubjectBand(): Boolean = showSubject || showExamTime || showQuestionSummary
    fun studentLineCount(): Int {
        val topLine = showStudentName || showScoreBox
        val secondLine = showStudentId
        return (if (topLine) 1 else 0) + (if (secondLine) 1 else 0)
    }
}

@Immutable
data class ExamLayoutTemplate(
    val id: String = "",
    val name: String = "",
    val examPageCount: Int = 0,
    val examColumnCount: Int = 1,
    val omrWidthCm: Float = 8.5f,
    val omrPlacement: String = OmrBoxPlacement.TOP_RIGHT.name,
    val labelPlacements: Map<ExamLabelId, ExamLabelZone> = defaultExamLabelPlacements(),
    val omrFieldConfig: OmrFieldConfig = OmrFieldConfig(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun omrPlacementEnum(): OmrBoxPlacement = OmrBoxPlacement.fromRaw(omrPlacement)
}

@Immutable
data class QuizTemplate(
    val id: String = "",
    val title: String = "",
    val schoolName: String = "",
    val subject: String = "",
    val curriculum: String = "",
    val examTime: String = "",
    val questionCount: Long = 20L,
    val choicesPerQuestion: Long = 4L,
    val columnsCount: Long = 2L,
    val scoringMode: String = ScoringMode.ALL_OR_NOTHING.name,
    val pointsPerQuestion: Double = 1.0,
    val templateCode: String = "QG-1001",
    val answerKey: Map<String, List<String>> = emptyMap(),
    val questionTypes: Map<String, String> = emptyMap(),
    val textAnswerKeys: Map<String, String> = emptyMap(),
    val customTypeDefs: Map<String, CustomQuestionType> = emptyMap(),
    val questionContents: Map<String, ExamQuestionContent> = emptyMap(),
    val examPageCount: Int = 0,
    val examColumnCount: Int = 1,
    val labelPlacements: Map<ExamLabelId, ExamLabelZone> = defaultExamLabelPlacements(),
    val omrWidthCm: Float = 8.5f,
    val omrPlacement: String = OmrBoxPlacement.TOP_RIGHT.name,
    val omrShowTitle: Boolean = true,
    val omrShowSubject: Boolean = true,
    val omrShowStudentInfo: Boolean = true,
    val omrShowCode: Boolean = true,
    val omrFieldConfig: OmrFieldConfig? = null,
    val studentCount: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    fun scoringModeEnum(): ScoringMode = ScoringMode.fromRaw(scoringMode)

    /**
     * Questions that can't be graded yet: a choice question with no correct answer, or a text
     * question with no accepted text. Scanning is blocked until these are set, so a forgotten
     * question is never silently graded against a default.
     */
    fun unkeyedQuestions(): List<Int> {
        val qCount = questionCount.toInt().coerceIn(1, 60)
        return (1..qCount).filter { q ->
            val key = q.toString()
            if (resolveQuestionFormat(q).isTextAnswer) {
                textAnswerKeys[key].isNullOrBlank()
            } else {
                answerKey[key].orEmpty().none { it.isNotBlank() }
            }
        }
    }

    fun omrPlacementEnum(): OmrBoxPlacement = OmrBoxPlacement.fromRaw(omrPlacement)

    fun effectiveOmrFieldConfig(): OmrFieldConfig =
        omrFieldConfig ?: OmrFieldConfig(
            showTitle = omrShowTitle,
            showSchoolName = omrShowTitle,
            showCode = omrShowCode,
            showSubject = omrShowSubject,
            showExamTime = omrShowSubject,
            showQuestionSummary = omrShowSubject,
            showStudentName = omrShowStudentInfo,
            showStudentId = omrShowStudentInfo
        )

    fun withOmrFieldConfig(cfg: OmrFieldConfig): QuizTemplate = copy(
        omrShowTitle = cfg.showTitle || cfg.showSchoolName,
        omrShowSubject = cfg.showSubject || cfg.showExamTime || cfg.showQuestionSummary,
        omrShowStudentInfo = cfg.showStudentName || cfg.showStudentId || cfg.showScoreBox,
        omrShowCode = cfg.showCode,
        omrFieldConfig = cfg
    )

    fun toLayoutTemplate(
        id: String = "",
        name: String = "",
        updatedAtMillis: Long = System.currentTimeMillis()
    ): ExamLayoutTemplate = ExamLayoutTemplate(
        id = id,
        name = name.trim().take(60),
        examPageCount = examPageCount.coerceIn(0, 12),
        examColumnCount = examColumnCount.coerceIn(1, 3),
        omrWidthCm = omrWidthCm.coerceIn(8.0f, 9.5f),
        omrPlacement = OmrBoxPlacement.fromRaw(omrPlacement).name,
        labelPlacements = QuizTemplate.sanitizeLabelPlacements(labelPlacements),
        omrFieldConfig = effectiveOmrFieldConfig(),
        updatedAtMillis = updatedAtMillis
    )

    fun applyingLayout(layout: ExamLayoutTemplate): QuizTemplate = copy(
        examPageCount = layout.examPageCount.coerceIn(0, 12),
        examColumnCount = layout.examColumnCount.coerceIn(1, 3),
        omrWidthCm = layout.omrWidthCm.coerceIn(8.0f, 9.5f),
        omrPlacement = OmrBoxPlacement.fromRaw(layout.omrPlacement).name,
        labelPlacements = QuizTemplate.sanitizeLabelPlacements(layout.labelPlacements)
    ).withOmrFieldConfig(layout.omrFieldConfig)

    fun optionLetters(): List<String> {
        val count = choicesPerQuestion.toInt().coerceIn(3, 5)
        return listOf("A", "B", "C", "D", "E").take(count)
    }

    fun resolveQuestionFormat(questionNumber: Int): ResolvedQuestionFormat {
        val raw = questionTypes[questionNumber.toString()]
        if (raw != null && raw.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
            val customId = raw.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)
            val def = customTypeDefs[customId]
            if (def != null) {
                return ResolvedQuestionFormat(
                    rawKey = raw,
                    baseType = null,
                    customType = def,
                    options = def.sanitizedOptions(),
                    allowMultiple = def.allowMultiple,
                    isYesNo = false,
                    isTextAnswer = false
                )
            }
        }
        return when (val t = QuestionType.fromRaw(raw)) {
            QuestionType.SINGLE_CHOICE -> ResolvedQuestionFormat(
                rawKey = t.name,
                baseType = t,
                customType = null,
                options = optionLetters(),
                allowMultiple = false,
                isYesNo = false,
                isTextAnswer = false
            )
            QuestionType.MULTI_CHOICE_3 -> ResolvedQuestionFormat(
                rawKey = t.name,
                baseType = t,
                customType = null,
                options = listOf("A", "B", "C"),
                allowMultiple = true,
                isYesNo = false,
                isTextAnswer = false
            )
            QuestionType.MULTI_CHOICE -> ResolvedQuestionFormat(
                rawKey = t.name,
                baseType = t,
                customType = null,
                options = listOf("A", "B", "C", "D"),
                allowMultiple = true,
                isYesNo = false,
                isTextAnswer = false
            )
            QuestionType.YES_NO -> ResolvedQuestionFormat(
                rawKey = t.name,
                baseType = t,
                customType = null,
                options = listOf("Y", "N"),
                allowMultiple = false,
                isYesNo = true,
                isTextAnswer = false
            )
            QuestionType.TEXT_ANSWER -> ResolvedQuestionFormat(
                rawKey = t.name,
                baseType = t,
                customType = null,
                options = emptyList(),
                allowMultiple = false,
                isYesNo = false,
                isTextAnswer = true
            )
        }
    }

    fun typeFor(questionNumber: Int): QuestionType {
        val fmt = resolveQuestionFormat(questionNumber)
        return fmt.baseType ?: if (fmt.allowMultiple) QuestionType.MULTI_CHOICE else QuestionType.SINGLE_CHOICE
    }

    fun validOptionsFor(questionNumber: Int): List<String> =
        resolveQuestionFormat(questionNumber).options

    fun maxBubbleColumns(): Int {
        val qCount = questionCount.toInt().coerceIn(1, 60)
        val maxFromQuestions = (1..qCount).maxOfOrNull { q ->
            val fmt = resolveQuestionFormat(q)
            if (fmt.isTextAnswer) 0 else fmt.options.size
        } ?: 4
        return maxOf(choicesPerQuestion.toInt().coerceIn(3, 5), maxFromQuestions).coerceIn(3, 6)
    }

    fun maxScore(): Double = questionCount.toDouble() * pointsPerQuestion

    fun writtenQuestionsCount(): Int =
        (1..questionCount.toInt().coerceIn(1, 60)).count { q ->
            val c = questionContents[q.toString()]
            c != null && (c.prompt.isNotBlank() || c.optionTexts.values.any { it.isNotBlank() })
        }

    fun hasWrittenQuestions(): Boolean = writtenQuestionsCount() > 0

    fun hasMultiAnswerQuestions(): Boolean =
        (1..questionCount.toInt()).any { q ->
            val fmt = resolveQuestionFormat(q)
            !fmt.isTextAnswer && !fmt.isYesNo &&
                (fmt.allowMultiple && (answerKey[q.toString()]?.size ?: 0) > 1)
        }

    fun hasMixedQuestionTypes(): Boolean {
        val rawTypes = (1..questionCount.toInt()).map { resolveQuestionFormat(it).rawKey }.toSet()
        return rawTypes.size > 1 ||
            rawTypes.any {
                it == QuestionType.YES_NO.name ||
                    it == QuestionType.TEXT_ANSWER.name ||
                    it == QuestionType.MULTI_CHOICE_3.name ||
                    it.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)
            }
    }

    companion object {
        fun sanitizeCustomTypeDefs(
            rawDefs: Map<String, CustomQuestionType>,
            questionTypes: Map<String, String>
        ): Map<String, CustomQuestionType> {
            val usedIds = questionTypes.values
                .filter { it.startsWith(CUSTOM_QUESTION_TYPE_PREFIX) }
                .map { it.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX) }
                .toSet()
            val cleaned = linkedMapOf<String, CustomQuestionType>()
            for ((id, def) in rawDefs) {
                if (id in usedIds) {
                    cleaned[id] = def.copy(
                        id = id,
                        name = def.name.trim().take(40).ifBlank { "Custom" },
                        optionLabels = def.sanitizedOptions()
                    )
                }
            }
            return cleaned
        }

        fun sanitizeQuestionTypes(
            raw: Map<String, String>,
            questionCount: Int,
            customTypeDefs: Map<String, CustomQuestionType> = emptyMap()
        ): Map<String, String> {
            val result = linkedMapOf<String, String>()
            for (q in 1..questionCount) {
                val key = q.toString()
                val rawVal = raw[key]
                result[key] = if (rawVal != null && rawVal.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
                    val customId = rawVal.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)
                    if (customId in customTypeDefs) rawVal else QuestionType.MULTI_CHOICE.name
                } else {
                    QuestionType.fromRaw(rawVal).name
                }
            }
            return result
        }

        /**
         * Keeps only valid options for each question. A question with no valid answer stays
         * empty (unset) rather than defaulting to the first option; see [unkeyedQuestions].
         */
        fun sanitizeAnswerKey(
            raw: Map<String, List<String>>,
            questionCount: Int,
            validOptions: List<String>,
            questionTypes: Map<String, String> = emptyMap(),
            customTypeDefs: Map<String, CustomQuestionType> = emptyMap()
        ): Map<String, List<String>> {
            val result = linkedMapOf<String, List<String>>()
            for (q in 1..questionCount) {
                val key = q.toString()
                val rawType = questionTypes[key]
                if (rawType != null && rawType.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
                    val customId = rawType.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)
                    val def = customTypeDefs[customId]
                    val opts = def?.sanitizedOptions() ?: validOptions
                    val cleaned = raw[key]
                        .orEmpty()
                        .map { it.trim().uppercase() }
                        .filter { it in opts }
                        .distinct()
                        .sorted()
                    val finalList = if (def?.allowMultiple == false) cleaned.take(1) else cleaned
                    result[key] = finalList
                    continue
                }

                val qType = QuestionType.fromRaw(rawType)
                when (qType) {
                    QuestionType.TEXT_ANSWER -> result[key] = emptyList()
                    QuestionType.YES_NO -> {
                        val cleaned = raw[key]
                            .orEmpty()
                            .map { it.uppercase() }
                            .filter { it == "Y" || it == "N" }
                            .distinct()
                            .take(1)
                        result[key] = cleaned
                    }
                    QuestionType.SINGLE_CHOICE -> {
                        val cleaned = raw[key]
                            .orEmpty()
                            .map { it.uppercase() }
                            .filter { it in validOptions }
                            .distinct()
                            .sorted()
                            .take(1)
                        result[key] = cleaned
                    }
                    QuestionType.MULTI_CHOICE_3 -> {
                        val opts3 = listOf("A", "B", "C")
                        val cleaned = raw[key]
                            .orEmpty()
                            .map { it.uppercase() }
                            .filter { it in opts3 }
                            .distinct()
                            .sorted()
                        result[key] = cleaned
                    }
                    QuestionType.MULTI_CHOICE -> {
                        val opts4 = listOf("A", "B", "C", "D")
                        val cleaned = raw[key]
                            .orEmpty()
                            .map { it.uppercase() }
                            .filter { it in opts4 }
                            .distinct()
                            .sorted()
                        result[key] = cleaned
                    }
                }
            }
            return result
        }

        fun sanitizeTextAnswerKeys(
            raw: Map<String, String>,
            questionCount: Int,
            questionTypes: Map<String, String>
        ): Map<String, String> {
            val result = linkedMapOf<String, String>()
            for (q in 1..questionCount) {
                val key = q.toString()
                if (questionTypes[key] == QuestionType.TEXT_ANSWER.name) {
                    val v = raw[key]?.trim()?.take(180).orEmpty()
                    if (v.isNotEmpty()) result[key] = v
                }
            }
            return result
        }

        fun sanitizeQuestionContents(
            raw: Map<String, ExamQuestionContent>,
            questionCount: Int
        ): Map<String, ExamQuestionContent> {
            val result = linkedMapOf<String, ExamQuestionContent>()
            for (q in 1..questionCount) {
                val key = q.toString()
                val content = raw[key] ?: continue
                val cleanPrompt = content.prompt.trim().take(600)
                val cleanOpts = linkedMapOf<String, String>()
                for ((optKey, optText) in content.optionTexts) {
                    val cleanKey = optKey.trim().uppercase().take(3)
                    val cleanVal = optText.trim().take(200)
                    if (cleanKey.isNotEmpty() && cleanVal.isNotEmpty()) {
                        cleanOpts[cleanKey] = cleanVal
                    }
                }
                if (cleanPrompt.isNotEmpty() || cleanOpts.isNotEmpty()) {
                    result[key] = ExamQuestionContent(
                        prompt = cleanPrompt,
                        optionTexts = cleanOpts
                    )
                }
            }
            return result
        }

        fun sanitizeLabelPlacements(
            raw: Map<ExamLabelId, ExamLabelZone>
        ): Map<ExamLabelId, ExamLabelZone> {
            val defaults = defaultExamLabelPlacements()
            val result = linkedMapOf<ExamLabelId, ExamLabelZone>()
            for (id in ExamLabelId.entries) {
                result[id] = raw[id] ?: defaults[id] ?: ExamLabelZone.HIDDEN
            }
            return result
        }
    }
}

@Immutable
data class SchoolClass(
    val id: String = "",
    val name: String = "",
    val subject: String = "",
    val academicYear: String = "",
    val studentCount: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class RosterStudent(
    val id: String = "",
    val classId: String = "",
    val className: String = "",
    val fullName: String = "",
    val studentCode: String = "",
    val notes: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class ScanResult(
    val id: String = "",
    val quizId: String = "",
    val quizTitle: String = "",
    val classId: String = "",
    val className: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val studentCode: String = "",
    val score: Double = 0.0,
    val maxScore: Double = 20.0,
    val percentage: Double = 0.0,
    val correctCount: Long = 0L,
    val partialCount: Long = 0L,
    val wrongCount: Long = 0L,
    val blankCount: Long = 0L,
    val answers: Map<String, List<String>> = emptyMap(),
    val textAnswers: Map<String, String> = emptyMap(),
    val questionScores: Map<String, Double> = emptyMap(),
    val confidence: Double = 1.0,
    val sheetImagePath: String = "",
    val scannedAtMillis: Long = System.currentTimeMillis(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
data class ScoreBucket(
    val label: String,
    val count: Int
)

@Immutable
data class QuestionAnalytics(
    val questionNumber: Int,
    val questionType: QuestionType = QuestionType.MULTI_CHOICE,
    val customTypeName: String? = null,
    val correctOptions: List<String>,
    val correctRate: Double,
    val optionCounts: Map<String, Int>,
    val blankCount: Int,
    val topDistractor: String?
)

@Immutable
data class QuizAnalytics(
    val totalStudents: Int,
    val meanPercentage: Double,
    val medianPercentage: Double,
    val highestPercentage: Double,
    val lowestPercentage: Double,
    val stdDeviation: Double,
    val passRate: Double,
    val buckets: List<ScoreBucket>,
    val questionStats: List<QuestionAnalytics>,
    val hardestQuestions: List<QuestionAnalytics>
)

enum class ExamHistoryEventType {
    CREATED,
    UPDATED,
    SINGLE_SCAN,
    BATCH_SCAN,
    EXPORT_DOCX,
    EXPORT_PDF,
    EXPORT_OMR,
    VERSIONS_GENERATED;

    companion object {
        fun fromRaw(raw: String?): ExamHistoryEventType =
            entries.firstOrNull { it.name == raw } ?: CREATED
    }
}

@Immutable
data class ExamHistoryEntry(
    val id: String = "",
    val quizId: String = "",
    val quizTitle: String = "",
    val templateCode: String = "",
    val subject: String = "",
    val schoolName: String = "",
    val eventType: ExamHistoryEventType = ExamHistoryEventType.CREATED,
    val className: String = "",
    val sheetsProcessed: Int = 0,
    val meanPercentage: Double? = null,
    val passRate: Double? = null,
    val details: String = "",
    val createdAtMillis: Long = System.currentTimeMillis()
)
