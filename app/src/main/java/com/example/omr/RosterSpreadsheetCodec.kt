package com.example.omr

import com.example.data.model.RosterStudent
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class ParsedRosterPreview(
    val entries: List<RosterStudent>,
    val detectedClassNames: List<String>,
    val hasExplicitClassColumn: Boolean,
    val warnings: List<String> = emptyList()
)

object RosterSpreadsheetCodec {

    private val EXPORT_HEADERS = listOf(
        "Class",
        "Student ID",
        "Full Name",
        "Notes"
    )

    fun renderTemplateCsvBytes(): ByteArray {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine(EXPORT_HEADERS.joinToString(",") { ExamSpreadsheetCodec.escapeCsvCell(it) })
        for (row in sampleExportRows()) {
            sb.appendLine(row.joinToString(",") { ExamSpreadsheetCodec.escapeCsvCell(it) })
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    fun renderTemplateXlsxBytes(): ByteArray {
        val sheet1Rows = mutableListOf<List<String>>()
        sheet1Rows.add(EXPORT_HEADERS)
        sheet1Rows.addAll(sampleExportRows())

        val sheet2Rows = listOf(
            listOf("Column", "How to prepare your Classes & Students Excel file"),
            listOf("Class", "Class, section, or group name (e.g. Grade 10-A, 1AS-2). You can also organize classes on separate Excel sheet tabs."),
            listOf("Student ID", "Optional student code, matricule, or seat number (e.g. 2026-01)."),
            listOf("Full Name", "Required student full name (or use separate First Name and Last Name columns)."),
            listOf("Notes", "Optional note for the teacher."),
            listOf("Multilingual Headers", "Supports English (Class, Student ID, Full Name), Arabic (القسم، الرقم، الاسم واللقب), and French (Classe, Matricule, Nom, Prenom).")
        )

        val sharedStrings = LinkedHashMap<String, Int>()
        fun intern(value: String): Int {
            val clean = ExamSpreadsheetCodec.sanitizeXmlText(value)
            return sharedStrings.getOrPut(clean) { sharedStrings.size }
        }
        for (r in sheet1Rows) for (c in r) intern(c)
        for (r in sheet2Rows) for (c in r) intern(c)

        val workbookXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets>
                <sheet name="StudentsRoster" sheetId="1" r:id="rId1"/>
                <sheet name="Instructions" sheetId="2" r:id="rId2"/>
              </sheets>
            </workbook>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun writeEntry(name: String, xml: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(xml.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            writeEntry("[Content_Types].xml", ExamSpreadsheetCodec.CONTENT_TYPES_XML)
            writeEntry("_rels/.rels", ExamSpreadsheetCodec.ROOT_RELS_XML)
            writeEntry("xl/workbook.xml", workbookXml)
            writeEntry("xl/_rels/workbook.xml.rels", ExamSpreadsheetCodec.WORKBOOK_RELS_XML)
            writeEntry("xl/styles.xml", ExamSpreadsheetCodec.STYLES_XML)
            writeEntry("xl/sharedStrings.xml", ExamSpreadsheetCodec.buildSharedStringsXml(sharedStrings.keys))
            writeEntry(
                "xl/worksheets/sheet1.xml",
                ExamSpreadsheetCodec.buildWorksheetXml(
                    rows = sheet1Rows,
                    intern = ::intern,
                    colWidths = listOf(20.0, 18.0, 34.0, 26.0),
                    numericFirstColAfterHeader = false
                )
            )
            writeEntry(
                "xl/worksheets/sheet2.xml",
                ExamSpreadsheetCodec.buildWorksheetXml(
                    rows = sheet2Rows,
                    intern = ::intern,
                    colWidths = listOf(22.0, 74.0),
                    numericFirstColAfterHeader = false
                )
            )
        }
        return baos.toByteArray()
    }

    private fun sampleExportRows(): List<List<String>> = listOf(
        listOf("Grade 10-A", "1001", "Amina Benali", ""),
        listOf("Grade 10-A", "1002", "Youssef Mansouri", ""),
        listOf("Grade 10-B", "1003", "Nadia Khelifi", ""),
        listOf("Grade 10-B", "1004", "Omar Haddad", "")
    )

    fun parseSpreadsheetBytes(
        bytes: ByteArray,
        fallbackClassName: String = "Class A"
    ): Result<ParsedRosterPreview> {
        return runCatching {
            require(bytes.isNotEmpty()) { "Selected file is empty" }
            val isZipXlsx = bytes.size >= 4 &&
                bytes[0] == 'P'.code.toByte() &&
                bytes[1] == 'K'.code.toByte() &&
                (bytes[2] == 3.toByte() || bytes[2] == 5.toByte() || bytes[2] == 7.toByte())

            val sheets: List<Pair<String, List<List<String>>>> = if (isZipXlsx) {
                ExamSpreadsheetCodec.readXlsxSheets(bytes).filterNot { (name, _) ->
                    name.contains("instruction", ignoreCase = true) ||
                        name.contains("guide", ignoreCase = true) ||
                        name.contains("تعليمات")
                }
            } else {
                listOf("" to ExamSpreadsheetCodec.readCsvRows(bytes))
            }

            require(sheets.isNotEmpty()) { "No roster worksheet found in file" }

            val allEntries = mutableListOf<RosterStudent>()
            val warnings = mutableListOf<String>()
            var anyExplicitClass = false

            for ((sheetName, rawRows) in sheets) {
                val nonEmpty = rawRows.filter { row -> row.any { it.isNotBlank() } }
                if (nonEmpty.isEmpty()) continue

                val mapping = locateColumns(nonEmpty)
                if (mapping.classCol != null) {
                    anyExplicitClass = true
                }
                val sheetFallbackClass = sheetName.trim()
                    .takeIf { name ->
                        name.isNotBlank() &&
                            !isGenericSheetName(name)
                    }
                    ?.also { anyExplicitClass = true }
                    ?: fallbackClassName.trim().ifBlank { "Class A" }

                val startIdx = if (mapping.headerRowIndex >= 0) mapping.headerRowIndex + 1 else 0
                for (rIdx in startIdx until nonEmpty.size) {
                    val row = nonEmpty[rIdx]
                    val fullName = resolveFullName(row, mapping)
                    if (fullName.isBlank()) continue

                    val clsName = mapping.classCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
                        .ifBlank { sheetFallbackClass }
                    val code = mapping.idCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
                    val notes = mapping.notesCol?.let { row.getOrNull(it)?.trim() }.orEmpty()

                    allEntries.add(
                        RosterStudent(
                            className = clsName.take(80),
                            fullName = fullName.take(80),
                            studentCode = code.take(24),
                            notes = notes.take(120)
                        )
                    )
                }
            }

            require(allEntries.isNotEmpty()) {
                "No valid student rows found. Make sure your Excel/CSV has Student Name (and optional Class, Student ID) columns."
            }

            ParsedRosterPreview(
                entries = allEntries,
                detectedClassNames = allEntries.map { it.className }.distinct(),
                hasExplicitClassColumn = anyExplicitClass,
                warnings = warnings
            )
        }
    }

    private fun isGenericSheetName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        return lower.matches(Regex("""^(sheet|feuil|hoja|ورقة)\s*\d*$""")) ||
            lower == "studentsroster" ||
            lower == "students" ||
            lower == "roster" ||
            lower == "list"
    }

    private data class RosterColMapping(
        val headerRowIndex: Int,
        val classCol: Int?,
        val idCol: Int?,
        val fullNameCol: Int?,
        val firstNameCol: Int?,
        val lastNameCol: Int?,
        val notesCol: Int?
    )

    private fun resolveFullName(row: List<String>, m: RosterColMapping): String {
        val direct = m.fullNameCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
        if (direct.isNotEmpty()) return direct
        val first = m.firstNameCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
        val last = m.lastNameCol?.let { row.getOrNull(it)?.trim() }.orEmpty()
        return listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun locateColumns(rows: List<List<String>>): RosterColMapping {
        for (rIdx in 0 until minOf(6, rows.size)) {
            val row = rows[rIdx]
            var classCol: Int? = null
            var idCol: Int? = null
            var fullNameCol: Int? = null
            var firstNameCol: Int? = null
            var lastNameCol: Int? = null
            var notesCol: Int? = null

            row.forEachIndexed { idx, rawCell ->
                val norm = normalizeHeader(rawCell)
                if (norm.isEmpty()) return@forEachIndexed
                when {
                    classCol == null && isClassHeader(norm) -> classCol = idx
                    idCol == null && isIdHeader(norm) -> idCol = idx
                    firstNameCol == null && isFirstNameHeader(norm) -> firstNameCol = idx
                    lastNameCol == null && isLastNameHeader(norm) -> lastNameCol = idx
                    fullNameCol == null && isFullNameHeader(norm) -> fullNameCol = idx
                    notesCol == null && isNotesHeader(norm) -> notesCol = idx
                }
            }

            if (lastNameCol != null && firstNameCol == null && fullNameCol != null) {
                val fullHeaderNorm = normalizeHeader(row[fullNameCol])
                if (fullHeaderNorm in setOf("الاسم", "name")) {
                    firstNameCol = fullNameCol
                    fullNameCol = null
                }
            }

            if (fullNameCol != null || firstNameCol != null || lastNameCol != null) {
                return RosterColMapping(
                    headerRowIndex = rIdx,
                    classCol = classCol,
                    idCol = idCol,
                    fullNameCol = fullNameCol,
                    firstNameCol = firstNameCol,
                    lastNameCol = lastNameCol,
                    notesCol = notesCol
                )
            }
        }

        // Fallback without recognizable header row
        val maxCols = rows.maxOfOrNull { it.size } ?: 1
        return when {
            maxCols >= 3 -> RosterColMapping(
                headerRowIndex = -1,
                classCol = 0,
                idCol = 1,
                fullNameCol = 2,
                firstNameCol = null,
                lastNameCol = null,
                notesCol = if (maxCols >= 4) 3 else null
            )
            maxCols == 2 -> RosterColMapping(
                headerRowIndex = -1,
                classCol = null,
                idCol = 0,
                fullNameCol = 1,
                firstNameCol = null,
                lastNameCol = null,
                notesCol = null
            )
            else -> RosterColMapping(
                headerRowIndex = -1,
                classCol = null,
                idCol = null,
                fullNameCol = 0,
                firstNameCol = null,
                lastNameCol = null,
                notesCol = null
            )
        }
    }

    private fun normalizeHeader(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace('_', ' ')
            .replace('-', ' ')
            .replace(Regex("\\s+"), " ")

    private fun isClassHeader(norm: String): Boolean =
        norm in setOf(
            "class", "class name", "classroom", "section", "group", "grp", "grade",
            "classe", "groupe",
            "القسم", "الصف", "الفوج", "الشعبة", "المستوى", "اسم القسم"
        )

    private fun isIdHeader(norm: String): Boolean =
        norm in setOf(
            "id", "student id", "student code", "code", "matricule", "number", "no", "num",
            "seat", "roll", "roll no", "n°",
            "الرقم", "رقم التسجيل", "المعرف", "الرمز", "الرقم التسلسلي", "رقم الطالب"
        )

    private fun isFirstNameHeader(norm: String): Boolean =
        norm in setOf("first name", "firstname", "given name", "prenom", "prénom", "الاسم الشخصي")

    private fun isLastNameHeader(norm: String): Boolean =
        norm in setOf("last name", "lastname", "surname", "family name", "nom", "اللقب", "اسم العائلة")

    private fun isFullNameHeader(norm: String): Boolean =
        norm in setOf(
            "name", "full name", "fullname", "student", "student name",
            "nom complet", "nom et prenom", "nom et prénom", "eleve", "élève", "etudiant", "étudiant",
            "الاسم", "الاسم الكامل", "الاسم واللقب", "اسم الطالب", "الطالب", "التلميذ", "اللقب والاسم"
        ) || norm.contains("student name") || norm.contains("full name")

    private fun isNotesHeader(norm: String): Boolean =
        norm in setOf("notes", "note", "remark", "remarks", "comment", "ملاحظات", "ملاحظة")
}
