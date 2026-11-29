package com.example.omr

import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import kotlin.math.ceil
import kotlin.math.min

data class OmrStripDimensionsCm(
    val totalWidthCm: Float,
    val totalHeightCm: Float,
    val frameWidthCm: Float,
    val frameHeightCm: Float,
    val marginCm: Float,
    val headerBottomV: Float,
    val gridTopV: Float,
    val gridBottomV: Float,
    val frameAspect: Float
)

data class SheetSpec(
    val questionCount: Int,
    val choicesPerQuestion: Int,
    val columnsCount: Int,
    val templateCode: String,
    val title: String,
    val subject: String,
    val schoolName: String = "",
    val examTime: String = "",
    val showTitle: Boolean = true,
    val showSubject: Boolean = true,
    val showStudentInfo: Boolean = true,
    val showCode: Boolean = true,
    val showSchoolName: Boolean = showTitle,
    val showExamTime: Boolean = showSubject,
    val showQuestionSummary: Boolean = showSubject,
    val showStudentName: Boolean = showStudentInfo,
    val showStudentId: Boolean = showStudentInfo,
    val showScoreBox: Boolean = false,
    val showColumnHeaders: Boolean = true,
    val showQuestionNumbers: Boolean = true,
    val showBubbleLetters: Boolean = true,
    val customTitleLabel: String = "",
    val customNameLabel: String = "",
    val customIdLabel: String = "",
    val customScoreLabel: String = "",
    val hasArabicContent: Boolean = false,
    val arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
    val questionTypes: Map<Int, QuestionType> = emptyMap(),
    val questionOptions: Map<Int, List<String>> = emptyMap(),
    val gridChoiceColumns: Int = choicesPerQuestion.coerceIn(3, 6),
    val headerLabels: List<String> = listOf("A", "B", "C", "D", "E", "F").take(gridChoiceColumns),
    val omrWidthCm: Float = 8.5f,
    val stripDimensionsCm: OmrStripDimensionsCm = OmrSheetGeometry.computeStripDimensionsCm(
        questionCount = questionCount,
        columnsCount = columnsCount,
        omrWidthCm = omrWidthCm,
        showTitle = showTitle || showSchoolName,
        showSubject = showSubject || showExamTime || showQuestionSummary,
        showStudentInfo = showStudentName || showStudentId || showScoreBox,
        showCode = showCode,
        studentLines = (if (showStudentName || showScoreBox) 1 else 0) + (if (showStudentId) 1 else 0),
        showColumnHeaders = showColumnHeaders
    )
) {
    val optionLetters: List<String> = headerLabels
    val frameAspect: Float get() = stripDimensionsCm.frameAspect
    val headerBottomV: Float get() = stripDimensionsCm.headerBottomV
    val gridTopV: Float get() = stripDimensionsCm.gridTopV
    val gridBottomV: Float get() = stripDimensionsCm.gridBottomV

    fun typeFor(questionNumber: Int): QuestionType =
        questionTypes[questionNumber] ?: QuestionType.MULTI_CHOICE

    fun optionsFor(questionNumber: Int): List<String> =
        questionOptions[questionNumber] ?: when (typeFor(questionNumber)) {
            QuestionType.YES_NO -> listOf("Y", "N")
            QuestionType.TEXT_ANSWER -> emptyList()
            QuestionType.MULTI_CHOICE_3 -> listOf("A", "B", "C")
            QuestionType.MULTI_CHOICE -> listOf("A", "B", "C", "D")
            QuestionType.SINGLE_CHOICE -> listOf("A", "B", "C", "D", "E").take(choicesPerQuestion.coerceIn(3, 5))
        }

    companion object {
        fun fromQuiz(
            quiz: QuizTemplate,
            fallbackSchoolName: String = "",
            fallbackSubject: String = "",
            fallbackExamTime: String = "",
            arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
        ): SheetSpec {
            val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
            val cols = quiz.columnsCount.toInt().coerceIn(1, 3)
            val typesMap = linkedMapOf<Int, QuestionType>()
            val optionsMap = linkedMapOf<Int, List<String>>()
            for (q in 1..qCount) {
                val fmt = quiz.resolveQuestionFormat(q)
                typesMap[q] = quiz.typeFor(q)
                optionsMap[q] = fmt.options
            }
            val nonTextOptionSets = optionsMap.filterKeys { typesMap[it] != QuestionType.TEXT_ANSWER }
            val maxFromQuestions = nonTextOptionSets.values.maxOfOrNull { it.size } ?: 4
            val gridCols = maxFromQuestions.coerceIn(3, 6)

            val distinctBubbleSets = nonTextOptionSets.values
                .filter { it != listOf("Y", "N") }
                .distinct()
            val headerLabels = if (distinctBubbleSets.size == 1 && distinctBubbleSets.first().size == gridCols) {
                distinctBubbleSets.first()
            } else {
                listOf("A", "B", "C", "D", "E", "F").take(gridCols)
            }
            val widthCm = quiz.omrWidthCm.coerceIn(8.0f, 9.5f)
            val cfg = quiz.effectiveOmrFieldConfig()
            val hasTitleRow = cfg.showTitle || cfg.showSchoolName
            val hasSubjectRow = cfg.hasAnySubjectBand()
            val studentLines = cfg.studentLineCount()

            val effectiveSchool = quiz.schoolName.ifBlank { fallbackSchoolName }.trim()
            val effectiveSubject = quiz.subject.ifBlank { fallbackSubject }.trim()
            val effectiveExamTime = quiz.examTime.ifBlank { fallbackExamTime }.trim()
            val effectiveTitle = quiz.title.ifBlank { "Quiz" }

            val hasArabic = sequence {
                yield(effectiveSchool)
                yield(effectiveTitle)
                yield(effectiveSubject)
                yield(quiz.curriculum)
                yield(effectiveExamTime)
                yield(cfg.customTitleLabel)
                yield(cfg.customNameLabel)
                yield(cfg.customIdLabel)
                yield(cfg.customScoreLabel)
                for (q in 1..qCount) {
                    val c = quiz.questionContents[q.toString()]
                    if (c != null) {
                        yield(c.prompt)
                        yieldAll(c.optionTexts.values)
                    }
                }
            }.any { txt -> txt.any { ch -> ch in '\u0600'..'\u06FF' } }

            return SheetSpec(
                questionCount = qCount,
                choicesPerQuestion = quiz.choicesPerQuestion.toInt().coerceIn(3, 5),
                columnsCount = cols,
                templateCode = quiz.templateCode.ifBlank { "QG-1001" },
                title = effectiveTitle,
                subject = effectiveSubject,
                schoolName = effectiveSchool,
                examTime = effectiveExamTime,
                showTitle = cfg.showTitle,
                showSubject = cfg.showSubject,
                showStudentInfo = studentLines > 0,
                showCode = cfg.showCode,
                showSchoolName = cfg.showSchoolName,
                showExamTime = cfg.showExamTime,
                showQuestionSummary = cfg.showQuestionSummary,
                showStudentName = cfg.showStudentName,
                showStudentId = cfg.showStudentId,
                showScoreBox = cfg.showScoreBox,
                showColumnHeaders = cfg.showColumnHeaders,
                showQuestionNumbers = cfg.showQuestionNumbers,
                showBubbleLetters = cfg.showBubbleLetters,
                customTitleLabel = cfg.customTitleLabel,
                customNameLabel = cfg.customNameLabel,
                customIdLabel = cfg.customIdLabel,
                customScoreLabel = cfg.customScoreLabel,
                hasArabicContent = hasArabic,
                arabicNumeralStyle = arabicNumeralStyle,
                questionTypes = typesMap,
                questionOptions = optionsMap,
                gridChoiceColumns = gridCols,
                headerLabels = headerLabels,
                omrWidthCm = widthCm,
                stripDimensionsCm = OmrSheetGeometry.computeStripDimensionsCm(
                    questionCount = qCount,
                    columnsCount = cols,
                    omrWidthCm = widthCm,
                    showTitle = hasTitleRow,
                    showSubject = hasSubjectRow,
                    showStudentInfo = studentLines > 0,
                    showCode = cfg.showCode,
                    studentLines = studentLines,
                    showColumnHeaders = cfg.showColumnHeaders
                )
            )
        }
    }
}

