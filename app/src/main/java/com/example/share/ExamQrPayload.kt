package com.example.share

import com.example.data.local.JsonMapCodec
import com.example.data.model.CustomQuestionType
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * One exam as QR text: `OG1:` + Base45(raw Deflate(compact JSON)). Carries only what the answer
 * sheet and grading need. Decoding takes untrusted input from a camera.
 */
object ExamQrPayload {
    const val PREFIX = "OG1:"
    const val MAX_CHARS = 970
    const val MAX_INFLATED_BYTES = 262_144
    private const val VERSION = 1
    private const val MAX_QUESTIONS = 60

    /** Null when the text would not fit in [MAX_CHARS]. */
    fun encode(quiz: QuizTemplate): String? {
        val qCount = quiz.questionCount.toInt().coerceIn(1, MAX_QUESTIONS)
        val types = QuizTemplate.sanitizeQuestionTypes(quiz.questionTypes, qCount, quiz.customTypeDefs)
        val defs = QuizTemplate.sanitizeCustomTypeDefs(quiz.customTypeDefs, types)
        val key = QuizTemplate.sanitizeAnswerKey(quiz.answerKey, qCount, quiz.optionLetters(), types, defs)
        val texts = QuizTemplate.sanitizeTextAnswerKeys(quiz.textAnswerKeys, qCount, types)

        val o = JSONObject()
        o.put("v", VERSION)
        o.put("i", quiz.id)
        putIfNotEmpty(o, "t", quiz.title)
        putIfNotEmpty(o, "s", quiz.subject)
        putIfNotEmpty(o, "sn", quiz.schoolName)
        putIfNotEmpty(o, "et", quiz.examTime)
        putIfNotEmpty(o, "c", quiz.templateCode)
        o.put("n", qCount)
        o.put("ch", quiz.choicesPerQuestion)
        o.put("co", quiz.columnsCount)
        o.put("m", quiz.scoringMode)
        if (quiz.pointsPerQuestion != 1.0) o.put("p", quiz.pointsPerQuestion)
        if (quiz.omrWidthCm != 8.5f) o.put("w", quiz.omrWidthCm.toString().toDouble())
        o.put("k", JSONArray().apply {
            for (q in 1..qCount) put(JSONArray(key[q.toString()].orEmpty()))
        })
        val defaultType = QuestionType.fromRaw(null).name
        val typeList = (1..qCount).map { types[it.toString()] ?: defaultType }
        if (typeList.any { it != defaultType }) o.put("ty", JSONArray(typeList))
        if (texts.isNotEmpty()) o.put("tx", JSONObject(texts as Map<*, *>))
        if (defs.isNotEmpty()) {
            o.put("cd", JSONObject().apply {
                for ((id, d) in defs) {
                    put(id, JSONObject().apply {
                        put("n", d.name)
                        put("o", JSONArray(d.sanitizedOptions()))
                        put("mu", d.allowMultiple)
                    })
                }
            })
        }
        val changed = changedFieldConfig(quiz.effectiveOmrFieldConfig())
        if (changed.length() > 0) o.put("f", changed)

        val deflated = deflate(o.toString().toByteArray(Charsets.UTF_8))
        val text = PREFIX + Base45.encode(deflated)
        return text.takeIf { it.length <= MAX_CHARS }
    }

    fun isExamCode(text: String): Boolean = text.startsWith(PREFIX)

    fun decode(text: String, newId: () -> String = { UUID.randomUUID().toString() }): SharedExamResult {
        if (!isExamCode(text)) return fail(SharedExamError.NOT_AN_EXAM)
        val packed = Base45.decode(text.substring(PREFIX.length)) ?: return fail(SharedExamError.DAMAGED)
        val json = inflate(packed) ?: return fail(SharedExamError.DAMAGED)
        val root = try {
            JSONObject(String(json, Charsets.UTF_8))
        } catch (_: JSONException) {
            return fail(SharedExamError.DAMAGED)
        } catch (_: StackOverflowError) {
            // org.json parses recursively; hostile nesting must not escape as an Error.
            return fail(SharedExamError.DAMAGED)
        }
        val version = (root.opt("v") as? Number)?.toInt() ?: return fail(SharedExamError.DAMAGED)
        if (version > VERSION) return fail(SharedExamError.NEWER_VERSION)
        if (version < 1) return fail(SharedExamError.DAMAGED)
        val quiz = try {
            build(root)
        } catch (_: RuntimeException) {
            null
        } catch (_: StackOverflowError) {
            null
        } ?: return fail(SharedExamError.DAMAGED)
        val clean = SharedExamCodec.sanitizeIncoming(quiz, newId) ?: return fail(SharedExamError.DAMAGED)
        return SharedExamResult.Success(listOf(clean))
    }

