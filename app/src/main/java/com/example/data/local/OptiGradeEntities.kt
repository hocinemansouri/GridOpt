package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamHistoryEntry
import com.example.data.model.ExamHistoryEventType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.data.model.defaultExamLabelPlacements
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "custom_question_types")
data class CustomQuestionTypeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val optionLabelsJson: String,
    val allowMultiple: Boolean,
    val createdAt: Long
) {
    fun toDomain(): CustomQuestionType = CustomQuestionType(
        id = id,
        name = name,
        optionLabels = JsonMapCodec.decodeStringList(optionLabelsJson),
        allowMultiple = allowMultiple,
        createdAtMillis = createdAt
    )

    companion object {
        fun fromDomain(model: CustomQuestionType, resolvedId: String, now: Long): CustomQuestionTypeEntity {
            val cleanOpts = model.sanitizedOptions()
            return CustomQuestionTypeEntity(
                id = resolvedId,
                name = model.name.trim().take(40).ifBlank { "Custom (${cleanOpts.size})" },
                optionLabelsJson = JsonMapCodec.encodeStringList(cleanOpts),
                allowMultiple = model.allowMultiple,
                createdAt = if (model.id.isBlank()) now else model.createdAtMillis
            )
        }
    }
}

@Entity(tableName = "quizzes")
data class QuizEntity(
    @PrimaryKey val id: String,
    val title: String,
    val schoolName: String = "",
    val subject: String,
    val curriculum: String = "",
    val examTime: String = "",
    val questionCount: Int,
    val choicesPerQuestion: Int,
    val columnsCount: Int,
    val scoringMode: String,
    val pointsPerQuestion: Double,
    val templateCode: String,
    val answerKeyJson: String,
    val questionTypesJson: String = "{}",
    val textAnswerKeysJson: String = "{}",
    val customTypeDefsJson: String = "{}",
    val questionContentsJson: String = "{}",
    val examPageCount: Int = 0,
    val examColumnCount: Int = 1,
    val labelPlacementsJson: String = "{}",
    val omrWidthCm: Float = 8.5f,
    val omrPlacement: String = OmrBoxPlacement.TOP_RIGHT.name,
    val omrShowTitle: Boolean = true,
    val omrShowSubject: Boolean = true,
    val omrShowStudentInfo: Boolean = true,
    val omrShowCode: Boolean = true,
    val omrFieldsJson: String = "{}",
    val studentCount: Int,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): QuizTemplate = QuizTemplate(
        id = id,
        title = title,
        schoolName = schoolName,
        subject = subject,
        curriculum = curriculum,
        examTime = examTime,
        questionCount = questionCount.toLong(),
        choicesPerQuestion = choicesPerQuestion.toLong(),
        columnsCount = columnsCount.toLong(),
        scoringMode = scoringMode,
        pointsPerQuestion = pointsPerQuestion,
        templateCode = templateCode,
        answerKey = JsonMapCodec.decodeAnswerMap(answerKeyJson),
        questionTypes = JsonMapCodec.decodeStringMap(questionTypesJson),
        textAnswerKeys = JsonMapCodec.decodeStringMap(textAnswerKeysJson),
        customTypeDefs = JsonMapCodec.decodeCustomTypeDefs(customTypeDefsJson),
        questionContents = JsonMapCodec.decodeQuestionContents(questionContentsJson),
        examPageCount = examPageCount.coerceIn(0, 12),
        examColumnCount = examColumnCount.coerceIn(1, 3),
        labelPlacements = JsonMapCodec.decodeLabelPlacements(labelPlacementsJson),
        omrWidthCm = omrWidthCm.coerceIn(8.0f, 9.5f),
        omrPlacement = OmrBoxPlacement.fromRaw(omrPlacement).name,
        omrShowTitle = omrShowTitle,
        omrShowSubject = omrShowSubject,
        omrShowStudentInfo = omrShowStudentInfo,
        omrShowCode = omrShowCode,
        omrFieldConfig = JsonMapCodec.decodeOmrFieldConfig(
            json = omrFieldsJson,
            legacyShowTitle = omrShowTitle,
            legacyShowSubject = omrShowSubject,
            legacyShowStudentInfo = omrShowStudentInfo,
            legacyShowCode = omrShowCode
        ),
        studentCount = studentCount.toLong(),
        createdAtMillis = createdAt,
        updatedAtMillis = updatedAt
    )

    companion object {
        fun fromDomain(quiz: QuizTemplate, resolvedId: String, now: Long): QuizEntity {
            val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
            val cleanedTypes = QuizTemplate.sanitizeQuestionTypes(
                raw = quiz.questionTypes,
                questionCount = qCount,
                customTypeDefs = quiz.customTypeDefs
            )
            val cleanedDefs = QuizTemplate.sanitizeCustomTypeDefs(quiz.customTypeDefs, cleanedTypes)
            val cleanedKey = QuizTemplate.sanitizeAnswerKey(
                raw = quiz.answerKey,
                questionCount = qCount,
                validOptions = quiz.optionLetters(),
                questionTypes = cleanedTypes,
                customTypeDefs = cleanedDefs
            )
            val cleanedTextKeys = QuizTemplate.sanitizeTextAnswerKeys(
                raw = quiz.textAnswerKeys,
                questionCount = qCount,
                questionTypes = cleanedTypes
            )
            val cleanedContents = QuizTemplate.sanitizeQuestionContents(
                raw = quiz.questionContents,
                questionCount = qCount
            )
            val cleanedPlacements = QuizTemplate.sanitizeLabelPlacements(quiz.labelPlacements)
            val omrCfg = quiz.effectiveOmrFieldConfig()
            return QuizEntity(
                id = resolvedId,
                title = quiz.title.trim().take(100),
                schoolName = quiz.schoolName.trim().take(80),
                subject = quiz.subject.trim().take(60),
                curriculum = quiz.curriculum.trim().take(120),
                examTime = quiz.examTime.trim().take(40),
                questionCount = qCount,
                choicesPerQuestion = quiz.choicesPerQuestion.toInt().coerceIn(3, 5),
                columnsCount = quiz.columnsCount.toInt().coerceIn(1, 3),
                scoringMode = quiz.scoringModeEnum().name,
                pointsPerQuestion = quiz.pointsPerQuestion.coerceIn(0.25, 100.0),
                templateCode = quiz.templateCode.trim().take(24).ifBlank { "QG-1001" },
                answerKeyJson = JsonMapCodec.encodeAnswerMap(cleanedKey),
                questionTypesJson = JsonMapCodec.encodeStringMap(cleanedTypes),
                textAnswerKeysJson = JsonMapCodec.encodeStringMap(cleanedTextKeys),
                customTypeDefsJson = JsonMapCodec.encodeCustomTypeDefs(cleanedDefs),
                questionContentsJson = JsonMapCodec.encodeQuestionContents(cleanedContents),
                examPageCount = quiz.examPageCount.coerceIn(0, 12),
                examColumnCount = quiz.examColumnCount.coerceIn(1, 3),
                labelPlacementsJson = JsonMapCodec.encodeLabelPlacements(cleanedPlacements),
                omrWidthCm = quiz.omrWidthCm.coerceIn(8.0f, 9.5f),
                omrPlacement = quiz.omrPlacementEnum().name,
                omrShowTitle = omrCfg.showTitle || omrCfg.showSchoolName,
                omrShowSubject = omrCfg.showSubject || omrCfg.showExamTime || omrCfg.showQuestionSummary,
                omrShowStudentInfo = omrCfg.showStudentName || omrCfg.showStudentId || omrCfg.showScoreBox,
                omrShowCode = omrCfg.showCode,
                omrFieldsJson = JsonMapCodec.encodeOmrFieldConfig(omrCfg),
                studentCount = quiz.studentCount.toInt().coerceAtLeast(0),
                createdAt = if (quiz.id.isBlank()) now else quiz.createdAtMillis,
                updatedAt = now
            )
        }
    }
}

