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
            val omrBmp = TemplateExporter.renderSheetPngBitmap(effectiveQuiz, widthPx = 1100)
            val bos = ByteArrayOutputStream()
            omrBmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
            omrPngBytes = bos.toByteArray()

            val dims = SheetSpec.fromQuiz(effectiveQuiz).stripDimensionsCm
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

        val docXml = buildDocumentXml(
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
            includeAnswerKeyPage = includeAnswerKeyPage
        )

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun putText(entryName: String, content: String) {
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            putText("[Content_Types].xml", buildContentTypesXml(includePng = omrPngBytes != null))
            putText("_rels/.rels", ROOT_RELS_XML)
            putText("word/styles.xml", buildStylesXml(hasArabic))
            putText("word/_rels/document.xml.rels", buildDocumentRelsXml(includeOmrImage = omrPngBytes != null))
            if (omrPngBytes != null) {
                zip.putNextEntry(ZipEntry("word/media/omr_sheet.png"))
                zip.write(omrPngBytes)
                zip.closeEntry()
            }
            putText("word/document.xml", docXml)
        }
        return baos.toByteArray()
    }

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
        includeAnswerKeyPage: Boolean
    ): String {
        val sb = StringBuilder()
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
        val rtlRunTag = if (hasArabic) "<w:rtl/>" else ""
        val displayExamTime = if (hasArabic) {
            when (examTime.trim().lowercase(Locale.US)) {
                "60 min", "60 دقيقة" -> "ساعة واحدة"
                "90 min", "90 دقيقة" -> "ساعة ونصف"
                "120 min", "120 دقيقة" -> "ساعتين"
                "180 min", "180 دقيقة" -> "3 ساعات"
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

        // Header Table (School, Title, Code, Subject, Curriculum, Duration, Student Name, ID, Score)
        val topLeft = buildList {
            if (isVisible(ExamLabelId.SCHOOL_NAME) && school.isNotBlank()) add(school)
            if (isVisible(ExamLabelId.SUBJECT) && subject.isNotBlank()) {
                add(if (hasArabic) "المادة: $subject" else "Subject: $subject")
            }
            if (curriculum.isNotBlank()) {
                add(if (hasArabic) "المنهج: $curriculum" else "Curriculum: $curriculum")
            }
        }
        val customScoreLabel = fieldCfg.customScoreLabel.trim().ifBlank {
            if (hasArabic) "الدرجة" else "Score"
        }.trimEnd(':', '：')
        val topRight = buildList {
            if (isVisible(ExamLabelId.TEMPLATE_CODE)) add(quiz.templateCode)
            if (isVisible(ExamLabelId.EXAM_TIME) && displayExamTime.isNotBlank()) {
                add(if (hasArabic) "المدة: ${arNum(displayExamTime)}" else "Time: $displayExamTime")
            }
            if (isVisible(ExamLabelId.SCORE_BOX)) {
                add(arNum("$customScoreLabel: ____ / ${quiz.maxScore()}"))
            }
        }

        if (topLeft.isNotEmpty() || topRight.isNotEmpty() || isVisible(ExamLabelId.EXAM_TITLE)) {
            sb.append(
                """<w:tbl><w:tblPr><w:tblW w:w="9638" w:type="dxa"/>""" +
                    """<w:tblBorders>""" +
                    """<w:top w:val="single" w:sz="6" w:space="0" w:color="CBD5E1"/>""" +
                    """<w:bottom w:val="single" w:sz="10" w:space="0" w:color="0D9488"/>""" +
                    """<w:left w:val="none"/><w:right w:val="none"/><w:insideH w:val="none"/><w:insideV w:val="none"/>""" +
                    """</w:tblBorders></w:tblPr>""" +
                    """<w:tblGrid><w:gridCol w:w="5400"/><w:gridCol w:w="4238"/></w:tblGrid>"""
            )
            val leftCol = if (hasArabic) topRight else topLeft
            val rightCol = if (hasArabic) topLeft else topRight
            sb.append("<w:tr>")
            sb.append("<w:tc><w:tcPr><w:tcW w:w=\"5400\" w:type=\"dxa\"/></w:tcPr>")
            if (leftCol.isEmpty()) {
                sb.append("<w:p><w:pPr>$bidiTag</w:pPr></w:p>")
            } else {
                leftCol.forEach { line ->
                    sb.append(paragraphXml(line, bold = false, sizeHalfPt = 21, colorHex = "334155", hasArabic = hasArabic, align = "left"))
                }
            }
            sb.append("</w:tc>")
            sb.append("<w:tc><w:tcPr><w:tcW w:w=\"4238\" w:type=\"dxa\"/></w:tcPr>")
            if (rightCol.isEmpty()) {
                sb.append("<w:p><w:pPr>$bidiTag</w:pPr></w:p>")
            } else {
                rightCol.forEach { line ->
                    sb.append(paragraphXml(line, bold = true, sizeHalfPt = 21, colorHex = "0F172A", hasArabic = hasArabic, align = "right"))
                }
            }
            sb.append("</w:tc></w:tr>")
            sb.append("</w:tbl>")
        }

        if (isVisible(ExamLabelId.EXAM_TITLE)) {
            val titleTxt = fieldCfg.customTitleLabel.trim().ifBlank {
                quiz.title.ifBlank { if (hasArabic) "نموذج اختبار" else "Examination Paper" }
            }
            sb.append(
                paragraphXml(
                    text = titleTxt,
                    bold = true,
                    sizeHalfPt = 32,
                    colorHex = "0F172A",
                    hasArabic = hasArabic,
                    align = "center",
                    spaceBefore = 140,
                    spaceAfter = 80
                )
            )
        }

        val customNameLabel = fieldCfg.customNameLabel.trim().ifBlank {
            if (hasArabic) "اسم الطالب" else "Student Name"
        }.trimEnd(':', '：')
        val customIdLabel = fieldCfg.customIdLabel.trim().ifBlank {
            if (hasArabic) "الرقم" else "ID"
        }.trimEnd(':', '：')
        val studentLineParts = buildList {
            if (isVisible(ExamLabelId.STUDENT_NAME)) {
                add("$customNameLabel: ___________________________")
            }
            if (isVisible(ExamLabelId.STUDENT_ID)) {
                add("$customIdLabel: ______________")
            }
        }
        if (studentLineParts.isNotEmpty()) {
            sb.append(
                paragraphXml(
                    text = studentLineParts.joinToString("     "),
                    bold = false,
                    sizeHalfPt = 22,
                    colorHex = "1E293B",
                    hasArabic = hasArabic,
                    align = if (hasArabic) "right" else "left",
                    spaceBefore = 60,
                    spaceAfter = 140
                )
            )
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
                    spaceAfter = 60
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
                spaceAfter = 100
            )
        )

        val qCountInt = qCount
        for (q in 1..qCountInt) {
            val fmt = quiz.resolveQuestionFormat(q)
            val content = quiz.questionContents[q.toString()]
            val promptBody = content?.prompt?.takeIf { it.isNotBlank() }
                ?: if (hasArabic) arNum("سؤال $q") else "Question $q"
            val qPromptLine = "${arNum(q.toString())}. $promptBody"

            sb.append(
                paragraphXml(
                    text = qPromptLine,
                    bold = true,
                    sizeHalfPt = 23,
                    colorHex = "0F172A",
                    hasArabic = hasArabic,
                    align = if (hasArabic) "right" else "left",
                    spaceBefore = 120,
                    spaceAfter = 40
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
                    val line = if (hasArabic) "( Y ) نعم      ( N ) لا" else "( Y ) Yes      ( N ) No"
                    sb.append(
                        paragraphXml(
                            text = line,
                            bold = false,
                            sizeHalfPt = 21,
                            colorHex = "334155",
                            hasArabic = hasArabic,
                            align = if (hasArabic) "right" else "left",
                            spaceBefore = 20,
                            spaceAfter = 60,
                            indentDxa = 360
                        )
                    )
                }
                else -> {
                    fmt.options.forEach { opt ->
                        val optText = content?.optionTexts?.get(opt)?.takeIf { it.isNotBlank() }
                            ?: if (hasArabic) "خيار $opt" else "Option $opt"
                        sb.append(
                            paragraphXml(
                                text = "($opt) $optText",
                                bold = false,
                                sizeHalfPt = 21,
                                colorHex = "334155",
                                hasArabic = hasArabic,
                                align = if (hasArabic) "right" else "left",
                                spaceBefore = 10,
                                spaceAfter = 25,
                                indentDxa = 360
                            )
                        )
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
                    spaceAfter = 140
                )
            )
            for (q in 1..qCountInt) {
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
                """<w:pgSz w:w="11906" w:h="16838"/>""" +
                """<w:pgMar w:top="1020" w:right="1020" w:bottom="1020" w:left="1020" w:header="450" w:footer="450" w:gutter="0"/>""" +
                (if (hasArabic) "<w:bidi/>" else "") +
                """</w:sectPr>"""
        )
        sb.append("</w:body></w:document>")
        return sb.toString()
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
        indentDxa: Int = 0
    ): String {
        val clean = escapeXml(sanitizeXmlText(text))
        val bidiTag = if (hasArabic) "<w:bidi/>" else ""
        val rtlTag = if (hasArabic) "<w:rtl/>" else ""
        val jc = when (align) {
            "center" -> "center"
            "right" -> "right"
            else -> "left"
        }
        val indentXml = if (indentDxa > 0) {
            if (hasArabic) """<w:ind w:start="$indentDxa"/>""" else """<w:ind w:left="$indentDxa"/>"""
        } else ""
        val boldXml = if (bold) "<w:b/><w:bCs/>" else ""
        return """<w:p>""" +
            """<w:pPr>$bidiTag<w:jc w:val="$jc"/><w:spacing w:before="$spaceBefore" w:after="$spaceAfter"/>$indentXml</w:pPr>""" +
            """<w:r><w:rPr>$rtlTag$boldXml<w:color w:val="$colorHex"/><w:sz w:val="$sizeHalfPt"/><w:szCs w:val="$sizeHalfPt"/></w:rPr>""" +
            """<w:t xml:space="preserve">$clean</w:t></w:r>""" +
            """</w:p>"""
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

    private fun buildContentTypesXml(includePng: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (includePng) {
            append("""<Default Extension="png" ContentType="image/png"/>""")
        }
        append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
        append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
        append("""</Types>""")
    }

    private fun buildDocumentRelsXml(includeOmrImage: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        if (includeOmrImage) {
            append("""<Relationship Id="rIdOmr" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/omr_sheet.png"/>""")
        }
        append("""</Relationships>""")
    }

    private fun buildStylesXml(hasArabic: Boolean): String {
        val defaultFont = if (hasArabic) "Arial" else "Calibri"
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
            """<w:docDefaults><w:rPrDefault><w:rPr>""" +
            """<w:rFonts w:ascii="$defaultFont" w:hAnsi="$defaultFont" w:cs="$defaultFont"/>""" +
            """<w:sz w:val="22"/><w:szCs w:val="22"/>""" +
            """</w:rPr></w:rPrDefault></w:docDefaults>""" +
            """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/></w:style>""" +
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
