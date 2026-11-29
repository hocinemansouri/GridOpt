package com.example.omr

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.QuestionType
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.i18n.formatArabicNumerals
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

data class ExportOutcome(
    val shareUri: Uri,
    val fileName: String,
    val mimeType: String,
    val savedToPublicFolder: Boolean
)

object TemplateExporter {

    private const val INK_DARK = 0xFF0F172A.toInt()
    private const val INK_MUTED = 0xFF475569.toInt()
    private const val TEAL_ACCENT = 0xFF0D9488.toInt()
    private const val ROW_TINT = 0xFFF1F5F9.toInt()
    private const val RULE_GRAY = 0xFFCBD5E1.toInt()

    fun renderSheetPngBitmap(
        quiz: QuizTemplate,
        widthPx: Int = 1004,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): Bitmap {
        val spec = SheetSpec.fromQuiz(
            quiz = quiz,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            arabicNumeralStyle = arabicNumeralStyle
        )
        val dims = spec.stripDimensionsCm
        val heightPx = (widthPx * (dims.totalHeightCm / dims.totalWidthCm))
            .roundToInt()
            .coerceAtLeast(240)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val marginX = widthPx * (dims.marginCm / dims.totalWidthCm)
        val marginY = heightPx * (dims.marginCm / dims.totalHeightCm)
        val frameRect = RectF(marginX, marginY, widthPx - marginX, heightPx - marginY)
        drawOmrSheetFrame(
            canvas = canvas,
            frame = frameRect,
            spec = spec,
            markedAnswers = emptyMap(),
            includeStudentBox = true
        )
        return bitmap
    }