    private fun build(o: JSONObject): QuizTemplate {
        val qCount = (num(o, "n") ?: 20L).coerceIn(1L, MAX_QUESTIONS.toLong())
        val n = qCount.toInt()

        val answers = linkedMapOf<String, List<String>>()
        o.optJSONArray("k")?.let { arr ->
            for (i in 0 until minOf(arr.length(), n)) {
                val inner = arr.optJSONArray(i) ?: continue
                answers[(i + 1).toString()] = strings(inner, 8)
            }
        }
        val types = linkedMapOf<String, String>()
        o.optJSONArray("ty")?.let { arr ->
            for (i in 0 until minOf(arr.length(), n)) {
                (arr.opt(i) as? String)?.let { types[(i + 1).toString()] = it.take(60) }
            }
        }
        val texts = linkedMapOf<String, String>()
        o.optJSONObject("tx")?.let { obj ->
            for (k in obj.keys()) (obj.opt(k) as? String)?.let { texts[k] = it }
        }
        val defs = linkedMapOf<String, CustomQuestionType>()
        o.optJSONObject("cd")?.let { obj ->
            for (id in obj.keys()) {
                val d = obj.optJSONObject(id) ?: continue
                defs[id] = CustomQuestionType(
                    id = id,
                    name = str(d, "n"),
                    optionLabels = d.optJSONArray("o")?.let { strings(it, 10) } ?: emptyList(),
                    allowMultiple = d.opt("mu") as? Boolean ?: true
                )
            }
        }
        return QuizTemplate(
            id = str(o, "i").trim(),
            title = str(o, "t").trim().take(100),
            schoolName = str(o, "sn").trim().take(80),
            subject = str(o, "s").trim().take(60),
            examTime = str(o, "et").trim().take(40),
            questionCount = qCount,
            choicesPerQuestion = (num(o, "ch") ?: 4L).coerceIn(3L, 5L),
            columnsCount = (num(o, "co") ?: 2L).coerceIn(1L, 3L),
            scoringMode = ScoringMode.fromRaw(o.opt("m") as? String).name,
            pointsPerQuestion = ((o.opt("p") as? Number)?.toDouble() ?: 1.0).coerceIn(0.25, 100.0),
            templateCode = str(o, "c", "").trim().take(24),
            answerKey = answers,
            questionTypes = types,
            textAnswerKeys = texts,
            customTypeDefs = defs,
            omrWidthCm = ((o.opt("w") as? Number)?.toDouble() ?: 8.5).toFloat().coerceIn(8.0f, 9.5f),
            omrFieldConfig = o.optJSONObject("f")?.let { fieldConfig(it) } ?: OmrFieldConfig()
        )
    }

    /** Only the fields that differ from [OmrFieldConfig]'s defaults, under encodeOmrFieldConfigObj's names. */
    private fun changedFieldConfig(cfg: OmrFieldConfig): JSONObject {
        val all = JsonMapCodec.encodeOmrFieldConfigObj(cfg)
        val base = JsonMapCodec.encodeOmrFieldConfigObj(OmrFieldConfig())
        val out = JSONObject()
        for (k in all.keys()) if (all.get(k) != base.get(k)) out.put(k, all.get(k))
        return out
    }

    /** Starts from the defaults and applies only known keys of the right type. */
    private fun fieldConfig(patch: JSONObject): OmrFieldConfig {
        val merged = JsonMapCodec.encodeOmrFieldConfigObj(OmrFieldConfig())
        for (k in merged.keys().asSequence().toList()) {
            val v = patch.opt(k) ?: continue
            val current = merged.get(k)
            if ((current is Boolean && v is Boolean) || (current is String && v is String)) merged.put(k, v)
        }
        return JsonMapCodec.decodeOmrFieldConfigObj(merged)
    }

    private fun putIfNotEmpty(o: JSONObject, key: String, value: String) {
        if (value.isNotEmpty()) o.put(key, value)
    }

    private fun str(o: JSONObject, key: String, default: String = ""): String = o.opt(key) as? String ?: default

    private fun num(o: JSONObject, key: String): Long? = (o.opt(key) as? Number)?.toLong()

    private fun strings(arr: JSONArray, max: Int): List<String> =
        (0 until minOf(arr.length(), max)).mapNotNull { arr.opt(it) as? String }

    private fun deflate(bytes: ByteArray): ByteArray {
        val d = Deflater(9, true)
        try {
            d.setInput(bytes)
            d.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!d.finished()) out.write(buf, 0, d.deflate(buf))
            return out.toByteArray()
        } finally {
            d.end()
        }
    }

    /** Null when the data is bad or inflates past [MAX_INFLATED_BYTES]. */
    private fun inflate(bytes: ByteArray): ByteArray? {
        val inf = Inflater(true)
        try {
            inf.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (!inf.finished()) {
                val n = inf.inflate(buf)
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) return null
                out.write(buf, 0, n)
                if (out.size() > MAX_INFLATED_BYTES) return null
            }
            return out.toByteArray()
        } catch (_: DataFormatException) {
            return null
        } finally {
            inf.end()
        }
    }

    private fun fail(error: SharedExamError) = SharedExamResult.Failure(error)
}