@Entity(
    tableName = "scan_results",
    foreignKeys = [
        ForeignKey(
            entity = QuizEntity::class,
            parentColumns = ["id"],
            childColumns = ["quizId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["quizId"])]
)
data class ScanResultEntity(
    @PrimaryKey val id: String,
    val quizId: String,
    val quizTitle: String,
    val classId: String = "",
    val className: String = "",
    val studentId: String = "",
    val studentName: String,
    val studentCode: String,
    val score: Double,
    val maxScore: Double,
    val percentage: Double,
    val correctCount: Int,
    val partialCount: Int,
    val wrongCount: Int,
    val blankCount: Int,
    val answersJson: String,
    val textAnswersJson: String = "{}",
    val questionScoresJson: String,
    val confidence: Double,
    val sheetImagePath: String = "",
    val scannedAt: Long,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): ScanResult = ScanResult(
        id = id,
        quizId = quizId,
        quizTitle = quizTitle,
        classId = classId,
        className = className,
        studentId = studentId,
        studentName = studentName,
        studentCode = studentCode,
        score = score,
        maxScore = maxScore,
        percentage = percentage,
        correctCount = correctCount.toLong(),
        partialCount = partialCount.toLong(),
        wrongCount = wrongCount.toLong(),
        blankCount = blankCount.toLong(),
        answers = JsonMapCodec.decodeAnswerMap(answersJson),
        textAnswers = JsonMapCodec.decodeStringMap(textAnswersJson),
        questionScores = JsonMapCodec.decodeDoubleMap(questionScoresJson),
        confidence = confidence,
        sheetImagePath = sheetImagePath,
        scannedAtMillis = scannedAt,
        createdAtMillis = createdAt,
        updatedAtMillis = updatedAt
    )

    companion object {
        fun fromDomain(result: ScanResult, resolvedId: String, now: Long): ScanResultEntity =
            ScanResultEntity(
                id = resolvedId,
                quizId = result.quizId,
                quizTitle = result.quizTitle.trim().take(100).ifBlank { "Untitled Quiz" },
                classId = result.classId.trim(),
                className = result.className.trim().take(80),
                studentId = result.studentId.trim(),
                studentName = result.studentName.trim().take(80).ifBlank { "Student" },
                studentCode = result.studentCode.trim().take(24),
                score = result.score.coerceIn(-500.0, 6000.0),
                maxScore = result.maxScore.coerceIn(0.25, 6000.0),
                percentage = result.percentage.coerceIn(0.0, 100.0),
                correctCount = result.correctCount.toInt().coerceIn(0, 60),
                partialCount = result.partialCount.toInt().coerceIn(0, 60),
                wrongCount = result.wrongCount.toInt().coerceIn(0, 60),
                blankCount = result.blankCount.toInt().coerceIn(0, 60),
                answersJson = JsonMapCodec.encodeAnswerMap(result.answers),
                textAnswersJson = JsonMapCodec.encodeStringMap(result.textAnswers),
                questionScoresJson = JsonMapCodec.encodeDoubleMap(result.questionScores),
                confidence = result.confidence.coerceIn(0.0, 1.0),
                sheetImagePath = result.sheetImagePath,
                scannedAt = if (result.id.isBlank()) now else result.scannedAtMillis,
                createdAt = if (result.id.isBlank()) now else result.createdAtMillis,
                updatedAt = now
            )
    }
}

@Entity(tableName = "school_classes")
data class SchoolClassEntity(
    @PrimaryKey val id: String,
    val name: String,
    val subject: String = "",
    val academicYear: String = "",
    val studentCount: Int = 0,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): SchoolClass = SchoolClass(
        id = id,
        name = name,
        subject = subject,
        academicYear = academicYear,
        studentCount = studentCount.toLong(),
        createdAtMillis = createdAt,
        updatedAtMillis = updatedAt
    )

    companion object {
        fun fromDomain(model: SchoolClass, resolvedId: String, now: Long): SchoolClassEntity =
            SchoolClassEntity(
                id = resolvedId,
                name = model.name.trim().take(80),
                subject = model.subject.trim().take(60),
                academicYear = model.academicYear.trim().take(32),
                studentCount = model.studentCount.toInt().coerceAtLeast(0),
                createdAt = if (model.id.isBlank()) now else model.createdAtMillis,
                updatedAt = now
            )
    }
}

@Entity(
    tableName = "roster_students",
    foreignKeys = [
        ForeignKey(
            entity = SchoolClassEntity::class,
            parentColumns = ["id"],
            childColumns = ["classId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["classId"])]
)
data class RosterStudentEntity(
    @PrimaryKey val id: String,
    val classId: String,
    val className: String,
    val fullName: String,
    val studentCode: String = "",
    val notes: String = "",
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): RosterStudent = RosterStudent(
        id = id,
        classId = classId,
        className = className,
        fullName = fullName,
        studentCode = studentCode,
        notes = notes,
        createdAtMillis = createdAt,
        updatedAtMillis = updatedAt
    )

    companion object {
        fun fromDomain(model: RosterStudent, resolvedId: String, now: Long): RosterStudentEntity =
            RosterStudentEntity(
                id = resolvedId,
                classId = model.classId,
                className = model.className.trim().take(80),
                fullName = model.fullName.trim().take(80),
                studentCode = model.studentCode.trim().take(24),
                notes = model.notes.trim().take(120),
                createdAt = if (model.id.isBlank()) now else model.createdAtMillis,
                updatedAt = now
            )
    }
}

@Entity(
    tableName = "exam_history",
    indices = [
        Index(value = ["quizId"]),
        Index(value = ["createdAt"])
    ]
)
data class ExamHistoryEntity(
    @PrimaryKey val id: String,
    val quizId: String,
    val quizTitle: String,
    val templateCode: String,
    val subject: String = "",
    val schoolName: String = "",
    val eventType: String,
    val className: String = "",
    val sheetsProcessed: Int = 0,
    val meanPercentage: Double? = null,
    val passRate: Double? = null,
    val details: String = "",
    val createdAt: Long
) {
    fun toDomain(): ExamHistoryEntry = ExamHistoryEntry(
        id = id,
        quizId = quizId,
        quizTitle = quizTitle,
        templateCode = templateCode,
        subject = subject,
        schoolName = schoolName,
        eventType = ExamHistoryEventType.fromRaw(eventType),
        className = className,
        sheetsProcessed = sheetsProcessed,
        meanPercentage = meanPercentage,
        passRate = passRate,
        details = details,
        createdAtMillis = createdAt
    )

    companion object {
        fun fromDomain(model: ExamHistoryEntry, resolvedId: String, now: Long): ExamHistoryEntity =
            ExamHistoryEntity(
                id = resolvedId,
                quizId = model.quizId.trim(),
                quizTitle = model.quizTitle.trim().take(100).ifBlank { "Untitled Exam" },
                templateCode = model.templateCode.trim().take(24),
                subject = model.subject.trim().take(60),
                schoolName = model.schoolName.trim().take(80),
                eventType = model.eventType.name,
                className = model.className.trim().take(80),
                sheetsProcessed = model.sheetsProcessed.coerceAtLeast(0),
                meanPercentage = model.meanPercentage?.coerceIn(0.0, 100.0),
                passRate = model.passRate?.coerceIn(0.0, 100.0),
                details = model.details.trim().take(240),
                createdAt = if (model.id.isBlank()) now else model.createdAtMillis
            )
    }
}

object JsonMapCodec {
    fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeStringList(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.getOrDefault(emptyList())
    }

    fun encodeCustomTypeDefs(map: Map<String, CustomQuestionType>): String {
        val root = JSONObject()
        for ((id, def) in map) {
            val obj = JSONObject().apply {
                put("id", id)
                put("name", def.name)
                put("options", JSONArray(def.sanitizedOptions()))
                put("allowMultiple", def.allowMultiple)
            }
            root.put(id, obj)
        }
        return root.toString()
    }

    fun decodeCustomTypeDefs(json: String): Map<String, CustomQuestionType> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(json)
            val result = linkedMapOf<String, CustomQuestionType>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val id = keys.next()
                val obj = root.optJSONObject(id) ?: continue
                val optsArr = obj.optJSONArray("options")
                val opts = if (optsArr != null) {
                    (0 until optsArr.length()).mapNotNull { optsArr.optString(it).takeIf { s -> s.isNotBlank() } }
                } else {
                    emptyList()
                }
                result[id] = CustomQuestionType(
                    id = id,
                    name = obj.optString("name", "Custom"),
                    optionLabels = opts,
                    allowMultiple = obj.optBoolean("allowMultiple", true)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodeQuestionContents(map: Map<String, ExamQuestionContent>): String {
        val root = JSONObject()
        for ((k, content) in map) {
            val optsObj = JSONObject()
            for ((optK, optV) in content.optionTexts) {
                optsObj.put(optK, optV)
            }
            val qObj = JSONObject().apply {
                put("prompt", content.prompt)
                put("options", optsObj)
            }
            root.put(k, qObj)
        }
        return root.toString()
    }

    fun decodeQuestionContents(json: String): Map<String, ExamQuestionContent> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(json)
            val result = linkedMapOf<String, ExamQuestionContent>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val prompt = obj.optString("prompt", "")
                val optsObj = obj.optJSONObject("options")
                val optsMap = linkedMapOf<String, String>()
                if (optsObj != null) {
                    val oKeys = optsObj.keys()
                    while (oKeys.hasNext()) {
                        val ok = oKeys.next()
                        val ov = optsObj.optString(ok, "")
                        if (ov.isNotEmpty()) optsMap[ok] = ov
                    }
                }
                if (prompt.isNotBlank() || optsMap.isNotEmpty()) {
                    result[key] = ExamQuestionContent(prompt = prompt, optionTexts = optsMap)
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodeLabelPlacements(map: Map<ExamLabelId, ExamLabelZone>): String {
        val root = JSONObject()
        for ((id, zone) in map) {
            root.put(id.name, zone.name)
        }
        return root.toString()
    }

    fun decodeLabelPlacements(json: String): Map<ExamLabelId, ExamLabelZone> {
        if (json.isBlank() || json.trim() == "{}") return defaultExamLabelPlacements()
        return runCatching {
            val root = JSONObject(json)
            if (root.length() == 0) return defaultExamLabelPlacements()
            val parsed = linkedMapOf<ExamLabelId, ExamLabelZone>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val rawId = keys.next()
                val labelId = ExamLabelId.fromRaw(rawId) ?: continue
                val zone = ExamLabelZone.fromRaw(root.optString(rawId)) ?: continue
                parsed[labelId] = zone
            }
            QuizTemplate.sanitizeLabelPlacements(parsed)
        }.getOrDefault(defaultExamLabelPlacements())
    }

    fun encodeAnswerMap(map: Map<String, List<String>>): String {
        val root = JSONObject()
        for ((k, v) in map) {
            val arr = JSONArray()
            v.forEach { arr.put(it) }
            root.put(k, arr)
        }
        return root.toString()
    }

    fun decodeAnswerMap(json: String): Map<String, List<String>> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(json)
            val result = linkedMapOf<String, List<String>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val arr = root.optJSONArray(key) ?: continue
                val list = (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                result[key] = list
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodeDoubleMap(map: Map<String, Double>): String {
        val root = JSONObject()
        for ((k, v) in map) {
            root.put(k, v)
        }
        return root.toString()
    }

    fun decodeDoubleMap(json: String): Map<String, Double> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(json)
            val result = linkedMapOf<String, Double>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                result[key] = root.optDouble(key, 0.0)
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodeStringMap(map: Map<String, String>): String {
        val root = JSONObject()
        for ((k, v) in map) {
            root.put(k, v)
        }
        return root.toString()
    }

    fun decodeStringMap(json: String): Map<String, String> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(json)
            val result = linkedMapOf<String, String>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val v = root.optString(key, "")
                if (v.isNotEmpty()) result[key] = v
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodeOmrFieldConfig(cfg: OmrFieldConfig): String = encodeOmrFieldConfigObj(cfg).toString()

    fun encodeOmrFieldConfigObj(cfg: OmrFieldConfig): JSONObject = JSONObject().apply {
        put("showTitle", cfg.showTitle)
        put("showSchoolName", cfg.showSchoolName)
        put("showCode", cfg.showCode)
        put("showSubject", cfg.showSubject)
        put("showExamTime", cfg.showExamTime)
        put("showQuestionSummary", cfg.showQuestionSummary)
        put("showStudentName", cfg.showStudentName)
        put("showStudentId", cfg.showStudentId)
        put("showScoreBox", cfg.showScoreBox)
        put("showCurriculum", cfg.showCurriculum)
        put("showColumnHeaders", cfg.showColumnHeaders)
        put("showQuestionNumbers", cfg.showQuestionNumbers)
        put("showBubbleLetters", cfg.showBubbleLetters)
        put("customTitleLabel", cfg.customTitleLabel.trim().take(40))
        put("customNameLabel", cfg.customNameLabel.trim().take(24))
        put("customIdLabel", cfg.customIdLabel.trim().take(24))
        put("customScoreLabel", cfg.customScoreLabel.trim().take(24))
    }

    fun decodeOmrFieldConfig(
        json: String,
        legacyShowTitle: Boolean = true,
        legacyShowSubject: Boolean = true,
        legacyShowStudentInfo: Boolean = true,
        legacyShowCode: Boolean = true
    ): OmrFieldConfig {
        val fallback = OmrFieldConfig(
            showTitle = legacyShowTitle,
            showSchoolName = legacyShowTitle,
            showCode = legacyShowCode,
            showSubject = legacyShowSubject,
            showExamTime = legacyShowSubject,
            showQuestionSummary = legacyShowSubject,
            showStudentName = legacyShowStudentInfo,
            showStudentId = legacyShowStudentInfo
        )
        if (json.isBlank() || json.trim() == "{}") return fallback
        return runCatching {
            decodeOmrFieldConfigObj(JSONObject(json), fallback)
        }.getOrDefault(fallback)
    }

    fun decodeOmrFieldConfigObj(
        obj: JSONObject,
        fallback: OmrFieldConfig = OmrFieldConfig()
    ): OmrFieldConfig {
        if (obj.length() == 0) return fallback
        return OmrFieldConfig(
            showTitle = obj.optBoolean("showTitle", fallback.showTitle),
            showSchoolName = obj.optBoolean("showSchoolName", fallback.showSchoolName),
            showCode = obj.optBoolean("showCode", fallback.showCode),
            showSubject = obj.optBoolean("showSubject", fallback.showSubject),
            showExamTime = obj.optBoolean("showExamTime", fallback.showExamTime),
            showQuestionSummary = obj.optBoolean("showQuestionSummary", fallback.showQuestionSummary),
            showStudentName = obj.optBoolean("showStudentName", fallback.showStudentName),
            showStudentId = obj.optBoolean("showStudentId", fallback.showStudentId),
            showScoreBox = obj.optBoolean("showScoreBox", false),
            showCurriculum = obj.optBoolean("showCurriculum", false),
            showColumnHeaders = obj.optBoolean("showColumnHeaders", true),
            showQuestionNumbers = obj.optBoolean("showQuestionNumbers", true),
            showBubbleLetters = obj.optBoolean("showBubbleLetters", true),
            customTitleLabel = obj.optString("customTitleLabel", "").take(40),
            customNameLabel = obj.optString("customNameLabel", "").take(24),
            customIdLabel = obj.optString("customIdLabel", "").take(24),
            customScoreLabel = obj.optString("customScoreLabel", "").take(24)
        )
    }

    fun encodeExamLayoutTemplateObj(t: com.example.data.model.ExamLayoutTemplate): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("name", t.name.trim().take(60))
        put("examPageCount", t.examPageCount.coerceIn(0, 12))
        put("examColumnCount", t.examColumnCount.coerceIn(1, 3))
        put("omrWidthCm", t.omrWidthCm.coerceIn(8.0f, 9.5f).toDouble())
        put("omrPlacement", com.example.data.model.OmrBoxPlacement.fromRaw(t.omrPlacement).name)
        val pObj = JSONObject()
        QuizTemplate.sanitizeLabelPlacements(t.labelPlacements).forEach { (id, z) -> pObj.put(id.name, z.name) }
        put("labelPlacements", pObj)
        put("omrFieldConfig", encodeOmrFieldConfigObj(t.omrFieldConfig))
        put("updatedAtMillis", t.updatedAtMillis)
    }

    fun decodeExamLayoutTemplateObj(obj: JSONObject): com.example.data.model.ExamLayoutTemplate {
        val pObj = obj.optJSONObject("labelPlacements")
        val pMap = linkedMapOf<ExamLabelId, ExamLabelZone>()
        if (pObj != null) {
            val keys = pObj.keys()
            while (keys.hasNext()) {
                val rk = keys.next()
                val lid = ExamLabelId.fromRaw(rk) ?: continue
                val z = ExamLabelZone.fromRaw(pObj.optString(rk)) ?: continue
                pMap[lid] = z
            }
        }
        val placements = if (pMap.isNotEmpty()) {
            QuizTemplate.sanitizeLabelPlacements(pMap)
        } else {
            com.example.data.model.defaultExamLabelPlacements()
        }
        val cfgObj = obj.optJSONObject("omrFieldConfig")
        val cfg = if (cfgObj != null) decodeOmrFieldConfigObj(cfgObj) else OmrFieldConfig()
        return com.example.data.model.ExamLayoutTemplate(
            id = obj.optString("id", ""),
            name = obj.optString("name", "").trim().take(60),
            examPageCount = obj.optInt("examPageCount", 0).coerceIn(0, 12),
            examColumnCount = obj.optInt("examColumnCount", 1).coerceIn(1, 3),
            omrWidthCm = obj.optDouble("omrWidthCm", 8.5).toFloat().coerceIn(8.0f, 9.5f),
            omrPlacement = com.example.data.model.OmrBoxPlacement.fromRaw(obj.optString("omrPlacement")).name,
            labelPlacements = placements,
            omrFieldConfig = cfg,
            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
        )
    }

    fun encodeExamLayoutTemplate(t: com.example.data.model.ExamLayoutTemplate): String =
        encodeExamLayoutTemplateObj(t).toString()

    fun decodeExamLayoutTemplate(json: String?): com.example.data.model.ExamLayoutTemplate? {
        if (json.isNullOrBlank() || json.trim() == "{}") return null
        return runCatching { decodeExamLayoutTemplateObj(JSONObject(json)) }.getOrNull()
    }

    fun encodeExamLayoutTemplateList(list: List<com.example.data.model.ExamLayoutTemplate>): String {
        val arr = JSONArray()
        list.forEach { arr.put(encodeExamLayoutTemplateObj(it)) }
        return arr.toString()
    }

    fun decodeExamLayoutTemplateList(json: String?): List<com.example.data.model.ExamLayoutTemplate> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { idx ->
                arr.optJSONObject(idx)?.let { decodeExamLayoutTemplateObj(it) }
            }
        }.getOrDefault(emptyList())
    }
}
