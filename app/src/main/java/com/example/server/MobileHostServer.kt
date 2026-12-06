package com.example.server

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.analytics.AnalyticsCalculator
import com.example.data.local.JsonMapCodec
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuestionType
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.data.model.ScoringMode
import com.example.data.model.defaultExamLabelPlacements
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.TemplateExporter
import com.example.omr.WordDocxExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Semaphore

@Immutable
data class HostInterfaceInfo(
    val interfaceName: String,
    val ipAddress: String,
    val isLoopback: Boolean,
    val displayLabel: String
)

@Immutable
data class ServerRequestLog(
    val timestampMillis: Long,
    val method: String,
    val path: String,
    val statusCode: Int,
    val clientIp: String
)

@Immutable
data class HostServerState(
    val isRunning: Boolean = false,
    val port: Int = 8080,
    val boundPort: Int = 8080,
    /** On by default: the portal binds to every network interface and exposes student grades. */
    val pinEnabled: Boolean = true,
    /**
     * The server starts with a random 6-digit PIN (see [MobileHostServer]); the teacher can set 4-8 digits.
     * Empty here so default instances are stable; an empty PIN never matches.
     */
    val pinCode: String = "",
    val interfaces: List<HostInterfaceInfo> = emptyList(),
    val requestsServed: Int = 0,
    val recentLogs: List<ServerRequestLog> = emptyList(),
    val errorMessage: String? = null
)

