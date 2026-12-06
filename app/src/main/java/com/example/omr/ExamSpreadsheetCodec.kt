package com.example.omr

import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamQuestionContent
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.Charset
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max

data class ImportedExamResult(
    val updatedQuiz: QuizTemplate,
    val importedCount: Int,
    val writtenPromptCount: Int,
    val textQuestionCount: Int,
    val multiAnswerCount: Int,
    val warnings: List<String> = emptyList()
)

object ExamSpreadsheetCodec {

    private val EXPORT_HEADERS = listOf(
        "Q#",
        "Type",
        "Question",
        "Option A",
        "Option B",
        "Option C",
        "Option D",
        "Option E",
        "Option F",
        "Correct Answer"
    )

    fun buildAiPromptTemplate(
        quiz: QuizTemplate,
        isArabic: Boolean = false,
        fallbackSubject: String = "",
        fallbackCurriculum: String = "",
        fallbackSchoolName: String = "",
        fallbackExamTime: String = ""
    ): String {
        val sampleCsv = String(renderTemplateCsvBytes(quiz), Charsets.UTF_8)
            .removePrefix("\uFEFF")
            .trimEnd()
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
        val resolvedSubject = quiz.subject.trim().ifBlank { fallbackSubject.trim() }
            .ifBlank { quiz.title.trim().ifBlank { if (isArabic) "المادة الدراسية المحددة" else "the target subject" } }
        val resolvedCurriculum = quiz.curriculum.trim().ifBlank { fallbackCurriculum.trim() }
        val resolvedSchool = quiz.schoolName.trim().ifBlank { fallbackSchoolName.trim() }
        val resolvedTime = quiz.examTime.trim().ifBlank { fallbackExamTime.trim() }
        val choiceLimit = quiz.choicesPerQuestion.toInt().coerceIn(3, 5)
        val validLetterRange = listOf("A", "B", "C", "D", "E").take(choiceLimit).joinToString(", ")

        val allowedTypesList = buildList {
            add("SINGLE_CHOICE")
            add("MULTI_CHOICE_3")
            add("MULTI_CHOICE")
            add("YES_NO")
            add("TEXT_ANSWER")
            quiz.customTypeDefs.values.forEach { custom ->
                add("CUSTOM:${custom.id} (${custom.name}: ${custom.sanitizedOptions().joinToString("/")})")
            }
        }
        val activeTypeBreakdown = (1..qCount)
            .groupingBy { quiz.resolveQuestionFormat(it).rawKey }
            .eachCount()
            .entries
            .joinToString(", ") { "${it.key} x${it.value}" }

        return if (isArabic) {
            val curriculumLine = if (resolvedCurriculum.isNotBlank()) {
                "- المنهج الدراسي المعتمد: $resolvedCurriculum (التزم حرفياً بمفردات هذا المنهج ومستواه التعليمي ومصطلحاته المعتمدة)"
            } else {
                "- المنهج الدراسي: اتبع المنهج التعليمي القياسي المناسب لمادة ($resolvedSubject)"
            }
            val metaLines = buildList {
                add("- عنوان الاختبار: ${quiz.title.ifBlank { resolvedSubject }} (${quiz.templateCode})")
                add("- المادة الدراسية: $resolvedSubject")
                add(curriculumLine)
                if (resolvedSchool.isNotBlank()) add("- المؤسسة / المدرسة: $resolvedSchool")
                if (resolvedTime.isNotBlank()) add("- مدة الاختبار: $resolvedTime")
                add("- عدد الأسئلة المطلوب بدقة: $qCount سؤال (من 1 إلى $qCount)")
                add("- النقاط: ${quiz.pointsPerQuestion} نقطة/سؤال • نظام التصحيح: ${quiz.scoringModeEnum().label}")
                add("- توزيع الأنواع في القالب: $activeTypeBreakdown")
            }.joinToString("\n            |")

            """
            |أنشئ أسئلة اختبار متكاملة واحترافية وفق المعطيات التالية بدقة، واملأ جدول القالب وأعده كملف Excel (.xlsx) أو CSV (.csv) بنفس أسماء الأعمدة العشرة تماماً:
            |
            |بيانات الاختبار والمنهج:
            |$metaLines
            |
            |قواعد الأعمدة:
            |- Q#: رقم السؤال بالتسلسل من 1 إلى $qCount
            |- Type: القيم المسموحة: ${allowedTypesList.joinToString(" | ")}
            |- Question: نص السؤال كاملاً وبصياغة علمية واضحة متوافقة مع المنهج
            |- Option A .. Option F: نصوص الخيارات (خيارات SINGLE_CHOICE المتاحة حالياً: $validLetterRange؛ اترك E و F فارغين للأسئلة ذات 3 أو 4 خيارات، واترك كل الخيارات فارغة لأسئلة YES_NO و TEXT_ANSWER)
            |- Correct Answer: حرف الإجابة الصحيحة (مثال B) أو أحرف مفصولة بفاصلة للاختيار المتعدد (مثال A,C)، أو Y/N لأسئلة نعم/لا، أو الإجابة النصية المقبولة لأسئلة TEXT_ANSWER.
            |
            |القالب الحالي:
            |$sampleCsv
            """.trimMargin()
        } else {
            val curriculumLine = if (resolvedCurriculum.isNotBlank()) {
                "- Educational Curriculum: $resolvedCurriculum (strictly follow this syllabus, grade level, learning objectives, and official terminology)"
            } else {
                "- Educational Curriculum: Align questions with the standard academic curriculum for $resolvedSubject"
            }
            val metaLines = buildList {
                add("- Exam Title: ${quiz.title.ifBlank { resolvedSubject }} (${quiz.templateCode})")
                add("- Subject: $resolvedSubject")
                add(curriculumLine)
                if (resolvedSchool.isNotBlank()) add("- School / Institution: $resolvedSchool")
                if (resolvedTime.isNotBlank()) add("- Exam Duration: $resolvedTime")
                add("- Exact Question Count: $qCount questions (1 to $qCount)")
                add("- Scoring: ${quiz.pointsPerQuestion} pts/question • Rule: ${quiz.scoringModeEnum().label}")
                add("- Question Types in Template: $activeTypeBreakdown")
            }.joinToString("\n            |")

            """
            |Generate complete, well-structured exam questions following the specification below, and return a filled Excel (.xlsx) or CSV (.csv) file preserving the exact 10 columns:
            |
            |Exam & Curriculum Specification:
            |$metaLines
            |
            |Column Rules:
            |- Q#: sequential question number (1 to $qCount)
            |- Type: allowed values: ${allowedTypesList.joinToString(" | ")}
            |- Question: full question prompt aligned with the subject & curriculum above
            |- Option A .. Option F: option texts (SINGLE_CHOICE uses $validLetterRange; leave Option E and F blank for 3- or 4-option questions; leave all options blank for YES_NO and TEXT_ANSWER)
            |- Correct Answer: letter (e.g. B), comma-separated letters for multi-answer (e.g. A,C), Y or N for YES_NO, or accepted text for TEXT_ANSWER.
            |
            |Current template:
            |$sampleCsv
            """.trimMargin()
        }
    }

