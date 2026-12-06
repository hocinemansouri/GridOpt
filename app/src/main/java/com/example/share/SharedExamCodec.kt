package com.example.share

import com.example.backup.QuizJsonCodec
import com.example.data.model.QuizTemplate
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

enum class SharedExamError { NOT_AN_EXAM, NEWER_VERSION, TOO_LARGE, TOO_MANY_EXAMS, DAMAGED }

sealed interface SharedExamResult {
    data class Success(val exams: List<QuizTemplate>) : SharedExamResult
    data class Failure(val error: SharedExamError) : SharedExamResult
}

/** The shared exam file: `{"kind":"optigrade-exam","v":1,"exams":[...]}`. Input is untrusted. */
object SharedExamCodec {
    const val KIND = "optigrade-exam"
    const val FORMAT_VERSION = 1
    const val MAX_FILE_BYTES = 1_048_576
    const val MAX_EXAMS = 26

    private val SAFE_ID = Regex("^[A-Za-z0-9-]{1,64}$")
    private val LOCAL_ONLY_KEYS = listOf("studentCount", "createdAtMillis", "updatedAtMillis")

    /** The header is written first, by hand, so a truncated file still carries [KIND] up front. */
    fun encodeFile(exams: List<QuizTemplate>): String {
        val arr = JSONArray().apply {
            exams.forEach { put(QuizJsonCodec.encode(it, includeLocalStats = false)) }
        }
        return "{\"kind\":\"$KIND\",\"v\":$FORMAT_VERSION,\"exams\":$arr}"
    }

    fun decodeFile(
        bytes: ByteArray,
        newId: () -> String = { UUID.randomUUID().toString() }
    ): SharedExamResult {
        if (bytes.size > MAX_FILE_BYTES) return fail(SharedExamError.TOO_LARGE)
        val text = String(bytes, Charsets.UTF_8)
        // Unparseable input is a non-exam, unless it carries our marker: then it is a damaged exam file.
        val unreadable = if (text.contains(KIND)) SharedExamError.DAMAGED else SharedExamError.NOT_AN_EXAM
        val root = try {
            JSONObject(text)
        } catch (_: JSONException) {
            return fail(unreadable)
        } catch (_: StackOverflowError) {
            // org.json parses recursively; hostile nesting must not escape as an Error.
            return fail(unreadable)
        }
        val kind = if (root.has("kind") && !root.isNull("kind")) root.optString("kind") else ""
        if (kind != KIND) return fail(SharedExamError.NOT_AN_EXAM)
        val version = if (root.has("v") && !root.isNull("v")) root.optInt("v", 0) else 0
        if (version > FORMAT_VERSION) return fail(SharedExamError.NEWER_VERSION)
        if (version < 1) return fail(SharedExamError.DAMAGED)
        val arr = root.optJSONArray("exams") ?: return fail(SharedExamError.DAMAGED)
        if (arr.length() == 0) return fail(SharedExamError.DAMAGED)
        if (arr.length() > MAX_EXAMS) return fail(SharedExamError.TOO_MANY_EXAMS)

        val now = System.currentTimeMillis()
        val exams = ArrayList<QuizTemplate>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: return fail(SharedExamError.DAMAGED)
            LOCAL_ONLY_KEYS.forEach { obj.remove(it) }
            val hasId = obj.has("id") && !obj.isNull("id") && obj.optString("id").isNotBlank()
            if (!hasId) obj.put("id", newId())
            val decoded = try {
                QuizJsonCodec.decode(obj, now)
            } catch (_: RuntimeException) {
                null
            } catch (_: StackOverflowError) {
                null
            } ?: return fail(SharedExamError.DAMAGED)
            exams.add(sanitizeIncoming(decoded, newId) ?: return fail(SharedExamError.DAMAGED))
        }
        return SharedExamResult.Success(exams)
    }

    /**
     * The clean-up every incoming exam gets, from a file or a QR code. Null when the title is blank
     * or a number isn't finite: `coerceIn` lets NaN through, and SQLite would store it as NULL in a
     * NOT NULL column, so the save would fail after earlier exams in the file were already saved.
     */
    fun sanitizeIncoming(quiz: QuizTemplate, newId: () -> String): QuizTemplate? {
        val title = quiz.title.trim().take(100)
        if (title.isEmpty()) return null
        if (!quiz.pointsPerQuestion.isFinite() || !quiz.omrWidthCm.isFinite()) return null
        val qCount = quiz.questionCount.toInt().coerceIn(1, 60)
        val types = QuizTemplate.sanitizeQuestionTypes(quiz.questionTypes, qCount, quiz.customTypeDefs)
        val defs = QuizTemplate.sanitizeCustomTypeDefs(quiz.customTypeDefs, types)
        return quiz.copy(
            id = if (SAFE_ID.matches(quiz.id)) quiz.id else newId(),
            title = title,
            questionTypes = types,
            customTypeDefs = defs,
            answerKey = QuizTemplate.sanitizeAnswerKey(quiz.answerKey, qCount, quiz.optionLetters(), types, defs),
            textAnswerKeys = QuizTemplate.sanitizeTextAnswerKeys(quiz.textAnswerKeys, qCount, types),
            questionContents = QuizTemplate.sanitizeQuestionContents(quiz.questionContents, qCount),
            labelPlacements = QuizTemplate.sanitizeLabelPlacements(quiz.labelPlacements),
            studentCount = 0L
        )
    }

    /** `<title>.optigrade`, with characters Windows and Android file systems reject removed. */
    fun fileNameFor(quiz: QuizTemplate): String {
        val base = cleanName(quiz.title).ifEmpty { "exam_" + cleanName(quiz.templateCode).ifEmpty { "exam" } }
        return base.take(80) + ".optigrade"
    }

    private fun cleanName(raw: String): String = raw
        .map { if (it in "/\\:*?\"<>|" || it.isISOControl() || it.isWhitespace()) ' ' else it }
        .joinToString("")
        .trim()
        .replace(Regex(" +"), "_")
        .trim('.', '_')

    private fun fail(error: SharedExamError) = SharedExamResult.Failure(error)
}