data class BubbleTarget(
    val questionNumber: Int,
    val choiceIndex: Int,
    val optionLetter: String,
    val u: Float,
    val v: Float,
    val radiusU: Float,
    val radiusV: Float
)

data class TextBoxTarget(
    val questionNumber: Int,
    val uLeft: Float,
    val uRight: Float,
    val vTop: Float,
    val vBottom: Float
)

data class ColumnHeaderTarget(
    val columnIndex: Int,
    val labelU: Float,
    val choiceUs: List<Float>,
    val headerLabels: List<String>,
    val headerV: Float
)

object OmrSheetGeometry {
    // Fiducial frame spans [0..1] x [0..1] between the centers of the 4 corner markers.
    const val GRID_LEFT_U = 0.052f
    const val GRID_RIGHT_U = 0.948f
    private const val COL_GAP_U = 0.024f
    private const val LABEL_FRACTION = 0.20f

    fun computeStripDimensionsCm(
        questionCount: Int,
        columnsCount: Int,
        omrWidthCm: Float = 8.5f,
        showTitle: Boolean = true,
        showSubject: Boolean = true,
        showStudentInfo: Boolean = true,
        showCode: Boolean = true,
        studentLines: Int = if (showStudentInfo) 2 else 0,
        showColumnHeaders: Boolean = true
    ): OmrStripDimensionsCm {
        val qCount = questionCount.coerceIn(1, 60)
        val cols = columnsCount.coerceIn(1, 3)
        val totalWidthCm = omrWidthCm.coerceIn(8.0f, 9.5f)
        val marginCm = 0.44f
        val frameWidthCm = (totalWidthCm - 2f * marginCm).coerceAtLeast(6.8f)

        val rowsPerCol = ceil(qCount / cols.toDouble()).toInt().coerceAtLeast(1)
        val baseRowH = when (cols) {
            1 -> 0.68f
            2 -> 0.62f
            else -> 0.55f
        }
        val rowHeightCm = if (rowsPerCol > 24) (14.6f / rowsPerCol).coerceAtLeast(0.40f) else baseRowH

        var headerCm = 0.14f
        if (showTitle || showCode) headerCm += 0.54f
        if (showSubject) headerCm += 0.44f
        val effStudentLines = if (showStudentInfo) studentLines.coerceIn(0, 2) else 0
        headerCm += when (effStudentLines) {
            2 -> 0.88f
            1 -> 0.48f
            else -> 0f
        }
        headerCm = headerCm.coerceAtLeast(0.28f)

        val colHeaderCm = if (showColumnHeaders) 0.46f else 0.16f
        val bottomPadCm = 0.34f
        val frameHeightCm = (headerCm + colHeaderCm + rowsPerCol * rowHeightCm + bottomPadCm).coerceAtLeast(4.6f)
        val totalHeightCm = frameHeightCm + 2f * marginCm

        return OmrStripDimensionsCm(
            totalWidthCm = totalWidthCm,
            totalHeightCm = totalHeightCm,
            frameWidthCm = frameWidthCm,
            frameHeightCm = frameHeightCm,
            marginCm = marginCm,
            headerBottomV = headerCm / frameHeightCm,
            gridTopV = (headerCm + colHeaderCm) / frameHeightCm,
            gridBottomV = (frameHeightCm - bottomPadCm) / frameHeightCm,
            frameAspect = frameWidthCm / frameHeightCm
        )
    }