    fun renderTemplateCsvBytes(quiz: QuizTemplate): ByteArray {
        val rows = buildExportRows(quiz)
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM for Microsoft Excel & Arabic support
        sb.appendLine(EXPORT_HEADERS.joinToString(",") { escapeCsvCell(it) })
        for (row in rows) {
            sb.appendLine(row.joinToString(",") { escapeCsvCell(it) })
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun renderTemplateXlsxBytes(quiz: QuizTemplate): ByteArray {
        val sheet1Rows = mutableListOf<List<String>>()
        sheet1Rows.add(EXPORT_HEADERS)
        sheet1Rows.addAll(buildExportRows(quiz))

        val sheet2Rows = buildInstructionRows(quiz)

        val sharedStrings = LinkedHashMap<String, Int>()
        fun intern(value: String): Int {
            val clean = sanitizeXmlText(value)
            return sharedStrings.getOrPut(clean) { sharedStrings.size }
        }

        // Pre-intern all strings across both sheets so sharedStrings.xml is complete
        for (r in sheet1Rows) for (c in r) intern(c)
        for (r in sheet2Rows) for (c in r) intern(c)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun writeEntry(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            writeEntry("[Content_Types].xml", CONTENT_TYPES_XML)
            writeEntry("_rels/.rels", ROOT_RELS_XML)
            writeEntry("xl/workbook.xml", WORKBOOK_XML)
            writeEntry("xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            writeEntry("xl/styles.xml", STYLES_XML)
            writeEntry("xl/sharedStrings.xml", buildSharedStringsXml(sharedStrings.keys))
            writeEntry(
                "xl/worksheets/sheet1.xml",
                buildWorksheetXml(
                    rows = sheet1Rows,
                    intern = ::intern,
                    colWidths = listOf(7.0, 18.0, 44.0, 24.0, 24.0, 24.0, 24.0, 18.0, 18.0, 20.0),
                    numericFirstColAfterHeader = true
                )
            )
            writeEntry(
                "xl/worksheets/sheet2.xml",
                buildWorksheetXml(
                    rows = sheet2Rows,
                    intern = ::intern,
                    colWidths = listOf(22.0, 72.0),
                    numericFirstColAfterHeader = false
                )
            )
        }
        return baos.toByteArray()
    }

    private fun buildExportRows(quiz: QuizTemplate): List<List<String>> {
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
        val rows = ArrayList<List<String>>(qCount)
        for (q in 1..qCount) {
            val key = q.toString()
            val fmt = quiz.resolveQuestionFormat(q)
            val content = quiz.questionContents[key]
            val typeStr = fmt.customType?.name ?: fmt.baseType?.name ?: QuestionType.MULTI_CHOICE.name
            val answerStr = when {
                fmt.isTextAnswer -> quiz.textAnswerKeys[key].orEmpty()
                else -> quiz.answerKey[key].orEmpty().joinToString(",")
            }
            val optLetters = listOf("A", "B", "C", "D", "E", "F")
            val optValues = optLetters.map { letter ->
                when {
                    fmt.isTextAnswer || fmt.isYesNo -> ""
                    else -> {
                        val direct = content?.optionTexts?.get(letter).orEmpty()
                        if (direct.isNotEmpty()) {
                            direct
                        } else {
                            // Map custom option index (e.g. 1st..6th label) if custom labels differ from A..F
                            val idx = letter[0] - 'A'
                            val customLabel = fmt.options.getOrNull(idx)
                            if (customLabel != null) content?.optionTexts?.get(customLabel).orEmpty() else ""
                        }
                    }
                }
            }
            rows.add(
                listOf(
                    q.toString(),
                    typeStr,
                    content?.prompt.orEmpty(),
                    optValues[0],
                    optValues[1],
                    optValues[2],
                    optValues[3],
                    optValues[4],
                    optValues[5],
                    answerStr
                )
            )
        }
        return rows
    }

    private fun buildInstructionRows(quiz: QuizTemplate): List<List<String>> {
        val rows = mutableListOf(
            listOf("Field / Column", "AI & Teacher Guide (Keep Sheet 1 'ExamQuestions' headers exact)"),
            listOf("Q#", "Question number 1 to 60. Leave sequential (1, 2, 3...)."),
            listOf(
                "Type",
                "Allowed values: SINGLE_CHOICE (1 answer), MULTI_CHOICE_3 (3 opts A-C, 1+ answers), " +
                    "MULTI_CHOICE (4 opts A-D, 1+ answers), YES_NO (Y/N), TEXT_ANSWER (written)."
            ),
            listOf("Question", "Full question text in English, Arabic, or any language."),
            listOf("Option A .. Option D", "Answer option texts for choice questions. Leave blank for YES_NO and TEXT_ANSWER."),
            listOf("Option E, Option F", "Optional extra options for 5- or 6-option questions. Leave blank otherwise."),
            listOf(
                "Correct Answer",
                "SINGLE_CHOICE: single letter e.g. B | MULTI_CHOICE / MULTI_CHOICE_3: comma-separated e.g. A,C | " +
                    "YES_NO: Y or N | TEXT_ANSWER: accepted answer text (multiple separated by |)."
            ),
            listOf("Example Row 1 (Single)", "1 | SINGLE_CHOICE | What is the powerhouse of the cell? | Nucleus | Mitochondria | Ribosome | Golgi | | | B"),
            listOf("Example Row 2 (Multi)", "2 | MULTI_CHOICE | Select prime numbers: | 2 | 4 | 5 | 9 | | | A,C"),
            listOf("Example Row 3 (Yes/No)", "3 | YES_NO | Water boils at 100C at sea level. | | | | | | | Y"),
            listOf("Example Row 4 (Text)", "4 | TEXT_ANSWER | Write the chemical symbol for gold. | | | | | | | Au")
        )
        if (quiz.customTypeDefs.isNotEmpty()) {
            val customDesc = quiz.customTypeDefs.values.joinToString("; ") {
                "${it.name} (${it.sanitizedOptions().joinToString(",")}, ${if (it.allowMultiple) "multi" else "single"})"
            }
            rows.add(listOf("Custom Types", customDesc))
        }
        return rows
    }

    fun parseSpreadsheetBytes(
        bytes: ByteArray,
        currentQuiz: QuizTemplate,
        availableCustomTypes: List<CustomQuestionType> = emptyList()
    ): Result<ImportedExamResult> {
        return runCatching {
            require(bytes.isNotEmpty()) { "Selected file is empty" }
            val isZipXlsx = bytes.size >= 4 &&
                bytes[0] == 'P'.code.toByte() &&
                bytes[1] == 'K'.code.toByte() &&
                (bytes[2] == 3.toByte() || bytes[2] == 5.toByte() || bytes[2] == 7.toByte())

            val rawRows = if (isZipXlsx) {
                readXlsxRows(bytes)
            } else {
                readCsvRows(bytes)
            }

            parseRowsIntoQuiz(rawRows, currentQuiz, availableCustomTypes)
        }
    }

    private fun parseRowsIntoQuiz(
        rawRows: List<List<String>>,
        currentQuiz: QuizTemplate,
        availableCustomTypes: List<CustomQuestionType>
    ): ImportedExamResult {
        val nonEmptyRows = rawRows.filter { row -> row.any { it.isNotBlank() } }
        require(nonEmptyRows.isNotEmpty()) { "Spreadsheet has no rows" }

        val colMap = locateHeaderColumns(nonEmptyRows)
        val headerIdx = colMap.headerRowIndex

        val dataRows = nonEmptyRows.drop(headerIdx + 1)
        require(dataRows.isNotEmpty()) { "No question rows found below header" }

        val mergedCustom = LinkedHashMap<String, CustomQuestionType>()
        currentQuiz.customTypeDefs.forEach { (k, v) -> mergedCustom[k] = v }
        availableCustomTypes.forEach { mergedCustom[it.id] = it }

        val nextTypes = linkedMapOf<String, String>()
        val nextKey = linkedMapOf<String, List<String>>()
        val nextTextKeys = linkedMapOf<String, String>()
        val nextContents = linkedMapOf<String, ExamQuestionContent>()
        val warnings = mutableListOf<String>()

        var maxObservedChoices = currentQuiz.choicesPerQuestion.toInt().coerceIn(3, 5)
        var importedCount = 0
        var writtenPromptCount = 0
        var textQuestionCount = 0
        var multiAnswerCount = 0
        var autoSeqNum = 0

        for (row in dataRows) {
            fun cell(colIndex: Int?): String =
                if (colIndex != null && colIndex in row.indices) row[colIndex].trim() else ""

            val rawQNum = cell(colMap.qNumCol)
            val parsedQNum = rawQNum.filter { it.isDigit() }.toIntOrNull()
            val promptText = cell(colMap.questionCol)
            val rawType = cell(colMap.typeCol)
            val rawAnswer = cell(colMap.answerCol)
            val optValues = colMap.optionCols.mapValues { (_, idx) -> cell(idx) }

            // Skip trailing instructional / empty rows
            val hasMeaningfulContent = promptText.isNotBlank() ||
                rawAnswer.isNotBlank() ||
                optValues.values.any { it.isNotBlank() }
            if (!hasMeaningfulContent) continue

            autoSeqNum++
            val qNum = (parsedQNum ?: autoSeqNum).coerceIn(1, 60)
            if (importedCount >= 60 && qNum > 60) continue

            val nonBlankOptLetters = optValues.filterValues { it.isNotBlank() }.keys.toList()
            val maxOptLetterIndex = nonBlankOptLetters.maxOfOrNull { it[0] - 'A' + 1 } ?: 0

            val resolvedTypeRaw = resolveImportedType(
                rawType = rawType,
                optValues = optValues,
                rawAnswer = rawAnswer,
                customTypes = mergedCustom
            )

            if (resolvedTypeRaw.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
                val cid = resolvedTypeRaw.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)
                val customDef = mergedCustom[cid]
                val opts = customDef?.sanitizedOptions() ?: listOf("A", "B", "C", "D")
                nextTypes[qNum.toString()] = resolvedTypeRaw
                val mappedAns = parseChoiceAnswerTokens(rawAnswer, opts, optValues)
                val finalAns = if (customDef?.allowMultiple == false) mappedAns.take(1) else mappedAns
                nextKey[qNum.toString()] = finalAns
                if (finalAns.size > 1) multiAnswerCount++
                val cleanOpts = buildOptionTextMap(opts, optValues)
                if (promptText.isNotBlank() || cleanOpts.isNotEmpty()) {
                    nextContents[qNum.toString()] = ExamQuestionContent(
                        prompt = promptText.take(600),
                        optionTexts = cleanOpts
                    )
                    if (promptText.isNotBlank()) writtenPromptCount++
                }
            } else {
                var qType = QuestionType.fromRaw(resolvedTypeRaw)
                // If row provides 5 options and type was SINGLE_CHOICE, expand choicesPerQuestion to 5
                if (maxOptLetterIndex >= 5 && qType != QuestionType.TEXT_ANSWER && qType != QuestionType.YES_NO) {
                    if (maxOptLetterIndex == 5) {
                        maxObservedChoices = 5
                        if (qType == QuestionType.MULTI_CHOICE) {
                            qType = QuestionType.SINGLE_CHOICE
                        }
                    } else if (maxOptLetterIndex >= 6) {
                        // Create or reuse a built-in 6-option custom type so Option F works seamlessly
                        val custom6Id = "imported_6opt"
                        val custom6 = mergedCustom.getOrPut(custom6Id) {
                            CustomQuestionType(
                                id = custom6Id,
                                name = "Multi (6)",
                                optionLabels = listOf("A", "B", "C", "D", "E", "F"),
                                allowMultiple = true
                            )
                        }
                        nextTypes[qNum.toString()] = "$CUSTOM_QUESTION_TYPE_PREFIX${custom6.id}"
                        val opts = custom6.sanitizedOptions()
                        val parsedAns = parseChoiceAnswerTokens(rawAnswer, opts, optValues)
                        nextKey[qNum.toString()] = parsedAns
                        if (parsedAns.size > 1) multiAnswerCount++
                        val cleanOpts = buildOptionTextMap(opts, optValues)
                        if (promptText.isNotBlank() || cleanOpts.isNotEmpty()) {
                            nextContents[qNum.toString()] = ExamQuestionContent(
                                prompt = promptText.take(600),
                                optionTexts = cleanOpts
                            )
                            if (promptText.isNotBlank()) writtenPromptCount++
                        }
                        importedCount++
                        continue
                    }
                }

                when (qType) {
                    QuestionType.TEXT_ANSWER -> {
                        nextTypes[qNum.toString()] = QuestionType.TEXT_ANSWER.name
                        nextKey[qNum.toString()] = emptyList()
                        if (rawAnswer.isNotBlank()) {
                            nextTextKeys[qNum.toString()] = rawAnswer.take(180)
                        }
                        if (promptText.isNotBlank()) {
                            nextContents[qNum.toString()] = ExamQuestionContent(prompt = promptText.take(600))
                            writtenPromptCount++
                        }
                        textQuestionCount++
                    }
                    QuestionType.YES_NO -> {
                        nextTypes[qNum.toString()] = QuestionType.YES_NO.name
                        val yn = parseYesNoAnswer(rawAnswer)
                        if (yn == null && rawAnswer.isNotBlank()) {
                            warnings.add("Q$qNum: unrecognized answer '$rawAnswer', left unset")
                        }
                        nextKey[qNum.toString()] = listOfNotNull(yn)
                        if (promptText.isNotBlank()) {
                            nextContents[qNum.toString()] = ExamQuestionContent(prompt = promptText.take(600))
                            writtenPromptCount++
                        }
                    }
                    QuestionType.MULTI_CHOICE_3 -> {
                        val opts3 = listOf("A", "B", "C")
                        nextTypes[qNum.toString()] = QuestionType.MULTI_CHOICE_3.name
                        val parsedAns = parseChoiceAnswerTokens(rawAnswer, opts3, optValues)
                        if (parsedAns.isEmpty() && rawAnswer.isNotBlank()) {
                            warnings.add("Q$qNum: unrecognized answer '$rawAnswer', left unset")
                        }
                        nextKey[qNum.toString()] = parsedAns
                        if (parsedAns.size > 1) multiAnswerCount++
                        val cleanOpts = buildOptionTextMap(opts3, optValues)
                        if (promptText.isNotBlank() || cleanOpts.isNotEmpty()) {
                            nextContents[qNum.toString()] = ExamQuestionContent(
                                prompt = promptText.take(600),
                                optionTexts = cleanOpts
                            )
                            if (promptText.isNotBlank()) writtenPromptCount++
                        }
                    }
                    QuestionType.MULTI_CHOICE -> {
                        val opts4 = listOf("A", "B", "C", "D")
                        nextTypes[qNum.toString()] = QuestionType.MULTI_CHOICE.name
                        val parsedAns = parseChoiceAnswerTokens(rawAnswer, opts4, optValues)
                        if (parsedAns.isEmpty() && rawAnswer.isNotBlank()) {
                            warnings.add("Q$qNum: unrecognized answer '$rawAnswer', left unset")
                        }
                        nextKey[qNum.toString()] = parsedAns
                        if (parsedAns.size > 1) multiAnswerCount++
                        val cleanOpts = buildOptionTextMap(opts4, optValues)
                        if (promptText.isNotBlank() || cleanOpts.isNotEmpty()) {
                            nextContents[qNum.toString()] = ExamQuestionContent(
                                prompt = promptText.take(600),
                                optionTexts = cleanOpts
                            )
                            if (promptText.isNotBlank()) writtenPromptCount++
                        }
                    }
                    QuestionType.SINGLE_CHOICE -> {
                        val scCount = max(maxObservedChoices, maxOptLetterIndex.coerceIn(3, 5)).coerceIn(3, 5)
                        maxObservedChoices = scCount
                        val opts = listOf("A", "B", "C", "D", "E").take(scCount)
                        val parsedAns = parseChoiceAnswerTokens(rawAnswer, opts, optValues)
                        if (parsedAns.size > 1 && scCount <= 4) {
                            // Promote to multi-choice automatically if AI gave multiple correct letters
                            val promoted = if (scCount == 3) QuestionType.MULTI_CHOICE_3 else QuestionType.MULTI_CHOICE
                            nextTypes[qNum.toString()] = promoted.name
                            nextKey[qNum.toString()] = parsedAns
                            multiAnswerCount++
                        } else {
                            nextTypes[qNum.toString()] = QuestionType.SINGLE_CHOICE.name
                            nextKey[qNum.toString()] = parsedAns.take(1)
                        }
                        if (parsedAns.isEmpty() && rawAnswer.isNotBlank()) {
                            warnings.add("Q$qNum: unrecognized answer '$rawAnswer', left unset")
                        }
                        val cleanOpts = buildOptionTextMap(opts, optValues)
                        if (promptText.isNotBlank() || cleanOpts.isNotEmpty()) {
                            nextContents[qNum.toString()] = ExamQuestionContent(
                                prompt = promptText.take(600),
                                optionTexts = cleanOpts
                            )
                            if (promptText.isNotBlank()) writtenPromptCount++
                        }
                    }
                }
            }
            importedCount++
        }

        require(importedCount > 0) { "No valid questions found in spreadsheet" }

        val finalCount = max(nextTypes.keys.mapNotNull { it.toIntOrNull() }.maxOrNull() ?: importedCount, importedCount)
            .coerceIn(1, 60)

        // Fill any gaps in 1..finalCount cleanly
        for (q in 1..finalCount) {
            val k = q.toString()
            if (!nextTypes.containsKey(k)) {
                nextTypes[k] = currentQuiz.questionTypes[k] ?: QuestionType.MULTI_CHOICE.name
                nextKey[k] = currentQuiz.answerKey[k].orEmpty()
            }
        }

        val cleanedTypes = QuizTemplate.sanitizeQuestionTypes(nextTypes, finalCount, mergedCustom)
        val cleanedCustom = QuizTemplate.sanitizeCustomTypeDefs(mergedCustom, cleanedTypes)
        val validSingleOpts = listOf("A", "B", "C", "D", "E").take(maxObservedChoices.coerceIn(3, 5))
        val cleanedKey = QuizTemplate.sanitizeAnswerKey(nextKey, finalCount, validSingleOpts, cleanedTypes, cleanedCustom)
        val cleanedText = QuizTemplate.sanitizeTextAnswerKeys(nextTextKeys, finalCount, cleanedTypes)
        val cleanedContents = QuizTemplate.sanitizeQuestionContents(nextContents, finalCount)

        val recommendedCols = when {
            finalCount <= 15 -> 1L
            finalCount <= 40 -> 2L
            else -> 3L
        }

        val updatedQuiz = currentQuiz.copy(
            questionCount = finalCount.toLong(),
            choicesPerQuestion = maxObservedChoices.toLong(),
            columnsCount = recommendedCols,
            questionTypes = cleanedTypes,
            answerKey = cleanedKey,
            textAnswerKeys = cleanedText,
            customTypeDefs = cleanedCustom,
            questionContents = cleanedContents,
            updatedAtMillis = System.currentTimeMillis()
        )

        return ImportedExamResult(
            updatedQuiz = updatedQuiz,
            importedCount = importedCount,
            writtenPromptCount = writtenPromptCount,
            textQuestionCount = textQuestionCount,
            multiAnswerCount = multiAnswerCount,
            warnings = warnings
        )
    }

    private fun buildOptionTextMap(
        letters: List<String>,
        optValues: Map<String, String>
    ): Map<String, String> {
        val map = linkedMapOf<String, String>()
        for (l in letters) {
            val txt = optValues[l].orEmpty().trim()
            if (txt.isNotEmpty()) map[l] = txt.take(200)
        }
        return map
    }

    private fun resolveImportedType(
        rawType: String,
        optValues: Map<String, String>,
        rawAnswer: String,
        customTypes: Map<String, CustomQuestionType>
    ): String {
        val norm = rawType.trim().uppercase(Locale.US).replace("-", "_").replace(" ", "_")
        if (norm.isNotEmpty()) {
            // Exact or custom type match
            if (rawType.trim().startsWith(CUSTOM_QUESTION_TYPE_PREFIX, ignoreCase = true)) {
                val cid = rawType.trim().substringAfter(":")
                if (customTypes.containsKey(cid)) return "$CUSTOM_QUESTION_TYPE_PREFIX$cid"
            }
            customTypes.values.firstOrNull {
                it.name.equals(rawType.trim(), ignoreCase = true)
            }?.let { return "$CUSTOM_QUESTION_TYPE_PREFIX${it.id}" }

            when (norm) {
                "SINGLE_CHOICE", "SINGLE", "SC", "MC", "MCQ", "MULTIPLE_CHOICE_SINGLE", "CHOICE", "اختيار", "اختيار_واحد" ->
                    return QuestionType.SINGLE_CHOICE.name
                "MULTI_CHOICE_3", "M3", "MULTI3", "MULTI_(3)", "MULTIPLE_3", "3_OPTIONS", "متعدد_3", "متعدد_(3)" ->
                    return QuestionType.MULTI_CHOICE_3.name
                "MULTI_CHOICE", "MULTI_CHOICE_4", "M4", "MULTI", "MULTI4", "MULTI_(4)", "MULTIPLE", "MULTIPLE_CHOICE", "MCQ_MULTI", "متعدد", "متعدد_4", "متعدد_(4)" ->
                    return QuestionType.MULTI_CHOICE.name
                "YES_NO", "Y/N", "YN", "YES/NO", "TRUE_FALSE", "TRUE/FALSE", "T/F", "TF", "BOOLEAN", "نعم/لا", "صح/خطأ", "نعم_لا", "صح_خطأ" ->
                    return QuestionType.YES_NO.name
                "TEXT_ANSWER", "TEXT", "TXT", "SHORT_ANSWER", "OPEN", "WRITTEN", "ESSAY", "FILL_IN_THE_BLANK", "نصي", "مقالي", "إجابة_نصية" ->
                    return QuestionType.TEXT_ANSWER.name
            }
        }

        // Smart inference when Type column is blank or unrecognized
        val hasAnyOpt = optValues.values.any { it.isNotBlank() }
        val ansTokens = splitAnswerTokens(rawAnswer)
        val ansUpper = rawAnswer.trim().uppercase(Locale.US)
        if (!hasAnyOpt && ansUpper in setOf("Y", "N", "YES", "NO", "TRUE", "FALSE", "T", "F", "نعم", "لا", "صح", "خطأ")) {
            return QuestionType.YES_NO.name
        }
        val optA = optValues["A"].orEmpty().trim().lowercase(Locale.US)
        val optB = optValues["B"].orEmpty().trim().lowercase(Locale.US)
        val optC = optValues["C"].orEmpty()
        val optD = optValues["D"].orEmpty()
        if (optA in setOf("yes", "true", "نعم", "صح") &&
            optB in setOf("no", "false", "لا", "خطأ") &&
            optC.isBlank() && optD.isBlank()
        ) {
            return QuestionType.YES_NO.name
        }
        if (!hasAnyOpt && rawAnswer.isNotBlank() && ansTokens.none { it in setOf("A", "B", "C", "D", "E", "F") }) {
            return QuestionType.TEXT_ANSWER.name
        }
        if (optC.isNotBlank() && optD.isBlank() && optValues["E"].isNullOrBlank()) {
            return QuestionType.MULTI_CHOICE_3.name
        }
        if (ansTokens.size > 1) {
            return QuestionType.MULTI_CHOICE.name
        }
        return QuestionType.SINGLE_CHOICE.name
    }

    /** "Y", "N", or null when the cell is blank or not a recognizable yes/no (left unset). */
    private fun parseYesNoAnswer(raw: String): String? {
        val norm = raw.trim().lowercase(Locale.US)
        return when (norm) {
            in setOf("n", "no", "false", "f", "0", "لا", "خطأ", "خطا", "b") -> "N"
            in setOf("y", "yes", "true", "t", "1", "نعم", "صح", "صحيح", "a") -> "Y"
            else -> null
        }
    }

    private fun splitAnswerTokens(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val arabicToLatin = mapOf(
            "أ" to "A", "ا" to "A", "آ" to "A", "إ" to "A",
            "ب" to "B",
            "ج" to "C",
            "د" to "D",
            "هـ" to "E", "ه" to "E",
            "و" to "F"
        )
        val numToLatin = mapOf("1" to "A", "2" to "B", "3" to "C", "4" to "D", "5" to "E", "6" to "F")
        return raw.split(',', '|', ';', '/', '\n')
            .flatMap { part ->
                val trimmed = part.trim()
                when {
                    trimmed.isEmpty() -> emptyList()
                    trimmed.startsWith("OPTION ", ignoreCase = true) ->
                        listOf(trimmed.substringAfter(" ").trim().uppercase(Locale.US))
                    arabicToLatin.containsKey(trimmed) -> listOf(arabicToLatin.getValue(trimmed))
                    numToLatin.containsKey(trimmed) -> listOf(numToLatin.getValue(trimmed))
                    trimmed.length in 2..6 && trimmed.all { it.uppercaseChar() in 'A'..'F' } ->
                        trimmed.uppercase(Locale.US).map { it.toString() }
                    else -> listOf(trimmed.uppercase(Locale.US))
                }
            }
            .filter { it.isNotEmpty() }
    }

    private fun parseChoiceAnswerTokens(
        rawAnswer: String,
        validOptions: List<String>,
        optValues: Map<String, String>
    ): List<String> {
        val validSet = validOptions.toSet()
        val tokens = splitAnswerTokens(rawAnswer).filter { it in validSet }.distinct().sorted()
        if (tokens.isNotEmpty()) return tokens

        // Fallback: check if the AI put the exact option text into Correct Answer (e.g., "Mitochondria")
        val trimmed = rawAnswer.trim()
        if (trimmed.isNotEmpty()) {
            for (letter in validOptions) {
                val optText = optValues[letter]?.trim().orEmpty()
                if (optText.isNotEmpty() && optText.equals(trimmed, ignoreCase = true)) {
                    return listOf(letter)
                }
            }
        }
        return emptyList()
    }

    private data class ColumnMapping(
        val headerRowIndex: Int,
        val qNumCol: Int?,
        val typeCol: Int?,
        val questionCol: Int?,
        val optionCols: Map<String, Int>,
        val answerCol: Int?
    )

    private fun locateHeaderColumns(rows: List<List<String>>): ColumnMapping {
        var bestIdx = 0
        var bestScore = -1
        var bestMapping: ColumnMapping? = null

        val limit = minOf(rows.size, 6)
        for (i in 0 until limit) {
            val row = rows[i]
            var qNumCol: Int? = null
            var typeCol: Int? = null
            var questionCol: Int? = null
            val optCols = linkedMapOf<String, Int>()
            var answerCol: Int? = null
            var score = 0

            row.forEachIndexed { colIdx, rawHdr ->
                val h = rawHdr.trim().lowercase(Locale.US)
                    .replace("_", " ")
                    .replace("-", " ")
                    .replace(Regex("\\s+"), " ")
                if (h.isEmpty()) return@forEachIndexed
                when {
                    qNumCol == null && h in setOf("q#", "q", "no", "no.", "#", "num", "number", "question #", "question number", "رقم", "رقم السؤال") -> {
                        qNumCol = colIdx
                        score += 2
                    }
                    typeCol == null && h in setOf("type", "qtype", "question type", "نوع", "نوع السؤال") -> {
                        typeCol = colIdx
                        score += 2
                    }
                    questionCol == null && h in setOf("question", "prompt", "question text", "stem", "text", "السؤال", "نص السؤال") -> {
                        questionCol = colIdx
                        score += 3
                    }
                    answerCol == null && h in setOf("correct answer", "correct", "answer", "right answer", "answer key", "key", "correct option", "الإجابة", "الإجابة الصحيحة", "الجواب") -> {
                        answerCol = colIdx
                        score += 3
                    }
                    h in setOf("option a", "opt a", "choice a", "a", "خيار أ", "أ", "ا") && !optCols.containsKey("A") -> {
                        optCols["A"] = colIdx; score += 2
                    }
                    h in setOf("option b", "opt b", "choice b", "b", "خيار ب", "ب") && !optCols.containsKey("B") -> {
                        optCols["B"] = colIdx; score += 2
                    }
                    h in setOf("option c", "opt c", "choice c", "c", "خيار ج", "ج") && !optCols.containsKey("C") -> {
                        optCols["C"] = colIdx; score += 2
                    }
                    h in setOf("option d", "opt d", "choice d", "d", "خيار د", "د") && !optCols.containsKey("D") -> {
                        optCols["D"] = colIdx; score += 2
                    }
                    h in setOf("option e", "opt e", "choice e", "e", "خيار ه", "ه", "هـ") && !optCols.containsKey("E") -> {
                        optCols["E"] = colIdx; score += 1
                    }
                    h in setOf("option f", "opt f", "choice f", "f", "خيار و", "و") && !optCols.containsKey("F") -> {
                        optCols["F"] = colIdx; score += 1
                    }
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestIdx = i
                bestMapping = ColumnMapping(
                    headerRowIndex = i,
                    qNumCol = qNumCol,
                    typeCol = typeCol,
                    questionCol = questionCol,
                    optionCols = optCols,
                    answerCol = answerCol
                )
            }
        }

        if (bestMapping != null && bestScore >= 4) {
            return bestMapping
        }

        // Positional fallback if user imported a headerless CSV/XLSX matching template order
        val firstCols = rows.firstOrNull()?.size ?: 0
        return if (firstCols >= 7) {
            ColumnMapping(
                headerRowIndex = -1,
                qNumCol = 0,
                typeCol = 1,
                questionCol = 2,
                optionCols = linkedMapOf(
                    "A" to 3,
                    "B" to 4,
                    "C" to 5,
                    "D" to 6,
                    "E" to 7,
                    "F" to 8
                ).filterValues { it < firstCols },
                answerCol = if (firstCols >= 10) 9 else firstCols - 1
            )
        } else {
            // Minimal CSV fallback: Question, A, B, C, D, Answer
            ColumnMapping(
                headerRowIndex = -1,
                qNumCol = null,
                typeCol = null,
                questionCol = 0,
                optionCols = listOf("A", "B", "C", "D")
                    .mapIndexed { idx, l -> l to (idx + 1) }
                    .filter { it.second < firstCols - 1 }
                    .toMap(),
                answerCol = (firstCols - 1).coerceAtLeast(1)
            )
        }
    }

    // -------------------------------------------------------------------------
    // CSV Reader & Writer
    // -------------------------------------------------------------------------

    internal fun escapeCsvCell(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' || it == ';' }
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    internal fun readCsvRows(bytes: ByteArray): List<List<String>> {
        val text = decodeTextBytes(bytes).removePrefix("\uFEFF")
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = detectDelimiter(firstLine)

        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow)
        }
        return rows
    }

    private fun decodeTextBytes(bytes: ByteArray): String {
        return when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16LE"))
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charset.forName("UTF-16BE"))
            else -> String(bytes, Charsets.UTF_8)
        }
    }

