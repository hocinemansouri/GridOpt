package com.example.backup

import androidx.compose.runtime.Immutable
import com.example.data.local.JsonMapCodec
import com.example.data.model.AppThemeMode
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamHistoryEntry
import com.example.data.model.ExamHistoryEventType
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.data.model.ScoringMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

@Immutable
data class OptiGradeBackupPreferencesSnapshot(
    val isArabic: Boolean = false,
    val arabicNumeralStyle: String = ArabicNumeralStyle.WESTERN.name,
    val themeMode: String = AppThemeMode.LIGHT.name,
    val defaultScoringMode: String = ScoringMode.PARTIAL_CREDIT.name,
    val defaultPointsPerQuestion: Double = 1.0,
    val defaultSchoolName: String = "",
    val defaultSubject: String = "",
    val defaultCurriculum: String = "",
    val defaultExamTime: String = "",
    val examTimePresets: List<String> = emptyList(),
    val defaultExamLayout: ExamLayoutTemplate? = null,
    val savedLayoutTemplates: List<ExamLayoutTemplate> = emptyList()
)

@Immutable
data class OptiGradeBackupSnapshot(
    val schemaVersion: Int = OptiGradeBackupCodec.SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val appVersion: String = "1.0",
    val customTypes: List<CustomQuestionType> = emptyList(),
    val quizzes: List<QuizTemplate> = emptyList(),
    val schoolClasses: List<SchoolClass> = emptyList(),
    val rosterStudents: List<RosterStudent> = emptyList(),
    val scanResults: List<ScanResult> = emptyList(),
    val examHistory: List<ExamHistoryEntry> = emptyList(),
    val preferences: OptiGradeBackupPreferencesSnapshot? = null
)

@Immutable
data class BackupRestoreCounts(
    val quizzesCount: Int,
    val resultsCount: Int,
    val classesCount: Int,
    val studentsCount: Int,
    val customTypesCount: Int,
    val historyCount: Int
)

@Immutable
data class DriveBackupFileMeta(
    val fileId: String,
    val name: String,
    val modifiedTimeIso: String = "",
    val sizeBytes: Long = 0L
)

@Immutable
data class DriveBackupState(
    val isConnected: Boolean = false,
    val connectedEmail: String = "",
    val lastBackupAtMillis: Long = 0L,
    val lastBackupSummary: String = "",
    val autoBackupEnabled: Boolean = false,
    val isSyncing: Boolean = false,
    val statusNote: String = ""
)

object OptiGradeBackupCodec {
    const val SCHEMA_VERSION = 1
    const val MAX_BACKUP_BYTES = 25 * 1024 * 1024