    fun computeColumnHeaders(spec: SheetSpec): List<ColumnHeaderTarget> {
        val cols = spec.columnsCount.coerceIn(1, 3)
        val gridCols = spec.gridChoiceColumns.coerceIn(3, 6)
        val totalW = GRID_RIGHT_U - GRID_LEFT_U
        val colGap = if (cols > 1) COL_GAP_U else 0f
        val colW = (totalW - colGap * (cols - 1)) / cols

        val labels = if (spec.headerLabels.size >= gridCols) {
            spec.headerLabels.take(gridCols)
        } else {
            listOf("A", "B", "C", "D", "E", "F").take(gridCols)
        }

        val headerV = spec.headerBottomV + (spec.gridTopV - spec.headerBottomV) * 0.58f

        return (0 until cols).map { col ->
            val colLeft = GRID_LEFT_U + col * (colW + colGap)
            val bubblesStart = colLeft + colW * LABEL_FRACTION
            val bubblesWidth = colW * (1f - LABEL_FRACTION)
            val cellW = bubblesWidth / gridCols
            val choiceUs = (0 until gridCols).map { c ->
                bubblesStart + (c + 0.5f) * cellW
            }
            ColumnHeaderTarget(
                columnIndex = col,
                labelU = colLeft + colW * 0.095f,
                choiceUs = choiceUs,
                headerLabels = labels,
                headerV = headerV
            )
        }
    }