class MobileHostServer(
    private val repository: LocalOptiGradeRepository,
    private val appContext: Context? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(
        HostServerState(
            pinCode = HostSecurity.generateDefaultPin(),
            interfaces = discoverHostIpAddresses()
        )
    )
    val state: StateFlow<HostServerState> = _state.asStateFlow()

    /** Host/Origin checks and per-device wrong-PIN lockout. Kept across restarts so stopping doesn't reset it. */
    private val accessGuard = HostAccessGuard()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    private var fallbackSettings = HostAppSettings()

    private data class HostAppSettings(
        val schoolName: String = "",
        val defaultSubject: String = "",
        val defaultCurriculum: String = "",
        val examTime: String = "1 hour",
        val examTimePresets: List<String> = listOf("1 hour", "1.5 hours", "2 hours", "3 hours"),
        val isArabic: Boolean = false,
        val defaultScoringMode: String = ScoringMode.PARTIAL_CREDIT.name,
        val defaultPointsPerQuestion: Double = 1.0,
        val arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
        val defaultLayout: ExamLayoutTemplate? = null,
        val savedLayoutTemplates: List<ExamLayoutTemplate> = emptyList()
    )

    fun refreshInterfaces() {
        _state.update { it.copy(interfaces = discoverHostIpAddresses()) }
    }

    @Synchronized
    fun start(
        port: Int = 8080,
        pinEnabled: Boolean = _state.value.pinEnabled,
        pinCode: String = _state.value.pinCode
    ): Result<Int> {
        val validPort = if (port == 0) 0 else port.coerceIn(1024, 65535)
        val cleanPin = HostSecurity.normalizePin(pinCode, current = _state.value.pinCode)

        stopInternal(clearError = true)

        return try {
            val socket = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress("0.0.0.0", validPort))
            }
            val actualPort = socket.localPort
            serverSocket = socket

            _state.update {
                it.copy(
                    isRunning = true,
                    port = if (validPort == 0) actualPort else validPort,
                    boundPort = actualPort,
                    pinEnabled = pinEnabled,
                    pinCode = cleanPin,
                    interfaces = discoverHostIpAddresses(),
                    errorMessage = null
                )
            }

            acceptJob = scope.launch {
                // Each connection blocks a shared IO thread while it is read, so cap how many run at once.
                val clientSlots = Semaphore(MAX_CONCURRENT_CLIENTS)
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        if (!clientSlots.tryAcquire()) {
                            runCatching { client.close() }
                            continue
                        }
                        launch {
                            try {
                                handleClient(client)
                            } finally {
                                clientSlots.release()
                            }
                        }
                    } catch (_: SocketException) {
                        break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        _state.update { it.copy(errorMessage = e.localizedMessage) }
                    }
                }
            }
            Result.success(actualPort)
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    isRunning = false,
                    errorMessage = e.localizedMessage ?: "Failed to bind port $validPort"
                )
            }
            Result.failure(e)
        }
    }

    @Synchronized
    fun stop() {
        stopInternal(clearError = true)
    }

    /** A PIN with fewer than 4 digits is ignored and the current PIN stays active. */
    fun updatePinConfig(pinEnabled: Boolean, pinCode: String) {
        _state.update {
            it.copy(pinEnabled = pinEnabled, pinCode = HostSecurity.normalizePin(pinCode, current = it.pinCode))
        }
    }

    private fun stopInternal(clearError: Boolean) {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _state.update {
            it.copy(
                isRunning = false,
                errorMessage = if (clearError) null else it.errorMessage
            )
        }
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.use { client -> serveClient(client) }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // A read timeout, a dropped connection or a malformed request ends this connection only.
            // Letting it escape would cancel the accept loop and crash the app.
        }
    }

    private suspend fun serveClient(client: Socket) {
        client.soTimeout = 10_000
        val clientIp = client.inetAddress?.hostAddress ?: "unknown"
        val input = BufferedInputStream(client.getInputStream())
        val output = client.getOutputStream()

        val request = parseHttpRequest(input) ?: return
        val currentState = _state.value
        val decision = accessGuard.check(
            method = request.method,
            path = request.path,
            headers = request.headers,
            queryParams = request.queryParams,
            clientKey = clientIp,
            pinEnabled = currentState.pinEnabled,
            pinCode = currentState.pinCode
        )

        val response = when (decision) {
            is AccessDecision.Allowed -> try {
                routeRequest(request, decision.setPinCookie)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                jsonResponse(
                    500,
                    "Internal Server Error",
                    JSONObject().put("error", e.localizedMessage ?: "Internal server error").toString()
                )
            }
            AccessDecision.ForbiddenHost ->
                jsonResponse(403, "Forbidden", """{"error":"Open the portal using the IP address shown in the app"}""")
            AccessDecision.ForbiddenOrigin ->
                jsonResponse(403, "Forbidden", """{"error":"Request from another website blocked"}""")
            is AccessDecision.PinRequired -> if (isPortalPage(request.path)) {
                htmlResponse(401, "Unauthorized", HostPortalHtml.renderPinPromptHtml(wrongPin = decision.wrongPin))
            } else {
                jsonResponse(401, "Unauthorized", """{"error":"PIN required"}""")
            }
            is AccessDecision.LockedOut -> {
                val seconds = decision.retryAfterSeconds
                val base = if (isPortalPage(request.path)) {
                    htmlResponse(
                        429,
                        "Too Many Requests",
                        HostPortalHtml.renderPinPromptHtml(wrongPin = false, lockedOutSeconds = seconds)
                    )
                } else {
                    jsonResponse(
                        429,
                        "Too Many Requests",
                        """{"error":"Too many wrong PIN attempts","retryAfterSeconds":$seconds}"""
                    )
                }
                base.copy(extraHeaders = base.extraHeaders + ("Retry-After" to seconds.toString()))
            }
        }

        writeHttpResponse(output, response)
        recordLog(
            ServerRequestLog(
                timestampMillis = System.currentTimeMillis(),
                method = request.method,
                path = request.path,
                statusCode = response.statusCode,
                clientIp = clientIp
            )
        )
    }

    private fun isPortalPage(path: String): Boolean = path == "/" || path == "/index.html"

    private fun htmlResponse(statusCode: Int, statusText: String, html: String): HttpResponse =
        HttpResponse(
            statusCode = statusCode,
            statusText = statusText,
            contentType = "text/html; charset=utf-8",
            body = html.toByteArray(Charsets.UTF_8)
        )

    private suspend fun routeRequest(request: HttpRequest, setCookiePin: String?): HttpResponse {
        val path = request.path
        val resp = when {
            request.method == "GET" && (path == "/" || path == "/index.html") -> {
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "text/html; charset=utf-8",
                    body = HostPortalHtml.PORTAL_HTML.toByteArray(Charsets.UTF_8)
                )
            }
            request.method == "GET" && path == "/api/health" -> {
                jsonResponse(200, "OK", """{"status":"ok","app":"OptiGrade","storage":"local-room"}""")
            }
            request.method == "GET" && path == "/api/settings" -> {
                val s = readSettings()
                jsonResponse(200, "OK", settingsToJsonObj(s).toString())
            }
            request.method == "POST" && path == "/api/settings" -> {
                handleUpdateSettings(request.body)
            }
            (request.method == "PUT" || request.method == "POST") && path == "/api/default-layout" -> {
                handleSetDefaultLayout(request.body)
            }
            request.method == "DELETE" && path == "/api/default-layout" -> {
                handleClearDefaultLayout()
            }
            request.method == "POST" && path == "/api/layout-templates" -> {
                handleSaveLayoutTemplate(request.body)
            }
            request.method == "DELETE" && path.startsWith("/api/layout-templates/") -> {
                val tplId = URLDecoder.decode(path.removePrefix("/api/layout-templates/").trim('/'), "UTF-8")
                handleDeleteLayoutTemplate(tplId)
            }
            request.method == "POST" && path.startsWith("/api/layout-templates/") && path.endsWith("/delete") -> {
                val tplId = URLDecoder.decode(
                    path.removePrefix("/api/layout-templates/").removeSuffix("/delete").trim('/'),
                    "UTF-8"
                )
                handleDeleteLayoutTemplate(tplId)
            }
            request.method == "POST" && path == "/api/apply-layout-all" -> {
                handleApplyLayoutToAll(request.body)
            }
            request.method == "GET" && path == "/api/custom-types" -> {
                val list = repository.getAllCustomQuestionTypesOnce()
                jsonResponse(200, "OK", customTypesToJson(list))
            }
            request.method == "POST" && path == "/api/custom-types" -> {
                handleSaveCustomType(request.body)
            }
            request.method == "DELETE" && path.startsWith("/api/custom-types/") -> {
                val typeId = URLDecoder.decode(path.removePrefix("/api/custom-types/").trim('/'), "UTF-8")
                handleDeleteCustomType(typeId)
            }
            request.method == "POST" && path.startsWith("/api/custom-types/") && path.endsWith("/delete") -> {
                val typeId = URLDecoder.decode(
                    path.removePrefix("/api/custom-types/").removeSuffix("/delete").trim('/'),
                    "UTF-8"
                )
                handleDeleteCustomType(typeId)
            }
            request.method == "GET" && path == "/api/quizzes" -> {
                val quizzes = repository.getAllQuizzesOnce()
                jsonResponse(200, "OK", quizzesToJson(quizzes))
            }
            request.method == "POST" && path == "/api/quizzes" -> {
                handleCreateOrUpdateQuiz(
                    existingId = null,
                    rawBody = request.body,
                    setAsDefaultQuery = request.queryParams["setAsDefault"] == "1"
                )
            }
            request.method == "PUT" && path.startsWith("/api/quizzes/") -> {
                val quizId = URLDecoder.decode(path.removePrefix("/api/quizzes/").trim('/'), "UTF-8")
                handleCreateOrUpdateQuiz(
                    existingId = quizId,
                    rawBody = request.body,
                    setAsDefaultQuery = request.queryParams["setAsDefault"] == "1"
                )
            }
            request.method == "DELETE" && path.startsWith("/api/quizzes/") -> {
                val quizId = URLDecoder.decode(path.removePrefix("/api/quizzes/").trim('/'), "UTF-8")
                handleDeleteQuiz(quizId)
            }
            request.method == "GET" && path == "/api/results" -> {
                val quizId = request.queryParams["quizId"]
                val results = if (quizId.isNullOrBlank()) {
                    repository.getAllResultsOnce()
                } else {
                    repository.getResultsForQuizOnce(quizId)
                }
                jsonResponse(200, "OK", resultsToJson(results))
            }
            request.method == "GET" && path.startsWith("/api/results/") -> {
                handleResultImageRoute(path)
            }
            request.method == "GET" && path.startsWith("/api/quizzes/") -> {
                handleQuizSubRoute(path, request.queryParams)
            }
            request.method == "POST" && path.startsWith("/api/quizzes/") -> {
                handleQuizPostSubRoute(path, request.body, request.bodyBytes)
            }
            else -> {
                jsonResponse(404, "Not Found", """{"error":"Endpoint not found"}""")
            }
        }
        return if (setCookiePin != null) {
            // HttpOnly: page scripts never need the PIN, so an injected script can't read it either.
            val cookie = "${HostAccessGuard.PIN_COOKIE}=$setCookiePin; Path=/; HttpOnly; SameSite=Lax"
            resp.copy(extraHeaders = resp.extraHeaders + ("Set-Cookie" to cookie))
        } else {
            resp
        }
    }

    private fun defaultPresetsForLang(isAr: Boolean): List<String> =
        if (isAr) listOf("ساعة واحدة", "ساعة ونصف", "ساعتين", "3 ساعات")
        else listOf("1 hour", "1.5 hours", "2 hours", "3 hours")

    private fun readSettings(): HostAppSettings {
        val prefs = appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)
            ?: return fallbackSettings
        val isAr = prefs.getBoolean("pref_arabic", Locale.getDefault().language == "ar")
        val rawTime = prefs.getString("pref_exam_time", null)?.trim().orEmpty()
        val resolvedTime = when {
            rawTime.isEmpty() -> if (isAr) "ساعة واحدة" else "1 hour"
            isAr && (rawTime.equals("60 min", true) || rawTime == "60 دقيقة" || rawTime.equals("1 hour", true)) -> "ساعة واحدة"
            else -> rawTime
        }
        val rawPresets = prefs.getString("pref_exam_time_presets", null)
        val presets = if (rawPresets.isNullOrBlank()) {
            defaultPresetsForLang(isAr)
        } else {
            try {
                val arr = JSONArray(rawPresets)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i).trim().take(40).takeIf { it.isNotEmpty() }
                }.distinct()
            } catch (_: Exception) {
                defaultPresetsForLang(isAr)
            }
        }
        return HostAppSettings(
            schoolName = prefs.getString("pref_school_name", "").orEmpty(),
            defaultSubject = prefs.getString("pref_default_subject", "").orEmpty(),
            defaultCurriculum = prefs.getString("pref_default_curriculum", "").orEmpty(),
            examTime = resolvedTime,
            examTimePresets = presets,
            isArabic = isAr,
            defaultScoringMode = ScoringMode.fromRaw(
                prefs.getString("pref_default_scoring", ScoringMode.PARTIAL_CREDIT.name)
            ).name,
            defaultPointsPerQuestion = prefs.getFloat("pref_default_points", 1.0f).toDouble().coerceIn(0.25, 100.0),
            arabicNumeralStyle = ArabicNumeralStyle.fromRaw(
                prefs.getString("pref_arabic_numeral_style", ArabicNumeralStyle.WESTERN.name)
            ),
            defaultLayout = JsonMapCodec.decodeExamLayoutTemplate(
                prefs.getString("pref_default_exam_layout", null)
            ),
            savedLayoutTemplates = JsonMapCodec.decodeExamLayoutTemplateList(
                prefs.getString("pref_saved_layout_templates", null)
            )
        )
    }

    private fun settingsToJsonObj(s: HostAppSettings): JSONObject = JSONObject().apply {
        put("schoolName", s.schoolName)
        put("defaultSubject", s.defaultSubject)
        put("defaultCurriculum", s.defaultCurriculum)
        put("examTime", s.examTime)
        put("examTimePresets", JSONArray(s.examTimePresets))
        put("isArabic", s.isArabic)
        put("defaultScoringMode", s.defaultScoringMode)
        put("defaultPointsPerQuestion", s.defaultPointsPerQuestion)
        put(
            "defaultLayout",
            s.defaultLayout?.let { JsonMapCodec.encodeExamLayoutTemplateObj(it) } ?: JSONObject.NULL
        )
        val tplsArr = JSONArray()
        s.savedLayoutTemplates.forEach { tplsArr.put(JsonMapCodec.encodeExamLayoutTemplateObj(it)) }
        put("savedLayoutTemplates", tplsArr)
    }

    private fun parseLayoutTemplateFromJson(obj: JSONObject, defaultName: String = "Default Layout"): ExamLayoutTemplate {
        val placementsObj = obj.optJSONObject("labelPlacements")
        val placements = if (placementsObj != null && placementsObj.length() > 0) {
            val map = linkedMapOf<ExamLabelId, ExamLabelZone>()
            val keys = placementsObj.keys()
            while (keys.hasNext()) {
                val rk = keys.next()
                val lId = ExamLabelId.fromRaw(rk) ?: continue
                val z = ExamLabelZone.fromRaw(placementsObj.optString(rk)) ?: continue
                map[lId] = z
            }
            QuizTemplate.sanitizeLabelPlacements(map)
        } else {
            defaultExamLabelPlacements()
        }
        val omrCfg = obj.optJSONObject("omrFieldConfig")
            ?.let { JsonMapCodec.decodeOmrFieldConfigObj(it) }
            ?: OmrFieldConfig()
        return ExamLayoutTemplate(
            id = obj.optString("id", "").trim().ifBlank { UUID.randomUUID().toString() },
            name = obj.optString("name", defaultName).trim().take(60).ifBlank { defaultName },
            examPageCount = obj.optInt("examPageCount", 0).coerceIn(0, 12),
            examColumnCount = obj.optInt("examColumnCount", 2).coerceIn(1, 3),
            omrWidthCm = obj.optDouble("omrWidthCm", 8.5).toFloat().coerceIn(8.0f, 9.5f),
            omrPlacement = OmrBoxPlacement.fromRaw(obj.optString("omrPlacement", OmrBoxPlacement.TOP_RIGHT.name)).name,
            labelPlacements = placements,
            omrFieldConfig = omrCfg,
            updatedAtMillis = System.currentTimeMillis()
        )
    }

    private fun handleSetDefaultLayout(rawBody: String): HttpResponse {
        return try {
            val obj = JSONObject(rawBody)
            val layout = parseLayoutTemplateFromJson(obj, "Default Layout").copy(id = "default")
            val current = readSettings()
            val updated = current.copy(defaultLayout = layout)
            fallbackSettings = updated
            appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)
                ?.edit()
                ?.putString("pref_default_exam_layout", JsonMapCodec.encodeExamLayoutTemplate(layout))
                ?.apply()
            jsonResponse(200, "OK", settingsToJsonObj(updated).toString())
        } catch (e: Exception) {
            jsonResponse(400, "Bad Request", JSONObject().put("error", e.message ?: "Invalid layout JSON").toString())
        }
    }

    private fun handleClearDefaultLayout(): HttpResponse {
        val current = readSettings()
        val updated = current.copy(defaultLayout = null)
        fallbackSettings = updated
        appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)
            ?.edit()
            ?.remove("pref_default_exam_layout")
            ?.apply()
        return jsonResponse(200, "OK", settingsToJsonObj(updated).toString())
    }

    private fun handleSaveLayoutTemplate(rawBody: String): HttpResponse {
        return try {
            val obj = JSONObject(rawBody)
            val tpl = parseLayoutTemplateFromJson(obj, "Layout Template")
            val alsoSetDefault = obj.optBoolean("setAsDefault", false)
            val current = readSettings()
            val existing = current.savedLayoutTemplates.filterNot {
                it.id == tpl.id || it.name.equals(tpl.name, ignoreCase = true)
            }
            val nextList = (listOf(tpl) + existing).take(24)
            val nextDefault = if (alsoSetDefault) tpl.copy(id = "default") else current.defaultLayout
            val updated = current.copy(savedLayoutTemplates = nextList, defaultLayout = nextDefault)
            fallbackSettings = updated
            val editor = appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)?.edit()
            if (editor != null) {
                editor.putString("pref_saved_layout_templates", JsonMapCodec.encodeExamLayoutTemplateList(nextList))
                if (alsoSetDefault && nextDefault != null) {
                    editor.putString("pref_default_exam_layout", JsonMapCodec.encodeExamLayoutTemplate(nextDefault))
                }
                editor.apply()
            }
            jsonResponse(201, "Created", settingsToJsonObj(updated).toString())
        } catch (e: Exception) {
            jsonResponse(400, "Bad Request", JSONObject().put("error", e.message ?: "Invalid template JSON").toString())
        }
    }

    private fun handleDeleteLayoutTemplate(templateId: String): HttpResponse {
        val current = readSettings()
        val nextList = current.savedLayoutTemplates.filterNot { it.id == templateId }
        val updated = current.copy(savedLayoutTemplates = nextList)
        fallbackSettings = updated
        appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)
            ?.edit()
            ?.putString("pref_saved_layout_templates", JsonMapCodec.encodeExamLayoutTemplateList(nextList))
            ?.apply()
        return jsonResponse(200, "OK", settingsToJsonObj(updated).toString())
    }

    private suspend fun handleApplyLayoutToAll(rawBody: String): HttpResponse {
        return try {
            val obj = JSONObject(rawBody)
            val layout = parseLayoutTemplateFromJson(obj, "Applied Layout")
            val allQuizzes = repository.getAllQuizzesOnce()
            var updatedCount = 0
            for (q in allQuizzes) {
                if (repository.updateQuiz(q.applyingLayout(layout)).isSuccess) {
                    updatedCount++
                }
            }
            jsonResponse(200, "OK", JSONObject().put("updatedCount", updatedCount).toString())
        } catch (e: Exception) {
            jsonResponse(400, "Bad Request", JSONObject().put("error", e.message ?: "Invalid layout JSON").toString())
        }
    }

    private fun handleUpdateSettings(rawBody: String): HttpResponse {
        return try {
            val obj = JSONObject(rawBody)
            val current = readSettings()
            val rawPresetsArr = obj.optJSONArray("examTimePresets")
            val parsedPresets = if (rawPresetsArr != null) {
                (0 until rawPresetsArr.length()).mapNotNull { i ->
                    rawPresetsArr.optString(i).trim().take(40).takeIf { it.isNotEmpty() }
                }.distinct().take(12)
            } else {
                current.examTimePresets
            }
            val updated = current.copy(
                schoolName = obj.optString("schoolName", current.schoolName).trim().take(80),
                defaultSubject = obj.optString("defaultSubject", current.defaultSubject).trim().take(80),
                defaultCurriculum = obj.optString("defaultCurriculum", current.defaultCurriculum).trim().take(120),
                examTime = obj.optString("examTime", current.examTime).trim().take(40),
                examTimePresets = parsedPresets,
                defaultScoringMode = ScoringMode.fromRaw(
                    obj.optString("defaultScoringMode", current.defaultScoringMode)
                ).name,
                defaultPointsPerQuestion = obj.optDouble("defaultPointsPerQuestion", current.defaultPointsPerQuestion)
                    .coerceIn(0.25, 100.0)
            )
            fallbackSettings = updated
            val editor = appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)?.edit()
            if (editor != null) {
                editor.putString("pref_school_name", updated.schoolName)
                    .putString("pref_default_subject", updated.defaultSubject)
                    .putString("pref_default_curriculum", updated.defaultCurriculum)
                    .putString("pref_exam_time", updated.examTime)
                    .putString("pref_default_scoring", updated.defaultScoringMode)
                    .putFloat("pref_default_points", updated.defaultPointsPerQuestion.toFloat())
                if (rawPresetsArr != null) {
                    editor.putString("pref_exam_time_presets", JSONArray(updated.examTimePresets).toString())
                }
                editor.apply()
            }
            jsonResponse(200, "OK", settingsToJsonObj(updated).toString())
        } catch (e: Exception) {
            jsonResponse(400, "Bad Request", JSONObject().put("error", e.message ?: "Invalid settings JSON").toString())
        }
    }

    private suspend fun handleSaveCustomType(rawBody: String): HttpResponse {
        return try {
            val obj = JSONObject(rawBody)
            val id = obj.optString("id", "").trim()
            val name = obj.optString("name", "").trim().take(40)
            if (name.isEmpty()) {
                return jsonResponse(400, "Bad Request", """{"error":"Question type name is required"}""")
            }
            val labelsArr = obj.optJSONArray("optionLabels")
            val labels = if (labelsArr != null) {
                (0 until labelsArr.length()).mapNotNull { idx ->
                    labelsArr.optString(idx).trim().takeIf { it.isNotEmpty() }
                }
            } else {
                emptyList()
            }
            val clean = CustomQuestionType(
                id = id,
                name = name,
                optionLabels = labels,
                allowMultiple = obj.optBoolean("allowMultiple", true)
            )
            val sanitizedOpts = clean.sanitizedOptions()
            val saveRes = repository.saveCustomQuestionType(clean.copy(optionLabels = sanitizedOpts))
            saveRes.fold(
                onSuccess = { savedId ->
                    val saved = repository.getAllCustomQuestionTypesOnce().firstOrNull { it.id == savedId }
                        ?: clean.copy(id = savedId, optionLabels = sanitizedOpts)
                    jsonResponse(if (id.isBlank()) 201 else 200, if (id.isBlank()) "Created" else "OK", customTypeToJsonObj(saved).toString())
                },
                onFailure = { err ->
                    jsonResponse(400, "Bad Request", JSONObject().put("error", err.message ?: "Failed to save type").toString())
                }
            )
        } catch (e: Exception) {
            jsonResponse(400, "Bad Request", JSONObject().put("error", e.message ?: "Invalid JSON").toString())
        }
    }

    private suspend fun handleDeleteCustomType(typeId: String): HttpResponse {
        if (typeId.isBlank()) return jsonResponse(400, "Bad Request", """{"error":"Type ID required"}""")
        return repository.deleteCustomQuestionType(typeId).fold(
            onSuccess = { jsonResponse(200, "OK", """{"deleted":true}""") },
            onFailure = { err ->
                jsonResponse(400, "Bad Request", JSONObject().put("error", err.message ?: "Delete failed").toString())
            }
        )
    }

    private suspend fun handleDeleteQuiz(quizId: String): HttpResponse {
        if (quizId.isBlank()) return jsonResponse(400, "Bad Request", """{"error":"Quiz ID required"}""")
        repository.getQuizById(quizId) ?: return jsonResponse(404, "Not Found", """{"error":"Quiz not found"}""")
        return repository.deleteQuiz(quizId).fold(
            onSuccess = { jsonResponse(200, "OK", """{"deleted":true}""") },
            onFailure = { err ->
                jsonResponse(400, "Bad Request", JSONObject().put("error", err.message ?: "Delete failed").toString())
            }
        )
    }

    private suspend fun handleCreateOrUpdateQuiz(
        existingId: String?,
        rawBody: String,
        setAsDefaultQuery: Boolean = false
    ): HttpResponse {
        return try {
            val existingQuiz = if (!existingId.isNullOrBlank()) {
                repository.getQuizById(existingId)
                    ?: return jsonResponse(404, "Not Found", """{"error":"Quiz not found"}""")
            } else {
                null
            }
            val defaults = readSettings()
            val obj = JSONObject(rawBody)
            val title = obj.optString("title", existingQuiz?.title.orEmpty()).trim()
            if (title.isEmpty()) {
                return jsonResponse(400, "Bad Request", """{"error":"Quiz title is required"}""")
            }
            val qCount = obj.optInt("questionCount", existingQuiz?.questionCount?.toInt() ?: 20).coerceIn(1, 60)
            val choices = obj.optInt("choicesPerQuestion", existingQuiz?.choicesPerQuestion?.toInt() ?: 4).coerceIn(3, 5)
            val columns = obj.optInt("columnsCount", existingQuiz?.columnsCount?.toInt() ?: if (qCount <= 15) 1 else 2).coerceIn(1, 3)
            val scoring = ScoringMode.fromRaw(
                obj.optString("scoringMode", existingQuiz?.scoringMode ?: defaults.defaultScoringMode)
            ).name
            val pts = obj.optDouble("pointsPerQuestion", existingQuiz?.pointsPerQuestion ?: defaults.defaultPointsPerQuestion)
                .coerceIn(0.25, 100.0)
            val schoolName = obj.optString("schoolName", existingQuiz?.schoolName ?: defaults.schoolName).trim().take(80)
            val subject = obj.optString("subject", existingQuiz?.subject ?: defaults.defaultSubject).trim().take(80)
            val curriculum = obj.optString("curriculum", existingQuiz?.curriculum ?: defaults.defaultCurriculum).trim().take(120)
            val examTime = obj.optString("examTime", existingQuiz?.examTime ?: defaults.examTime).trim().take(40)
            val code = obj.optString(
                "templateCode",
                existingQuiz?.templateCode ?: "QG-${(1000..9999).random()}"
            ).trim().ifBlank { existingQuiz?.templateCode ?: "QG-1001" }

            val validOpts = listOf("A", "B", "C", "D", "E").take(choices)
            val parsedCustomDefs = linkedMapOf<String, CustomQuestionType>()
            repository.getAllCustomQuestionTypesOnce().forEach { parsedCustomDefs[it.id] = it }
            existingQuiz?.customTypeDefs?.forEach { (cid, def) -> parsedCustomDefs.putIfAbsent(cid, def) }
            val rawCustomDefsObj = obj.optJSONObject("customTypeDefs")
            if (rawCustomDefsObj != null) {
                val keys = rawCustomDefsObj.keys()
                while (keys.hasNext()) {
                    val cid = keys.next()
                    val defObj = rawCustomDefsObj.optJSONObject(cid) ?: continue
                    val labelsArr = defObj.optJSONArray("optionLabels")
                    val labels = if (labelsArr != null) {
                        (0 until labelsArr.length()).mapNotNull { idx ->
                            labelsArr.optString(idx).trim().takeIf { it.isNotEmpty() }
                        }
                    } else emptyList()
                    val customDef = CustomQuestionType(
                        id = cid,
                        name = defObj.optString("name", "Custom").trim().take(40).ifBlank { "Custom" },
                        optionLabels = labels,
                        allowMultiple = defObj.optBoolean("allowMultiple", true)
                    )
                    parsedCustomDefs[cid] = customDef.copy(optionLabels = customDef.sanitizedOptions())
                }
            }

            val rawTypesObj = obj.optJSONObject("questionTypes")
            val rawTypes = linkedMapOf<String, String>()
            val rawKeyObj = obj.optJSONObject("answerKey")
            val rawKey = linkedMapOf<String, List<String>>()
            val rawTextKeysObj = obj.optJSONObject("textAnswerKeys")
            val rawTextKeys = linkedMapOf<String, String>()

            for (q in 1..qCount) {
                val qKey = q.toString()
                val rawTypeStr = rawTypesObj?.optString(qKey).orEmpty()
                rawTypes[qKey] = rawTypeStr.ifBlank {
                    existingQuiz?.questionTypes?.get(qKey) ?: QuestionType.MULTI_CHOICE.name
                }
                val arr = rawKeyObj?.optJSONArray(qKey)
                val picks = if (rawKeyObj == null) {
                    existingQuiz?.answerKey?.get(qKey).orEmpty()
                } else if (arr != null) {
                    (0 until arr.length()).mapNotNull { arr.optString(it).trim().uppercase().takeIf { c -> c.isNotBlank() } }
                } else {
                    emptyList()
                }
                rawKey[qKey] = picks
                val txt = if (rawTextKeysObj == null) {
                    existingQuiz?.textAnswerKeys?.get(qKey).orEmpty()
                } else {
                    rawTextKeysObj.optString(qKey, "").trim()
                }
                if (txt.isNotEmpty()) rawTextKeys[qKey] = txt
            }

            val rawContentsObj = obj.optJSONObject("questionContents")
            val rawContents = linkedMapOf<String, ExamQuestionContent>()
            if (rawContentsObj != null) {
                for (q in 1..qCount) {
                    val qKey = q.toString()
                    val cObj = rawContentsObj.optJSONObject(qKey) ?: continue
                    val prompt = cObj.optString("prompt", "")
                    val optMap = linkedMapOf<String, String>()
                    val optsObj = cObj.optJSONObject("optionTexts")
                    if (optsObj != null) {
                        val oKeys = optsObj.keys()
                        while (oKeys.hasNext()) {
                            val ok = oKeys.next()
                            optMap[ok] = optsObj.optString(ok, "")
                        }
                    }
                    rawContents[qKey] = ExamQuestionContent(prompt = prompt, optionTexts = optMap)
                }
            } else if (existingQuiz != null) {
                rawContents.putAll(existingQuiz.questionContents)
            }

            val cleanedTypes = QuizTemplate.sanitizeQuestionTypes(rawTypes, qCount, parsedCustomDefs)
            val cleanedCustomDefs = QuizTemplate.sanitizeCustomTypeDefs(parsedCustomDefs, cleanedTypes)
            val parsedKey = QuizTemplate.sanitizeAnswerKey(
                raw = rawKey,
                questionCount = qCount,
                validOptions = validOpts,
                questionTypes = cleanedTypes,
                customTypeDefs = cleanedCustomDefs
            )
            val parsedTextKeys = QuizTemplate.sanitizeTextAnswerKeys(rawTextKeys, qCount, cleanedTypes)
            val parsedContents = QuizTemplate.sanitizeQuestionContents(rawContents, qCount)
            val defaultLayout = defaults.defaultLayout
            val examPageCount = obj.optInt(
                "examPageCount",
                existingQuiz?.examPageCount ?: defaultLayout?.examPageCount ?: 0
            ).coerceIn(0, 12)
            val examColumnCount = obj.optInt(
                "examColumnCount",
                existingQuiz?.examColumnCount ?: defaultLayout?.examColumnCount ?: 1
            ).coerceIn(1, 3)
            val omrWidthCm = obj.optDouble(
                "omrWidthCm",
                existingQuiz?.omrWidthCm?.toDouble() ?: defaultLayout?.omrWidthCm?.toDouble() ?: 8.5
            ).toFloat().coerceIn(8.0f, 9.5f)
            val omrPlacement = OmrBoxPlacement.fromRaw(
                obj.optString(
                    "omrPlacement",
                    existingQuiz?.omrPlacement ?: defaultLayout?.omrPlacement ?: OmrBoxPlacement.TOP_RIGHT.name
                )
            ).name
            val rawPlacementsObj = obj.optJSONObject("labelPlacements")
            val parsedPlacements = if (rawPlacementsObj != null && rawPlacementsObj.length() > 0) {
                val map = linkedMapOf<ExamLabelId, ExamLabelZone>()
                val pKeys = rawPlacementsObj.keys()
                while (pKeys.hasNext()) {
                    val rk = pKeys.next()
                    val lId = ExamLabelId.fromRaw(rk) ?: continue
                    val zone = ExamLabelZone.fromRaw(rawPlacementsObj.optString(rk)) ?: continue
                    map[lId] = zone
                }
                QuizTemplate.sanitizeLabelPlacements(map)
            } else {
                existingQuiz?.labelPlacements ?: defaultLayout?.labelPlacements ?: defaultExamLabelPlacements()
            }

            val rawOmrFieldsObj = obj.optJSONObject("omrFieldConfig")
            val baseOmrCfg = existingQuiz?.effectiveOmrFieldConfig() ?: defaultLayout?.omrFieldConfig ?: OmrFieldConfig()
            val omrFieldCfg = if (rawOmrFieldsObj != null) {
                OmrFieldConfig(
                    showTitle = rawOmrFieldsObj.optBoolean("showTitle", baseOmrCfg.showTitle),
                    showSchoolName = rawOmrFieldsObj.optBoolean("showSchoolName", baseOmrCfg.showSchoolName),
                    showCode = rawOmrFieldsObj.optBoolean("showCode", baseOmrCfg.showCode),
                    showSubject = rawOmrFieldsObj.optBoolean("showSubject", baseOmrCfg.showSubject),
                    showCurriculum = rawOmrFieldsObj.optBoolean("showCurriculum", baseOmrCfg.showCurriculum),
                    showExamTime = rawOmrFieldsObj.optBoolean("showExamTime", baseOmrCfg.showExamTime),
                    showQuestionSummary = rawOmrFieldsObj.optBoolean("showQuestionSummary", baseOmrCfg.showQuestionSummary),
                    showStudentName = rawOmrFieldsObj.optBoolean("showStudentName", baseOmrCfg.showStudentName),
                    showStudentId = rawOmrFieldsObj.optBoolean("showStudentId", baseOmrCfg.showStudentId),
                    showScoreBox = rawOmrFieldsObj.optBoolean("showScoreBox", baseOmrCfg.showScoreBox),
                    showColumnHeaders = rawOmrFieldsObj.optBoolean("showColumnHeaders", baseOmrCfg.showColumnHeaders),
                    showQuestionNumbers = rawOmrFieldsObj.optBoolean("showQuestionNumbers", baseOmrCfg.showQuestionNumbers),
                    showBubbleLetters = rawOmrFieldsObj.optBoolean("showBubbleLetters", baseOmrCfg.showBubbleLetters),
                    customTitleLabel = rawOmrFieldsObj.optString("customTitleLabel", baseOmrCfg.customTitleLabel).take(40),
                    customNameLabel = rawOmrFieldsObj.optString("customNameLabel", baseOmrCfg.customNameLabel).take(24),
                    customIdLabel = rawOmrFieldsObj.optString("customIdLabel", baseOmrCfg.customIdLabel).take(24),
                    customScoreLabel = rawOmrFieldsObj.optString("customScoreLabel", baseOmrCfg.customScoreLabel).take(24)
                )
            } else {
                baseOmrCfg
            }

            val template = QuizTemplate(
                id = existingQuiz?.id.orEmpty(),
                title = title,
                schoolName = schoolName,
                subject = subject,
                curriculum = curriculum,
                examTime = examTime,
                questionCount = qCount.toLong(),
                choicesPerQuestion = choices.toLong(),
                columnsCount = columns.toLong(),
                scoringMode = scoring,
                pointsPerQuestion = pts,
                templateCode = code,
                answerKey = parsedKey,
                questionTypes = cleanedTypes,
                textAnswerKeys = parsedTextKeys,
                customTypeDefs = cleanedCustomDefs,
                questionContents = parsedContents,
                examPageCount = examPageCount,
                examColumnCount = examColumnCount,
                labelPlacements = parsedPlacements,
                omrWidthCm = omrWidthCm,
                omrPlacement = omrPlacement
            ).withOmrFieldConfig(omrFieldCfg)

            val shouldSetDefault = setAsDefaultQuery || obj.optBoolean("setAsDefault", false)
            fun persistDefaultLayoutIfRequested(saved: QuizTemplate) {
                if (!shouldSetDefault) return
                val def = saved.toLayoutTemplate(id = "default", name = "Default Layout")
                fallbackSettings = fallbackSettings.copy(defaultLayout = def)
                appContext?.getSharedPreferences("optigrade_prefs", Context.MODE_PRIVATE)
                    ?.edit()
                    ?.putString("pref_default_exam_layout", JsonMapCodec.encodeExamLayoutTemplate(def))
                    ?.apply()
            }

            if (existingQuiz == null) {
                repository.saveQuiz(template).fold(
                    onSuccess = { newId ->
                        val created = repository.getQuizById(newId) ?: template.copy(id = newId)
                        persistDefaultLayoutIfRequested(created)
                        jsonResponse(201, "Created", quizToJsonObj(created).toString())
                    },
                    onFailure = { err ->
                        jsonResponse(400, "Bad Request", JSONObject().put("error", err.message ?: "Failed to save").toString())
                    }
                )
            } else {
                repository.updateQuiz(template).fold(
                    onSuccess = {
                        val updated = repository.getQuizById(existingQuiz.id) ?: template
                        persistDefaultLayoutIfRequested(updated)
                        jsonResponse(200, "OK", quizToJsonObj(updated).toString())
                    },
                    onFailure = { err ->
                        jsonResponse(400, "Bad Request", JSONObject().put("error", err.message ?: "Failed to update").toString())
                    }
                )
            }
        } catch (e: Exception) {
            jsonResponse(400, "Bad Request", JSONObject().put("error", e.message ?: "Invalid JSON").toString())
        }
    }

    private suspend fun handleQuizSubRoute(path: String, queryParams: Map<String, String>): HttpResponse {
        val segments = path.removePrefix("/api/quizzes/").split("/")
        if (segments.size != 2) {
            return jsonResponse(404, "Not Found", """{"error":"Invalid quiz resource path"}""")
        }
        val quizId = URLDecoder.decode(segments[0], "UTF-8")
        val action = segments[1]
        val quiz = repository.getQuizById(quizId)
            ?: return jsonResponse(404, "Not Found", """{"error":"Quiz not found"}""")

        val slug = TemplateExporter.sheetFileSlug(quiz)
        return when (action) {
            "analytics" -> {
                val results = repository.getResultsForQuizOnce(quiz.id)
                val analytics = AnalyticsCalculator.compute(quiz, results)
                jsonResponse(200, "OK", analyticsToJson(analytics))
            }
            "ai-prompt" -> {
                val settings = readSettings()
                val isAr = queryParams["lang"] == "ar"
                val prompt = ExamSpreadsheetCodec.buildAiPromptTemplate(
                    quiz = quiz,
                    isArabic = isAr,
                    fallbackSubject = settings.defaultSubject,
                    fallbackCurriculum = settings.defaultCurriculum,
                    fallbackSchoolName = settings.schoolName,
                    fallbackExamTime = settings.examTime
                )
                jsonResponse(200, "OK", JSONObject().put("prompt", prompt).toString())
            }
            "template.png" -> {
                val settings = readSettings()
                val bytes = TemplateExporter.renderSheetPngBytes(
                    quiz = quiz,
                    fallbackSchoolName = settings.schoolName,
                    fallbackSubject = settings.defaultSubject,
                    fallbackExamTime = settings.examTime,
                    arabicNumeralStyle = settings.arabicNumeralStyle
                )
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "image/png",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_${quiz.templateCode}_sheet.png")
                    )
                )
            }
            "template.pdf" -> {
                val settings = readSettings()
                val bytes = TemplateExporter.renderSheetPdfBytes(
                    quiz = quiz,
                    fallbackSchoolName = settings.schoolName,
                    fallbackSubject = settings.defaultSubject,
                    fallbackExamTime = settings.examTime,
                    arabicNumeralStyle = settings.arabicNumeralStyle
                )
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/pdf",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_${quiz.templateCode}_sheet.pdf")
                    )
                )
            }
            "exam.pdf" -> {
                val settings = readSettings()
                val includeOmr = queryParams["includeOmr"] != "0"
                val includeKey = queryParams["includeKey"] == "1"
                val bytes = TemplateExporter.renderExamDocumentPdfBytes(
                    quiz = quiz,
                    fallbackSchoolName = settings.schoolName,
                    fallbackSubject = settings.defaultSubject,
                    fallbackExamTime = settings.examTime,
                    includeOmrSheetPage = includeOmr,
                    includeAnswerKeyPage = includeKey,
                    arabicNumeralStyle = settings.arabicNumeralStyle,
                    fallbackCurriculum = settings.defaultCurriculum
                )
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/pdf",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_${quiz.templateCode}_exam_a4.pdf")
                    )
                )
            }
            "exam.docx" -> {
                val settings = readSettings()
                val includeOmr = queryParams["includeOmr"] != "0"
                val includeKey = queryParams["includeKey"] == "1"
                val bytes = WordDocxExporter.renderExamDocxBytes(
                    quiz = quiz,
                    fallbackSchoolName = settings.schoolName,
                    fallbackSubject = settings.defaultSubject,
                    fallbackCurriculum = settings.defaultCurriculum,
                    fallbackExamTime = settings.examTime,
                    includeOmrSheetImage = includeOmr,
                    includeAnswerKeyPage = includeKey,
                    arabicNumeralStyle = settings.arabicNumeralStyle
                )
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_${quiz.templateCode}_exam.docx")
                    )
                )
            }
            "analytics.pdf" -> {
                val results = repository.getResultsForQuizOnce(quiz.id)
                val analytics = AnalyticsCalculator.compute(quiz, results)
                val bytes = TemplateExporter.renderAnalyticsPdfBytes(quiz, analytics, results)
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/pdf",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_analytics_report.pdf")
                    )
                )
            }
            "results.csv" -> {
                val results = repository.getResultsForQuizOnce(quiz.id)
                val bytes = TemplateExporter.renderAnalyticsCsvBytes(quiz, results)
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "text/csv; charset=utf-8",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_grades.csv")
                    )
                )
            }
            "template.xlsx" -> {
                val bytes = ExamSpreadsheetCodec.renderTemplateXlsxBytes(quiz)
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_${quiz.templateCode}_questions_template.xlsx")
                    )
                )
            }
            "template.csv" -> {
                val bytes = ExamSpreadsheetCodec.renderTemplateCsvBytes(quiz)
                HttpResponse(
                    statusCode = 200,
                    statusText = "OK",
                    contentType = "text/csv; charset=utf-8",
                    body = bytes,
                    extraHeaders = mapOf(
                        "Content-Disposition" to HostSecurity.attachmentDisposition("${slug}_${quiz.templateCode}_questions_template.csv")
                    )
                )
            }
            else -> jsonResponse(404, "Not Found", """{"error":"Unknown quiz action"}""")
        }
    }

    private suspend fun handleQuizPostSubRoute(path: String, bodyText: String, bodyBytes: ByteArray): HttpResponse {
        val segments = path.removePrefix("/api/quizzes/").split("/")
        if (segments.size != 2) {
            return jsonResponse(404, "Not Found", """{"error":"Unknown quiz action"}""")
        }
        val quizId = URLDecoder.decode(segments[0], "UTF-8")
        val action = segments[1]
        if (action == "update") {
            return handleCreateOrUpdateQuiz(existingId = quizId, rawBody = bodyText)
        }
        if (action == "delete") {
            return handleDeleteQuiz(quizId)
        }
        if (action != "import-spreadsheet") {
            return jsonResponse(404, "Not Found", """{"error":"Unknown quiz action"}""")
        }
        val quiz = repository.getQuizById(quizId)
            ?: return jsonResponse(404, "Not Found", """{"error":"Quiz not found"}""")
        val customTypes = repository.getAllCustomQuestionTypesOnce()
        val parsed = ExamSpreadsheetCodec.parseSpreadsheetBytes(
            bytes = bodyBytes,
            currentQuiz = quiz,
            availableCustomTypes = customTypes
        )
        return parsed.fold(
            onSuccess = { imported ->
                val saveRes = repository.updateQuiz(imported.updatedQuiz)
                saveRes.fold(
                    onSuccess = {
                        val refreshed = repository.getQuizById(quiz.id) ?: imported.updatedQuiz
                        val respJson = JSONObject().apply {
                            put("importedCount", imported.importedCount)
                            put("writtenPromptCount", imported.writtenPromptCount)
                            put("quiz", quizToJsonObj(refreshed))
                        }.toString()
                        jsonResponse(200, "OK", respJson)
                    },
                    onFailure = { err ->
                        jsonResponse(500, "Error", JSONObject().put("error", err.message ?: "Failed to update quiz").toString())
                    }
                )
            },
            onFailure = { err ->
                jsonResponse(400, "Bad Request", JSONObject().put("error", err.message ?: "Invalid spreadsheet").toString())
            }
        )
    }

    private fun customTypesToJson(list: List<CustomQuestionType>): String {
        val arr = JSONArray()
        list.forEach { arr.put(customTypeToJsonObj(it)) }
        return arr.toString()
    }

    private fun customTypeToJsonObj(def: CustomQuestionType): JSONObject = JSONObject().apply {
        put("id", def.id)
        put("name", def.name)
        put("optionLabels", JSONArray(def.sanitizedOptions()))
        put("allowMultiple", def.allowMultiple)
        put("createdAtMillis", def.createdAtMillis)
    }

    private suspend fun handleResultImageRoute(path: String): HttpResponse {
        val segments = path.removePrefix("/api/results/").split("/")
        if (segments.size != 2 || segments[1] != "image") {
            return jsonResponse(404, "Not Found", """{"error":"Invalid result resource path"}""")
        }
        val resultId = URLDecoder.decode(segments[0], "UTF-8")
        val result = repository.getResultById(resultId)
            ?: return jsonResponse(404, "Not Found", """{"error":"Result not found"}""")
        val imgFile = java.io.File(result.sheetImagePath)
        if (result.sheetImagePath.isBlank() || !imgFile.exists()) {
            return jsonResponse(404, "Not Found", """{"error":"No captured sheet image"}""")
        }
        val bytes = imgFile.readBytes()
        return HttpResponse(
            statusCode = 200,
            statusText = "OK",
            contentType = "image/jpeg",
            body = bytes
        )
    }

    private fun recordLog(log: ServerRequestLog) {
        _state.update { cur ->
            val updatedLogs = (listOf(log) + cur.recentLogs).take(25)
            cur.copy(
                requestsServed = cur.requestsServed + 1,
                recentLogs = updatedLogs
            )
        }
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
        val bodyBytes: ByteArray
    )

    private data class HttpResponse(
        val statusCode: Int,
        val statusText: String,
        val contentType: String,
        val body: ByteArray,
        val extraHeaders: Map<String, String> = emptyMap()
    )

    private fun jsonResponse(statusCode: Int, statusText: String, json: String): HttpResponse =
        HttpResponse(
            statusCode = statusCode,
            statusText = statusText,
            contentType = "application/json; charset=utf-8",
            body = json.toByteArray(Charsets.UTF_8)
        )

    private fun writeHttpResponse(output: OutputStream, response: HttpResponse) {
        val headerBuilder = StringBuilder()
        headerBuilder.append("HTTP/1.1 ${response.statusCode} ${response.statusText}\r\n")
        headerBuilder.append("Content-Type: ${response.contentType}\r\n")
        headerBuilder.append("Content-Length: ${response.body.size}\r\n")
        headerBuilder.append("Cache-Control: no-store\r\n")
        headerBuilder.append("X-Content-Type-Options: nosniff\r\n")
        headerBuilder.append("Connection: close\r\n")
        for ((k, v) in response.extraHeaders) {
            headerBuilder.append("${HostSecurity.sanitizeHeaderValue(k)}: ${HostSecurity.sanitizeHeaderValue(v)}\r\n")
        }
        headerBuilder.append("\r\n")
        output.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))
        output.write(response.body)
        output.flush()
    }

    private fun parseHttpRequest(input: BufferedInputStream): HttpRequest? {
        val headerBytes = ByteArrayOutputStream()
        var matchState = 0
        while (true) {
            val b = input.read()
            if (b == -1) {
                if (headerBytes.size() == 0) return null
                break
            }
            headerBytes.write(b)
            if (headerBytes.size() > 64 * 1024) return null
            matchState = when {
                matchState == 0 && b == '\r'.code -> 1
                matchState == 1 && b == '\n'.code -> 2
                matchState == 2 && b == '\r'.code -> 3
                matchState == 3 && b == '\n'.code -> break
                b == '\r'.code -> 1
                else -> 0
            }
        }

        val headerStr = headerBytes.toString("UTF-8")
        val lines = headerStr.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val requestParts = lines.first().split(" ")
        if (requestParts.size < 2) return null

        val method = requestParts[0].uppercase(Locale.US)
        val rawTarget = requestParts[1]
        val qIdx = rawTarget.indexOf('?')
        val path = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
        val queryString = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""
        val queryParams = parseQueryString(queryString)

        val headers = linkedMapOf<String, String>()
        for (i in 1 until lines.size) {
            val colon = lines[i].indexOf(':')
            if (colon > 0) {
                val key = lines[i].substring(0, colon).trim().lowercase(Locale.US)
                val value = lines[i].substring(colon + 1).trim()
                headers[key] = value
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 4 * 1024 * 1024) ?: 0
        val bodyBytes = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var readTotal = 0
            while (readTotal < contentLength) {
                val count = input.read(buf, readTotal, contentLength - readTotal)
                if (count < 0) throw EOFException("Unexpected end of HTTP body")
                readTotal += count
            }
            buf
        } else {
            ByteArray(0)
        }
        val body = if (bodyBytes.isNotEmpty()) String(bodyBytes, Charsets.UTF_8) else ""

        return HttpRequest(method, path, queryParams, headers, body, bodyBytes)
    }

    private fun parseQueryString(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        for (pair in query.split("&")) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val k = if (eq >= 0) pair.substring(0, eq) else pair
            val v = if (eq >= 0) pair.substring(eq + 1) else ""
            // Skip malformed pairs such as "%zz" instead of failing the whole request.
            val key = runCatching { URLDecoder.decode(k, "UTF-8") }.getOrNull() ?: continue
            val value = runCatching { URLDecoder.decode(v, "UTF-8") }.getOrNull() ?: continue
            result[key] = value
        }
        return result
    }

    private fun quizzesToJson(quizzes: List<QuizTemplate>): String {
        val arr = JSONArray()
        quizzes.forEach { arr.put(quizToJsonObj(it)) }
        return arr.toString()
    }

    private fun quizToJsonObj(q: QuizTemplate): JSONObject {
        val keyObj = JSONObject()
        q.answerKey.forEach { (k, v) -> keyObj.put(k, JSONArray(v)) }
        val typesObj = JSONObject()
        q.questionTypes.forEach { (k, v) -> typesObj.put(k, v) }
        val textKeysObj = JSONObject()
        q.textAnswerKeys.forEach { (k, v) -> textKeysObj.put(k, v) }
        val customDefsObj = JSONObject()
        q.customTypeDefs.forEach { (cid, def) ->
            customDefsObj.put(
                cid,
                JSONObject().apply {
                    put("id", def.id)
                    put("name", def.name)
                    put("optionLabels", JSONArray(def.sanitizedOptions()))
                    put("allowMultiple", def.allowMultiple)
                    put("createdAtMillis", def.createdAtMillis)
                }
            )
        }
        val contentsObj = JSONObject()
        q.questionContents.forEach { (k, c) ->
            val optsObj = JSONObject()
            c.optionTexts.forEach { (ok, ov) -> optsObj.put(ok, ov) }
            contentsObj.put(
                k,
                JSONObject().apply {
                    put("prompt", c.prompt)
                    put("optionTexts", optsObj)
                }
            )
        }
        val placementsObj = JSONObject()
        q.labelPlacements.forEach { (id, zone) -> placementsObj.put(id.name, zone.name) }
        val omrCfg = q.effectiveOmrFieldConfig()
        val omrCfgObj = JSONObject().apply {
            put("showTitle", omrCfg.showTitle)
            put("showSchoolName", omrCfg.showSchoolName)
            put("showCode", omrCfg.showCode)
            put("showSubject", omrCfg.showSubject)
            put("showCurriculum", omrCfg.showCurriculum)
            put("showExamTime", omrCfg.showExamTime)
            put("showQuestionSummary", omrCfg.showQuestionSummary)
            put("showStudentName", omrCfg.showStudentName)
            put("showStudentId", omrCfg.showStudentId)
            put("showScoreBox", omrCfg.showScoreBox)
            put("showColumnHeaders", omrCfg.showColumnHeaders)
            put("showQuestionNumbers", omrCfg.showQuestionNumbers)
            put("showBubbleLetters", omrCfg.showBubbleLetters)
            put("customTitleLabel", omrCfg.customTitleLabel)
            put("customNameLabel", omrCfg.customNameLabel)
            put("customIdLabel", omrCfg.customIdLabel)
            put("customScoreLabel", omrCfg.customScoreLabel)
        }
        return JSONObject().apply {
            put("id", q.id)
            put("title", q.title)
            put("schoolName", q.schoolName)
            put("subject", q.subject)
            put("curriculum", q.curriculum)
            put("examTime", q.examTime)
            put("questionCount", q.questionCount)
            put("choicesPerQuestion", q.choicesPerQuestion)
            put("columnsCount", q.columnsCount)
            put("examPageCount", q.examPageCount)
            put("examColumnCount", q.examColumnCount)
            put("omrWidthCm", q.omrWidthCm.toDouble())
            put("omrPlacement", q.omrPlacement)
            put("omrFieldConfig", omrCfgObj)
            put("labelPlacements", placementsObj)
            put("scoringMode", q.scoringMode)
            put("scoringModeLabel", q.scoringModeEnum().label)
            put("pointsPerQuestion", q.pointsPerQuestion)
            put("maxScore", q.maxScore())
            put("templateCode", q.templateCode)
            put("studentCount", q.studentCount)
            put("hasMultiAnswer", q.hasMultiAnswerQuestions())
            put("hasMixedTypes", q.hasMixedQuestionTypes())
            put("writtenQuestionsCount", q.writtenQuestionsCount())
            put("answerKey", keyObj)
            put("questionTypes", typesObj)
            put("textAnswerKeys", textKeysObj)
            put("customTypeDefs", customDefsObj)
            put("questionContents", contentsObj)
            put("createdAtMillis", q.createdAtMillis)
            put("updatedAtMillis", q.updatedAtMillis)
        }
    }

    private fun resultsToJson(results: List<ScanResult>): String {
        val arr = JSONArray()
        results.forEach { r ->
            val ansObj = JSONObject()
            r.answers.forEach { (k, v) -> ansObj.put(k, JSONArray(v)) }
            val textAnsObj = JSONObject()
            r.textAnswers.forEach { (k, v) -> textAnsObj.put(k, v) }
            val hasImg = r.sheetImagePath.isNotBlank() && java.io.File(r.sheetImagePath).exists()
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("quizId", r.quizId)
                    put("quizTitle", r.quizTitle)
                    put("studentName", r.studentName)
                    put("studentCode", r.studentCode)
                    put("classId", r.classId)
                    put("className", r.className)
                    put("score", r.score)
                    put("maxScore", r.maxScore)
                    put("percentage", r.percentage)
                    put("correctCount", r.correctCount)
                    put("partialCount", r.partialCount)
                    put("wrongCount", r.wrongCount)
                    put("blankCount", r.blankCount)
                    put("confidence", r.confidence)
                    put("answers", ansObj)
                    put("textAnswers", textAnsObj)
                    put("hasSheetImage", hasImg)
                    put("scannedAtMillis", r.scannedAtMillis)
                }
            )
        }
        return arr.toString()
    }

    private fun analyticsToJson(a: QuizAnalytics): String {
        val bucketsArr = JSONArray()
        a.buckets.forEach { b ->
            bucketsArr.put(JSONObject().put("label", b.label).put("count", b.count))
        }
        val statsArr = JSONArray()
        a.questionStats.forEach { s ->
            val optCounts = JSONObject()
            s.optionCounts.forEach { (k, v) -> optCounts.put(k, v) }
            statsArr.put(
                JSONObject().apply {
                    put("questionNumber", s.questionNumber)
                    put("questionType", s.questionType.name)
                    put("customTypeName", s.customTypeName ?: JSONObject.NULL)
                    put("correctOptions", JSONArray(s.correctOptions))
                    put("correctRate", s.correctRate)
                    put("optionCounts", optCounts)
                    put("blankCount", s.blankCount)
                    put("topDistractor", s.topDistractor ?: JSONObject.NULL)
                }
            )
        }
        return JSONObject().apply {
            put("totalStudents", a.totalStudents)
            put("meanPercentage", a.meanPercentage)
            put("medianPercentage", a.medianPercentage)
            put("highestPercentage", a.highestPercentage)
            put("lowestPercentage", a.lowestPercentage)
            put("stdDeviation", a.stdDeviation)
            put("passRate", a.passRate)
            put("buckets", bucketsArr)
            put("questionStats", statsArr)
        }.toString()
    }

    companion object {
        /** Further connections are closed straight away while this many are being served. */
        private const val MAX_CONCURRENT_CLIENTS = 16

        fun discoverHostIpAddresses(): List<HostInterfaceInfo> {
            val found = mutableListOf<HostInterfaceInfo>()
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                while (ifaces.hasMoreElements()) {
                    val ni = ifaces.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    val addrs = ni.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            val name = ni.name.lowercase(Locale.US)
                            val label = when {
                                name.startsWith("wlan") -> "Wi-Fi ($name)"
                                name.startsWith("ap") || name.startsWith("swlan") -> "Hotspot ($name)"
                                name.startsWith("eth") -> "Ethernet ($name)"
                                name.startsWith("rndis") || name.startsWith("usb") -> "USB Tethering ($name)"
                                else -> "LAN ($name)"
                            }
                            found.add(
                                HostInterfaceInfo(
                                    interfaceName = ni.name,
                                    ipAddress = ip,
                                    isLoopback = false,
                                    displayLabel = label
                                )
                            )
                        }
                    }
                }
            }
            val sorted = found.sortedBy {
                when {
                    it.interfaceName.startsWith("wlan") -> 0
                    it.interfaceName.startsWith("ap") || it.interfaceName.startsWith("swlan") -> 1
                    it.interfaceName.startsWith("eth") -> 2
                    else -> 3
                }
            }.toMutableList()
            sorted.add(
                HostInterfaceInfo(
                    interfaceName = "lo",
                    ipAddress = "127.0.0.1",
                    isLoopback = true,
                    displayLabel = "Local / USB ADB Forward"
                )
            )
            return sorted
        }
    }
}