    fun encodeSnapshot(snapshot: OptiGradeBackupSnapshot): String {
        val root = JSONObject().apply {
            put("app", "OptiGrade")
            put("schemaVersion", snapshot.schemaVersion)
            put("exportedAtMillis", snapshot.exportedAtMillis)
            put("appVersion", snapshot.appVersion)

            put("customTypes", JSONArray().apply {
                snapshot.customTypes.forEach { ct ->
                    put(JSONObject().apply {
                        put("id", ct.id)
                        put("name", ct.name)
                        put("optionLabels", JSONArray(ct.sanitizedOptions()))
                        put("allowMultiple", ct.allowMultiple)
                        put("createdAtMillis", ct.createdAtMillis)
                    })
                }
            })

            put("schoolClasses", JSONArray().apply {
                snapshot.schoolClasses.forEach { cls ->
                    put(JSONObject().apply {
                        put("id", cls.id)
                        put("name", cls.name)
                        put("subject", cls.subject)
                        put("academicYear", cls.academicYear)
                        put("studentCount", cls.studentCount)
                        put("createdAtMillis", cls.createdAtMillis)
                        put("updatedAtMillis", cls.updatedAtMillis)
                    })
                }
            })

            put("rosterStudents", JSONArray().apply {
                snapshot.rosterStudents.forEach { st ->
                    put(JSONObject().apply {
                        put("id", st.id)
                        put("classId", st.classId)
                        put("className", st.className)
                        put("fullName", st.fullName)
                        put("studentCode", st.studentCode)
                        put("notes", st.notes)
                        put("createdAtMillis", st.createdAtMillis)
                        put("updatedAtMillis", st.updatedAtMillis)
                    })
                }
            })

            put("quizzes", JSONArray().apply {
                snapshot.quizzes.forEach { q ->
                    put(QuizJsonCodec.encode(q, includeLocalStats = true))
                }
            })

            put("scanResults", JSONArray().apply {
                snapshot.scanResults.forEach { r ->
                    put(JSONObject().apply {
                        put("id", r.id)
                        put("quizId", r.quizId)
                        put("quizTitle", r.quizTitle)
                        put("classId", r.classId)
                        put("className", r.className)
                        put("studentId", r.studentId)
                        put("studentName", r.studentName)
                        put("studentCode", r.studentCode)
                        put("score", r.score)
                        put("maxScore", r.maxScore)
                        put("percentage", r.percentage)
                        put("correctCount", r.correctCount)
                        put("partialCount", r.partialCount)
                        put("wrongCount", r.wrongCount)
                        put("blankCount", r.blankCount)
                        put("answersJson", JsonMapCodec.encodeAnswerMap(r.answers))
                        put("textAnswersJson", JsonMapCodec.encodeStringMap(r.textAnswers))
                        put("questionScoresJson", JsonMapCodec.encodeDoubleMap(r.questionScores))
                        put("confidence", r.confidence)
                        put("scannedAtMillis", r.scannedAtMillis)
                        put("createdAtMillis", r.createdAtMillis)
                        put("updatedAtMillis", r.updatedAtMillis)
                    })
                }
            })

            put("examHistory", JSONArray().apply {
                snapshot.examHistory.forEach { h ->
                    put(JSONObject().apply {
                        put("id", h.id)
                        put("quizId", h.quizId)
                        put("quizTitle", h.quizTitle)
                        put("templateCode", h.templateCode)
                        put("subject", h.subject)
                        put("schoolName", h.schoolName)
                        put("eventType", h.eventType.name)
                        put("className", h.className)
                        put("sheetsProcessed", h.sheetsProcessed)
                        if (h.meanPercentage != null) put("meanPercentage", h.meanPercentage)
                        if (h.passRate != null) put("passRate", h.passRate)
                        put("details", h.details)
                        put("createdAtMillis", h.createdAtMillis)
                    })
                }
            })

            snapshot.preferences?.let { prefs ->
                put("preferences", JSONObject().apply {
                    put("isArabic", prefs.isArabic)
                    put("arabicNumeralStyle", prefs.arabicNumeralStyle)
                    put("themeMode", prefs.themeMode)
                    put("defaultScoringMode", prefs.defaultScoringMode)
                    put("defaultPointsPerQuestion", prefs.defaultPointsPerQuestion)
                    put("defaultSchoolName", prefs.defaultSchoolName)
                    put("defaultSubject", prefs.defaultSubject)
                    put("defaultCurriculum", prefs.defaultCurriculum)
                    put("defaultExamTime", prefs.defaultExamTime)
                    put("examTimePresets", JSONArray(prefs.examTimePresets))
                    prefs.defaultExamLayout?.let { put("defaultExamLayout", JsonMapCodec.encodeExamLayoutTemplateObj(it)) }
                    put("savedLayoutTemplates", JSONArray().apply {
                        prefs.savedLayoutTemplates.forEach { put(JsonMapCodec.encodeExamLayoutTemplateObj(it)) }
                    })
                })
            }
        }
        return root.toString()
    }

    fun decodeSnapshot(rawJson: String): Result<OptiGradeBackupSnapshot> = runCatching {
        require(rawJson.isNotBlank()) { "Backup file is empty." }
        require(rawJson.toByteArray(StandardCharsets.UTF_8).size <= MAX_BACKUP_BYTES) {
            "Backup file exceeds maximum supported size."
        }
        val root = JSONObject(rawJson)
        val appMarker = root.optString("app", "")
        require(appMarker.isBlank() || appMarker == "OptiGrade") {
            "Unsupported backup file format."
        }
        val schemaVersion = root.optInt("schemaVersion", 0)
        require(schemaVersion in 1..SCHEMA_VERSION) { "Unsupported or unrecognized OptiGrade backup version." }

        val now = System.currentTimeMillis()
        val exportedAt = root.optLong("exportedAtMillis", now)
        val appVersion = root.optString("appVersion", "1.0").take(32)

        val customTypesArr = root.optJSONArray("customTypes") ?: JSONArray()
        val customTypes = (0 until customTypesArr.length()).mapNotNull { idx ->
            val obj = customTypesArr.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) return@mapNotNull null
            val optsArr = obj.optJSONArray("optionLabels") ?: JSONArray()
            val opts = (0 until optsArr.length()).mapNotNull { oIdx ->
                optsArr.optString(oIdx).trim().takeIf { it.isNotEmpty() }
            }
            CustomQuestionType(
                id = id,
                name = obj.optString("name", "Custom").trim().take(40),
                optionLabels = opts,
                allowMultiple = obj.optBoolean("allowMultiple", true),
                createdAtMillis = obj.optLong("createdAtMillis", now)
            )
        }