    fun renderSimulatedFilledSheetBitmap(
        quiz: QuizTemplate,
        studentAnswers: Map<Int, List<String>>,
        studentTextAnswers: Map<Int, String> = emptyMap(),
        tiltDegrees: Float = 3.5f,
        addLightingGradient: Boolean = true
    ): Bitmap {
        val spec = SheetSpec.fromQuiz(quiz)
        val dims = spec.stripDimensionsCm
        val sheetW = 900
        val sheetH = (sheetW * (dims.totalHeightCm / dims.totalWidthCm))
            .roundToInt()
            .coerceAtLeast(360)
        val sheetBmp = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val sheetCanvas = Canvas(sheetBmp)
        sheetCanvas.drawColor(Color.WHITE)

        val marginX = sheetW * (dims.marginCm / dims.totalWidthCm)
        val marginY = sheetH * (dims.marginCm / dims.totalHeightCm)
        val frameRect = RectF(marginX, marginY, sheetW - marginX, sheetH - marginY)
        drawOmrSheetFrame(
            canvas = sheetCanvas,
            frame = frameRect,
            spec = spec,
            markedAnswers = studentAnswers,
            markedTextAnswers = studentTextAnswers,
            includeStudentBox = true
        )

        val outW = maxOf(1160, sheetW + 240)
        val outH = maxOf(1160, sheetH + 260)
        val deskBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val deskCanvas = Canvas(deskBmp)
        deskCanvas.drawColor(0xFF334155.toInt())

        val matrix = Matrix()
        matrix.postTranslate(-sheetW / 2f, -sheetH / 2f)
        matrix.postRotate(tiltDegrees)
        matrix.postScale(0.94f, 0.92f)
        matrix.postTranslate(outW / 2f, outH / 2f)

        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        deskCanvas.drawBitmap(sheetBmp, matrix, bmpPaint)

        if (addLightingGradient) {
            val shadePaint = Paint()
            shadePaint.shader = LinearGradient(
                0f, 0f, outW.toFloat(), outH.toFloat(),
                intArrayOf(0x28000000, 0x00000000, 0x30000000),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            deskCanvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), shadePaint)
        }
        return deskBmp
    }

    fun drawOmrSheetFrame(
        canvas: Canvas,
        frame: RectF,
        spec: SheetSpec,
        markedAnswers: Map<Int, List<String>> = emptyMap(),
        markedTextAnswers: Map<Int, String> = emptyMap(),
        includeStudentBox: Boolean = true
    ) {
        val fw = frame.width()
        val fh = frame.height()

        fun toX(u: Float) = frame.left + u * fw
        fun toY(v: Float) = frame.top + v * fh

        val hasArabicInSpec = spec.hasArabicContent || listOf(
            spec.schoolName,
            spec.title,
            spec.subject,
            spec.examTime,
            spec.customTitleLabel,
            spec.customNameLabel,
            spec.customIdLabel,
            spec.customScoreLabel
        ).any { txt -> txt.any { ch -> ch in '\u0600'..'\u06FF' } }

        fun omrNum(raw: String): String =
            if (hasArabicInSpec) formatArabicNumerals(raw, spec.arabicNumeralStyle) else raw

        val omrExamTime = if (hasArabicInSpec) {
            when (spec.examTime.trim().lowercase(Locale.US)) {
                "60 min", "60 دقيقة", "1 hour", "1 hr" -> "ساعة واحدة"
                "90 min", "90 دقيقة", "1.5 hours", "1.5 hrs" -> "ساعة ونصف"
                "120 min", "120 دقيقة", "2 hours", "2 hrs" -> "ساعتين"
                "180 min", "180 دقيقة", "3 hours", "3 hrs" -> "3 ساعات"
                else -> spec.examTime
            }
        } else {
            spec.examTime
        }

        // 1. Draw 4 Prominent Concentric Fiducial Corner Markers centered at (0,0), (1,0), (0,1), (1,1)
        val markerSize = min(fw * 0.072f, fh * 0.100f)
        val corners = listOf(
            frame.left to frame.top,
            frame.right to frame.top,
            frame.left to frame.bottom,
            frame.right to frame.bottom
        )
        val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }

        for ((cx, cy) in corners) {
            val halfOuter = markerSize * 0.50f
            val halfMid = markerSize * 0.30f
            val halfCore = markerSize * 0.15f
            canvas.drawRect(cx - halfOuter, cy - halfOuter, cx + halfOuter, cy + halfOuter, blackPaint)
            canvas.drawRect(cx - halfMid, cy - halfMid, cx + halfMid, cy + halfMid, whitePaint)
            canvas.drawRect(cx - halfCore, cy - halfCore, cx + halfCore, cy + halfCore, blackPaint)
        }

        // 2. Enlarged Header Block above spec.headerBottomV respecting optional field toggles
        val headerLeft = toX(0.062f)
        val headerRight = toX(0.938f)
        val headerTop = toY(0.012f)
        val headerBottom = toY(spec.headerBottomV)
        val headerPx = (headerBottom - headerTop).coerceAtLeast(14f)

        val showTitleRow = spec.showTitle || spec.showSchoolName || spec.showCode
        val showSubjectRow = spec.showSubject || spec.showExamTime || spec.showQuestionSummary
        val hasTopStudentLine = includeStudentBox && (spec.showStudentName || spec.showScoreBox)
        val hasIdStudentLine = includeStudentBox && spec.showStudentId
        val studentLines = (if (hasTopStudentLine) 1 else 0) + (if (hasIdStudentLine) 1 else 0)
        val showStudentRows = studentLines > 0

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RULE_GRAY
            strokeWidth = maxOf(1.4f, fw * 0.0022f)
            style = Paint.Style.STROKE
        }
        val studentRulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF64748B.toInt()
            strokeWidth = maxOf(1.5f, fw * 0.0022f)
            style = Paint.Style.STROKE
        }

        val wTitle = if (showTitleRow) 0.54f else 0f
        val wSub = if (showSubjectRow) 0.44f else 0f
        val wStu = when (studentLines) {
            2 -> 0.88f
            1 -> 0.48f
            else -> 0f
        }
        val wTotal = (wTitle + wSub + wStu).coerceAtLeast(0.01f)
        val usableHeaderPx = (headerPx * 0.92f).coerceAtLeast(8f)
        var cursorY = headerTop + headerPx * 0.04f

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            textSize = min(fw * 0.032f, usableHeaderPx * 0.24f).coerceAtLeast(9.5f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        if (showTitleRow) {
            val bandH = usableHeaderPx * (wTitle / wTotal)
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_DARK
                textSize = min(fw * 0.050f, bandH * 0.62f).coerceAtLeast(11f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = if (hasArabicInSpec) Paint.Align.RIGHT else Paint.Align.LEFT
            }
            val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = TEAL_ACCENT
                textSize = min(fw * 0.034f, bandH * 0.54f).coerceAtLeast(9.5f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = if (hasArabicInSpec) Paint.Align.LEFT else Paint.Align.RIGHT
            }
            val rowBaseline = cursorY + bandH * 0.68f
            val titleParts = buildList {
                if (spec.showSchoolName && spec.schoolName.isNotBlank()) {
                    add(spec.schoolName.take(22))
                }
                if (spec.showTitle) {
                    val effectiveTitle = spec.customTitleLabel.trim().ifBlank { spec.title }
                    if (effectiveTitle.isNotBlank()) add(effectiveTitle.take(28))
                }
            }
            if (titleParts.isNotEmpty()) {
                val rawJoined = omrNum(titleParts.joinToString(" • "))
                val codeReserve = if (spec.showCode) {
                    codePaint.measureText(spec.templateCode) + fw * 0.03f
                } else 0f
                val maxTitleW = ((headerRight - headerLeft) - codeReserve).coerceAtLeast(fw * 0.25f)
                val fittedCount = titlePaint.breakText(rawJoined, true, maxTitleW, null)
                val fittedTitle = if (fittedCount < rawJoined.length) {
                    rawJoined.take(fittedCount.coerceAtLeast(1)).trimEnd() + "…"
                } else rawJoined
                val displayTitle = if (hasArabicInSpec) "\u200F$fittedTitle" else fittedTitle
                val titleX = if (hasArabicInSpec) headerRight else headerLeft
                canvas.drawText(displayTitle, titleX, rowBaseline, titlePaint)
            }
            if (spec.showCode) {
                val codeX = if (hasArabicInSpec) headerLeft else headerRight
                canvas.drawText(spec.templateCode, codeX, rowBaseline, codePaint)
            }
            cursorY += bandH
        }

        if (showSubjectRow) {
            val bandH = usableHeaderPx * (wSub / wTotal)
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF1E293B.toInt()
                textSize = min(fw * 0.033f, bandH * 0.62f).coerceAtLeast(9.5f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = if (hasArabicInSpec) Paint.Align.RIGHT else Paint.Align.LEFT
            }
            val metaParts = buildList {
                if (spec.showSubject && spec.subject.isNotBlank()) {
                    add(spec.subject.take(20))
                }
                if (spec.showExamTime && omrExamTime.isNotBlank()) {
                    add(omrExamTime.take(18))
                }
                if (spec.showQuestionSummary) {
                    val rangeStr = "${spec.optionLetters.first()}-${spec.optionLetters.last()}"
                    if (hasArabicInSpec) {
                        add("${spec.questionCount} س (\u200E$rangeStr\u200E)")
                    } else {
                        add("${spec.questionCount}Q • $rangeStr")
                    }
                }
            }
            if (metaParts.isNotEmpty()) {
                val rawMeta = omrNum(metaParts.joinToString(" • "))
                val displayMeta = if (hasArabicInSpec) "\u200F$rawMeta" else rawMeta
                val subX = if (hasArabicInSpec) headerRight else headerLeft
                canvas.drawText(displayMeta, subX, cursorY + bandH * 0.66f, subPaint)
            }
            cursorY += bandH
        }

        if (showStudentRows) {
            val bandH = usableHeaderPx * (wStu / wTotal)
            val lineTextDivisor = if (studentLines == 1) 0.56f else 0.34f
            val stuLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_DARK
                textSize = min(fw * 0.033f, bandH * lineTextDivisor).coerceAtLeast(9.5f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = if (hasArabicInSpec) Paint.Align.RIGHT else Paint.Align.LEFT
            }
            val defaultNameLbl = if (hasArabicInSpec) "الاسم:" else "Name:"
            val defaultIdLbl = if (hasArabicInSpec) "الرقم:" else "ID:"
            val defaultScoreLbl = if (hasArabicInSpec) "الدرجة:" else "Score:"
            fun formatStuLbl(custom: String, fallback: String): String {
                val withColon = custom.trim().ifBlank { fallback }.let {
                    if (it.endsWith(":") || it.endsWith("：")) it else "$it:"
                }
                val hasAr = withColon.any { ch -> ch in '\u0600'..'\u06FF' }
                return if (hasArabicInSpec && hasAr) "\u200F$withColon\u200F" else withColon
            }
            val nameLbl = formatStuLbl(spec.customNameLabel, defaultNameLbl)
            val idLbl = formatStuLbl(spec.customIdLabel, defaultIdLbl)
            val scoreLbl = formatStuLbl(spec.customScoreLabel, defaultScoreLbl)
            val lblPad = maxOf(
                if (spec.showStudentName) stuLabelPaint.measureText(nameLbl) else 0f,
                if (spec.showStudentId) stuLabelPaint.measureText(idLbl) else 0f
            ) + fw * 0.025f

            val line1Ratio = if (studentLines == 1) 0.72f else 0.40f
            if (hasTopStudentLine) {
                val line1Y = cursorY + bandH * line1Ratio
                if (hasArabicInSpec) {
                    if (spec.showStudentName && spec.showScoreBox) {
                        val splitX = headerRight - (headerRight - headerLeft) * 0.64f
                        canvas.drawText(nameLbl, headerRight, line1Y, stuLabelPaint)
                        val nameLineLeft = splitX + fw * 0.02f
                        val nameLineRight = (headerRight - lblPad).coerceAtLeast(nameLineLeft + 4f)
                        canvas.drawLine(nameLineLeft, line1Y + 2f, nameLineRight, line1Y + 2f, studentRulePaint)
                        canvas.drawText(scoreLbl, splitX, line1Y, stuLabelPaint)
                        val scorePad = stuLabelPaint.measureText(scoreLbl) + fw * 0.015f
                        val scoreLineRight = (splitX - scorePad).coerceAtLeast(headerLeft + 4f)
                        canvas.drawLine(headerLeft, line1Y + 2f, scoreLineRight, line1Y + 2f, studentRulePaint)
                    } else if (spec.showStudentName) {
                        canvas.drawText(nameLbl, headerRight, line1Y, stuLabelPaint)
                        val lineRight = (headerRight - lblPad).coerceAtLeast(headerLeft + 4f)
                        canvas.drawLine(headerLeft, line1Y + 2f, lineRight, line1Y + 2f, studentRulePaint)
                    } else if (spec.showScoreBox) {
                        canvas.drawText(scoreLbl, headerRight, line1Y, stuLabelPaint)
                        val scorePad = stuLabelPaint.measureText(scoreLbl) + fw * 0.02f
                        val lineRight = (headerRight - scorePad).coerceAtLeast(headerLeft + 4f)
                        canvas.drawLine(headerLeft, line1Y + 2f, lineRight, line1Y + 2f, studentRulePaint)
                    }
                } else {
                    if (spec.showStudentName && spec.showScoreBox) {
                        val splitX = headerLeft + (headerRight - headerLeft) * 0.64f
                        canvas.drawText(nameLbl, headerLeft, line1Y, stuLabelPaint)
                        canvas.drawLine(headerLeft + lblPad, line1Y + 2f, splitX - fw * 0.02f, line1Y + 2f, studentRulePaint)
                        canvas.drawText(scoreLbl, splitX, line1Y, stuLabelPaint)
                        val scorePad = stuLabelPaint.measureText(scoreLbl) + fw * 0.015f
                        canvas.drawLine(splitX + scorePad, line1Y + 2f, headerRight, line1Y + 2f, studentRulePaint)
                    } else if (spec.showStudentName) {
                        canvas.drawText(nameLbl, headerLeft, line1Y, stuLabelPaint)
                        canvas.drawLine(headerLeft + lblPad, line1Y + 2f, headerRight, line1Y + 2f, studentRulePaint)
                    } else if (spec.showScoreBox) {
                        canvas.drawText(scoreLbl, headerLeft, line1Y, stuLabelPaint)
                        val scorePad = stuLabelPaint.measureText(scoreLbl) + fw * 0.02f
                        canvas.drawLine(headerLeft + scorePad, line1Y + 2f, headerRight, line1Y + 2f, studentRulePaint)
                    }
                }
            }

            if (hasIdStudentLine) {
                val line2Ratio = if (studentLines == 1) 0.72f else 0.84f
                val line2Y = cursorY + bandH * line2Ratio
                if (hasArabicInSpec) {
                    canvas.drawText(idLbl, headerRight, line2Y, stuLabelPaint)
                    val lineRight = (headerRight - lblPad).coerceAtLeast(headerLeft + 4f)
                    canvas.drawLine(headerLeft, line2Y + 2f, lineRight, line2Y + 2f, studentRulePaint)
                } else {
                    canvas.drawText(idLbl, headerLeft, line2Y, stuLabelPaint)
                    canvas.drawLine(headerLeft + lblPad, line2Y + 2f, headerRight, line2Y + 2f, studentRulePaint)
                }
            }
        }

        if (showTitleRow || showSubjectRow || showStudentRows) {
            canvas.drawLine(headerLeft, headerBottom, headerRight, headerBottom, linePaint)
        }

        // 3. Column Headers (optional toggle)
        if (spec.showColumnHeaders) {
            val colHeaderBandPx = (toY(spec.gridTopV) - headerBottom).coerceAtLeast(16f)
            val colHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF1E293B.toInt()
                textSize = min(fw * 0.034f, colHeaderBandPx * 0.64f).coerceAtLeast(9.5f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val headers = OmrSheetGeometry.computeColumnHeaders(spec)
            for (col in headers) {
                if (spec.showQuestionNumbers) {
                    canvas.drawText("Q#", toX(col.labelU), toY(col.headerV), colHeaderPaint)
                }
                col.choiceUs.forEachIndexed { idx, u ->
                    val lbl = col.headerLabels.getOrElse(idx) { "" }
                    canvas.drawText(lbl, toX(u), toY(col.headerV), colHeaderPaint)
                }
            }
        }

        // 4. Question Row Stripes, Enlarged Bubbles, Yes/No, and Text Boxes
        val targets = OmrSheetGeometry.computeBubblePositions(spec)
        val textBoxes = OmrSheetGeometry.computeTextBoxTargets(spec).associateBy { it.questionNumber }
        val groupedByQ = targets.groupBy { it.questionNumber }

        val rowsPerCol = kotlin.math.ceil(spec.questionCount / spec.columnsCount.toDouble()).toFloat().coerceAtLeast(1f)
        val rowHeightPx = ((toY(spec.gridBottomV) - toY(spec.gridTopV)) / rowsPerCol).coerceAtLeast(12f)
        val qNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = min(fw * 0.034f, rowHeightPx * 0.56f).coerceAtLeast(9f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val rowBgPaint = Paint().apply {
            color = ROW_TINT
            style = Paint.Style.FILL
        }
        val bubbleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            style = Paint.Style.STROKE
            strokeWidth = maxOf(2.2f, fw * 0.0032f)
        }
        val textBoxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF475569.toInt()
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.8f, fw * 0.0024f)
        }
        val bubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E293B.toInt()
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val handwrittenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E3A8A.toInt()
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            textSize = qNumPaint.textSize
        }
        val filledBubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF111827.toInt()
            style = Paint.Style.FILL
        }

        val headersRef = OmrSheetGeometry.computeColumnHeaders(spec)
        val defaultRadiusU = ((headersRef.firstOrNull()?.choiceUs?.let {
            if (it.size >= 2) (it[1] - it[0]) * 0.385f else 0.022f
        }) ?: 0.022f).coerceIn(0.011f, 0.046f)
        val defaultRadiusPx = defaultRadiusU * fw

        for (q in 1..spec.questionCount) {
            val qType = spec.typeFor(q)
            val (qLabelU, rowV) = OmrSheetGeometry.computeQuestionRowCenter(spec, q)
            val qTargets = groupedByQ[q].orEmpty()
            val tBox = textBoxes[q]
            val radiusPx = qTargets.firstOrNull()?.let { min(it.radiusU * fw, it.radiusV * fh) } ?: defaultRadiusPx

            if (q % 2 == 0) {
                val stripeLeft = toX(qLabelU) - fw * 0.036f
                val stripeRight = when {
                    tBox != null -> toX(tBox.uRight) + fw * 0.004f
                    qTargets.isNotEmpty() -> toX(qTargets.last().u) + radiusPx * 1.38f
                    else -> toX(qLabelU) + fw * 0.25f
                }
                val stripeTop = toY(rowV) - radiusPx * 1.18f
                val stripeBottom = toY(rowV) + radiusPx * 1.18f
                canvas.drawRoundRect(
                    stripeLeft, stripeTop, stripeRight, stripeBottom,
                    radiusPx * 0.38f, radiusPx * 0.38f, rowBgPaint
                )
            }

            if (spec.showQuestionNumbers) {
                val qBaseline = toY(rowV) - (qNumPaint.descent() + qNumPaint.ascent()) * 0.5f
                canvas.drawText(q.toString().padStart(2, '0'), toX(qLabelU), qBaseline, qNumPaint)
            }

            if (qType == QuestionType.TEXT_ANSWER && tBox != null) {
                val boxLeft = toX(tBox.uLeft)
                val boxRight = toX(tBox.uRight)
                val boxTop = toY(tBox.vTop)
                val boxBottom = toY(tBox.vBottom)
                canvas.drawRoundRect(boxLeft, boxTop, boxRight, boxBottom, 6f, 6f, whitePaint)
                canvas.drawRoundRect(boxLeft, boxTop, boxRight, boxBottom, 6f, 6f, textBoxStrokePaint)
                val written = markedTextAnswers[q].orEmpty()
                if (written.isNotBlank()) {
                    val txtY = (boxTop + boxBottom) * 0.5f - (handwrittenPaint.descent() + handwrittenPaint.ascent()) * 0.5f
                    canvas.drawText(written.take(22), boxLeft + 8f, txtY, handwrittenPaint)
                }
            } else {
                val markedForQ = markedAnswers[q].orEmpty().toSet()

                for (b in qTargets) {
                    val bx = toX(b.u)
                    val by = toY(b.v)
                    if (b.optionLetter in markedForQ) {
                        canvas.drawCircle(bx, by, radiusPx * 0.96f, filledBubblePaint)
                    } else {
                        canvas.drawCircle(bx, by, radiusPx, whitePaint)
                        canvas.drawCircle(bx, by, radiusPx, bubbleStrokePaint)
                        if (spec.showBubbleLetters) {
                            bubbleLabelPaint.textSize = when {
                                b.optionLetter.length >= 3 -> radiusPx * 0.66f
                                b.optionLetter.length == 2 -> radiusPx * 0.78f
                                else -> radiusPx * 0.98f
                            }
                            val textY = by - (bubbleLabelPaint.descent() + bubbleLabelPaint.ascent()) * 0.5f
                            canvas.drawText(b.optionLetter, bx, textY, bubbleLabelPaint)
                        }
                    }
                }
                if (qType == QuestionType.YES_NO && qTargets.size == 2 && spec.columnsCount == 1) {
                    val hintX = toX(qTargets.last().u) + radiusPx * 1.40f
                    val hintY = toY(rowV) - (subtitlePaint.descent() + subtitlePaint.ascent()) * 0.5f
                    canvas.drawText(if (hasArabicInSpec) "نعم/لا" else "Yes/No", hintX, hintY, subtitlePaint)
                }
            }
        }
    }

    fun renderAnnotatedSheetBitmap(
        sourceBitmap: Bitmap,
        scanOutput: OmrScanOutput,
        quiz: QuizTemplate,
        studentAnswers: Map<Int, List<String>>
    ): Bitmap {
        val outBmp = sourceBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(outBmp)
        if (scanOutput.imageWidth <= 0 || scanOutput.imageHeight <= 0) return outBmp

        val sx = outBmp.width.toFloat() / scanOutput.imageWidth.toFloat()
        val sy = outBmp.height.toFloat() / scanOutput.imageHeight.toFloat()

        scanOutput.corners?.let { quad ->
            val quadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFF059669.toInt()
                style = Paint.Style.STROKE
                strokeWidth = maxOf(3f, outBmp.width * 0.004f)
            }
            val path = android.graphics.Path().apply {
                moveTo(quad.topLeft.x * sx, quad.topLeft.y * sy)
                lineTo(quad.topRight.x * sx, quad.topRight.y * sy)
                lineTo(quad.bottomRight.x * sx, quad.bottomRight.y * sy)
                lineTo(quad.bottomLeft.x * sx, quad.bottomLeft.y * sy)
                close()
            }
            canvas.drawPath(path, quadPaint)
        }

        val correctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF059669.toInt()
            style = Paint.Style.STROKE
            strokeWidth = maxOf(3f, outBmp.width * 0.0042f)
        }
        val wrongPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE11D48.toInt()
            style = Paint.Style.STROKE
            strokeWidth = maxOf(3f, outBmp.width * 0.0042f)
        }
        val missedKeyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD97706.toInt()
            style = Paint.Style.STROKE
            strokeWidth = maxOf(2.5f, outBmp.width * 0.0034f)
        }

        for (eval in scanOutput.bubbleEvaluations) {
            val q = eval.target.questionNumber
            val letter = eval.target.optionLetter
            val keySet = quiz.answerKey[q.toString()].orEmpty().toSet()
            val selectedSet = studentAnswers[q].orEmpty().toSet()

            val isKey = letter in keySet
            val isSelected = letter in selectedSet
            val cx = eval.centerImg.x * sx
            val cy = eval.centerImg.y * sy
            val r = (eval.radiusPx * min(sx, sy) * 1.18f).coerceAtLeast(8f)

            when {
                isSelected && isKey -> canvas.drawCircle(cx, cy, r, correctPaint)
                isSelected && !isKey -> {
                    canvas.drawCircle(cx, cy, r, wrongPaint)
                    canvas.drawLine(cx - r * 0.55f, cy - r * 0.55f, cx + r * 0.55f, cy + r * 0.55f, wrongPaint)
                    canvas.drawLine(cx + r * 0.55f, cy - r * 0.55f, cx - r * 0.55f, cy + r * 0.55f, wrongPaint)
                }
                !isSelected && isKey -> canvas.drawCircle(cx, cy, r, missedKeyPaint)
            }
        }
        return outBmp
    }

    fun saveCapturedSheetBitmap(context: Context, resultId: String, bitmap: Bitmap): String {
        val dir = File(context.filesDir, "scan_sheets").apply { mkdirs() }
        val file = File(dir, "$resultId.jpg")
        val maxW = 1200
        val scaled = if (bitmap.width > maxW) {
            val h = (bitmap.height.toFloat() * maxW / bitmap.width).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, maxW, h, true)
        } else {
            bitmap
        }
        FileOutputStream(file).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        return file.absolutePath
    }

    fun loadSheetBitmap(path: String, maxDimensionPx: Int = 1600): Bitmap? {
        if (path.isBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return runCatching {
            val boundsOpts = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            android.graphics.BitmapFactory.decodeFile(path, boundsOpts)
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) {
                return@runCatching android.graphics.BitmapFactory.decodeFile(path)
            }
            val sampleSize = computeInSampleSize(srcW, srcH, maxDimensionPx)
            val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            android.graphics.BitmapFactory.decodeFile(path, decodeOpts)
        }.getOrNull()
    }

    fun decodeSampledBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 1800
    ): Bitmap? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.isMutableRequired = true
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val maxDim = maxOf(srcW, srcH)
                    if (maxDim > maxDimensionPx) {
                        val scale = maxDimensionPx.toFloat() / maxDim.toFloat()
                        decoder.setTargetSize(
                            (srcW * scale).roundToInt().coerceAtLeast(1),
                            (srcH * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val boundsOpts = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                val sampleSize = if (srcW > 0 && srcH > 0) {
                    computeInSampleSize(srcW, srcH, maxDimensionPx)
                } else {
                    1
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inMutable = true
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream, null, decodeOpts)
                }
            }
        }.getOrNull()
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
        var inSampleSize = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= maxDimensionPx) {
            longest /= 2
            inSampleSize *= 2
        }
        return inSampleSize.coerceAtLeast(1)
    }

    fun sheetFileSlug(quiz: QuizTemplate): String =
        quiz.title.replace(Regex("[^a-zA-Z0-9_-]+"), "_").trim('_').ifBlank { "quiz" }

    fun renderSheetPngBytes(
        quiz: QuizTemplate,
        widthPx: Int = 1004,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): ByteArray {
        val bitmap = renderSheetPngBitmap(
            quiz = quiz,
            widthPx = widthPx,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            arabicNumeralStyle = arabicNumeralStyle
        )
        val bos = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return bos.toByteArray()
    }

    private fun drawCutStripTile(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        spec: SheetSpec
    ) {
        val dims = spec.stripDimensionsCm
        val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF94A3B8.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 7f), 0f)
        }
        canvas.drawRect(left, top, left + width, top + height, cutPaint)
        val padX = width * (dims.marginCm / dims.totalWidthCm)
        val padY = height * (dims.marginCm / dims.totalHeightCm)
        val frame = RectF(left + padX, top + padY, left + width - padX, top + height - padY)
        drawOmrSheetFrame(
            canvas = canvas,
            frame = frame,
            spec = spec,
            markedAnswers = emptyMap(),
            includeStudentBox = true
        )
    }

    private fun drawTiledOmrPage(canvas: Canvas, pageW: Int, pageH: Int, spec: SheetSpec) {
        val dims = spec.stripDimensionsCm
        val pxPerCm = pageW / 21.0f
        val stripW = dims.totalWidthCm * pxPerCm
        val stripH = dims.totalHeightCm * pxPerCm
        val gapX = 28f
        val gapY = 24f

        canvas.drawColor(Color.WHITE)
        val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val instrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_MUTED
            textSize = 16f
        }
        val wStr = String.format(Locale.US, "%.1f", dims.totalWidthCm)
        val hStr = String.format(Locale.US, "%.1f", dims.totalHeightCm)
        canvas.drawText("OPTIGRADE COMPACT OMR STRIPS ($wStr × $hStr cm)", 56f, 48f, bannerPaint)
        canvas.drawText(
            "Cut along dashed lines or print as-is. Keep the 4 corner targets unobstructed.",
            56f, 74f, instrPaint
        )

        val topStartY = 100f
        val colsPerPage = if (stripW * 2f + gapX + 80f <= pageW) 2 else 1
        val rowsPerPage = (((pageH - 42f - topStartY) + gapY) / (stripH + gapY)).toInt().coerceAtLeast(1)
        val blockW = colsPerPage * stripW + (colsPerPage - 1) * gapX
        val startX = ((pageW - blockW) / 2f).coerceAtLeast(36f)

        for (r in 0 until rowsPerPage) {
            val tileTop = topStartY + r * (stripH + gapY)
            if (tileTop + stripH > pageH - 28f && r > 0) break
            for (c in 0 until colsPerPage) {
                val tileLeft = startX + c * (stripW + gapX)
                drawCutStripTile(canvas, tileLeft, tileTop, stripW, stripH, spec)
            }
        }
    }

    fun renderSheetPdfBytes(
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): ByteArray {
        val pageW = 1190
        val pageH = 1684
        val spec = SheetSpec.fromQuiz(
            quiz = quiz,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            arabicNumeralStyle = arabicNumeralStyle
        )
        return try {
            // High-DPI A4 page: 1190 x 1684 pts (21.0 x 29.7 cm) with exact 8-9 cm OMR strip tiles
            val pdfDoc = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
                val page = pdfDoc.startPage(pageInfo)
                drawTiledOmrPage(page.canvas, pageW, pageH, spec)
                pdfDoc.finishPage(page)
                val bos = java.io.ByteArrayOutputStream()
                pdfDoc.writeTo(bos)
                bos.toByteArray()
            } finally {
                runCatching { pdfDoc.close() }
            }
        } catch (_: Throwable) {
            // Fallback for JVM test environments where native libpdfium is unavailable
            val pageBmp = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
            drawTiledOmrPage(Canvas(pageBmp), pageW, pageH, spec)
            encodeJpegPagesAsPdf(listOf(pageBmp))
        }
    }

    fun renderExamDocumentPages(
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetPage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        pageWidth: Int = 1190,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
        fallbackCurriculum: String = ""
    ): List<Bitmap> {
        val pageHeight = (pageWidth * 1684f / 1190f).roundToInt()
        val pages = mutableListOf<Bitmap>()
        drawExamPagesInternal(
            quiz = quiz,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackCurriculum = fallbackCurriculum,
            fallbackExamTime = fallbackExamTime,
            includeOmrSheetPage = includeOmrSheetPage,
            includeAnswerKeyPage = includeAnswerKeyPage,
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            arabicNumeralStyle = arabicNumeralStyle,
            createPageCanvas = {
                val bmp = Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888)
                Canvas(bmp) to bmp
            },
            finishPage = { _, bmp -> pages.add(bmp) }
        )
        return pages
    }

    fun renderExamDocumentPdfBytes(
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetPage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
        fallbackCurriculum: String = ""
    ): ByteArray = renderMultiVersionExamPdfBytes(
        quizzes = listOf(quiz),
        fallbackSchoolName = fallbackSchoolName,
        fallbackSubject = fallbackSubject,
        fallbackExamTime = fallbackExamTime,
        includeOmrSheetPage = includeOmrSheetPage,
        includeAnswerKeyPage = includeAnswerKeyPage,
        arabicNumeralStyle = arabicNumeralStyle,
        fallbackCurriculum = fallbackCurriculum
    )

    fun renderMultiVersionExamPdfBytes(
        quizzes: List<QuizTemplate>,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetPage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
        fallbackCurriculum: String = ""
    ): ByteArray {
        if (quizzes.isEmpty()) return ByteArray(0)
        val pageW = 1190
        val pageH = 1684
        return try {
            val pdfDoc = PdfDocument()
            try {
                var pageCounter = 0
                for (qItem in quizzes) {
                    drawExamPagesInternal(
                        quiz = qItem,
                        fallbackSchoolName = fallbackSchoolName,
                        fallbackSubject = fallbackSubject,
                        fallbackCurriculum = fallbackCurriculum,
                        fallbackExamTime = fallbackExamTime,
                        includeOmrSheetPage = includeOmrSheetPage,
                        includeAnswerKeyPage = includeAnswerKeyPage,
                        pageWidth = pageW,
                        pageHeight = pageH,
                        arabicNumeralStyle = arabicNumeralStyle,
                        createPageCanvas = {
                            pageCounter++
                            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageCounter).create()
                            val page = pdfDoc.startPage(pageInfo)
                            page.canvas to page
                        },
                        finishPage = { _, page -> pdfDoc.finishPage(page) }
                    )
                }
                val bos = java.io.ByteArrayOutputStream()
                pdfDoc.writeTo(bos)
                bos.toByteArray()
            } finally {
                runCatching { pdfDoc.close() }
            }
        } catch (_: Throwable) {
            val allBitmaps = quizzes.flatMap { qItem ->
                renderExamDocumentPages(
                    quiz = qItem,
                    fallbackSchoolName = fallbackSchoolName,
                    fallbackSubject = fallbackSubject,
                    fallbackExamTime = fallbackExamTime,
                    includeOmrSheetPage = includeOmrSheetPage,
                    includeAnswerKeyPage = includeAnswerKeyPage,
                    pageWidth = pageW,
                    arabicNumeralStyle = arabicNumeralStyle,
                    fallbackCurriculum = fallbackCurriculum
                )
            }
            encodeJpegPagesAsPdf(allBitmaps)
        }
    }

    private fun <T> drawExamPagesInternal(
        quiz: QuizTemplate,
        fallbackSchoolName: String,
        fallbackSubject: String,
        fallbackCurriculum: String,
        fallbackExamTime: String,
        includeOmrSheetPage: Boolean,
        includeAnswerKeyPage: Boolean,
        pageWidth: Int,
        pageHeight: Int,
        arabicNumeralStyle: ArabicNumeralStyle,
        createPageCanvas: () -> Pair<Canvas, T>,
        finishPage: (Canvas, T) -> Unit
    ) {
        val school = quiz.schoolName.ifBlank { fallbackSchoolName }.trim()
        val subject = quiz.subject.ifBlank { fallbackSubject }.trim()
        val curriculum = quiz.curriculum.ifBlank { fallbackCurriculum }.trim()
        val examTime = quiz.examTime.ifBlank { fallbackExamTime }.trim()
        val effectiveQuiz = quiz.copy(schoolName = school, subject = subject, curriculum = curriculum, examTime = examTime)
        val qCount = effectiveQuiz.questionCount.toInt().coerceIn(1, 60)
        val examCols = effectiveQuiz.examColumnCount.coerceIn(1, 3)
        val targetPages = effectiveQuiz.examPageCount.coerceIn(0, 12)
        val placements = QuizTemplate.sanitizeLabelPlacements(effectiveQuiz.labelPlacements)

        val fieldCfg = effectiveQuiz.effectiveOmrFieldConfig()
        val hasArabicText = sequence {
            yield(school)
            yield(subject)
            yield(effectiveQuiz.curriculum)
            yield(examTime)
            yield(effectiveQuiz.title)
            yield(fieldCfg.customTitleLabel)
            yield(fieldCfg.customNameLabel)
            yield(fieldCfg.customIdLabel)
            yield(fieldCfg.customScoreLabel)
            for (q in 1..qCount) {
                val c = effectiveQuiz.questionContents[q.toString()]
                if (c != null) {
                    yield(c.prompt)
                    yieldAll(c.optionTexts.values)
                }
            }
        }.any { s -> s.any { ch -> ch in '\u0600'..'\u06FF' } }

        val scale = pageWidth / 1190f
        val marginX = 68f * scale
        val contentW = (pageWidth - marginX * 2f).coerceAtLeast(200f)
        val colGap = if (examCols > 1) 28f * scale else 0f
        val colWidthFloat = ((contentW - colGap * (examCols - 1)) / examCols).coerceAtLeast(120f)
        val colWidthPx = colWidthFloat.roundToInt().coerceAtLeast(100)
        val footerTopY = pageHeight - 74f * scale

        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEAL_ACCENT
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_MUTED
            textSize = 19f * scale
        }
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = RULE_GRAY
            strokeWidth = maxOf(1.5f, 2f * scale)
            style = Paint.Style.STROKE
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF94A3B8.toInt()
            strokeWidth = maxOf(1.5f, 2f * scale)
            style = Paint.Style.STROKE
        }
        val softFillPaint = Paint().apply {
            color = ROW_TINT
            style = Paint.Style.FILL
        }

        val displayExamTime = if (hasArabicText) {
            when (examTime.trim().lowercase(Locale.US)) {
                "60 min", "60 دقيقة", "1 hour", "1 hr" -> "ساعة واحدة"
                "90 min", "90 دقيقة", "1.5 hours", "1.5 hrs" -> "ساعة ونصف"
                "120 min", "120 دقيقة", "2 hours", "2 hrs" -> "ساعتين"
                "180 min", "180 دقيقة", "3 hours", "3 hrs" -> "3 ساعات"
                else -> examTime
            }
        } else {
            examTime
        }

        fun arNum(raw: String): String =
            if (hasArabicText) formatArabicNumerals(raw, arabicNumeralStyle) else raw

        fun resolveLabelText(id: ExamLabelId, pageIdx: Int, totalQPages: Int): String = when (id) {
            ExamLabelId.SCHOOL_NAME -> if (fieldCfg.showSchoolName) school else ""
            ExamLabelId.EXAM_TITLE -> if (fieldCfg.showTitle) {
                fieldCfg.customTitleLabel.trim().ifBlank { effectiveQuiz.title }.ifBlank {
                    if (hasArabicText) "نموذج اختبار" else "Examination Paper"
                }
            } else ""
            ExamLabelId.SUBJECT -> {
                val subjPart = if (fieldCfg.showSubject && subject.isNotBlank()) {
                    if (hasArabicText) "المادة: $subject" else "Subject: $subject"
                } else ""
                val currPart = if (fieldCfg.showCurriculum && curriculum.isNotBlank()) {
                    if (hasArabicText) "المنهج: $curriculum" else "Curriculum: $curriculum"
                } else ""
                listOf(subjPart, currPart).filter { it.isNotBlank() }.joinToString("  •  ")
            }
            ExamLabelId.EXAM_TIME -> if (fieldCfg.showExamTime && displayExamTime.isNotBlank()) {
                if (hasArabicText) "المدة: ${arNum(displayExamTime)}" else "Time: $displayExamTime"
            } else ""
            ExamLabelId.TEMPLATE_CODE -> if (fieldCfg.showCode) effectiveQuiz.templateCode else ""
            ExamLabelId.STUDENT_NAME -> if (fieldCfg.showStudentName) {
                val lbl = fieldCfg.customNameLabel.trim().ifBlank {
                    if (hasArabicText) "اسم الطالب" else "Student Name"
                }
                "$lbl: ______________________"
            } else ""
            ExamLabelId.STUDENT_ID -> if (fieldCfg.showStudentId) {
                val lbl = fieldCfg.customIdLabel.trim().ifBlank {
                    if (hasArabicText) "الرقم" else "ID"
                }
                "$lbl: ____________"
            } else ""
            ExamLabelId.SCORE_BOX -> if (fieldCfg.showScoreBox) {
                val lbl = fieldCfg.customScoreLabel.trim().ifBlank {
                    if (hasArabicText) "الدرجة" else "Score"
                }
                arNum("$lbl: ____ / ${effectiveQuiz.maxScore()}")
            } else ""
            ExamLabelId.PAGE_NUMBER -> if (hasArabicText) {
                arNum("صفحة $pageIdx من $totalQPages")
            } else {
                "Page $pageIdx / $totalQPages"
            }
        }

        fun labelPaintFor(id: ExamLabelId, align: Paint.Align): Paint = when (id) {
            ExamLabelId.SCHOOL_NAME -> Paint(accentPaint).apply {
                textSize = 24f * scale
                textAlign = align
            }
            ExamLabelId.EXAM_TITLE -> Paint(darkPaint).apply {
                textSize = 31f * scale
                textAlign = align
            }
            ExamLabelId.TEMPLATE_CODE -> Paint(accentPaint).apply {
                textSize = 21f * scale
                textAlign = align
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            ExamLabelId.SCORE_BOX -> Paint(darkPaint).apply {
                textSize = 20f * scale
                textAlign = align
            }
            else -> Paint(mutedPaint).apply {
                textSize = 19f * scale
                textAlign = align
            }
        }

        fun labelsInZone(zone: ExamLabelZone): List<ExamLabelId> =
            ExamLabelId.entries.filter { placements[it] == zone }

        fun headerRowMetrics(rowIdx: Int, pageIdx: Int, totalQPages: Int): Triple<Float, List<List<Pair<ExamLabelId, String>>>, Boolean> {
            val zones = when (rowIdx) {
                0 -> listOf(ExamLabelZone.HEADER_TOP_LEFT, ExamLabelZone.HEADER_TOP_CENTER, ExamLabelZone.HEADER_TOP_RIGHT)
                1 -> listOf(ExamLabelZone.HEADER_MID_LEFT, ExamLabelZone.HEADER_MID_CENTER, ExamLabelZone.HEADER_MID_RIGHT)
                else -> listOf(ExamLabelZone.HEADER_BOT_LEFT, ExamLabelZone.HEADER_BOT_CENTER, ExamLabelZone.HEADER_BOT_RIGHT)
            }
            val colItems = zones.map { z ->
                labelsInZone(z)
                    .map { id -> id to resolveLabelText(id, pageIdx, totalQPages) }
                    .filter { (_, txt) -> txt.isNotBlank() }
            }
            val maxLines = colItems.maxOfOrNull { it.size } ?: 0
            if (maxLines == 0) return Triple(0f, colItems, false)
            val hasTitle = colItems.flatten().any { it.first == ExamLabelId.EXAM_TITLE }
            val perLineH = (if (hasTitle) 40f else 33f) * scale
            return Triple(maxLines * perLineH + 6f * scale, colItems, true)
        }

        fun computeFirstPageHeaderHeight(): Float {
            var total = 0f
            var activeRows = 0
            for (r in 0..2) {
                val (rowH, _, active) = headerRowMetrics(r, 1, maxOf(1, targetPages))
                if (active) {
                    total += rowH
                    activeRows++
                }
            }
            return if (activeRows == 0) 0f else total + 38f * scale
        }

        val firstPageTopY = 54f * scale
        val firstHeaderH = computeFirstPageHeaderHeight()
        val firstPageBodyTopY = if (firstHeaderH > 0f) firstPageTopY + firstHeaderH + 24f * scale else firstPageTopY
        val contPageBodyTopY = 98f * scale
        val bodyBottomY = footerTopY - 20f * scale
        val firstColAvailH = (bodyBottomY - firstPageBodyTopY).coerceAtLeast(180f)
        val contColAvailH = (bodyBottomY - contPageBodyTopY).coerceAtLeast(180f)

        val omrPlacement = effectiveQuiz.omrPlacementEnum()
        val embedOmrOnPage1 = includeOmrSheetPage && omrPlacement != com.example.data.model.OmrBoxPlacement.OFF
        val omrSpec = SheetSpec.fromQuiz(
            quiz = effectiveQuiz.copy(examTime = displayExamTime),
            arabicNumeralStyle = arabicNumeralStyle
        )
        val omrDims = omrSpec.stripDimensionsCm
        val pxPerCm = pageWidth / 21.0f
        val omrRawW = omrDims.totalWidthCm * pxPerCm
        val omrRawH = omrDims.totalHeightCm * pxPerCm
        val omrFitScale = if (embedOmrOnPage1) {
            min(1f, (firstColAvailH * 0.90f) / omrRawH.coerceAtLeast(1f))
        } else 1f
        val omrBoxW = omrRawW * omrFitScale
        val omrBoxH = omrRawH * omrFitScale
        val omrGapX = 22f * scale
        val omrGapY = 18f * scale

        val omrBoxRect: RectF? = if (!embedOmrOnPage1) null else when (omrPlacement) {
            com.example.data.model.OmrBoxPlacement.TOP_RIGHT -> RectF(
                pageWidth - marginX - omrBoxW, firstPageBodyTopY,
                pageWidth - marginX, firstPageBodyTopY + omrBoxH
            )
            com.example.data.model.OmrBoxPlacement.TOP_LEFT -> RectF(
                marginX, firstPageBodyTopY,
                marginX + omrBoxW, firstPageBodyTopY + omrBoxH
            )
            com.example.data.model.OmrBoxPlacement.BOTTOM_RIGHT -> RectF(
                pageWidth - marginX - omrBoxW, bodyBottomY - omrBoxH,
                pageWidth - marginX, bodyBottomY
            )
            com.example.data.model.OmrBoxPlacement.BOTTOM_LEFT -> RectF(
                marginX, bodyBottomY - omrBoxH,
                marginX + omrBoxW, bodyBottomY
            )
            com.example.data.model.OmrBoxPlacement.OFF -> null
        }

        data class FlowSlot(
            val x: Float,
            val y: Float,
            val width: Float,
            val height: Float
        )

        fun buildBandSlots(bandX: Float, bandY: Float, bandW: Float, bandH: Float, colsCount: Int): List<FlowSlot> {
            if (bandW < 150f * scale || bandH < 90f * scale) return emptyList()
            val cCount = colsCount.coerceIn(1, 3)
            val gap = if (cCount > 1) 24f * scale else 0f
            val eachW = ((bandW - gap * (cCount - 1)) / cCount).coerceAtLeast(100f)
            return (0 until cCount).map { logicalCol ->
                val visualCol = if (hasArabicText) (cCount - 1 - logicalCol) else logicalCol
                FlowSlot(
                    x = bandX + visualCol * (eachW + gap),
                    y = bandY,
                    width = eachW,
                    height = bandH
                )
            }
        }

        fun buildPageSlots(pageIdx: Int): List<FlowSlot> {
            if (pageIdx > 0 || omrBoxRect == null) {
                val topY = if (pageIdx == 0) firstPageBodyTopY else contPageBodyTopY
                val availH = if (pageIdx == 0) firstColAvailH else contColAvailH
                return buildBandSlots(marginX, topY, contentW, availH, examCols)
            }
            val isOmrTop = omrPlacement == com.example.data.model.OmrBoxPlacement.TOP_RIGHT ||
                omrPlacement == com.example.data.model.OmrBoxPlacement.TOP_LEFT
            if (examCols >= 2) {
                val baseCols = buildBandSlots(marginX, firstPageBodyTopY, contentW, firstColAvailH, examCols)
                val omrLeftGuard = omrBoxRect.left - 8f * scale
                val omrRightGuard = omrBoxRect.right + 8f * scale
                return baseCols.mapNotNull { col ->
                    val overlapsOmrX = col.x < omrRightGuard && (col.x + col.width) > omrLeftGuard
                    if (!overlapsOmrX) {
                        col
                    } else if (isOmrTop) {
                        val top = omrBoxRect.bottom + omrGapY
                        val h = bodyBottomY - top
                        if (h >= 90f * scale) FlowSlot(col.x, top, col.width, h) else null
                    } else {
                        val h = omrBoxRect.top - omrGapY - firstPageBodyTopY
                        if (h >= 90f * scale) FlowSlot(col.x, firstPageBodyTopY, col.width, h) else null
                    }
                }
            }
            val sideW = contentW - omrBoxRect.width() - omrGapX
            val sideX = if (omrBoxRect.left > marginX + contentW * 0.35f) marginX else omrBoxRect.right + omrGapX
            val sideSlots = buildBandSlots(sideX, omrBoxRect.top, sideW, omrBoxRect.height(), 1)

            val remSlots = if (isOmrTop) {
                val remTop = omrBoxRect.bottom + omrGapY
                val remH = (bodyBottomY - remTop).coerceAtLeast(0f)
                buildBandSlots(marginX, remTop, contentW, remH, 1)
            } else {
                val remH = (omrBoxRect.top - omrGapY - firstPageBodyTopY).coerceAtLeast(0f)
                buildBandSlots(marginX, firstPageBodyTopY, contentW, remH, 1)
            }
            return if (isOmrTop) sideSlots + remSlots else remSlots + sideSlots
        }

        data class MeasuredQuestion(
            val qNum: Int,
            val isTextAnswer: Boolean,
            val slotWidth: Float,
            val promptLayout: StaticLayout,
            val optionLayouts: List<Pair<String, StaticLayout>>,
            val blockHeight: Float,
            val textScale: Float
        )

        fun containsArabic(txt: String): Boolean = txt.any { ch -> ch in '\u0600'..'\u06FF' }

        fun buildStaticLayout(text: String, paint: TextPaint, widthPx: Int, spacingScale: Float): StaticLayout {
            val safeText = text.ifEmpty { " " }
            val textHasArabic = containsArabic(safeText)
            val textDir = if (hasArabicText && textHasArabic) {
                TextDirectionHeuristics.RTL
            } else {
                TextDirectionHeuristics.FIRSTSTRONG_LTR
            }
            val alignment = if (hasArabicText && !textHasArabic) {
                Layout.Alignment.ALIGN_OPPOSITE
            } else {
                Layout.Alignment.ALIGN_NORMAL
            }
            return StaticLayout.Builder
                .obtain(safeText, 0, safeText.length, paint, widthPx.coerceAtLeast(60))
                .setAlignment(alignment)
                .setTextDirection(textDir)
                .setLineSpacing(3f * spacingScale, 1.04f)
                .build()
        }

        fun measureQuestion(q: Int, slotWidth: Float, fontMul: Float): MeasuredQuestion {
            val slotWInt = slotWidth.roundToInt().coerceAtLeast(100)
            val widthShrink = when {
                slotWidth < 400f * scale -> 0.84f
                slotWidth < 620f * scale -> 0.92f
                else -> 1.0f
            }
            val eff = scale * fontMul * widthShrink
            val promptPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_DARK
                textSize = 24f * eff
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val optPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_DARK
                textSize = 21f * eff
            }
            val bubbleIndent = 46f * eff
            val optionAvailW = (slotWInt - bubbleIndent - 10f * eff).roundToInt().coerceAtLeast(70)

            val fmt = effectiveQuiz.resolveQuestionFormat(q)
            val content = effectiveQuiz.questionContents[q.toString()]
            val promptBody = content?.prompt?.takeIf { it.isNotBlank() }
                ?: if (hasArabicText) arNum("سؤال $q") else "Question $q"
            val promptPrefix = if (hasArabicText && containsArabic(promptBody)) "\u200F" else ""
            val promptFull = "$promptPrefix${arNum(q.toString())}. $promptBody"
            val promptLayout = buildStaticLayout(promptFull, promptPaint, slotWInt, eff)
            val optionLayouts: List<Pair<String, StaticLayout>> = when {
                fmt.isTextAnswer -> emptyList()
                fmt.isYesNo -> {
                    val isAr = hasArabicText || promptBody.any { it in '\u0600'..'\u06FF' }
                    listOf(
                        "Y" to buildStaticLayout(if (isAr) "نعم" else "Yes", optPaint, optionAvailW, eff),
                        "N" to buildStaticLayout(if (isAr) "لا" else "No", optPaint, optionAvailW, eff)
                    )
                }
                else -> fmt.options.map { opt ->
                    val optTxt = content?.optionTexts?.get(opt)?.takeIf { it.isNotBlank() }
                        ?: if (hasArabicText) "خيار $opt" else "Option $opt"
                    opt to buildStaticLayout(optTxt, optPaint, optionAvailW, eff)
                }
            }
            val optionsBlockH = when {
                fmt.isTextAnswer -> 84f * eff
                else -> optionLayouts.sumOf { (_, l) ->
                    (maxOf(l.height.toFloat(), 26f * eff) + 6f * eff).toDouble()
                }.toFloat()
            }
            val blockHeight = promptLayout.height + 10f * eff + optionsBlockH + 14f * eff
            return MeasuredQuestion(
                qNum = q,
                isTextAnswer = fmt.isTextAnswer,
                slotWidth = slotWidth,
                promptLayout = promptLayout,
                optionLayouts = optionLayouts,
                blockHeight = blockHeight,
                textScale = eff
            )
        }

        data class PlacedPage(
            val slots: List<FlowSlot>,
            val slotItems: MutableList<MutableList<MeasuredQuestion>>
        )

        fun greedyPaginateSlots(fontMul: Float): List<PlacedPage> {
            val pages = mutableListOf<PlacedPage>()
            fun addPage(pIdx: Int): PlacedPage {
                val slots = buildPageSlots(pIdx)
                val placed = PlacedPage(slots, MutableList(slots.size) { mutableListOf() })
                pages.add(placed)
                return placed
            }
            var curPageIdx = 0
            var curPage = addPage(0)
            var curSlotIdx = 0
            var curY = 0f

            for (q in 1..qCount) {
                var placed = false
                while (!placed) {
                    if (curSlotIdx >= curPage.slots.size) {
                        curPageIdx++
                        curPage = addPage(curPageIdx)
                        curSlotIdx = 0
                        curY = 0f
                    }
                    val slot = curPage.slots[curSlotIdx]
                    val blk = measureQuestion(q, slot.width, fontMul)
                    if (curY == 0f || curY + blk.blockHeight <= slot.height) {
                        curPage.slotItems[curSlotIdx].add(blk)
                        curY += blk.blockHeight
                        placed = true
                    } else {
                        curSlotIdx++
                        curY = 0f
                    }
                }
            }
            return pages
        }

        fun distributeIntoTargetPages(fontMul: Float, pageTarget: Int): List<PlacedPage> {
            val refHeights = (1..qCount).map { q -> measureQuestion(q, colWidthFloat, fontMul).blockHeight }
            val pages = (0 until pageTarget).map { pIdx ->
                val slots = buildPageSlots(pIdx)
                PlacedPage(slots, MutableList(slots.size) { mutableListOf() })
            }
            val pageCapacities = pages.map { p ->
                p.slots.sumOf { (it.height * (it.width / colWidthFloat)).toDouble() }.toFloat().coerceAtLeast(1f)
            }
            val totalCap = pageCapacities.sum().coerceAtLeast(1f)
            val totalQWeight = refHeights.sum().coerceAtLeast(1f)

            val pageBuckets = MutableList(pageTarget) { mutableListOf<Int>() }
            var qIdx = 0
            for (p in 0 until pageTarget) {
                if (qIdx >= qCount) break
                if (p == pageTarget - 1) {
                    while (qIdx < qCount) pageBuckets[p].add(++qIdx)
                    break
                }
                val remainingPages = pageTarget - p
                val maxEnd = qCount - (remainingPages - 1)
                val targetChunk = totalQWeight * (pageCapacities[p] / totalCap)
                var acc = 0f
                while (qIdx < maxEnd) {
                    val nextH = refHeights[qIdx]
                    if (pageBuckets[p].isNotEmpty() && acc + nextH * 0.5f > targetChunk) break
                    pageBuckets[p].add(++qIdx)
                    acc += nextH
                }
            }

            for (p in 0 until pageTarget) {
                val pQNums = pageBuckets[p]
                val slots = pages[p].slots
                if (pQNums.isEmpty() || slots.isEmpty()) continue
                val totalCapP = slots.sumOf { it.height.toDouble() }.toFloat().coerceAtLeast(1f)
                val totalH = pQNums.sumOf { refHeights[it - 1].toDouble() }.toFloat()
                var sIdx = 0
                var sY = 0f
                for (itemPos in pQNums.indices) {
                    val qNum = pQNums[itemPos]
                    val remainingItems = pQNums.size - itemPos
                    val remainingSlots = slots.size - sIdx - 1
                    val candBlk = measureQuestion(qNum, slots[sIdx].width, fontMul)
                    val targetSlotH = totalH * (slots[sIdx].height / totalCapP)
                    if (sIdx < slots.lastIndex &&
                        pages[p].slotItems[sIdx].isNotEmpty() &&
                        remainingItems >= remainingSlots + 1 &&
                        (sY + candBlk.blockHeight > slots[sIdx].height || sY + candBlk.blockHeight * 0.5f > targetSlotH)
                    ) {
                        sIdx++
                        sY = 0f
                    }
                    val finalBlk = measureQuestion(qNum, slots[sIdx].width, fontMul)
                    pages[p].slotItems[sIdx].add(finalBlk)
                    sY += finalBlk.blockHeight
                }
            }
            return pages
        }

        val paginated: List<PlacedPage> = if (targetPages <= 0) {
            greedyPaginateSlots(1.0f)
        } else {
            val candidateScales = listOf(1.0f, 0.90f, 0.82f, 0.74f, 0.66f, 0.58f)
            var chosenScale = 0.58f
            var chosenGreedy = greedyPaginateSlots(0.58f)
            for (cand in candidateScales) {
                val g = greedyPaginateSlots(cand)
                if (g.size <= targetPages) {
                    chosenScale = cand
                    chosenGreedy = g
                    break
                }
            }
            if (chosenGreedy.size <= targetPages) {
                distributeIntoTargetPages(chosenScale, targetPages)
            } else {
                chosenGreedy
            }
        }

        val totalQuestionPages = paginated.size.coerceAtLeast(1)
        // OMR box is embedded directly on Page 1 — never appended as a separate full page!
        val totalBookletPages = totalQuestionPages + (if (includeAnswerKeyPage) 1 else 0)

        fun drawStaticLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }

        fun drawPlacedHeader(canvas: Canvas, pageIndex: Int): Float {
            if (firstHeaderH <= 0f) return firstPageTopY
            canvas.drawRoundRect(
                marginX,
                firstPageTopY,
                pageWidth - marginX,
                firstPageTopY + firstHeaderH,
                16f * scale,
                16f * scale,
                softFillPaint
            )
            canvas.drawRoundRect(
                marginX,
                firstPageTopY,
                pageWidth - marginX,
                firstPageTopY + firstHeaderH,
                16f * scale,
                16f * scale,
                borderPaint
            )

            var curY = firstPageTopY + 24f * scale
            val innerLeft = marginX + 22f * scale
            val innerCenter = pageWidth / 2f
            val innerRight = pageWidth - marginX - 22f * scale
            var drewPrevRow = false

            for (r in 0..2) {
                val (rowH, colsData, active) = headerRowMetrics(r, pageIndex, totalBookletPages)
                if (!active) continue
                if (r == 2 && drewPrevRow) {
                    canvas.drawLine(
                        marginX + 18f * scale,
                        curY - 8f * scale,
                        pageWidth - marginX - 18f * scale,
                        curY - 8f * scale,
                        rulePaint
                    )
                    curY += 6f * scale
                }
                val anchors = listOf(
                    innerLeft to Paint.Align.LEFT,
                    innerCenter to Paint.Align.CENTER,
                    innerRight to Paint.Align.RIGHT
                )
                colsData.forEachIndexed { colIdx, items ->
                    val (xAnchor, align) = anchors[colIdx]
                    var ly = curY + 18f * scale
                    for ((lblId, textVal) in items) {
                        val p = labelPaintFor(lblId, align)
                        val maxChars = if (items.size > 1) 34 else 48
                        canvas.drawText(textVal.take(maxChars), xAnchor, ly, p)
                        ly += (if (lblId == ExamLabelId.EXAM_TITLE) 38f else 31f) * scale
                    }
                }
                curY += rowH
                drewPrevRow = true
            }
            return firstPageTopY + firstHeaderH + 24f * scale
        }

        fun drawPlacedFooter(canvas: Canvas, pageIndex: Int) {
            canvas.drawLine(marginX, footerTopY - 10f * scale, pageWidth - marginX, footerTopY - 10f * scale, rulePaint)
            val footerZones = listOf(
                Triple(ExamLabelZone.FOOTER_LEFT, marginX, Paint.Align.LEFT),
                Triple(ExamLabelZone.FOOTER_CENTER, pageWidth / 2f, Paint.Align.CENTER),
                Triple(ExamLabelZone.FOOTER_RIGHT, pageWidth - marginX, Paint.Align.RIGHT)
            )
            var drewPageNum = false
            for ((zone, xPos, align) in footerZones) {
                val items = labelsInZone(zone)
                    .map { id ->
                        if (id == ExamLabelId.PAGE_NUMBER) drewPageNum = true
                        resolveLabelText(id, pageIndex, totalBookletPages)
                    }
                    .filter { it.isNotBlank() }
                if (items.isNotEmpty()) {
                    val p = Paint(mutedPaint).apply { textAlign = align }
                    canvas.drawText(items.joinToString("  •  "), xPos, footerTopY + 16f * scale, p)
                }
            }
            if (!drewPageNum && placements[ExamLabelId.PAGE_NUMBER] == null) {
                val p = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
                canvas.drawText("Page $pageIndex / $totalBookletPages", pageWidth - marginX, footerTopY + 16f * scale, p)
            }
        }

        fun drawContinuationHeader(canvas: Canvas, pageIndex: Int): Float {
            val topY = 56f * scale
            val headText = listOf(
                if (fieldCfg.showSchoolName) school else "",
                if (fieldCfg.showTitle) {
                    fieldCfg.customTitleLabel.trim().ifBlank { effectiveQuiz.title }.ifBlank {
                        if (hasArabicText) "نموذج اختبار" else "Exam"
                    }
                } else "",
                if (fieldCfg.showSubject) subject else "",
                if (fieldCfg.showCurriculum) curriculum else "",
                if (fieldCfg.showExamTime) displayExamTime else ""
            )
                .filter { it.isNotBlank() }
                .joinToString("  •  ")
            val pageLbl = resolveLabelText(ExamLabelId.PAGE_NUMBER, pageIndex, totalBookletPages)
            if (hasArabicText) {
                val rightP = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
                canvas.drawText(arNum(headText).take(78), pageWidth - marginX, topY, rightP)
                canvas.drawText(pageLbl, marginX, topY, mutedPaint)
            } else {
                canvas.drawText(arNum(headText).take(78), marginX, topY, mutedPaint)
                val rightP = Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT }
                canvas.drawText(pageLbl, pageWidth - marginX, topY, rightP)
            }
            canvas.drawLine(marginX, topY + 14f * scale, pageWidth - marginX, topY + 14f * scale, rulePaint)
            return contPageBodyTopY
        }

        var pageNum = 0
        for (pIdx in 0 until totalQuestionPages) {
            pageNum++
            val (canvas, token) = createPageCanvas()
            canvas.drawColor(Color.WHITE)

            val bodyTopY = if (pIdx == 0) {
                drawPlacedHeader(canvas, pageNum)
            } else {
                drawContinuationHeader(canvas, pageNum)
            }

            // Draw compact 8-9 cm OMR strip directly on Page 1
            if (pIdx == 0 && omrBoxRect != null) {
                val boxFill = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
                val boxBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFF64748B.toInt()
                    style = Paint.Style.STROKE
                    strokeWidth = maxOf(1.4f, 1.8f * scale)
                    pathEffect = android.graphics.DashPathEffect(floatArrayOf(9f * scale, 6f * scale), 0f)
                }
                canvas.drawRect(omrBoxRect, boxFill)
                canvas.drawRect(omrBoxRect, boxBorder)
                val padX = omrBoxRect.width() * (omrDims.marginCm / omrDims.totalWidthCm)
                val padY = omrBoxRect.height() * (omrDims.marginCm / omrDims.totalHeightCm)
                val omrFrame = RectF(
                    omrBoxRect.left + padX,
                    omrBoxRect.top + padY,
                    omrBoxRect.right - padX,
                    omrBoxRect.bottom - padY
                )
                drawOmrSheetFrame(
                    canvas = canvas,
                    frame = omrFrame,
                    spec = omrSpec,
                    markedAnswers = emptyMap(),
                    includeStudentBox = true
                )
            }

            // Draw subtle vertical column dividers on standard full-width continuation pages or page 1 without OMR
            if (examCols > 1 && (pIdx > 0 || omrBoxRect == null)) {
                for (divIdx in 1 until examCols) {
                    val divX = marginX + divIdx * colWidthFloat + (divIdx - 0.5f) * colGap
                    canvas.drawLine(divX, bodyTopY, divX, bodyBottomY, rulePaint)
                }
            }

            val placedPage = paginated[pIdx]
            placedPage.slots.forEachIndexed { sIdx, slot ->
                var curY = slot.y
                for (blk in placedPage.slotItems[sIdx]) {
                    val eff = blk.textScale
                    val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = INK_DARK
                        style = Paint.Style.STROKE
                        strokeWidth = maxOf(1.4f, 2f * eff)
                    }
                    val bubbleLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = INK_DARK
                        textAlign = Paint.Align.CENTER
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val bubbleIndent = 46f * eff
                    val promptX = if (hasArabicText) slot.x + slot.width - blk.promptLayout.width else slot.x

                    drawStaticLayout(canvas, blk.promptLayout, promptX, curY)
                    curY += blk.promptLayout.height + 10f * eff

                    if (blk.isTextAnswer) {
                        val line1Y = curY + 26f * eff
                        val line2Y = curY + 60f * eff
                        canvas.drawLine(slot.x + 10f * eff, line1Y, slot.x + slot.width - 6f * eff, line1Y, rulePaint)
                        canvas.drawLine(slot.x + 10f * eff, line2Y, slot.x + slot.width - 6f * eff, line2Y, rulePaint)
                        curY += 80f * eff
                    } else {
                        val r = 12f * eff
                        for ((code, layout) in blk.optionLayouts) {
                            val rowH = maxOf(layout.height.toFloat(), 26f * eff)
                            val cx = if (hasArabicText) {
                                slot.x + slot.width - 22f * eff
                            } else {
                                slot.x + 22f * eff
                            }
                            val cy = curY + r + 1f * eff
                            canvas.drawCircle(cx, cy, r, bubblePaint)
                            bubbleLabelPaint.textSize = when {
                                code.length >= 3 -> 10.5f * eff
                                code.length == 2 -> 12f * eff
                                else -> 14.5f * eff
                            }
                            val lblY = cy - (bubbleLabelPaint.descent() + bubbleLabelPaint.ascent()) * 0.5f
                            canvas.drawText(code, cx, lblY, bubbleLabelPaint)
                            val optTextX = if (hasArabicText) {
                                slot.x + slot.width - bubbleIndent - layout.width
                            } else {
                                slot.x + bubbleIndent
                            }
                            drawStaticLayout(canvas, layout, optTextX, curY)
                            curY += rowH + 6f * eff
                        }
                    }

                    curY += 4f * eff
                    canvas.drawLine(slot.x, curY, slot.x + slot.width, curY, rulePaint)
                    curY += 10f * eff
                }
            }

            drawPlacedFooter(canvas, pageNum)
            finishPage(canvas, token)
        }

        if (includeAnswerKeyPage) {
            pageNum++
            val (keyCanvas, keyToken) = createPageCanvas()
            keyCanvas.drawColor(Color.WHITE)
            val hP = Paint(darkPaint).apply { textSize = 30f * scale }
            keyCanvas.drawText("TEACHER ANSWER KEY • ${effectiveQuiz.title}", marginX, 80f * scale, hP)
            val metaLine = listOf(school, subject, displayExamTime, effectiveQuiz.templateCode)
                .filter { it.isNotBlank() }.joinToString("  •  ")
            keyCanvas.drawText(arNum(metaLine), marginX, 114f * scale, mutedPaint)
            keyCanvas.drawLine(marginX, 132f * scale, pageWidth - marginX, 132f * scale, rulePaint)

            var ky = 172f * scale
            val monoP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = INK_DARK
                textSize = 20f * scale
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            }
            for (q in 1..qCount) {
                if (ky > footerTopY - 30f * scale) break
                val fmt = effectiveQuiz.resolveQuestionFormat(q)
                val qKeyStr = if (fmt.isTextAnswer) {
                    effectiveQuiz.textAnswerKeys[q.toString()].orEmpty().ifBlank { "-" }
                } else {
                    effectiveQuiz.answerKey[q.toString()].orEmpty().joinToString(", ").ifBlank { "-" }
                }
                val typeName = fmt.customType?.name ?: effectiveQuiz.typeFor(q).shortCode
                keyCanvas.drawText(
                    "Q${q.toString().padStart(2, '0')}  [$typeName]   ->   $qKeyStr",
                    marginX,
                    ky,
                    monoP
                )
                ky += 30f * scale
            }
            drawPlacedFooter(keyCanvas, pageNum)
            finishPage(keyCanvas, keyToken)
        }
    }

    fun renderAnalyticsPdfBytes(
        quiz: QuizTemplate,
        analytics: QuizAnalytics,
        results: List<ScanResult>
    ): ByteArray {
        val pageW = 1190
        val pageH = 1684
        return try {
            val pdfDoc = PdfDocument()
            try {
                val p1 = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
                drawAnalyticsPage1(p1.canvas, pageW, quiz, analytics)
                pdfDoc.finishPage(p1)

                val p2 = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 2).create())
                drawAnalyticsPage2(p2.canvas, pageW, quiz, results)
                pdfDoc.finishPage(p2)

                val bos = java.io.ByteArrayOutputStream()
                pdfDoc.writeTo(bos)
                bos.toByteArray()
            } finally {
                runCatching { pdfDoc.close() }
            }
        } catch (_: Throwable) {
            val bmp1 = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
            drawAnalyticsPage1(Canvas(bmp1), pageW, quiz, analytics)
            val bmp2 = Bitmap.createBitmap(pageW, pageH, Bitmap.Config.ARGB_8888)
            drawAnalyticsPage2(Canvas(bmp2), pageW, quiz, results)
            encodeJpegPagesAsPdf(listOf(bmp1, bmp2))
        }
    }

    private fun drawAnalyticsPage1(c1: Canvas, pageW: Int, quiz: QuizTemplate, analytics: QuizAnalytics) {
        val dateStr = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date())
        c1.drawColor(Color.WHITE)

        val headerBg = Paint().apply { color = INK_DARK }
        c1.drawRect(0f, 0f, pageW.toFloat(), 170f, headerBg)

        val hTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val hSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFCBD5E1.toInt()
            textSize = 20f
        }
        c1.drawText("Performance Analytics Report", 64f, 72f, hTitle)
        c1.drawText("${quiz.title} (${quiz.templateCode})  •  Generated $dateStr", 64f, 114f, hSub)
        c1.drawText(
            "Format: ${quiz.questionCount} Questions  |  Scoring: ${quiz.scoringModeEnum().label}  |  Max Score: ${quiz.maxScore()}",
            64f, 146f, hSub
        )

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        c1.drawText("Class Overview (${analytics.totalStudents} Students)", 64f, 232f, sectionPaint)

        val kpis = listOf(
            "Mean Score" to "${analytics.meanPercentage}%",
            "Median" to "${analytics.medianPercentage}%",
            "Pass Rate (>=60%)" to "${analytics.passRate}%",
            "High / Low" to "${analytics.highestPercentage}% / ${analytics.lowestPercentage}%"
        )
        val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ROW_TINT }
        val kpiValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TEAL_ACCENT
            textSize = 32f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val kpiLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_MUTED
            textSize = 18f
        }
        val cardW = (pageW - 128f - 48f) / 4f
        kpis.forEachIndexed { idx, (lbl, value) ->
            val left = 64f + idx * (cardW + 16f)
            c1.drawRoundRect(left, 256f, left + cardW, 366f, 16f, 16f, cardBg)
            c1.drawText(lbl, left + 20f, 294f, kpiLblPaint)
            c1.drawText(value, left + 20f, 342f, kpiValPaint)
        }

        c1.drawText("Score Distribution", 64f, 434f, sectionPaint)
        val maxBucket = (analytics.buckets.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
        val barAreaTop = 468f
        val barAreaBottom = 690f
        val barAreaHeight = barAreaBottom - barAreaTop
        val barW = (pageW - 180f) / 5f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = TEAL_ACCENT }
        val barTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = 19f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        analytics.buckets.forEachIndexed { i, bucket ->
            val bx = 90f + i * barW + barW * 0.2f
            val bw = barW * 0.6f
            val bh = (bucket.count.toFloat() / maxBucket.toFloat()) * (barAreaHeight - 40f)
            val top = barAreaBottom - bh
            c1.drawRoundRect(bx, top, bx + bw, barAreaBottom, 10f, 10f, barPaint)
            c1.drawText("${bucket.count}", bx + bw / 2f, top - 10f, barTextPaint)
            c1.drawText(bucket.label, bx + bw / 2f, barAreaBottom + 30f, barTextPaint)
        }

        c1.drawText("Question Item Analysis", 64f, 790f, sectionPaint)
        val colPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_MUTED
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        var y = 830f
        c1.drawText("Q#   KEY          CORRECT %   TOP DISTRACTOR   BLANK", 64f, y, colPaint)
        y += 14f
        c1.drawLine(64f, y, pageW - 64f, y, Paint().apply { color = RULE_GRAY; strokeWidth = 2f })
        y += 30f

        for (stat in analytics.questionStats.take(22)) {
            val qLabel = stat.questionNumber.toString().padStart(2, '0')
            val keyStr = stat.correctOptions.joinToString(",").padEnd(11, ' ')
            val rateStr = "${stat.correctRate}%".padEnd(10, ' ')
            val distStr = (stat.topDistractor ?: "-").padEnd(15, ' ')
            c1.drawText("$qLabel   $keyStr  $rateStr  $distStr  ${stat.blankCount}", 64f, y, rowPaint)
            y += 34f
        }
    }

    private fun drawAnalyticsPage2(c2: Canvas, pageW: Int, quiz: QuizTemplate, results: List<ScanResult>) {
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val colPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_MUTED
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK_DARK
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val quizResults = results.filter { it.quizId == quiz.id }.sortedByDescending { it.percentage }
        c2.drawColor(Color.WHITE)
        c2.drawText("Student Grades Roster (${quizResults.size} Students)", 64f, 84f, sectionPaint)
        var ry = 132f
        c2.drawText("STUDENT NAME                   ID            SCORE           %        COR / WRG / BLK", 64f, ry, colPaint)
        ry += 14f
        c2.drawLine(64f, ry, pageW - 64f, ry, Paint().apply { color = RULE_GRAY; strokeWidth = 2f })
        ry += 32f

        for (res in quizResults.take(42)) {
            val name = res.studentName.take(28).padEnd(30, ' ')
            val code = res.studentCode.ifBlank { "-" }.take(12).padEnd(13, ' ')
            val sc = "${res.score}/${res.maxScore}".padEnd(15, ' ')
            val pct = "${res.percentage}%".padEnd(8, ' ')
            val breakdown = "${res.correctCount} / ${res.wrongCount} / ${res.blankCount}"
            c2.drawText("$name $code $sc $pct $breakdown", 64f, ry, rowPaint)
            ry += 34f
        }
    }

    private fun encodeJpegPagesAsPdf(bitmaps: List<Bitmap>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val offsets = mutableListOf<Int>()
        fun writeAscii(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))

        writeAscii("%PDF-1.4\n")
        val pageCount = bitmaps.size
        // Object layout: 1 = Catalog, 2 = Pages, then per page (Page, Contents, Image XObject)
        val pageObjIds = (0 until pageCount).map { 3 + it * 3 }

        offsets.add(out.size())
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")

        offsets.add(out.size())
        val kids = pageObjIds.joinToString(" ") { "$it 0 R" }
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [ $kids ] /Count $pageCount >>\nendobj\n")

        bitmaps.forEachIndexed { idx, bmp ->
            val pObj = 3 + idx * 3
            val cObj = pObj + 1
            val iObj = pObj + 2
            val jpegStream = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, jpegStream)
            val jpegBytes = jpegStream.toByteArray()
            val contentCmd = "q\n595 0 0 842 0 0 cm\n/Im0 Do\nQ\n".toByteArray(Charsets.US_ASCII)

            offsets.add(out.size())
            writeAscii(
                "$pObj 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                    "/Resources << /XObject << /Im0 $iObj 0 R >> >> /Contents $cObj 0 R >>\nendobj\n"
            )

            offsets.add(out.size())
            writeAscii("$cObj 0 obj\n<< /Length ${contentCmd.size} >>\nstream\n")
            out.write(contentCmd)
            writeAscii("\nendstream\nendobj\n")

            offsets.add(out.size())
            writeAscii(
                "$iObj 0 obj\n<< /Type /XObject /Subtype /Image /Width ${bmp.width} /Height ${bmp.height} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpegBytes.size} >>\nstream\n"
            )
            out.write(jpegBytes)
            writeAscii("\nendstream\nendobj\n")
        }

        val xrefStart = out.size()
        val totalObjs = offsets.size + 1
        writeAscii("xref\n0 $totalObjs\n0000000000 65535 f \n")
        for (off in offsets) {
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", off))
        }
        writeAscii("trailer\n<< /Size $totalObjs /Root 1 0 R >>\nstartxref\n$xrefStart\n%%EOF\n")
        return out.toByteArray()
    }

    fun renderAnalyticsCsvBytes(
        quiz: QuizTemplate,
        results: List<ScanResult>
    ): ByteArray {
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
        val quizResults = results.filter { it.quizId == quiz.id }.sortedByDescending { it.percentage }

        val sb = StringBuilder()
        sb.append("Student Name,Student ID,Class,Score,Max Score,Percentage,Correct,Partial,Wrong,Blank")
        for (q in 1..qCount) sb.append(",Q$q")
        sb.appendLine()

        for (res in quizResults) {
            val safeName = "\"${res.studentName.replace("\"", "\"\"")}\""
            val safeCode = "\"${res.studentCode.replace("\"", "\"\"")}\""
            val safeClass = "\"${res.className.replace("\"", "\"\"")}\""
            sb.append("$safeName,$safeCode,$safeClass,${res.score},${res.maxScore},${res.percentage},${res.correctCount},${res.partialCount},${res.wrongCount},${res.blankCount}")
            for (q in 1..qCount) {
                val key = q.toString()
                val ans = if (quiz.typeFor(q) == QuestionType.TEXT_ANSWER) {
                    res.textAnswers[key].orEmpty().replace("\"", "\"\"")
                } else {
                    res.answers[key].orEmpty().joinToString("|")
                }
                sb.append(",\"$ans\"")
            }
            sb.appendLine()
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun exportSheetPng(
        context: Context,
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val fileName = "${safeSlug}_${quiz.templateCode}_sheet.png"
        val bitmap = renderSheetPngBitmap(
            quiz = quiz,
            widthPx = 1004,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            arabicNumeralStyle = arabicNumeralStyle
        )

        val cacheFile = createCacheExportFile(context, fileName)
        FileOutputStream(cacheFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val savedPublic = saveImageToMediaStore(context, fileName, bitmap)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = "image/png",
            savedToPublicFolder = savedPublic
        )
    }

    fun exportSheetPdf(
        context: Context,
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val fileName = "${safeSlug}_${quiz.templateCode}_sheet.pdf"
        val bytes = renderSheetPdfBytes(
            quiz = quiz,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            arabicNumeralStyle = arabicNumeralStyle
        )

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, "application/pdf", cacheFile)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = "application/pdf",
            savedToPublicFolder = savedPublic
        )
    }

    fun exportExamDocumentPdf(
        context: Context,
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetPage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
        fallbackCurriculum: String = ""
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val fileName = "${safeSlug}_${quiz.templateCode}_exam_a4.pdf"
        val bytes = renderExamDocumentPdfBytes(
            quiz = quiz,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            includeOmrSheetPage = includeOmrSheetPage,
            includeAnswerKeyPage = includeAnswerKeyPage,
            arabicNumeralStyle = arabicNumeralStyle,
            fallbackCurriculum = fallbackCurriculum
        )

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, "application/pdf", cacheFile)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = "application/pdf",
            savedToPublicFolder = savedPublic
        )
    }

    fun exportExamDocx(
        context: Context,
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackCurriculum: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetImage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val fileName = "${safeSlug}_${quiz.templateCode}_exam.docx"
        val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        val bytes = WordDocxExporter.renderExamDocxBytes(
            quiz = quiz,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackCurriculum = fallbackCurriculum,
            fallbackExamTime = fallbackExamTime,
            includeOmrSheetImage = includeOmrSheetImage,
            includeAnswerKeyPage = includeAnswerKeyPage,
            arabicNumeralStyle = arabicNumeralStyle
        )

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, mime, cacheFile)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = mime,
            savedToPublicFolder = savedPublic
        )
    }

    fun exportMultiVersionExamPdf(
        context: Context,
        quizzes: List<QuizTemplate>,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetPage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
        fallbackCurriculum: String = ""
    ): ExportOutcome {
        val primary = quizzes.firstOrNull() ?: QuizTemplate(title = "Exam")
        val safeSlug = sheetFileSlug(primary)
        val fileName = "${safeSlug}_${quizzes.size}_versions_a4.pdf"
        val bytes = renderMultiVersionExamPdfBytes(
            quizzes = quizzes,
            fallbackSchoolName = fallbackSchoolName,
            fallbackSubject = fallbackSubject,
            fallbackExamTime = fallbackExamTime,
            includeOmrSheetPage = includeOmrSheetPage,
            includeAnswerKeyPage = includeAnswerKeyPage,
            arabicNumeralStyle = arabicNumeralStyle,
            fallbackCurriculum = fallbackCurriculum
        )

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, "application/pdf", cacheFile)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = "application/pdf",
            savedToPublicFolder = savedPublic
        )
    }

    fun exportAnalyticsPdf(
        context: Context,
        quiz: QuizTemplate,
        analytics: QuizAnalytics,
        results: List<ScanResult>
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val fileName = "${safeSlug}_analytics_report.pdf"
        val bytes = renderAnalyticsPdfBytes(quiz, analytics, results)

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, "application/pdf", cacheFile)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = "application/pdf",
            savedToPublicFolder = savedPublic
        )
    }

    fun exportAnalyticsCsv(
        context: Context,
        quiz: QuizTemplate,
        results: List<ScanResult>
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val fileName = "${safeSlug}_grades.csv"
        val bytes = renderAnalyticsCsvBytes(quiz, results)

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, "text/csv", cacheFile)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = "text/csv",
            savedToPublicFolder = savedPublic
        )
    }

    fun exportExamSpreadsheetTemplate(
        context: Context,
        quiz: QuizTemplate,
        asXlsx: Boolean = true
    ): ExportOutcome {
        val safeSlug = sheetFileSlug(quiz)
        val ext = if (asXlsx) "xlsx" else "csv"
        val mime = if (asXlsx) {
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        } else {
            "text/csv"
        }
        val fileName = "${safeSlug}_${quiz.templateCode}_questions_template.$ext"
        val bytes = if (asXlsx) {
            ExamSpreadsheetCodec.renderTemplateXlsxBytes(quiz)
        } else {
            ExamSpreadsheetCodec.renderTemplateCsvBytes(quiz)
        }

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, mime, cacheFile)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = mime,
            savedToPublicFolder = savedPublic
        )
    }

    fun exportRosterSpreadsheetTemplate(
        context: Context,
        asXlsx: Boolean = true
    ): ExportOutcome {
        val ext = if (asXlsx) "xlsx" else "csv"
        val mime = if (asXlsx) {
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        } else {
            "text/csv"
        }
        val fileName = "OptiGrade_Classes_Students_Template.$ext"
        val bytes = if (asXlsx) {
            RosterSpreadsheetCodec.renderTemplateXlsxBytes()
        } else {
            RosterSpreadsheetCodec.renderTemplateCsvBytes()
        }

        val cacheFile = createCacheExportFile(context, fileName)
        cacheFile.writeBytes(bytes)
        val savedPublic = saveFileToDownloads(context, fileName, mime, cacheFile)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
        return ExportOutcome(
            shareUri = uri,
            fileName = fileName,
            mimeType = mime,
            savedToPublicFolder = savedPublic
        )
    }

    fun shareFile(context: Context, outcome: ExportOutcome) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = outcome.mimeType
            putExtra(Intent.EXTRA_STREAM, outcome.shareUri)
            putExtra(Intent.EXTRA_SUBJECT, outcome.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share ${outcome.fileName}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun createCacheExportFile(context: Context, fileName: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        return File(dir, fileName)
    }

    private fun saveImageToMediaStore(context: Context, fileName: String, bitmap: Bitmap): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OptiGrade")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun saveFileToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        sourceFile: File
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/OptiGrade")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return false
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}