    fun computeBubblePositions(spec: SheetSpec): List<BubbleTarget> {
        val qCount = spec.questionCount.coerceIn(1, 60)
        val cols = spec.columnsCount.coerceIn(1, 3)
        val gridCols = spec.gridChoiceColumns.coerceIn(3, 6)

        val rowsPerCol = ceil(qCount / cols.toDouble()).toInt().coerceAtLeast(1)
        val totalW = GRID_RIGHT_U - GRID_LEFT_U
        val totalH = spec.gridBottomV - spec.gridTopV
        val colGap = if (cols > 1) COL_GAP_U else 0f
        val colW = (totalW - colGap * (cols - 1)) / cols
        val rowH = totalH / rowsPerCol.toFloat()

        val bubblesWidth = colW * (1f - LABEL_FRACTION)
        val cellW = bubblesWidth / gridCols.toFloat()

        val aspect = spec.frameAspect.coerceIn(0.28f, 1.95f)
        val rU = min(cellW * 0.385f, rowH * 0.385f / aspect).coerceIn(0.011f, 0.046f)
        val rV = (rU * aspect).coerceIn(0.008f, 0.056f)

        val targets = ArrayList<BubbleTarget>(qCount * gridCols)
        for (qIndex in 0 until qCount) {
            val qNum = qIndex + 1
            val qType = spec.typeFor(qNum)
            if (qType == QuestionType.TEXT_ANSWER) continue

            val opts = spec.optionsFor(qNum)
            if (opts.isEmpty()) continue

            val col = qIndex / rowsPerCol
            val row = qIndex % rowsPerCol
            val colLeft = GRID_LEFT_U + col * (colW + colGap)
            val bubblesStart = colLeft + colW * LABEL_FRACTION
            val v = spec.gridTopV + (row + 0.5f) * rowH

            for (c in opts.indices) {
                val u = bubblesStart + (c + 0.5f) * cellW
                targets.add(
                    BubbleTarget(
                        questionNumber = qNum,
                        choiceIndex = c,
                        optionLetter = opts[c],
                        u = u,
                        v = v,
                        radiusU = rU,
                        radiusV = rV
                    )
                )
            }
        }
        return targets
    }

    fun computeTextBoxTargets(spec: SheetSpec): List<TextBoxTarget> {
        val qCount = spec.questionCount.coerceIn(1, 60)
        val cols = spec.columnsCount.coerceIn(1, 3)
        val rowsPerCol = ceil(qCount / cols.toDouble()).toInt().coerceAtLeast(1)
        val totalW = GRID_RIGHT_U - GRID_LEFT_U
        val totalH = spec.gridBottomV - spec.gridTopV
        val colGap = if (cols > 1) COL_GAP_U else 0f
        val colW = (totalW - colGap * (cols - 1)) / cols
        val rowH = totalH / rowsPerCol.toFloat()

        val boxes = ArrayList<TextBoxTarget>()
        for (qIndex in 0 until qCount) {
            val qNum = qIndex + 1
            if (spec.typeFor(qNum) != QuestionType.TEXT_ANSWER) continue
            val col = qIndex / rowsPerCol
            val row = qIndex % rowsPerCol
            val colLeft = GRID_LEFT_U + col * (colW + colGap)
            val boxLeft = colLeft + colW * LABEL_FRACTION
            val boxRight = colLeft + colW - 0.008f
            val vCenter = spec.gridTopV + (row + 0.5f) * rowH
            val halfH = (rowH * 0.39f).coerceAtLeast(0.011f)
            boxes.add(
                TextBoxTarget(
                    questionNumber = qNum,
                    uLeft = boxLeft,
                    uRight = boxRight,
                    vTop = vCenter - halfH,
                    vBottom = vCenter + halfH
                )
            )
        }
        return boxes
    }

    fun computeQuestionRowCenter(spec: SheetSpec, questionNumber: Int): Pair<Float, Float> {
        val qCount = spec.questionCount.coerceIn(1, 60)
        val cols = spec.columnsCount.coerceIn(1, 3)
        val rowsPerCol = ceil(qCount / cols.toDouble()).toInt().coerceAtLeast(1)
        val qIndex = (questionNumber - 1).coerceIn(0, qCount - 1)
        val col = qIndex / rowsPerCol
        val row = qIndex % rowsPerCol

        val totalW = GRID_RIGHT_U - GRID_LEFT_U
        val totalH = spec.gridBottomV - spec.gridTopV
        val colGap = if (cols > 1) COL_GAP_U else 0f
        val colW = (totalW - colGap * (cols - 1)) / cols
        val rowH = totalH / rowsPerCol.toFloat()

        val colLeft = GRID_LEFT_U + col * (colW + colGap)
        val u = colLeft + colW * 0.095f
        val v = spec.gridTopV + (row + 0.5f) * rowH
        return u to v
    }
}