    private fun detectDelimiter(firstLine: String): Char {
        var commas = 0
        var semis = 0
        var tabs = 0
        var inQ = false
        for (c in firstLine) {
            when {
                c == '"' -> inQ = !inQ
                !inQ && c == ',' -> commas++
                !inQ && c == ';' -> semis++
                !inQ && c == '\t' -> tabs++
            }
        }
        return when {
            tabs > commas && tabs >= semis -> '\t'
            semis > commas -> ';'
            else -> ','
        }
    }

    // -------------------------------------------------------------------------
    // Pure-Kotlin OOXML (.xlsx) Reader
    // -------------------------------------------------------------------------

    internal fun readXlsxSheets(bytes: ByteArray): List<Pair<String, List<List<String>>>> {
        // Only the XML parts are needed; images and other media are skipped. Size limits stop
        // a small "zip bomb" upload from expanding until the app runs out of memory.
        val entries = BoundedZipReader.readEntries(bytes) { key ->
            key.endsWith(".xml") || key.endsWith(".rels")
        }

        val sharedStrings = entries["xl/sharedstrings.xml"]
            ?.let { parseSharedStringsXml(String(it, Charsets.UTF_8)) }
            ?: emptyList()

        val orderedSheets = resolveOrderedSheetPaths(entries)
        if (orderedSheets.isNotEmpty()) {
            return orderedSheets.mapNotNull { (name, path) ->
                entries[path]?.let { sheetBytes ->
                    name to parseWorksheetXml(String(sheetBytes, Charsets.UTF_8), sharedStrings)
                }
            }
        }
        val fallbackKeys = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
        require(fallbackKeys.isNotEmpty()) { "No worksheet found in Excel (.xlsx) file" }
        return fallbackKeys.mapIndexed { idx, path ->
            "Sheet${idx + 1}" to parseWorksheetXml(String(entries[path]!!, Charsets.UTF_8), sharedStrings)
        }
    }

