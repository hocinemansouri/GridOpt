package com.example.omr

import android.graphics.Bitmap
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.QuizTemplate
import com.example.i18n.formatArabicNumerals
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToLong

object WordDocxExporter {

    private const val EMU_PER_CM = 360000L

    fun renderExamDocxBytes(
        quiz: QuizTemplate,
        fallbackSchoolName: String = "",
        fallbackSubject: String = "",
        fallbackCurriculum: String = "",
        fallbackExamTime: String = "",
        includeOmrSheetImage: Boolean = true,
        includeAnswerKeyPage: Boolean = false,
        arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN
    ): ByteArray {
        val school = quiz.schoolName.ifBlank { fallbackSchoolName }.trim()
        val subject = quiz.subject.ifBlank { fallbackSubject }.trim()
        val curriculum = quiz.curriculum.ifBlank { fallbackCurriculum }.trim()
        val examTime = quiz.examTime.ifBlank { fallbackExamTime }.trim()

        val effectiveQuiz = quiz.copy(
            schoolName = school,
            subject = subject,
            curriculum = curriculum,
            examTime = examTime
        )
        val qCount = effectiveQuiz.questionCount.toInt().coerceIn(1, 60)
        val placements = QuizTemplate.sanitizeLabelPlacements(effectiveQuiz.labelPlacements)

        val fieldCfg = effectiveQuiz.effectiveOmrFieldConfig()

        val hasArabic = sequence {
            yield(school)
            yield(subject)
            yield(curriculum)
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

        fun arNum(raw: String): String =
            if (hasArabic) formatArabicNumerals(raw, arabicNumeralStyle) else raw

        val omrPngBytes: ByteArray?
        val omrEmuW: Long
        val omrEmuH: Long
        if (includeOmrSheetImage) {
            val omrBmp = TemplateExporter.renderSheetPngBitmap(
                quiz = effectiveQuiz,
                widthPx = 1100,
                arabicNumeralStyle = arabicNumeralStyle
            )
            val bos = ByteArrayOutputStream()
            omrBmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            omrPngBytes = bos.toByteArray()

            val dims = SheetSpec.fromQuiz(
                quiz = effectiveQuiz,
                arabicNumeralStyle = arabicNumeralStyle
            ).stripDimensionsCm
            val targetWidthCm = dims.totalWidthCm.coerceIn(7.5f, 16.5f).toDouble()
            val aspectHOverW = if (omrBmp.width > 0) omrBmp.height.toDouble() / omrBmp.width.toDouble() else 1.25
            val rawHeightCm = targetWidthCm * aspectHOverW
            val maxImgHeightCm = 13.5
            val fitScale = if (rawHeightCm > maxImgHeightCm) maxImgHeightCm / rawHeightCm else 1.0
            omrEmuW = (targetWidthCm * fitScale * EMU_PER_CM).roundToLong().coerceAtLeast(1800000L)
            omrEmuH = (rawHeightCm * fitScale * EMU_PER_CM).roundToLong().coerceAtLeast(1800000L)
        } else {
            omrPngBytes = null
            omrEmuW = 0L
            omrEmuH = 0L
        }

        val footerPlacement = placements[ExamLabelId.PAGE_NUMBER] ?: ExamLabelZone.FOOTER_RIGHT
        val includeFooter = footerPlacement != ExamLabelZone.HIDDEN

        val docResult = buildDocumentXml(
            quiz = effectiveQuiz,
            school = school,
            subject = subject,
            curriculum = curriculum,
            examTime = examTime,
            placements = placements,
            hasArabic = hasArabic,
            arNum = ::arNum,
            includeOmrImage = omrPngBytes != null,
            omrEmuW = omrEmuW,
            omrEmuH = omrEmuH,
            includeAnswerKeyPage = includeAnswerKeyPage,
            includeFooter = includeFooter
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun putText(entryName: String, content: String) {
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            putText(
                "[Content_Types].xml",
                buildContentTypesXml(
                    includePng = omrPngBytes != null,
                    includeNumbering = docResult.alphaListNumIds.isNotEmpty(),
                    includeFooter = includeFooter
                )
            )
            putText("_rels/.rels", ROOT_RELS_XML)
            putText("word/styles.xml", buildStylesXml(hasArabic))
            if (docResult.alphaListNumIds.isNotEmpty()) {
                putText("word/numbering.xml", buildNumberingXml(docResult.alphaListNumIds, hasArabic))
            }
            if (includeFooter) {
                putText(
                    "word/footer1.xml",
                    buildFooterXml(
                        quiz = effectiveQuiz,
                        hasArabic = hasArabic,
                        zone = footerPlacement
                    )
                )
            }
            putText(
                "word/_rels/document.xml.rels",
                buildDocumentRelsXml(
                    includeOmrImage = omrPngBytes != null,
                    includeNumbering = docResult.alphaListNumIds.isNotEmpty(),
                    includeFooter = includeFooter
                )
            )
            if (omrPngBytes != null) {
                zip.putNextEntry(ZipEntry("word/media/omr_sheet.png"))
                zip.write(omrPngBytes)
                zip.closeEntry()
            }
            putText("word/document.xml", docResult.xml)
        }
        return baos.toByteArray()
    }

    private data class BuiltDocXml(
        val xml: String,
        val alphaListNumIds: List<Int>
    )

    private fun buildDocumentXml(
        quiz: QuizTemplate,
        school: String,
        subject: String,
        curriculum: String,
        examTime: String,
        placements: Map<ExamLabelId, ExamLabelZone>,
        hasArabic: Boolean,
        arNum: (String) -> String,
        includeOmrImage: Boolean,
        omrEmuW: Long,
        omrEmuH: Long,
        includeAnswerKeyPage: Boolean,
        includeFooter: Boolean
    ): BuiltDocXml {
        val sb = StringBuilder()
        val alphaListNumIds = mutableListOf<Int>()
        var nextNumId = 1

        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                """xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """ +
                """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">"""
        )
        sb.append("<w:body>")

        val bidiTag = if (hasArabic) "<w:bidi/>" else ""
        val displayExamTime = if (hasArabic) {
            when (examTime.trim().lowercase(Locale.US)) {
                "60 min", "60 دقيقة", "1 hour", "1 hr" -> "ساعة واحدة"
                "90 min", "90 دقيقة", "1.5 hours", "1.5 hrs" -> "ساعة ونصف"
                "120 min", "120 دقيقة", "2 hours", "2 hrs" -> "ساعتين"
                "180 min", "180 دقيقة", "3 hours", "3 hrs" -> "3 ساعات"
                else -> examTime
            }
        } else examTime

        val fieldCfg = quiz.effectiveOmrFieldConfig()
        fun isVisible(id: ExamLabelId): Boolean {
            if (placements[id] == ExamLabelZone.HIDDEN) return false
            return when (id) {
                ExamLabelId.SCHOOL_NAME -> fieldCfg.showSchoolName
                ExamLabelId.EXAM_TITLE -> fieldCfg.showTitle
                ExamLabelId.SUBJECT -> fieldCfg.showSubject
                ExamLabelId.EXAM_TIME -> fieldCfg.showExamTime
                ExamLabelId.TEMPLATE_CODE -> fieldCfg.showCode
                ExamLabelId.STUDENT_NAME -> fieldCfg.showStudentName
                ExamLabelId.STUDENT_ID -> fieldCfg.showStudentId
                ExamLabelId.SCORE_BOX -> fieldCfg.showScoreBox
                ExamLabelId.PAGE_NUMBER -> true
            }
        }

        val customScoreLabel = fieldCfg.customScoreLabel.trim().ifBlank {
            if (hasArabic) "الدرجة" else "Score"
        }.trimEnd(':', '：')
        val customNameLabel = fieldCfg.customNameLabel.trim().ifBlank {
            if (hasArabic) "اسم الطالب" else "Student Name"
        }.trimEnd(':', '：')
        val customIdLabel = fieldCfg.customIdLabel.trim().ifBlank {
            if (hasArabic) "الرقم" else "ID"
        }.trimEnd(':', '：')

        fun headerTextFor(id: ExamLabelId): String = when (id) {
            ExamLabelId.SCHOOL_NAME -> school.ifBlank {
                if (hasArabic) "المدرسة: ______________________" else "School: ______________________"
            }
            ExamLabelId.EXAM_TITLE -> fieldCfg.customTitleLabel.trim().ifBlank {
                quiz.title.ifBlank { if (hasArabic) "نموذج اختبار" else "Examination Paper" }
            }
            ExamLabelId.SUBJECT -> if (subject.isNotBlank()) {
                if (hasArabic) "المادة: $subject" else "Subject: $subject"
            } else {
                if (hasArabic) "المادة: ________________" else "Subject: ________________"
            }
            ExamLabelId.EXAM_TIME -> if (displayExamTime.isNotBlank()) {
                if (hasArabic) "المدة: ${arNum(displayExamTime)}" else "Time: $displayExamTime"
            } else {
                if (hasArabic) "المدة: ____________" else "Time: ____________"
            }
            ExamLabelId.TEMPLATE_CODE -> quiz.templateCode
            ExamLabelId.STUDENT_NAME -> "$customNameLabel: _______________________"
            ExamLabelId.STUDENT_ID -> "$customIdLabel: ______________"
            ExamLabelId.SCORE_BOX -> arNum("$customScoreLabel: ____ / ${quiz.maxScore()}")
            ExamLabelId.PAGE_NUMBER -> ""
        }

        // Customizable 3x3 Header Grid honoring labelPlacements & OmrFieldConfig
        val headerZoneRows = listOf(
            listOf(ExamLabelZone.HEADER_TOP_LEFT, ExamLabelZone.HEADER_TOP_CENTER, ExamLabelZone.HEADER_TOP_RIGHT),
            listOf(ExamLabelZone.HEADER_MID_LEFT, ExamLabelZone.HEADER_MID_CENTER, ExamLabelZone.HEADER_MID_RIGHT),
            listOf(ExamLabelZone.HEADER_BOT_LEFT, ExamLabelZone.HEADER_BOT_CENTER, ExamLabelZone.HEADER_BOT_RIGHT)
        )
        val colAligns = listOf("left", "center", "right")
        val curriculumText = if (fieldCfg.showCurriculum && curriculum.isNotBlank()) {
            if (hasArabic) "المنهج: $curriculum" else "Curriculum: $curriculum"
        } else ""
        var curriculumPlaced = curriculumText.isBlank()

        data class DocxHeaderItem(
            val text: String,
            val bold: Boolean,
            val sizeHalfPt: Int,
            val colorHex: String
        )

        val resolvedRows: List<List<MutableList<DocxHeaderItem>>> = headerZoneRows.map { rowZones ->
            rowZones.map { zone ->
                val list = mutableListOf<DocxHeaderItem>()
                ExamLabelId.entries
                    .filter { it != ExamLabelId.PAGE_NUMBER && placements[it] == zone && isVisible(it) }
                    .forEach { id ->
                        val txt = headerTextFor(id)
                        if (txt.isNotBlank()) {
                            val (bold, sizeHalfPt, colorHex) = when (id) {
                                ExamLabelId.SCHOOL_NAME -> Triple(true, 22, "0D9488")
                                ExamLabelId.EXAM_TITLE -> Triple(true, 28, "0F172A")
                                ExamLabelId.TEMPLATE_CODE -> Triple(true, 21, "0D9488")
                                ExamLabelId.SCORE_BOX -> Triple(true, 21, "0F172A")
                                else -> Triple(false, 21, "334155")
                            }
                            list += DocxHeaderItem(txt, bold, sizeHalfPt, colorHex)
                            if (id == ExamLabelId.SUBJECT && !curriculumPlaced) {
                                list += DocxHeaderItem(curriculumText, false, 20, "475569")
                                curriculumPlaced = true
                            }
                        }
                    }
                list
            }
        }
        if (!curriculumPlaced) {
            val fallbackCol = if (hasArabic) 2 else 0
            resolvedRows[1][fallbackCol].add(DocxHeaderItem(curriculumText, false, 20, "475569"))
        }

        val nonEmptyRowIndices = resolvedRows.indices.filter { rIdx ->
            resolvedRows[rIdx].any { it.isNotEmpty() }
        }
        if (nonEmptyRowIndices.isNotEmpty()) {
            sb.append(
                """<w:tbl><w:tblPr><w:tblW w:w="9638" w:type="dxa"/>""" +
                    """<w:tblLayout w:type="fixed"/>""" +
                    """<w:tblCellMar><w:top w:w="70" w:type="dxa"/><w:left w:w="100" w:type="dxa"/>""" +
                    """<w:bottom w:w="70" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tblCellMar>""" +
                    """<w:tblBorders>""" +
                    """<w:top w:val="single" w:sz="8" w:space="0" w:color="0D9488"/>""" +
                    """<w:bottom w:val="single" w:sz="12" w:space="0" w:color="0D9488"/>""" +
                    """<w:left w:val="single" w:sz="4" w:space="0" w:color="E2E8F0"/>""" +
                    """<w:right w:val="single" w:sz="4" w:space="0" w:color="E2E8F0"/>""" +
                    """<w:insideH w:val="none"/><w:insideV w:val="none"/>""" +
                    """</w:tblBorders></w:tblPr>""" +
                    """<w:tblGrid><w:gridCol w:w="3212"/><w:gridCol w:w="3214"/><w:gridCol w:w="3212"/></w:tblGrid>"""
            )
            val colWidths = listOf(3212, 3214, 3212)
            nonEmptyRowIndices.forEachIndexed { pos, rIdx ->
                val cols = resolvedRows[rIdx]
                val topBorderXml = if (rIdx == 2 && pos > 0) {
                    """<w:tcBorders><w:top w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/></w:tcBorders>"""
                } else ""
                val fillHex = if (rIdx == 2) "F1F5F9" else "F8FAFC"
                sb.append("<w:tr>")
                cols.forEachIndexed { cIdx, items ->
                    sb.append(
                        """<w:tc><w:tcPr><w:tcW w:w="${colWidths[cIdx]}" w:type="dxa"/>""" +
                            """<w:shd w:val="clear" w:color="auto" w:fill="$fillHex"/>$topBorderXml</w:tcPr>"""
                    )
                    if (items.isEmpty()) {
                        sb.append("<w:p><w:pPr>$bidiTag<w:spacing w:before=\"0\" w:after=\"0\"/></w:pPr></w:p>")
                    } else {
                        items.forEach { item ->
                            sb.append(
                                paragraphXml(
                                    text = item.text,
                                    bold = item.bold,
                                    sizeHalfPt = item.sizeHalfPt,
                                    colorHex = item.colorHex,
                                    hasArabic = hasArabic,
                                    align = colAligns[cIdx],
                                    spaceBefore = 25,
                                    spaceAfter = 35
                                )
                            )
                        }
                    }
                    sb.append("</w:tc>")
                }
                sb.append("</w:tr>")
            }
            sb.append("</w:tbl>")
            sb.append("""<w:p><w:pPr>$bidiTag<w:spacing w:before="0" w:after="60"/></w:pPr></w:p>""")
        }

        // Embedded OMR Sheet Image
        if (includeOmrImage) {
            val caption = if (hasArabic) {
                arNum("ورقة الإجابة الآلية (${quiz.templateCode}) — ظلّل الدائرة بالكامل داخل هذا الإطار")
            } else {
                "OMR Answer Sheet (${quiz.templateCode}) — Fill bubbles darkly inside the 4 corner markers"
            }
            sb.append(
                paragraphXml(
                    text = caption,
                    bold = true,
                    sizeHalfPt = 19,
                    colorHex = "0D9488",
                    hasArabic = hasArabic,
                    align = "center",
                    spaceBefore = 80,
                    spaceAfter = 60,
                    keepNext = true
                )
            )
            sb.append(inlineImageParagraphXml(relId = "rIdOmr", cxEmu = omrEmuW, cyEmu = omrEmuH))
        }

        // Exam Questions Section
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
        val questionsHeading = if (hasArabic) {
            arNum("الأسئلة ($qCount سؤال)")
        } else {
            "Questions ($qCount Questions)"
        }
        sb.append(
            paragraphXml(
                text = questionsHeading,
                bold = true,
                sizeHalfPt = 26,
                colorHex = "0F172A",
                hasArabic = hasArabic,
                align = if (hasArabic) "right" else "left",
                spaceBefore = 180,
                spaceAfter = 100,
                keepNext = true,
                styleId = "Heading1"
            )
        )

        for (q in 1..qCount) {
            val fmt = quiz.resolveQuestionFormat(q)
            val content = quiz.questionContents[q.toString()]
            val promptBody = content?.prompt?.takeIf { it.isNotBlank() }
                ?: if (hasArabic) arNum("سؤال $q") else "Question $q"
            val promptHasAr = promptBody.any { it in '\u0600'..'\u06FF' }
            val qPromptLine = if (hasArabic && promptHasAr) {
                "\u200F${arNum(q.toString())}. $promptBody"
            } else {
                "${arNum(q.toString())}. $promptBody"
            }

            sb.append(
                paragraphXml(
                    text = qPromptLine,
                    bold = true,
                    sizeHalfPt = 23,
                    colorHex = "0F172A",
                    hasArabic = hasArabic,
                    align = if (hasArabic) "right" else "left",
                    spaceBefore = 120,
                    spaceAfter = 40,
                    keepNext = true,
                    keepLines = true,
                    styleId = "QuestionPrompt"
                )
            )

            when {
                fmt.isTextAnswer -> {
                    sb.append(
                        paragraphXml(
                            text = if (hasArabic) "الإجابة: ________________________________________________"
                            else "Answer: ________________________________________________",
                            bold = false,
                            sizeHalfPt = 21,
                            colorHex = "475569",
                            hasArabic = hasArabic,
                            align = if (hasArabic) "right" else "left",
                            spaceBefore = 20,
                            spaceAfter = 80,
                            indentDxa = 360
                        )
                    )
                }
                fmt.isYesNo -> {
                    if (hasArabic) {
                        sb.append(rtlYesNoParagraphXml())
                    } else {
                        sb.append(
                            paragraphXml(
                                text = "( Y ) Yes      ( N ) No",
                                bold = false,
                                sizeHalfPt = 21,
                                colorHex = "334155",
                                hasArabic = false,
                                align = "left",
                                spaceBefore = 20,
                                spaceAfter = 60,
                                indentDxa = 360
                            )
                        )
                    }
                }
                else -> {
                    val isAlphaSequence = fmt.options.isNotEmpty() &&
                        fmt.options == fmt.options.indices.map { idx -> ('A' + idx).toString() }
                    if (isAlphaSequence) {
                        val listNumId = nextNumId++
                        alphaListNumIds += listNumId
                        fmt.options.forEach { opt ->
                            val optText = content?.optionTexts?.get(opt)?.takeIf { it.isNotBlank() }
                                ?: if (hasArabic) "خيار $opt" else "Option $opt"
                            sb.append(
                                orderedAlphaOptionParagraphXml(
                                    numId = listNumId,
                                    optionText = optText,
                                    hasArabic = hasArabic
                                )
                            )
                        }
                    } else {
                        fmt.options.forEach { opt ->
                            val optText = content?.optionTexts?.get(opt)?.takeIf { it.isNotBlank() }
                                ?: if (hasArabic) "خيار $opt" else "Option $opt"
                            if (hasArabic) {
                                sb.append(rtlCustomOptionParagraphXml(opt, optText))
                            } else {
                                sb.append(
                                    paragraphXml(
                                        text = "$opt. $optText",
                                        bold = false,
                                        sizeHalfPt = 21,
                                        colorHex = "334155",
                                        hasArabic = false,
                                        align = "left",
                                        spaceBefore = 10,
                                        spaceAfter = 25,
                                        indentDxa = 540
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // Optional Teacher Answer Key Page
        if (includeAnswerKeyPage) {
            sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            val keyTitle = if (hasArabic) {
                "مفتاح إجابات المعلم — ${quiz.title} (${quiz.templateCode})"
            } else {
                "Teacher Answer Key — ${quiz.title} (${quiz.templateCode})"
            }
            sb.append(
                paragraphXml(
                    text = keyTitle,
                    bold = true,
                    sizeHalfPt = 28,
                    colorHex = "0D9488",
                    hasArabic = hasArabic,
                    align = if (hasArabic) "right" else "left",
                    spaceBefore = 80,
                    spaceAfter = 140,
                    keepNext = true,
                    styleId = "Heading1"
                )
            )
            for (q in 1..qCount) {
                val fmt = quiz.resolveQuestionFormat(q)
                val keyAns = if (fmt.isTextAnswer) {
                    quiz.textAnswerKeys[q.toString()].orEmpty().ifBlank { "-" }
                } else {
                    quiz.answerKey[q.toString()].orEmpty().joinToString(", ").ifBlank { "-" }
                }
                sb.append(
                    paragraphXml(
                        text = "${arNum(q.toString())}. $keyAns",
                        bold = false,
                        sizeHalfPt = 22,
                        colorHex = "0F172A",
                        hasArabic = hasArabic,
                        align = if (hasArabic) "right" else "left",
                        spaceBefore = 20,
                        spaceAfter = 40
                    )
                )
            }
        }

        // A4 Page Setup (21.0 x 29.7 cm = 11906 x 16838 twips)
        sb.append(
            """<w:sectPr>""" +
                (if (includeFooter) """<w:footerReference w:type="default" r:id="rIdFtr"/>""" else "") +
                """<w:pgSz w:w="11906" w:h="16838"/>""" +
                """<w:pgMar w:top="1020" w:right="1020" w:bottom="1020" w:left="1020" w:header="450" w:footer="450" w:gutter="0"/>""" +
                (if (hasArabic) "<w:bidi/>" else "") +
                """</w:sectPr>"""
        )
        sb.append("</w:body></w:document>")
        return BuiltDocXml(xml = sb.toString(), alphaListNumIds = alphaListNumIds)
    }

    private fun paragraphXml(
        text: String,
        bold: Boolean,
        sizeHalfPt: Int,
        colorHex: String,
        hasArabic: Boolean,
        align: String = "left",
        spaceBefore: Int = 0,
        spaceAfter: Int = 40,
        indentDxa: Int = 0,
        keepNext: Boolean = false,
        keepLines: Boolean = false,
        styleId: String? = null
    ): String {
        val sanitized = sanitizeXmlText(text)
        val bidiTag = if (hasArabic) "<w:bidi/>" else ""
        val jc = when (align) {
            "center" -> "center"
            "right" -> "right"
            else -> "left"
        }
        val styleXml = if (styleId != null) """<w:pStyle w:val="$styleId"/>""" else ""
        val keepNextXml = if (keepNext) "<w:keepNext/>" else ""
        val keepLinesXml = if (keepLines) "<w:keepLines/>" else ""
        val indentXml = if (indentDxa > 0) {
            if (hasArabic) """<w:ind w:start="$indentDxa"/>""" else """<w:ind w:left="$indentDxa"/>"""
        } else ""
        val boldXml = if (bold) "<w:b/><w:bCs/>" else ""
        val runsXml = buildString {
            val segments = if (hasArabic) splitBidiRuns(sanitized) else listOf(sanitized to false)
            for ((segText, segRtl) in segments) {
                val cleanSeg = escapeXml(segText)
                val rtlTag = if (segRtl) "<w:rtl/>" else ""
                append(
                    """<w:r><w:rPr>$rtlTag$boldXml<w:color w:val="$colorHex"/><w:sz w:val="$sizeHalfPt"/><w:szCs w:val="$sizeHalfPt"/></w:rPr>""" +
                        """<w:t xml:space="preserve">$cleanSeg</w:t></w:r>"""
                )
            }
        }
        return """<w:p>""" +
            """<w:pPr>$styleXml$bidiTag$keepNextXml$keepLinesXml<w:jc w:val="$jc"/><w:spacing w:before="$spaceBefore" w:after="$spaceAfter"/>$indentXml</w:pPr>""" +
            runsXml +
            """</w:p>"""
    }

    private fun orderedAlphaOptionParagraphXml(
        numId: Int,
        optionText: String,
        hasArabic: Boolean
    ): String {
        val sanitizedText = sanitizeXmlText(optionText)
        val bidiTag = if (hasArabic) "<w:bidi/>" else ""
        val align = if (hasArabic) "right" else "left"
        val runsXml = buildString {
            val segments = if (hasArabic) splitBidiRuns(sanitizedText) else listOf(sanitizedText to false)
            for ((segText, segRtl) in segments) {
                val cleanSeg = escapeXml(segText)
                val rtlTag = if (segRtl) "<w:rtl/>" else ""
                append(
                    """<w:r><w:rPr>$rtlTag<w:color w:val="334155"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
                        """<w:t xml:space="preserve">$cleanSeg</w:t></w:r>"""
                )
            }
        }
        return """<w:p>""" +
            """<w:pPr><w:pStyle w:val="OptionItem"/>$bidiTag<w:numPr><w:ilvl w:val="0"/><w:numId w:val="$numId"/></w:numPr>""" +
            """<w:jc w:val="$align"/><w:spacing w:before="10" w:after="25"/></w:pPr>""" +
            runsXml +
            """</w:p>"""
    }

    private fun rtlCustomOptionParagraphXml(optionCode: String, optionText: String): String {
        val cleanCode = escapeXml(sanitizeXmlText(optionCode))
        val sanitizedText = sanitizeXmlText(optionText)
        val textRunsXml = buildString {
            for ((segText, segRtl) in splitBidiRuns(sanitizedText)) {
                val cleanSeg = escapeXml(segText)
                val rtlTag = if (segRtl) "<w:rtl/>" else ""
                append(
                    """<w:r><w:rPr>$rtlTag<w:color w:val="334155"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
                        """<w:t xml:space="preserve">$cleanSeg</w:t></w:r>"""
                )
            }
        }
        return """<w:p>""" +
            """<w:pPr><w:bidi/><w:jc w:val="right"/><w:spacing w:before="10" w:after="25"/><w:ind w:start="360"/></w:pPr>""" +
            """<w:r><w:rPr><w:b/><w:bCs/><w:color w:val="0F172A"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
            """<w:t xml:space="preserve">&#x200E;($cleanCode)&#x200E;&#x200F;  </w:t></w:r>""" +
            textRunsXml +
            """</w:p>"""
    }

    private fun rtlYesNoParagraphXml(): String =
        """<w:p>""" +
            """<w:pPr><w:bidi/><w:jc w:val="right"/><w:spacing w:before="20" w:after="60"/><w:ind w:start="360"/></w:pPr>""" +
            """<w:r><w:rPr><w:b/><w:bCs/><w:color w:val="0F172A"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
            """<w:t xml:space="preserve">&#x200E;(Y)&#x200E;&#x200F; </w:t></w:r>""" +
            """<w:r><w:rPr><w:rtl/><w:color w:val="334155"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
            """<w:t xml:space="preserve">نعم      </w:t></w:r>""" +
            """<w:r><w:rPr><w:b/><w:bCs/><w:color w:val="0F172A"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
            """<w:t xml:space="preserve">&#x200E;(N)&#x200E;&#x200F; </w:t></w:r>""" +
            """<w:r><w:rPr><w:rtl/><w:color w:val="334155"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""" +
            """<w:t xml:space="preserve">لا</w:t></w:r>""" +
            """</w:p>"""

    private fun isRtlScriptChar(ch: Char): Boolean =
        ch in '\u0600'..'\u06FF' ||
            ch in '\u0750'..'\u077F' ||
            ch in '\u08A0'..'\u08FF' ||
            ch in '\uFB50'..'\uFDFF' ||
            ch in '\uFE70'..'\uFEFF' ||
            ch == '\u200F'

    private fun isLtrStrongOrDigitChar(ch: Char): Boolean =
        (ch.isLetter() && !isRtlScriptChar(ch)) ||
            ch in '0'..'9' ||
            ch in '\u0660'..'\u0669' ||
            ch == '\u200E'

    private fun isInlineLtrSymbol(ch: Char): Boolean =
        ch == '+' || ch == '#' || ch == '%' || ch == '&' || ch == '_' || ch == '\'' || ch == '/'

    internal fun splitBidiRuns(text: String): List<Pair<String, Boolean>> {
        if (text.isEmpty()) return emptyList()
        val hasRtl = text.any { isRtlScriptChar(it) }
        if (!hasRtl) return listOf(text to false)
        val hasLtr = text.any { isLtrStrongOrDigitChar(it) }
        if (!hasLtr) return listOf(text to true)

        val runs = mutableListOf<Pair<String, Boolean>>()
        val n = text.length
        var i = 0
        var prevIsRtl: Boolean? = null

        fun peekNextStrongIsRtl(fromIdx: Int): Boolean? {
            for (k in fromIdx until n) {
                val c = text[k]
                if (isRtlScriptChar(c)) return true
                if (isLtrStrongOrDigitChar(c)) return false
            }
            return null
        }

        while (i < n) {
            val ch = text[i]
            val segIsRtl: Boolean
            val segEnd: Int
            when {
                isRtlScriptChar(ch) -> {
                    segIsRtl = true
                    var j = i + 1
                    while (j < n && isRtlScriptChar(text[j])) j++
                    segEnd = j
                }
                isLtrStrongOrDigitChar(ch) -> {
                    segIsRtl = false
                    var j = i + 1
                    while (j < n && isLtrStrongOrDigitChar(text[j])) j++
                    segEnd = j
                }
                else -> {
                    var j = i + 1
                    while (j < n && !isRtlScriptChar(text[j]) && !isLtrStrongOrDigitChar(text[j])) j++
                    val nextIsRtl = peekNextStrongIsRtl(j)
                    segIsRtl = when {
                        prevIsRtl == false && nextIsRtl == false -> false
                        prevIsRtl == false && nextIsRtl == true && isInlineLtrSymbol(ch) -> {
                            var symEnd = i
                            while (symEnd < j && !text[symEnd].isWhitespace() && isInlineLtrSymbol(text[symEnd])) {
                                symEnd++
                            }
                            if (symEnd > i) {
                                val ltrPart = text.substring(i, symEnd)
                                if (runs.isNotEmpty() && !runs.last().second) {
                                    runs[runs.lastIndex] = (runs.last().first + ltrPart) to false
                                } else {
                                    runs.add(ltrPart to false)
                                }
                                prevIsRtl = false
                                i = symEnd
                                continue
                            }
                            true
                        }
                        prevIsRtl == false && nextIsRtl == null && isInlineLtrSymbol(ch) -> false
                        else -> true
                    }
                    segEnd = j
                }
            }
            val piece = text.substring(i, segEnd)
            if (runs.isNotEmpty() && runs.last().second == segIsRtl) {
                runs[runs.lastIndex] = (runs.last().first + piece) to segIsRtl
            } else {
                runs.add(piece to segIsRtl)
            }
            prevIsRtl = segIsRtl
            i = segEnd
        }
        return runs
    }

    private fun inlineImageParagraphXml(relId: String, cxEmu: Long, cyEmu: Long): String =
        """<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:before="40" w:after="140"/></w:pPr>""" +
            """<w:r><w:drawing>""" +
            """<wp:inline distT="0" distB="0" distL="0" distR="0">""" +
            """<wp:extent cx="$cxEmu" cy="$cyEmu"/>""" +
            """<wp:effectExtent l="0" t="0" r="0" b="0"/>""" +
            """<wp:docPr id="1" name="OptiGrade OMR Sheet"/>""" +
            """<wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" noChangeAspect="1"/></wp:cNvGraphicFramePr>""" +
            """<a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">""" +
            """<a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:nvPicPr><pic:cNvPr id="1" name="omr_sheet.png"/><pic:cNvPicPr/></pic:nvPicPr>""" +
            """<pic:blipFill><a:blip r:embed="$relId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
            """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cxEmu" cy="$cyEmu"/></a:xfrm>""" +
            """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""" +
            """</pic:pic>""" +
            """</a:graphicData></a:graphic>""" +
            """</wp:inline></w:drawing></w:r></w:p>"""

    private fun buildContentTypesXml(
        includePng: Boolean,
        includeNumbering: Boolean,
        includeFooter: Boolean
    ): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (includePng) {
            append("""<Default Extension="png" ContentType="image/png"/>""")
        }
        append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
        append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
        if (includeNumbering) {
            append("""<Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>""")
        }
        if (includeFooter) {
            append("""<Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun buildDocumentRelsXml(
        includeOmrImage: Boolean,
        includeNumbering: Boolean,
        includeFooter: Boolean
    ): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        if (includeNumbering) {
            append("""<Relationship Id="rIdNum" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/numbering" Target="numbering.xml"/>""")
        }
        if (includeFooter) {
            append("""<Relationship Id="rIdFtr" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>""")
        }
        if (includeOmrImage) {
            append("""<Relationship Id="rIdOmr" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/omr_sheet.png"/>""")
        }
        append("""</Relationships>""")
    }

    private fun buildNumberingXml(numIds: List<Int>, hasArabic: Boolean): String = buildString {
        val lvlJc = if (hasArabic) "right" else "left"
        val indTag = if (hasArabic) """<w:ind w:start="720" w:hanging="360"/>""" else """<w:ind w:left="720" w:hanging="360"/>"""
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
        append("""<w:abstractNum w:abstractNumId="1">""")
        append("""<w:multiLevelType w:val="singleLevel"/>""")
        append("""<w:lvl w:ilvl="0">""")
        append("""<w:start w:val="1"/>""")
        append("""<w:numFmt w:val="upperLetter"/>""")
        append("""<w:suff w:val="space"/>""")
        append("""<w:lvlText w:val="%1."/>""")
        append("""<w:lvlJc w:val="$lvlJc"/>""")
        append("""<w:pPr>$indTag</w:pPr>""")
        append("""<w:rPr><w:b/><w:bCs/><w:color w:val="0F172A"/><w:sz w:val="21"/><w:szCs w:val="21"/></w:rPr>""")
        append("""</w:lvl>""")
        append("""</w:abstractNum>""")
        numIds.forEach { id ->
            append("""<w:num w:numId="$id">""")
            append("""<w:abstractNumId w:val="1"/>""")
            append("""<w:lvlOverride w:ilvl="0"><w:startOverride w:val="1"/></w:lvlOverride>""")
            append("""</w:num>""")
        }
        append("""</w:numbering>""")
    }

    private fun buildFooterXml(
        quiz: QuizTemplate,
        hasArabic: Boolean,
        zone: ExamLabelZone
    ): String {
        val align = when (zone) {
            ExamLabelZone.FOOTER_LEFT -> "left"
            ExamLabelZone.FOOTER_CENTER -> "center"
            else -> if (hasArabic) "left" else "right"
        }
        val bidiTag = if (hasArabic) "<w:bidi/>" else ""
        val cleanCode = escapeXml(sanitizeXmlText(quiz.templateCode))
        val pagePrefix = if (hasArabic) "صفحة " else "Page "
        val ofWord = if (hasArabic) " من " else " / "
        val rtlPrefix = if (hasArabic) "<w:rtl/>" else ""
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:p><w:pPr>$bidiTag<w:jc w:val="$align"/><w:spacing w:before="40" w:after="0"/></w:pPr>""" +
            """<w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/><w:szCs w:val="18"/></w:rPr><w:t xml:space="preserve">$cleanCode  •  </w:t></w:r>""" +
            """<w:r><w:rPr>$rtlPrefix<w:color w:val="64748B"/><w:sz w:val="18"/><w:szCs w:val="18"/></w:rPr><w:t xml:space="preserve">$pagePrefix</w:t></w:r>""" +
            """<w:fldSimple w:instr=" PAGE "><w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>""" +
            """<w:r><w:rPr>$rtlPrefix<w:color w:val="64748B"/><w:sz w:val="18"/><w:szCs w:val="18"/></w:rPr><w:t xml:space="preserve">$ofWord</w:t></w:r>""" +
            """<w:fldSimple w:instr=" NUMPAGES "><w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t>1</w:t></w:r></w:fldSimple>""" +
            """</w:p></w:ftr>"""
    }

    private fun buildStylesXml(hasArabic: Boolean): String {
        val defaultFont = if (hasArabic) "Arial" else "Calibri"
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:docDefaults><w:rPrDefault><w:rPr>""" +
            """<w:rFonts w:ascii="$defaultFont" w:hAnsi="$defaultFont" w:cs="$defaultFont"/>""" +
            """<w:sz w:val="22"/><w:szCs w:val="22"/>""" +
            """</w:rPr></w:rPrDefault></w:docDefaults>""" +
            """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:pPr><w:widowControl/></w:pPr></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="Heading 1"/><w:basedOn w:val="Normal"/><w:pPr><w:keepNext/><w:keepLines/><w:widowControl/></w:pPr></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="QuestionPrompt"><w:name w:val="Question Prompt"/><w:basedOn w:val="Normal"/><w:pPr><w:keepNext/><w:keepLines/><w:widowControl/></w:pPr></w:style>""" +
            """<w:style w:type="paragraph" w:styleId="OptionItem"><w:name w:val="Option Item"/><w:basedOn w:val="Normal"/><w:pPr><w:widowControl/></w:pPr></w:style>""" +
            """</w:styles>"""
    }

    private fun sanitizeXmlText(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            val valid = code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (valid) sb.append(ch)
        }
        return sb.toString()
    }

    private fun escapeXml(s: String): String = buildString(s.length) {
        for (ch in s) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
            """</Relationships>"""
}