        val classesArr = root.optJSONArray("schoolClasses") ?: JSONArray()
        val classes = (0 until classesArr.length()).mapNotNull { idx ->
            val obj = classesArr.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim().take(80)
            if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
            SchoolClass(
                id = id,
                name = name,
                subject = obj.optString("subject", "").trim().take(60),
                academicYear = obj.optString("academicYear", "").trim().take(32),
                studentCount = obj.optLong("studentCount", 0L).coerceAtLeast(0L),
                createdAtMillis = obj.optLong("createdAtMillis", now),
                updatedAtMillis = obj.optLong("updatedAtMillis", now)
            )
        }
        val validClassIds = classes.map { it.id }.toSet()

        val studentsArr = root.optJSONArray("rosterStudents") ?: JSONArray()
        val students = (0 until studentsArr.length()).mapNotNull { idx ->
            val obj = studentsArr.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id", "").trim()
            val classId = obj.optString("classId", "").trim()
            val fullName = obj.optString("fullName", "").trim().take(80)
            if (id.isEmpty() || classId !in validClassIds || fullName.isEmpty()) return@mapNotNull null
            RosterStudent(
                id = id,
                classId = classId,
                className = obj.optString("className", "").trim().take(80),
                fullName = fullName,
                studentCode = obj.optString("studentCode", "").trim().take(24),
                notes = obj.optString("notes", "").trim().take(120),
                createdAtMillis = obj.optLong("createdAtMillis", now),
                updatedAtMillis = obj.optLong("updatedAtMillis", now)
            )
        }

        val quizzesArr = root.optJSONArray("quizzes") ?: JSONArray()
        val quizzes = (0 until quizzesArr.length()).mapNotNull { idx ->
            val obj = quizzesArr.optJSONObject(idx) ?: return@mapNotNull null
            QuizJsonCodec.decode(obj, now)
        }
        val validQuizIds = quizzes.map { it.id }.toSet()

        val resultsArr = root.optJSONArray("scanResults") ?: JSONArray()
        val results = (0 until resultsArr.length()).mapNotNull { idx ->
            val obj = resultsArr.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id", "").trim()
            val quizId = obj.optString("quizId", "").trim()
            if (id.isEmpty() || quizId !in validQuizIds) return@mapNotNull null
            ScanResult(
                id = id,
                quizId = quizId,
                quizTitle = obj.optString("quizTitle", "Untitled Quiz").trim().take(100),
                classId = obj.optString("classId", "").trim(),
                className = obj.optString("className", "").trim().take(80),
                studentId = obj.optString("studentId", "").trim(),
                studentName = obj.optString("studentName", "Student").trim().take(80),
                studentCode = obj.optString("studentCode", "").trim().take(24),
                score = obj.optDouble("score", 0.0).coerceIn(-500.0, 6000.0),
                maxScore = obj.optDouble("maxScore", 20.0).coerceIn(0.25, 6000.0),
                percentage = obj.optDouble("percentage", 0.0).coerceIn(0.0, 100.0),
                correctCount = obj.optLong("correctCount", 0L).coerceIn(0L, 60L),
                partialCount = obj.optLong("partialCount", 0L).coerceIn(0L, 60L),
                wrongCount = obj.optLong("wrongCount", 0L).coerceIn(0L, 60L),
                blankCount = obj.optLong("blankCount", 0L).coerceIn(0L, 60L),
                answers = JsonMapCodec.decodeAnswerMap(obj.optString("answersJson", "{}")),
                textAnswers = JsonMapCodec.decodeStringMap(obj.optString("textAnswersJson", "{}")),
                questionScores = JsonMapCodec.decodeDoubleMap(obj.optString("questionScoresJson", "{}")),
                confidence = obj.optDouble("confidence", 1.0).coerceIn(0.0, 1.0),
                sheetImagePath = "",
                scannedAtMillis = obj.optLong("scannedAtMillis", now),
                createdAtMillis = obj.optLong("createdAtMillis", now),
                updatedAtMillis = obj.optLong("updatedAtMillis", now)
            )
        }

