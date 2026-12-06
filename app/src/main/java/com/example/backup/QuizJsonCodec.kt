package com.example.backup

import com.example.data.local.JsonMapCodec
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import org.json.JSONObject

/** Per-exam JSON shared by the full backup and the shared exam files. */
object QuizJsonCodec {
    fun encode(q: QuizTemplate, includeLocalStats: Boolean): JSONObject = JSONObject().apply {
        put("id", q.id)
        put("title", q.title)
        put("schoolName", q.schoolName)
        put("subject", q.subject)
        put("curriculum", q.curriculum)
        put("examTime", q.examTime)
        put("questionCount", q.questionCount)
        put("choicesPerQuestion", q.choicesPerQuestion)
        put("columnsCount", q.columnsCount)
        put("scoringMode", q.scoringMode)
        put("pointsPerQuestion", q.pointsPerQuestion)
        put("templateCode", q.templateCode)
        put("answerKeyJson", JsonMapCodec.encodeAnswerMap(q.answerKey))
        put("questionTypesJson", JsonMapCodec.encodeStringMap(q.questionTypes))
        put("textAnswerKeysJson", JsonMapCodec.encodeStringMap(q.textAnswerKeys))
        put("customTypeDefsJson", JsonMapCodec.encodeCustomTypeDefs(q.customTypeDefs))
        put("questionContentsJson", JsonMapCodec.encodeQuestionContents(q.questionContents))
        put("examPageCount", q.examPageCount)
        put("examColumnCount", q.examColumnCount)
        put("labelPlacementsJson", JsonMapCodec.encodeLabelPlacements(q.labelPlacements))
        put("omrWidthCm", q.omrWidthCm.toDouble())
        put("omrPlacement", q.omrPlacement)
        put("omrFieldConfig", JsonMapCodec.encodeOmrFieldConfigObj(q.effectiveOmrFieldConfig()))
        if (includeLocalStats) {
            put("studentCount", q.studentCount)
            put("createdAtMillis", q.createdAtMillis)
            put("updatedAtMillis", q.updatedAtMillis)
        }
    }

    /** Null when the id or title is blank. Missing stats and timestamps default to 0 and [now]. */
    fun decode(obj: JSONObject, now: Long): QuizTemplate? {
        val id = obj.optString("id", "").trim()
        val title = obj.optString("title", "").trim().take(100)
        if (id.isEmpty() || title.isEmpty()) return null
        val cfgObj = obj.optJSONObject("omrFieldConfig")
        val omrCfg = cfgObj?.let { JsonMapCodec.decodeOmrFieldConfigObj(it) }
        return QuizTemplate(
            id = id,
            title = title,
            schoolName = obj.optString("schoolName", "").trim().take(80),
            subject = obj.optString("subject", "").trim().take(60),
            curriculum = obj.optString("curriculum", "").trim().take(120),
            examTime = obj.optString("examTime", "").trim().take(40),
            questionCount = obj.optLong("questionCount", 20L).coerceIn(1L, 60L),
            choicesPerQuestion = obj.optLong("choicesPerQuestion", 4L).coerceIn(3L, 5L),
            columnsCount = obj.optLong("columnsCount", 2L).coerceIn(1L, 3L),
            scoringMode = ScoringMode.fromRaw(obj.optString("scoringMode")).name,
            pointsPerQuestion = obj.optDouble("pointsPerQuestion", 1.0).coerceIn(0.25, 100.0),
            templateCode = obj.optString("templateCode", "QG-1001").trim().take(24),
            answerKey = JsonMapCodec.decodeAnswerMap(obj.optString("answerKeyJson", "{}")),
            questionTypes = JsonMapCodec.decodeStringMap(obj.optString("questionTypesJson", "{}")),
            textAnswerKeys = JsonMapCodec.decodeStringMap(obj.optString("textAnswerKeysJson", "{}")),
            customTypeDefs = JsonMapCodec.decodeCustomTypeDefs(obj.optString("customTypeDefsJson", "{}")),
            questionContents = JsonMapCodec.decodeQuestionContents(obj.optString("questionContentsJson", "{}")),
            examPageCount = obj.optInt("examPageCount", 0).coerceIn(0, 12),
            examColumnCount = obj.optInt("examColumnCount", 1).coerceIn(1, 3),
            labelPlacements = JsonMapCodec.decodeLabelPlacements(obj.optString("labelPlacementsJson", "{}")),
            omrWidthCm = obj.optDouble("omrWidthCm", 8.5).toFloat().coerceIn(8.0f, 9.5f),
            omrPlacement = OmrBoxPlacement.fromRaw(obj.optString("omrPlacement")).name,
            omrFieldConfig = omrCfg,
            studentCount = obj.optLong("studentCount", 0L).coerceAtLeast(0L),
            createdAtMillis = obj.optLong("createdAtMillis", now),
            updatedAtMillis = obj.optLong("updatedAtMillis", now)
        )
    }
}