    private fun readXlsxRows(bytes: ByteArray): List<List<String>> {
        val sheets = readXlsxSheets(bytes)
        val preferred = sheets.firstOrNull { (name, _) ->
            name.equals("ExamQuestions", ignoreCase = true) ||
                name.contains("question", ignoreCase = true)
        } ?: sheets.firstOrNull { (name, _) ->
            !name.contains("instruction", ignoreCase = true)
        } ?: sheets.firstOrNull()
        return preferred?.second ?: error("No worksheet found in Excel (.xlsx) file")
    }

    private fun resolveOrderedSheetPaths(entries: Map<String, ByteArray>): List<Pair<String, String>> {
        val workbookBytes = entries["xl/workbook.xml"] ?: return emptyList()
        val relsBytes = entries["xl/_rels/workbook.xml.rels"]

        val relMap = linkedMapOf<String, String>()
        if (relsBytes != null) {
            val parser = newPullParser(String(relsBytes, Charsets.UTF_8))
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.name.substringAfterLast(':') == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        val normalized = target.trimStart('/').let { t ->
                            if (t.startsWith("xl/", ignoreCase = true)) t else "xl/$t"
                        }.lowercase(Locale.US)
                        relMap[id] = normalized
                    }
                }
                ev = parser.next()
            }
        }

        val sheetEntries = mutableListOf<Pair<String, String>>()
        val parser = newPullParser(String(workbookBytes, Charsets.UTF_8))
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG && parser.name.substringAfterLast(':') == "sheet") {
                val name = parser.getAttributeValue(null, "name").orEmpty()
                val rid = parser.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                    ?: (0 until parser.attributeCount)
                        .firstOrNull { parser.getAttributeName(it).endsWith("id") }
                        ?.let { parser.getAttributeValue(it) }
                if (!rid.isNullOrBlank() && relMap.containsKey(rid)) {
                    val path = relMap.getValue(rid)
                    if (entries.containsKey(path)) {
                        sheetEntries.add(name to path)
                    }
                }
            }
            ev = parser.next()
        }
        return sheetEntries
    }



    private fun parseSharedStringsXml(xml: String): List<String> {
        val list = mutableListOf<String>()
        val parser = newPullParser(xml)
        var ev = parser.eventType
        var inSi = false
        val sb = StringBuilder()
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val local = parser.name.substringAfterLast(':')
                    if (local == "si") {
                        inSi = true
                        sb.setLength(0)
                    } else if (inSi && local == "t") {
                        sb.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.substringAfterLast(':') == "si") {
                        list.add(sb.toString())
                        inSi = false
                    }
                }
            }
            ev = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(xml: String, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = newPullParser(xml)
        var ev = parser.eventType

        var currentRowCells: MutableMap<Int, String>? = null
        var seqColIdx = 0
        var curColIdx = 0
        var curCellType = ""
        val curValue = StringBuilder()
        var capturingCell = false

        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val local = parser.name.substringAfterLast(':')
                    when (local) {
                        "row" -> {
                            currentRowCells = linkedMapOf()
                            seqColIdx = 0
                        }
                        "c" -> {
                            val ref = parser.getAttributeValue(null, "r")
                            curColIdx = ref?.let(::columnIndexFromCellRef) ?: seqColIdx
                            seqColIdx = curColIdx + 1
                            curCellType = parser.getAttributeValue(null, "t").orEmpty()
                            curValue.setLength(0)
                            capturingCell = true
                        }
                        "v" -> if (capturingCell) {
                            curValue.append(parser.nextText())
                        }
                        "t" -> if (capturingCell) {
                            curValue.append(parser.nextText())
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val local = parser.name.substringAfterLast(':')
                    when (local) {
                        "c" -> {
                            if (capturingCell && currentRowCells != null) {
                                val rawStr = curValue.toString()
                                val decoded = when (curCellType) {
                                    "s" -> rawStr.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                                    "b" -> if (rawStr == "1" || rawStr.equals("true", true)) "TRUE" else "FALSE"
                                    "inlineStr", "str", "e" -> rawStr
                                    else -> formatNumericCell(rawStr)
                                }
                                currentRowCells[curColIdx] = decoded
                            }
                            capturingCell = false
                        }
                        "row" -> {
                            val cells = currentRowCells
                            if (cells != null) {
                                val maxCol = cells.keys.maxOrNull() ?: -1
                                val rowList = if (maxCol >= 0) {
                                    List(maxCol + 1) { idx -> cells[idx].orEmpty() }
                                } else {
                                    emptyList()
                                }
                                rows.add(rowList)
                            }
                            currentRowCells = null
                        }
                    }
                }
            }
            ev = parser.next()
        }
        return rows
    }

    private fun columnIndexFromCellRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun formatNumericCell(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val asDouble = trimmed.toDoubleOrNull() ?: return trimmed
        val asLong = asDouble.toLong()
        return if (asDouble == asLong.toDouble()) asLong.toString() else trimmed
    }

    private fun newPullParser(xml: String): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        return factory.newPullParser().apply {
            setInput(StringReader(xml))
        }
    }

    // -------------------------------------------------------------------------
    // Pure-Kotlin OOXML (.xlsx) Writer Helpers
    // -------------------------------------------------------------------------

    internal fun buildSharedStringsXml(strings: Collection<String>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.size}" uniqueCount="${strings.size}">""")
        for (s in strings) {
            sb.append("""<si><t xml:space="preserve">${escapeXml(s)}</t></si>""")
        }
        sb.append("</sst>")
        return sb.toString()
    }

    internal fun buildWorksheetXml(
        rows: List<List<String>>,
        intern: (String) -> Int,
        colWidths: List<Double>,
        numericFirstColAfterHeader: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
        sb.append("<cols>")
        colWidths.forEachIndexed { idx, w ->
            val col1 = idx + 1
            sb.append("""<col min="$col1" max="$col1" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols>")
        sb.append("<sheetData>")
        rows.forEachIndexed { rIdx, row ->
            val rNum = rIdx + 1
            val htAttr = if (rIdx == 0) """ ht="24" customHeight="1"""" else """ ht="20" customHeight="1""""
            sb.append("""<row r="$rNum"$htAttr>""")
            row.forEachIndexed { cIdx, cellVal ->
                val ref = "${colLetters(cIdx)}$rNum"
                val styleId = if (rIdx == 0) 1 else 2
                if (numericFirstColAfterHeader && rIdx > 0 && cIdx == 0 && cellVal.toIntOrNull() != null) {
                    sb.append("""<c r="$ref" s="$styleId"><v>${cellVal.toInt()}</v></c>""")
                } else {
                    val sIdx = intern(cellVal)
                    sb.append("""<c r="$ref" t="s" s="$styleId"><v>$sIdx</v></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun colLetters(colIndex: Int): String {
        var n = colIndex + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.append(('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.reverse().toString()
    }

    internal fun sanitizeXmlText(text: String): String =
        buildString(text.length) {
            for (ch in text) {
                val code = ch.code
                val valid = code == 0x9 || code == 0xA || code == 0xD ||
                    (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
                if (valid) append(ch)
            }
        }

    private fun escapeXml(text: String): String =
        buildString(text.length + 8) {
            for (ch in text) {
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

    internal val CONTENT_TYPES_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
          <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
        </Types>
    """.trimIndent()

    internal val ROOT_RELS_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private val WORKBOOK_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets>
            <sheet name="ExamQuestions" sheetId="1" r:id="rId1"/>
            <sheet name="AI_Instructions" sheetId="2" r:id="rId2"/>
          </sheets>
        </workbook>
    """.trimIndent()

    internal val WORKBOOK_RELS_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
          <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
        </Relationships>
    """.trimIndent()

    internal val STYLES_XML = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="2">
            <font><sz val="11"/><name val="Calibri"/></font>
            <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
          </fonts>
          <fills count="3">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF0D9488"/></patternFill></fill>
          </fills>
          <borders count="2">
            <border><left/><right/><top/><bottom/><diagonal/></border>
            <border>
              <left style="thin"><color rgb="FFCBD5E1"/></left>
              <right style="thin"><color rgb="FFCBD5E1"/></right>
              <top style="thin"><color rgb="FFCBD5E1"/></top>
              <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
              <diagonal/>
            </border>
          </borders>
          <cellStyleXfs count="1">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
          </cellStyleXfs>
          <cellXfs count="3">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
            <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment vertical="center" wrapText="1"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1">
              <alignment vertical="top" wrapText="1"/>
            </xf>
          </cellXfs>
          <cellStyles count="1">
            <cellStyle name="Normal" xfId="0" builtinId="0"/>
          </cellStyles>
        </styleSheet>
    """.trimIndent()
}