        val historyArr = root.optJSONArray("examHistory") ?: JSONArray()
        val history = (0 until historyArr.length()).mapNotNull { idx ->
            val obj = historyArr.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id", "").trim()
            if (id.isEmpty()) return@mapNotNull null
            ExamHistoryEntry(
                id = id,
                quizId = obj.optString("quizId", "").trim(),
                quizTitle = obj.optString("quizTitle", "Untitled Exam").trim().take(100),
                templateCode = obj.optString("templateCode", "").trim().take(24),
                subject = obj.optString("subject", "").trim().take(60),
                schoolName = obj.optString("schoolName", "").trim().take(80),
                eventType = ExamHistoryEventType.fromRaw(obj.optString("eventType")),
                className = obj.optString("className", "").trim().take(80),
                sheetsProcessed = obj.optInt("sheetsProcessed", 0).coerceAtLeast(0),
                meanPercentage = if (obj.has("meanPercentage") && !obj.isNull("meanPercentage")) {
                    obj.optDouble("meanPercentage", 0.0).coerceIn(0.0, 100.0)
                } else null,
                passRate = if (obj.has("passRate") && !obj.isNull("passRate")) {
                    obj.optDouble("passRate", 0.0).coerceIn(0.0, 100.0)
                } else null,
                details = obj.optString("details", "").trim().take(240),
                createdAtMillis = obj.optLong("createdAtMillis", now)
            )
        }

        val prefsObj = root.optJSONObject("preferences")
        val prefs = prefsObj?.let { p ->
            val presetsArr = p.optJSONArray("examTimePresets") ?: JSONArray()
            val presets = (0 until presetsArr.length()).mapNotNull { idx ->
                presetsArr.optString(idx).trim().take(40).takeIf { it.isNotEmpty() }
            }.distinct()
            val defLayout = p.optJSONObject("defaultExamLayout")?.let {
                JsonMapCodec.decodeExamLayoutTemplateObj(it)
            }
            val savedArr = p.optJSONArray("savedLayoutTemplates") ?: JSONArray()
            val savedLayouts = (0 until savedArr.length()).mapNotNull { idx ->
                savedArr.optJSONObject(idx)?.let { JsonMapCodec.decodeExamLayoutTemplateObj(it) }
            }
            OptiGradeBackupPreferencesSnapshot(
                isArabic = p.optBoolean("isArabic", false),
                arabicNumeralStyle = ArabicNumeralStyle.fromRaw(p.optString("arabicNumeralStyle")).name,
                themeMode = AppThemeMode.fromRaw(p.optString("themeMode")).name,
                defaultScoringMode = ScoringMode.fromRaw(p.optString("defaultScoringMode")).name,
                defaultPointsPerQuestion = p.optDouble("defaultPointsPerQuestion", 1.0).coerceIn(0.25, 100.0),
                defaultSchoolName = p.optString("defaultSchoolName", "").trim().take(80),
                defaultSubject = p.optString("defaultSubject", "").trim().take(60),
                defaultCurriculum = p.optString("defaultCurriculum", "").trim().take(120),
                defaultExamTime = p.optString("defaultExamTime", "").trim().take(40),
                examTimePresets = presets,
                defaultExamLayout = defLayout,
                savedLayoutTemplates = savedLayouts
            )
        }

        OptiGradeBackupSnapshot(
            schemaVersion = schemaVersion,
            exportedAtMillis = exportedAt,
            appVersion = appVersion,
            customTypes = customTypes,
            quizzes = quizzes,
            schoolClasses = classes,
            rosterStudents = students,
            scanResults = results,
            examHistory = history,
            preferences = prefs
        )
    }
}

class GoogleDriveBackupClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val driveApiBaseUrl: String = DEFAULT_DRIVE_API_BASE,
    private val driveUploadBaseUrl: String = DEFAULT_DRIVE_UPLOAD_BASE,
    private val userInfoUrl: String = DEFAULT_USERINFO_URL
) {
    suspend fun fetchAccountEmail(accessToken: String): String? = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url(userInfoUrl)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                JSONObject(body).optString("email", "").trim().takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
    }

    suspend fun findLatestBackupFile(accessToken: String): Result<DriveBackupFileMeta?> = withContext(Dispatchers.IO) {
        runCatching {
            require(accessToken.isNotBlank()) { "Missing Google Drive authorization token." }
            val q = URLEncoder.encode("name='$BACKUP_FILE_NAME' and trashed=false", "UTF-8")
            val fields = URLEncoder.encode("files(id,name,modifiedTime,size)", "UTF-8")
            val orderBy = URLEncoder.encode("modifiedTime desc", "UTF-8")
            val url = "${driveApiBaseUrl.trimEnd('/')}/files?q=$q&spaces=drive&fields=$fields&orderBy=$orderBy&pageSize=1"

            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseDriveError("Drive lookup failed", resp.code, raw))
                }
                val root = JSONObject(raw)
                val files = root.optJSONArray("files") ?: return@use null
                if (files.length() == 0) return@use null
                val obj = files.getJSONObject(0)
                DriveBackupFileMeta(
                    fileId = obj.getString("id"),
                    name = obj.optString("name", BACKUP_FILE_NAME),
                    modifiedTimeIso = obj.optString("modifiedTime", ""),
                    sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L
                )
            }
        }
    }

    suspend fun uploadBackup(
        accessToken: String,
        jsonBytes: ByteArray,
        existingFileId: String? = null
    ): Result<DriveBackupFileMeta> = withContext(Dispatchers.IO) {
        runCatching {
            require(accessToken.isNotBlank()) { "Missing Google Drive authorization token." }
            val jsonMediaType = "application/json; charset=utf-8".toMediaType()
            val metadataJson = JSONObject().apply {
                put("name", BACKUP_FILE_NAME)
                put("mimeType", "application/json")
                put("description", "OptiGrade local database and exam templates backup")
            }.toString()

            val multipartBody = MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(metadataJson.toRequestBody(jsonMediaType))
                .addPart(jsonBytes.toRequestBody(jsonMediaType))
                .build()

            val base = driveUploadBaseUrl.trimEnd('/')
            val requestBuilder = Request.Builder()
                .header("Authorization", "Bearer $accessToken")
            val req = if (!existingFileId.isNullOrBlank()) {
                val safeId = URLEncoder.encode(existingFileId, "UTF-8")
                requestBuilder
                    .url("$base/files/$safeId?uploadType=multipart&fields=id,name,modifiedTime,size")
                    .patch(multipartBody)
                    .build()
            } else {
                requestBuilder
                    .url("$base/files?uploadType=multipart&fields=id,name,modifiedTime,size")
                    .post(multipartBody)
                    .build()
            }

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseDriveError("Drive upload failed", resp.code, raw))
                }
                val obj = JSONObject(raw)
                DriveBackupFileMeta(
                    fileId = obj.getString("id"),
                    name = obj.optString("name", BACKUP_FILE_NAME),
                    modifiedTimeIso = obj.optString("modifiedTime", ""),
                    sizeBytes = obj.optString("size", jsonBytes.size.toString()).toLongOrNull()
                        ?: jsonBytes.size.toLong()
                )
            }
        }
    }

    suspend fun downloadBackup(accessToken: String, fileId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(accessToken.isNotBlank()) { "Missing Google Drive authorization token." }
            require(fileId.isNotBlank()) { "Backup file ID is missing." }
            val safeId = URLEncoder.encode(fileId, "UTF-8")
            val url = "${driveApiBaseUrl.trimEnd('/')}/files/$safeId?alt=media"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(parseDriveError("Drive download failed", resp.code, raw))
                }
                raw
            }
        }
    }

    private fun parseDriveError(prefix: String, code: Int, body: String): String {
        val apiMsg = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.takeIf { !it.isNullOrBlank() }
        return if (apiMsg != null) "$prefix ($code): $apiMsg" else "$prefix (HTTP $code)"
    }

    companion object {
        const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
        const val SCOPE_USERINFO_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
        const val BACKUP_FILE_NAME = "optigrade_cloud_backup_v1.json"

        private const val DEFAULT_DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        private const val DEFAULT_DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private const val DEFAULT_USERINFO_URL = "https://www.googleapis.com/oauth2/v3/userinfo"

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
