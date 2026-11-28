package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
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
    val studentCount: Int,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): QuizTemplate = QuizTemplate(
        id = id,
        title = title,
        schoolName = schoolName,
        subject = subject,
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
            return QuizEntity(
                id = resolvedId,
                title = quiz.title.trim().take(100),
                schoolName = quiz.schoolName.trim().take(80),
                subject = quiz.subject.trim().take(60),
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
                omrShowTitle = quiz.omrShowTitle,
                omrShowSubject = quiz.omrShowSubject,
                omrShowStudentInfo = quiz.omrShowStudentInfo,
                omrShowCode = quiz.omrShowCode,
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
}
