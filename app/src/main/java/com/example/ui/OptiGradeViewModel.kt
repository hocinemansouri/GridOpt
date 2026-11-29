package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.analytics.AnalyticsCalculator
import com.example.data.local.JsonMapCodec
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.model.AppThemeMode
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.QuestionType
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.data.model.ScoringMode
import com.example.i18n.formatArabicNumerals
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.ExamVersionGenerator
import com.example.omr.ExportOutcome
import com.example.omr.ImportedExamResult
import com.example.omr.OmrGrader
import com.example.omr.OmrScanOutput
import com.example.omr.OmrScannerEngine
import com.example.omr.ParsedRosterPreview
import com.example.omr.RosterSpreadsheetCodec
import com.example.omr.ScanStatus
import com.example.omr.SheetSpec
import com.example.omr.TemplateExporter
import com.example.server.HostServerState
import com.example.server.MobileHostServer
import com.example.ui.config.UiConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.util.Locale
import java.util.UUID

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class BatchItemStatus {
    QUEUED,
    PROCESSING,
    READY,
    NEEDS_CHECK,
    FAILED
}

data class BatchScanQueueItem(
    val id: String,
    val quiz: QuizTemplate,
    val sequenceNumber: Int,
    val status: BatchItemStatus = BatchItemStatus.QUEUED,
    val scanOutput: OmrScanOutput? = null,
    val previewBitmap: Bitmap? = null,
    val annotatedBitmap: Bitmap? = null,
    val editableAnswers: Map<Int, List<String>> = emptyMap(),
    val editableTextAnswers: Map<Int, String> = emptyMap(),
    val croppedTextBoxes: Map<Int, Bitmap> = emptyMap(),
    val studentName: String = "",
    val studentCode: String = "",
    val classId: String = "",
    val className: String = "",
    val studentId: String = "",
    val score: Double = 0.0,
    val maxScore: Double = 0.0,
    val percentage: Double = 0.0,
    val errorMessage: String? = null,
    val capturedAtMillis: Long = System.currentTimeMillis()
)

data class PendingScanReview(
    val quiz: QuizTemplate,
    val scanOutput: OmrScanOutput,
    val previewBitmap: Bitmap?,
    val editableAnswers: Map<Int, List<String>>,
    val editableTextAnswers: Map<Int, String> = emptyMap(),
    val croppedTextBoxes: Map<Int, Bitmap> = emptyMap(),
    val annotatedBitmap: Bitmap? = null,
    val studentName: String = "",
    val studentCode: String = "",
    val classId: String = "",
    val className: String = "",
    val studentId: String = "",
    val batchItemId: String? = null
)

class OptiGradeViewModel(
    private val appContext: Context,
    private val repository: LocalOptiGradeRepository,
    private val hostServer: MobileHostServer
) : ViewModel() {

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _isArabic = MutableStateFlow(
        prefs.getBoolean(KEY_IS_ARABIC, Locale.getDefault().language == "ar")
    )
    val isArabic: StateFlow<Boolean> = _isArabic.asStateFlow()

    private val _arabicNumeralStyle = MutableStateFlow(
        ArabicNumeralStyle.fromRaw(prefs.getString(KEY_ARABIC_NUMERAL_STYLE, ArabicNumeralStyle.WESTERN.name))
    )
    val arabicNumeralStyle: StateFlow<ArabicNumeralStyle> = _arabicNumeralStyle.asStateFlow()

    private val _themeMode = MutableStateFlow(
        AppThemeMode.fromRaw(prefs.getString(KEY_THEME_MODE, AppThemeMode.LIGHT.name))
    )
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _defaultScoringMode = MutableStateFlow(
        ScoringMode.fromRaw(prefs.getString(KEY_DEFAULT_SCORING, ScoringMode.PARTIAL_CREDIT.name))
    )
    val defaultScoringMode: StateFlow<ScoringMode> = _defaultScoringMode.asStateFlow()

    private val _defaultPointsPerQuestion = MutableStateFlow(
        prefs.getFloat(KEY_DEFAULT_POINTS, 1.0f).toDouble().coerceIn(0.25, 100.0)
    )
    val defaultPointsPerQuestion: StateFlow<Double> = _defaultPointsPerQuestion.asStateFlow()

    private val _defaultSchoolName = MutableStateFlow(
        prefs.getString(KEY_SCHOOL_NAME, "").orEmpty()
    )
    val defaultSchoolName: StateFlow<String> = _defaultSchoolName.asStateFlow()

    private val _defaultSubject = MutableStateFlow(
        prefs.getString(KEY_DEFAULT_SUBJECT, "").orEmpty()
    )
    val defaultSubject: StateFlow<String> = _defaultSubject.asStateFlow()

    private val _defaultCurriculum = MutableStateFlow(
        prefs.getString(KEY_DEFAULT_CURRICULUM, "").orEmpty()
    )
    val defaultCurriculum: StateFlow<String> = _defaultCurriculum.asStateFlow()

    private val _defaultExamTime = MutableStateFlow(
        resolveInitialExamTime(
            saved = prefs.getString(KEY_EXAM_TIME, null),
            arabic = _isArabic.value
        )
    )
    val defaultExamTime: StateFlow<String> = _defaultExamTime.asStateFlow()

    private val _examTimePresets = MutableStateFlow(
        loadExamTimePresets(
            rawJson = prefs.getString(KEY_EXAM_TIME_PRESETS, null),
            arabic = _isArabic.value
        )
    )
    val examTimePresets: StateFlow<List<String>> = _examTimePresets.asStateFlow()

    private val _defaultExamLayout = MutableStateFlow(
        JsonMapCodec.decodeExamLayoutTemplate(prefs.getString(KEY_DEFAULT_EXAM_LAYOUT, null))
    )
    val defaultExamLayout: StateFlow<ExamLayoutTemplate?> = _defaultExamLayout.asStateFlow()

    private val _savedLayoutTemplates = MutableStateFlow(
        JsonMapCodec.decodeExamLayoutTemplateList(prefs.getString(KEY_SAVED_LAYOUT_TEMPLATES, null))
    )
    val savedLayoutTemplates: StateFlow<List<ExamLayoutTemplate>> = _savedLayoutTemplates.asStateFlow()

    val hostState: StateFlow<HostServerState> = hostServer.state

    val customTypesState: StateFlow<List<CustomQuestionType>> = repository.observeCustomQuestionTypes()
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing custom question types", error)
            emit(emptyList())
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = emptyList()
        )

    val quizzesState: StateFlow<UiState<List<QuizTemplate>>> = repository.observeQuizzes()
        .map<List<QuizTemplate>, UiState<List<QuizTemplate>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local quizzes", error)
            emit(UiState.Error(error.localizedMessage ?: "Failed to load local quizzes"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val resultsState: StateFlow<UiState<List<ScanResult>>> = repository.observeResults()
        .map<List<ScanResult>, UiState<List<ScanResult>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing local results", error)
            emit(UiState.Error(error.localizedMessage ?: "Failed to load student results"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _selectedQuizId = MutableStateFlow<String?>(null)
    val selectedQuiz: StateFlow<QuizTemplate?> = combine(quizzesState, _selectedQuizId) { qState, selId ->
        val list = (qState as? UiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == selId } ?: list.firstOrNull()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    val selectedAnalytics: StateFlow<QuizAnalytics?> = combine(selectedQuiz, resultsState) { quiz, rState ->
        val res = (rState as? UiState.Success)?.data.orEmpty()
        quiz?.let { AnalyticsCalculator.compute(it, res) }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    val classesState: StateFlow<UiState<List<SchoolClass>>> = repository.observeClasses()
        .map<List<SchoolClass>, UiState<List<SchoolClass>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing classes", error)
            emit(UiState.Error(error.localizedMessage ?: "Failed to load classes"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val studentsState: StateFlow<UiState<List<RosterStudent>>> = repository.observeStudents()
        .map<List<RosterStudent>, UiState<List<RosterStudent>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing students", error)
            emit(UiState.Error(error.localizedMessage ?: "Failed to load students"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _selectedClassId = MutableStateFlow<String?>(null)
    val selectedClass: StateFlow<SchoolClass?> = combine(classesState, _selectedClassId) { cState, selId ->
        val list = (cState as? UiState.Success)?.data.orEmpty()
        if (selId == null) null else list.firstOrNull { it.id == selId }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    private val _selectedRosterStudentId = MutableStateFlow<String?>(null)
    val selectedRosterStudent: StateFlow<RosterStudent?> = combine(studentsState, _selectedRosterStudentId) { sState, stId ->
        val list = (sState as? UiState.Success)?.data.orEmpty()
        if (stId == null) null else list.firstOrNull { it.id == stId }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    private val _pendingReview = MutableStateFlow<PendingScanReview?>(null)
    val pendingReview: StateFlow<PendingScanReview?> = _pendingReview.asStateFlow()

    private val _isBatchMode = MutableStateFlow(false)
    val isBatchMode: StateFlow<Boolean> = _isBatchMode.asStateFlow()

    private val _batchAutoAssignRoster = MutableStateFlow(true)
    val batchAutoAssignRoster: StateFlow<Boolean> = _batchAutoAssignRoster.asStateFlow()

    private val _batchQueue = MutableStateFlow<List<BatchScanQueueItem>>(emptyList())
    val batchQueue: StateFlow<List<BatchScanQueueItem>> = _batchQueue.asStateFlow()

    private val _lastBatchCapturedSeq = MutableStateFlow(0)
    val lastBatchCapturedSeq: StateFlow<Int> = _lastBatchCapturedSeq.asStateFlow()

    private var nextBatchSequence = 1
    private val batchJobChannel = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _latestExport = MutableStateFlow<ExportOutcome?>(null)
    val latestExport: StateFlow<ExportOutcome?> = _latestExport.asStateFlow()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
        when (key) {
            KEY_SCHOOL_NAME -> _defaultSchoolName.value = sp.getString(KEY_SCHOOL_NAME, "").orEmpty()
            KEY_DEFAULT_SUBJECT -> _defaultSubject.value = sp.getString(KEY_DEFAULT_SUBJECT, "").orEmpty()
            KEY_DEFAULT_CURRICULUM -> _defaultCurriculum.value = sp.getString(KEY_DEFAULT_CURRICULUM, "").orEmpty()
            KEY_EXAM_TIME -> _defaultExamTime.value = resolveInitialExamTime(
                saved = sp.getString(KEY_EXAM_TIME, null),
                arabic = _isArabic.value
            )
            KEY_EXAM_TIME_PRESETS -> _examTimePresets.value = loadExamTimePresets(
                rawJson = sp.getString(KEY_EXAM_TIME_PRESETS, null),
                arabic = _isArabic.value
            )
            KEY_DEFAULT_SCORING -> _defaultScoringMode.value = ScoringMode.fromRaw(
                sp.getString(KEY_DEFAULT_SCORING, ScoringMode.PARTIAL_CREDIT.name)
            )
            KEY_DEFAULT_POINTS -> _defaultPointsPerQuestion.value =
                sp.getFloat(KEY_DEFAULT_POINTS, 1.0f).toDouble().coerceIn(0.25, 100.0)
            KEY_DEFAULT_EXAM_LAYOUT -> _defaultExamLayout.value =
                JsonMapCodec.decodeExamLayoutTemplate(sp.getString(KEY_DEFAULT_EXAM_LAYOUT, null))
            KEY_SAVED_LAYOUT_TEMPLATES -> _savedLayoutTemplates.value =
                JsonMapCodec.decodeExamLayoutTemplateList(sp.getString(KEY_SAVED_LAYOUT_TEMPLATES, null))
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        viewModelScope.launch {
            for (job in batchJobChannel) {
                try {
                    job()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "Sequential batch processing item failed", t)
                }
            }
        }
    }

    fun toggleLanguage() {
        setLanguage(!_isArabic.value)
    }

    fun setLanguage(arabic: Boolean) {
        _isArabic.value = arabic
        val mappedTime = mapStandardExamTime(_defaultExamTime.value, arabic)
        val editor = prefs.edit().putBoolean(KEY_IS_ARABIC, arabic)
        if (mappedTime != null) {
            _defaultExamTime.value = mappedTime
            editor.putString(KEY_EXAM_TIME, mappedTime)
        }
        if (!prefs.contains(KEY_EXAM_TIME_PRESETS)) {
            _examTimePresets.value = defaultExamTimePresetsFor(arabic)
        }
        editor.apply()
    }

    fun setArabicNumeralStyle(style: ArabicNumeralStyle) {
        _arabicNumeralStyle.value = style
        prefs.edit().putString(KEY_ARABIC_NUMERAL_STYLE, style.name).apply()
    }

    fun setThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun toggleLightDarkTheme(currentlyDark: Boolean) {
        setThemeMode(if (currentlyDark) AppThemeMode.LIGHT else AppThemeMode.DARK)
    }

    fun updateDefaultQuizSettings(scoringMode: ScoringMode, pointsPerQuestion: Double) {
        val clampedPts = pointsPerQuestion.coerceIn(0.25, 100.0)
        _defaultScoringMode.value = scoringMode
        _defaultPointsPerQuestion.value = clampedPts
        prefs.edit()
            .putString(KEY_DEFAULT_SCORING, scoringMode.name)
            .putFloat(KEY_DEFAULT_POINTS, clampedPts.toFloat())
            .apply()
    }

    fun updateExamHeaderDefaults(
        schoolName: String,
        subject: String,
        examTime: String,
        curriculum: String = _defaultCurriculum.value
    ) {
        val cleanSchool = schoolName.take(80)
        val cleanSubject = subject.take(80)
        val cleanCurriculum = curriculum.take(120)
        val cleanTime = examTime.take(40)
        _defaultSchoolName.value = cleanSchool
        _defaultSubject.value = cleanSubject
        _defaultCurriculum.value = cleanCurriculum
        _defaultExamTime.value = cleanTime
        prefs.edit()
            .putString(KEY_SCHOOL_NAME, cleanSchool)
            .putString(KEY_DEFAULT_SUBJECT, cleanSubject)
            .putString(KEY_DEFAULT_CURRICULUM, cleanCurriculum)
            .putString(KEY_EXAM_TIME, cleanTime)
            .apply()
    }

    fun addExamTimePreset(rawPreset: String) {
        val clean = rawPreset.trim().take(40)
        if (clean.isEmpty()) return
        val updated = (_examTimePresets.value + clean).distinct().take(12)
        _examTimePresets.value = updated
        _defaultExamTime.value = clean
        prefs.edit()
            .putString(KEY_EXAM_TIME_PRESETS, JSONArray(updated).toString())
            .putString(KEY_EXAM_TIME, clean)
            .apply()
    }

    fun removeExamTimePreset(preset: String) {
        val updated = _examTimePresets.value.filterNot { it == preset }
        _examTimePresets.value = updated
        prefs.edit()
            .putString(KEY_EXAM_TIME_PRESETS, JSONArray(updated).toString())
            .apply()
    }

    fun resetExamTimePresets() {
        val defaults = defaultExamTimePresetsFor(_isArabic.value)
        _examTimePresets.value = defaults
        val defaultTime = defaultExamTimeFor(_isArabic.value)
        _defaultExamTime.value = defaultTime
        prefs.edit()
            .remove(KEY_EXAM_TIME_PRESETS)
            .putString(KEY_EXAM_TIME, defaultTime)
            .apply()
    }

    fun saveCustomQuestionType(customType: CustomQuestionType, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.saveCustomQuestionType(customType)
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = if (_isArabic.value) {
                    "تم حفظ نوع السؤال المخصص"
                } else {
                    "Custom question type saved"
                }
                onComplete()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to save custom type"
            }
        }
    }

    fun deleteCustomQuestionType(typeId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteCustomQuestionType(typeId)
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = if (_isArabic.value) {
                    "تم حذف نوع السؤال المخصص"
                } else {
                    "Custom question type deleted"
                }
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to delete custom type"
            }
        }
    }

    fun selectQuiz(quizId: String) {
        _selectedQuizId.value = quizId
    }

    fun selectClass(classId: String?) {
        _selectedClassId.value = classId
        val st = selectedRosterStudent.value
        if (st != null && classId != null && st.classId != classId) {
            _selectedRosterStudentId.value = null
        }
    }

    fun selectRosterStudent(studentId: String?) {
        _selectedRosterStudentId.value = studentId
        val st = (studentsState.value as? UiState.Success)?.data?.firstOrNull { it.id == studentId }
        if (st != null) {
            _selectedClassId.value = st.classId
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearLatestExport() {
        _latestExport.value = null
    }

    fun startHostServer(port: Int, pinEnabled: Boolean, pinCode: String) {
        val result = hostServer.start(port = port, pinEnabled = pinEnabled, pinCode = pinCode)
        result.onSuccess { boundPort ->
            val lanIp = hostServer.state.value.interfaces.firstOrNull { !it.isLoopback }?.ipAddress ?: "127.0.0.1"
            _statusMessage.value = "Mobile host live at http://$lanIp:$boundPort"
        }.onFailure { err ->
            _statusMessage.value = err.localizedMessage ?: "Could not start mobile host"
        }
    }

    fun stopHostServer() {
        hostServer.stop()
        _statusMessage.value = "Mobile host stopped"
    }

    fun updateHostPin(pinEnabled: Boolean, pinCode: String) {
        hostServer.updatePinConfig(pinEnabled, pinCode)
    }

    fun refreshHostInterfaces() {
        hostServer.refreshInterfaces()
    }

    fun saveDefaultExamLayout(layout: ExamLayoutTemplate, notify: Boolean = true) {
        val clean = layout.copy(
            id = "default",
            name = layout.name.trim().ifBlank { if (_isArabic.value) "التخطيط الافتراضي" else "Default Layout" },
            updatedAtMillis = System.currentTimeMillis()
        )
        _defaultExamLayout.value = clean
        prefs.edit().putString(KEY_DEFAULT_EXAM_LAYOUT, JsonMapCodec.encodeExamLayoutTemplate(clean)).apply()
        if (notify) {
            _statusMessage.value = if (_isArabic.value) {
                "تم حفظ تنسيق الصفحة كافتراضي للاختبارات القادمة"
            } else {
                "Layout saved as default for upcoming exams"
            }
        }
    }

    fun clearDefaultExamLayout() {
        _defaultExamLayout.value = null
        prefs.edit().remove(KEY_DEFAULT_EXAM_LAYOUT).apply()
        _statusMessage.value = if (_isArabic.value) {
            "تم مسح التخطيط الافتراضي"
        } else {
            "Default exam layout reset"
        }
    }

    fun saveReusableLayoutTemplate(
        name: String,
        fromQuiz: QuizTemplate,
        alsoSetDefault: Boolean = false
    ) {
        val cleanName = name.trim().take(60).ifBlank {
            if (_isArabic.value) "قالب تخطيط" else "Layout Template"
        }
        val newTemplate = fromQuiz.toLayoutTemplate(
            id = UUID.randomUUID().toString(),
            name = cleanName
        )
        val existing = _savedLayoutTemplates.value
            .filterNot { it.name.equals(cleanName, ignoreCase = true) }
        val updated = (listOf(newTemplate) + existing).take(24)
        _savedLayoutTemplates.value = updated
        val editor = prefs.edit()
            .putString(KEY_SAVED_LAYOUT_TEMPLATES, JsonMapCodec.encodeExamLayoutTemplateList(updated))
        if (alsoSetDefault) {
            val def = newTemplate.copy(id = "default")
            _defaultExamLayout.value = def
            editor.putString(KEY_DEFAULT_EXAM_LAYOUT, JsonMapCodec.encodeExamLayoutTemplate(def))
        }
        editor.apply()
        _statusMessage.value = if (_isArabic.value) {
            "تم حفظ القالب: $cleanName"
        } else {
            "Saved layout template: $cleanName"
        }
    }

    fun deleteReusableLayoutTemplate(templateId: String) {
        val updated = _savedLayoutTemplates.value.filterNot { it.id == templateId }
        _savedLayoutTemplates.value = updated
        prefs.edit()
            .putString(KEY_SAVED_LAYOUT_TEMPLATES, JsonMapCodec.encodeExamLayoutTemplateList(updated))
            .apply()
        _statusMessage.value = if (_isArabic.value) "تم حذف القالب" else "Layout template deleted"
    }

    fun applyLayoutToAllExams(layout: ExamLayoutTemplate, onComplete: (Int) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val allQuizzes = repository.getAllQuizzesOnce()
            var updatedCount = 0
            for (q in allQuizzes) {
                val res = repository.updateQuiz(q.applyingLayout(layout))
                if (res.isSuccess) updatedCount++
            }
            _isBusy.value = false
            _statusMessage.value = if (_isArabic.value) {
                formatArabicNumerals("تم تطبيق التخطيط على $updatedCount اختبارات", _arabicNumeralStyle.value)
            } else {
                "Applied layout to $updatedCount exam(s)"
            }
            onComplete(updatedCount)
        }
    }

    fun saveExamLayout(
        quiz: QuizTemplate,
        setAsDefaultForUpcoming: Boolean,
        onComplete: (QuizTemplate) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val normalized = quiz.copy(
                schoolName = quiz.schoolName.ifBlank { _defaultSchoolName.value.trim() },
                subject = quiz.subject.ifBlank { _defaultSubject.value.trim() },
                curriculum = quiz.curriculum.ifBlank { _defaultCurriculum.value.trim() },
                examTime = quiz.examTime.ifBlank { _defaultExamTime.value.trim() },
                updatedAtMillis = System.currentTimeMillis()
            )
            val result: Result<QuizTemplate> = if (normalized.id.isBlank()) {
                repository.saveQuiz(normalized).map { newId ->
                    _selectedQuizId.value = newId
                    repository.getQuizById(newId) ?: normalized.copy(id = newId)
                }
            } else {
                repository.updateQuiz(normalized).map {
                    repository.getQuizById(normalized.id) ?: normalized
                }
            }
            if (setAsDefaultForUpcoming && result.isSuccess) {
                val def = normalized.toLayoutTemplate(
                    id = "default",
                    name = if (_isArabic.value) "التخطيط الافتراضي" else "Default Layout"
                )
                _defaultExamLayout.value = def
                prefs.edit().putString(KEY_DEFAULT_EXAM_LAYOUT, JsonMapCodec.encodeExamLayoutTemplate(def)).apply()
            }
            _isBusy.value = false
            result.onSuccess { savedQuiz ->
                _statusMessage.value = if (setAsDefaultForUpcoming) {
                    if (_isArabic.value) "تم حفظ التخطيط وتعيينه كافتراضي للاختبارات القادمة"
                    else "Layout saved & set as default for upcoming exams"
                } else {
                    if (_isArabic.value) "تم حفظ تخطيط الاختبار"
                    else "Exam layout saved"
                }
                onComplete(savedQuiz)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to save exam layout"
            }
        }
    }

    fun saveOrUpdateQuiz(quiz: QuizTemplate, onComplete: (QuizTemplate) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val isNew = quiz.id.isBlank()
            val normalized = quiz.copy(
                schoolName = quiz.schoolName.ifBlank { _defaultSchoolName.value.trim() },
                subject = quiz.subject.ifBlank { _defaultSubject.value.trim() },
                curriculum = quiz.curriculum.ifBlank { _defaultCurriculum.value.trim() },
                examTime = quiz.examTime.ifBlank { _defaultExamTime.value.trim() }
            )
            val result: Result<QuizTemplate> = if (isNew) {
                repository.saveQuiz(normalized).map { newId ->
                    _selectedQuizId.value = newId
                    repository.getQuizById(newId) ?: normalized.copy(id = newId)
                }
            } else {
                repository.updateQuiz(normalized).map {
                    repository.getQuizById(normalized.id) ?: normalized
                }
            }
            _isBusy.value = false
            result.onSuccess { savedQuiz ->
                _statusMessage.value = if (isNew) {
                    if (_isArabic.value) "تم إنشاء نموذج الاختبار" else "Quiz template created"
                } else {
                    if (_isArabic.value) "تم تحديث نموذج الاختبار" else "Quiz template updated"
                }
                onComplete(savedQuiz)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to save quiz"
            }
        }
    }

    fun deleteQuiz(quizId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteQuiz(quizId)
            _isBusy.value = false
            result.onSuccess {
                if (_selectedQuizId.value == quizId) _selectedQuizId.value = null
                if (_pendingReview.value?.quiz?.id == quizId) _pendingReview.value = null
                _batchQueue.value = _batchQueue.value.filterNot { it.quiz.id == quizId }
                _statusMessage.value = if (_isArabic.value) "تم حذف الاختبار ونتائجه" else "Quiz and associated results deleted"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete quiz"
            }
        }
    }

    fun processPhotoUriForGrading(context: Context, uri: Uri, quiz: QuizTemplate) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val bitmap = withContext(Dispatchers.IO) {
                TemplateExporter.decodeSampledBitmapFromUri(context, uri, maxDimensionPx = 1800)
            }
            if (bitmap == null) {
                _isBusy.value = false
                _statusMessage.value = if (_isArabic.value) {
                    "تعذّر فتح الصورة المحددة"
                } else {
                    "Could not open selected image"
                }
                return@launch
            }
            gradeBitmapInternal(bitmap, quiz)
        }
    }

    fun processBitmapForGrading(bitmap: Bitmap, quiz: QuizTemplate) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            gradeBitmapInternal(bitmap, quiz)
        }
    }

    private suspend fun gradeBitmapInternal(bitmap: Bitmap, quiz: QuizTemplate) {
        val spec = SheetSpec.fromQuiz(quiz)
        val bundle = withContext(Dispatchers.Default) {
            val initialOut = OmrScannerEngine.scanBitmap(bitmap, spec)
            if (initialOut.status == ScanStatus.LOCKED_AND_GRADED) {
                val zoneBitmap = OmrScannerEngine.extractAlignedSheetBitmap(bitmap, initialOut, spec)
                val finalOut = if (zoneBitmap != null) {
                    OmrScannerEngine.scanBitmap(zoneBitmap, spec).takeIf {
                        it.status == ScanStatus.LOCKED_AND_GRADED
                    } ?: initialOut
                } else {
                    initialOut
                }
                val displayBmp = if (zoneBitmap != null && finalOut !== initialOut) zoneBitmap else bitmap
                val crops = OmrScannerEngine.cropTextBoxSnapshots(displayBmp, finalOut, spec)
                val annotated = TemplateExporter.renderAnnotatedSheetBitmap(
                    displayBmp, finalOut, quiz, finalOut.detectedAnswers
                )
                Pair(finalOut, Triple(displayBmp, crops, annotated))
            } else {
                Pair(initialOut, Triple(bitmap, emptyMap<Int, Bitmap>(), null))
            }
        }
        _isBusy.value = false
        val (scanOut, visuals) = bundle
        val (displayBmp, crops, annotated) = visuals
        val activeStudent = selectedRosterStudent.value
        val activeCls = selectedClass.value
        if (scanOut.status == ScanStatus.LOCKED_AND_GRADED) {
            _pendingReview.value = PendingScanReview(
                quiz = quiz,
                scanOutput = scanOut,
                previewBitmap = displayBmp,
                editableAnswers = scanOut.detectedAnswers,
                croppedTextBoxes = crops,
                annotatedBitmap = annotated,
                studentName = activeStudent?.fullName.orEmpty(),
                studentCode = activeStudent?.studentCode.orEmpty(),
                classId = activeStudent?.classId ?: activeCls?.id.orEmpty(),
                className = activeStudent?.className ?: activeCls?.name.orEmpty(),
                studentId = activeStudent?.id.orEmpty()
            )
        } else {
            _statusMessage.value = if (_isArabic.value) {
                "تعذّر اكتشاف علامات الزوايا الأربع. ضع الورقة داخل الإطار وحاول مجدداً."
            } else {
                "Could not detect all 4 corner markers. Align sheet inside frame and try again."
            }
        }
    }

    fun setPendingScanFromLiveFrame(quiz: QuizTemplate, scanOut: OmrScanOutput, capturedBitmap: Bitmap?) {
        if (scanOut.status != ScanStatus.LOCKED_AND_GRADED) return
        if (_pendingReview.value != null || _isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            val spec = SheetSpec.fromQuiz(quiz)
            val captured = withContext(Dispatchers.Default) {
                if (capturedBitmap == null) return@withContext null
                val zoneBmp = OmrScannerEngine.extractAlignedSheetBitmap(capturedBitmap, scanOut, spec)
                    ?: return@withContext null
                val zoneScan = OmrScannerEngine.scanBitmap(zoneBmp, spec)
                if (zoneScan.status != ScanStatus.LOCKED_AND_GRADED) return@withContext null
                val crops = OmrScannerEngine.cropTextBoxSnapshots(zoneBmp, zoneScan, spec)
                val annotated = TemplateExporter.renderAnnotatedSheetBitmap(
                    zoneBmp, zoneScan, quiz, zoneScan.detectedAnswers
                )
                Triple(zoneScan, zoneBmp, crops to annotated)
            }
            _isBusy.value = false
            val activeStudent = selectedRosterStudent.value
            val activeCls = selectedClass.value
            if (captured != null) {
                val (zoneScan, zoneBmp, extras) = captured
                val (crops, annotated) = extras
                _pendingReview.value = PendingScanReview(
                    quiz = quiz,
                    scanOutput = zoneScan,
                    previewBitmap = zoneBmp,
                    editableAnswers = zoneScan.detectedAnswers,
                    croppedTextBoxes = crops,
                    annotatedBitmap = annotated,
                    studentName = activeStudent?.fullName.orEmpty(),
                    studentCode = activeStudent?.studentCode.orEmpty(),
                    classId = activeStudent?.classId ?: activeCls?.id.orEmpty(),
                    className = activeStudent?.className ?: activeCls?.name.orEmpty(),
                    studentId = activeStudent?.id.orEmpty()
                )
            }
        }
    }

    fun runSampleScanSimulation(quiz: QuizTemplate) {
        viewModelScope.launch {
            _isBusy.value = true
            val resultBundle = withContext(Dispatchers.Default) {
                val spec = SheetSpec.fromQuiz(quiz)
                val simulatedAnswers = linkedMapOf<Int, List<String>>()
                val simulatedTextAnswers = linkedMapOf<Int, String>()
                for (q in 1..spec.questionCount) {
                    val fmt = quiz.resolveQuestionFormat(q)
                    when {
                        fmt.isTextAnswer -> {
                            val expected = quiz.textAnswerKeys[q.toString()]
                                ?.split('|', ',')
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                                .ifBlank { "Sample Answer" }
                            simulatedAnswers[q] = emptyList()
                            simulatedTextAnswers[q] = when {
                                q == spec.questionCount -> ""
                                q % 6 == 0 -> "Wrong response"
                                else -> expected
                            }
                        }
                        fmt.isYesNo -> {
                            val keyChoices = quiz.answerKey[q.toString()].orEmpty().ifEmpty { listOf("Y") }
                            simulatedAnswers[q] = when {
                                q == spec.questionCount -> emptyList()
                                q % 6 == 0 -> listOf(if (keyChoices.first() == "Y") "N" else "Y")
                                else -> keyChoices
                            }
                        }
                        else -> {
                            val opts = fmt.options
                            val keyChoices = quiz.answerKey[q.toString()].orEmpty()
                                .filter { it in opts }
                                .ifEmpty { listOf(opts.firstOrNull() ?: "A") }
                            simulatedAnswers[q] = when {
                                q == spec.questionCount -> emptyList()
                                q % 6 == 0 -> listOf(opts[(opts.indexOf(keyChoices.first()).coerceAtLeast(0) + 1) % opts.size])
                                else -> keyChoices
                            }
                        }
                    }
                }
                val rendered = TemplateExporter.renderSimulatedFilledSheetBitmap(
                    quiz = quiz,
                    studentAnswers = simulatedAnswers,
                    studentTextAnswers = simulatedTextAnswers,
                    tiltDegrees = 3.2f,
                    addLightingGradient = true
                )
                val output = OmrScannerEngine.scanBitmap(rendered, spec)
                val crops = if (output.status == ScanStatus.LOCKED_AND_GRADED) {
                    OmrScannerEngine.cropTextBoxSnapshots(rendered, output, spec)
                } else {
                    emptyMap()
                }
                val annotated = if (output.status == ScanStatus.LOCKED_AND_GRADED) {
                    TemplateExporter.renderAnnotatedSheetBitmap(rendered, output, quiz, output.detectedAnswers)
                } else {
                    null
                }
                Triple(rendered, output, Triple(simulatedTextAnswers, crops, annotated))
            }
            _isBusy.value = false
            val (bmp, scanOut, extras) = resultBundle
            val (simText, crops, annotated) = extras
            val activeStudent = selectedRosterStudent.value
            val activeCls = selectedClass.value
            if (scanOut.status == ScanStatus.LOCKED_AND_GRADED) {
                _pendingReview.value = PendingScanReview(
                    quiz = quiz,
                    scanOutput = scanOut,
                    previewBitmap = bmp,
                    editableAnswers = scanOut.detectedAnswers,
                    editableTextAnswers = simText,
                    croppedTextBoxes = crops,
                    annotatedBitmap = annotated,
                    studentName = activeStudent?.fullName
                        ?: if (_isArabic.value) "طالب تجريبي" else "Sample Student",
                    studentCode = activeStudent?.studentCode
                        ?: "STU-${quiz.studentCount + 101}",
                    classId = activeStudent?.classId ?: activeCls?.id.orEmpty(),
                    className = activeStudent?.className ?: activeCls?.name.orEmpty(),
                    studentId = activeStudent?.id.orEmpty()
                )
            } else {
                _statusMessage.value = "Sample sheet alignment check failed"
            }
        }
    }

    fun togglePendingAnswer(questionNumber: Int, optionLetter: String) {
        val current = _pendingReview.value ?: return
        val fmt = current.quiz.resolveQuestionFormat(questionNumber)
        if (fmt.isTextAnswer) return

        val updated = current.editableAnswers.toMutableMap()
        val existing = updated[questionNumber].orEmpty().toMutableSet()
        if (!fmt.allowMultiple) {
            if (optionLetter in existing) {
                updated[questionNumber] = emptyList()
            } else {
                updated[questionNumber] = listOf(optionLetter)
            }
        } else {
            if (optionLetter in existing) existing.remove(optionLetter) else existing.add(optionLetter)
            updated[questionNumber] = existing.sorted()
        }
        _pendingReview.value = current.copy(editableAnswers = updated)
        val baseBmp = current.previewBitmap ?: return
        viewModelScope.launch {
            val newAnnotated = withContext(Dispatchers.Default) {
                TemplateExporter.renderAnnotatedSheetBitmap(baseBmp, current.scanOutput, current.quiz, updated)
            }
            val latest = _pendingReview.value
            if (latest != null && latest.scanOutput === current.scanOutput && latest.editableAnswers == updated) {
                _pendingReview.value = latest.copy(annotatedBitmap = newAnnotated)
            }
        }
    }

    fun updatePendingTextAnswer(questionNumber: Int, text: String) {
        val current = _pendingReview.value ?: return
        val updated = current.editableTextAnswers.toMutableMap()
        if (text.isBlank()) {
            updated.remove(questionNumber)
        } else {
            updated[questionNumber] = text.take(180)
        }
        _pendingReview.value = current.copy(editableTextAnswers = updated)
    }

    fun updatePendingStudentInfo(name: String, code: String) {
        val current = _pendingReview.value ?: return
        val editedManually = name != current.studentName || code != current.studentCode
        _pendingReview.value = current.copy(
            studentName = name,
            studentCode = code,
            studentId = if (editedManually && current.studentId.isNotBlank() && name.trim().isEmpty()) "" else current.studentId
        )
    }

    fun selectPendingRosterStudent(student: RosterStudent?) {
        val current = _pendingReview.value ?: return
        if (student == null) {
            _pendingReview.value = current.copy(
                studentName = "",
                studentCode = "",
                studentId = ""
            )
        } else {
            _pendingReview.value = current.copy(
                studentName = student.fullName,
                studentCode = student.studentCode,
                classId = student.classId,
                className = student.className,
                studentId = student.id
            )
        }
    }

    fun selectPendingClass(schoolClass: SchoolClass?) {
        val current = _pendingReview.value ?: return
        val clearStudent = current.classId != (schoolClass?.id.orEmpty())
        _pendingReview.value = current.copy(
            classId = schoolClass?.id.orEmpty(),
            className = schoolClass?.name.orEmpty(),
            studentId = if (clearStudent) "" else current.studentId
        )
    }

    fun dismissPendingReview() {
        _pendingReview.value = null
    }

    fun commitPendingScanResult() {
        val review = _pendingReview.value ?: return
        val batchId = review.batchItemId
        if (batchId != null) {
            val eval = OmrGrader.grade(review.quiz, review.editableAnswers, review.editableTextAnswers)
            val updatedSeq = _batchQueue.value.firstOrNull { it.id == batchId }?.sequenceNumber ?: 0
            val fallbackName = if (_isArabic.value) "طالب #$updatedSeq" else "Student #$updatedSeq"
            _batchQueue.value = _batchQueue.value.map { item ->
                if (item.id == batchId) {
                    item.copy(
                        status = BatchItemStatus.READY,
                        editableAnswers = review.editableAnswers,
                        editableTextAnswers = review.editableTextAnswers,
                        annotatedBitmap = review.annotatedBitmap ?: item.annotatedBitmap,
                        studentName = review.studentName.trim().ifBlank { fallbackName },
                        studentCode = review.studentCode.trim(),
                        classId = review.classId,
                        className = review.className,
                        studentId = review.studentId,
                        score = eval.score,
                        maxScore = eval.maxScore,
                        percentage = eval.percentage,
                        errorMessage = null
                    )
                } else {
                    item
                }
            }
            _pendingReview.value = null
            _statusMessage.value = if (_isArabic.value) {
                formatArabicNumerals("تم تحديث الورقة #$updatedSeq في قائمة الانتظار", _arabicNumeralStyle.value)
            } else {
                "Updated queued sheet #$updatedSeq"
            }
            return
        }

        val name = review.studentName.trim().ifBlank { "Student #${review.quiz.studentCount + 1}" }
        val resultId = UUID.randomUUID().toString()

        viewModelScope.launch {
            _isBusy.value = true
            val savedPath = withContext(Dispatchers.IO) {
                review.previewBitmap?.let { bmp ->
                    runCatching { TemplateExporter.saveCapturedSheetBitmap(appContext, resultId, bmp) }
                        .getOrDefault("")
                }.orEmpty()
            }
            val scanResult = OmrGrader.toScanResult(
                quiz = review.quiz,
                studentName = name,
                studentCode = review.studentCode.trim(),
                answers = review.editableAnswers,
                confidence = review.scanOutput.confidence.toDouble(),
                textAnswers = review.editableTextAnswers,
                sheetImagePath = savedPath,
                existingId = resultId,
                classId = review.classId,
                className = review.className,
                studentId = review.studentId
            )
            val res = repository.saveScanResult(scanResult)
            _isBusy.value = false
            res.onSuccess {
                if (_selectedRosterStudentId.value == review.studentId && review.studentId.isNotBlank()) {
                    _selectedRosterStudentId.value = null
                }
                _pendingReview.value = null
                _statusMessage.value = if (_isArabic.value) {
                    "تم حفظ ${scanResult.studentName}: ${scanResult.score}/${scanResult.maxScore} (${scanResult.percentage}%)"
                } else {
                    "Saved ${scanResult.studentName}: ${scanResult.score}/${scanResult.maxScore} (${scanResult.percentage}%)"
                }
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save scan result"
            }
        }
    }

    // -------------------------------------------------------------------------
    // Batch Processing Mode (Sequential Camera / Multi-Photo -> Analytics Queue)
    // -------------------------------------------------------------------------

    fun setBatchMode(enabled: Boolean) {
        _isBatchMode.value = enabled
        if (!enabled) {
            _lastBatchCapturedSeq.value = 0
        }
    }

    fun setBatchAutoAssignRoster(enabled: Boolean) {
        _batchAutoAssignRoster.value = enabled
    }

    fun enqueueLiveFrameInBatch(
        quiz: QuizTemplate,
        scanOut: OmrScanOutput,
        capturedBitmap: Bitmap?
    ) {
        if (scanOut.status != ScanStatus.LOCKED_AND_GRADED || capturedBitmap == null) return
        if (_batchQueue.value.size >= UiConfig.Scanner.MaxBatchQueueSize) {
            _statusMessage.value = if (_isArabic.value) {
                "طابور الدفعة ممتلئ. أرسل الأوراق الحالية للتحليلات أولاً."
            } else {
                "Batch queue full. Sync queued sheets to Analytics first."
            }
            return
        }

        val itemId = UUID.randomUUID().toString()
        val seq = nextBatchSequence++
        _lastBatchCapturedSeq.value = seq

        val placeholder = BatchScanQueueItem(
            id = itemId,
            quiz = quiz,
            sequenceNumber = seq,
            status = BatchItemStatus.QUEUED,
            studentName = if (_isArabic.value) "طالب #$seq" else "Student #$seq",
            studentCode = "STU-${quiz.studentCount + seq + 100}"
        )
        _batchQueue.value = _batchQueue.value + placeholder

        batchJobChannel.trySend {
            processBatchBitmapItem(
                itemId = itemId,
                quiz = quiz,
                sequenceNumber = seq,
                rawBitmap = capturedBitmap,
                precomputedOut = scanOut
            )
        }
    }

    fun enqueuePhotoUrisForBatch(
        context: Context,
        uris: List<Uri>,
        quiz: QuizTemplate
    ) {
        if (uris.isEmpty()) return
        val availableSlots = (UiConfig.Scanner.MaxBatchQueueSize - _batchQueue.value.size).coerceAtLeast(0)
        if (availableSlots == 0) {
            _statusMessage.value = if (_isArabic.value) {
                "طابور الدفعة ممتلئ."
            } else {
                "Batch queue is full."
            }
            return
        }
        val acceptedUris = uris.take(availableSlots)
        val placeholders = acceptedUris.map {
            val seq = nextBatchSequence++
            BatchScanQueueItem(
                id = UUID.randomUUID().toString(),
                quiz = quiz,
                sequenceNumber = seq,
                status = BatchItemStatus.QUEUED,
                studentName = if (_isArabic.value) "طالب #$seq" else "Student #$seq",
                studentCode = "STU-${quiz.studentCount + seq + 100}"
            )
        }
        _batchQueue.value = _batchQueue.value + placeholders
        placeholders.lastOrNull()?.let { _lastBatchCapturedSeq.value = it.sequenceNumber }

        acceptedUris.zip(placeholders).forEach { (uri, holder) ->
            batchJobChannel.trySend {
                val bmp = withContext(Dispatchers.IO) {
                    TemplateExporter.decodeSampledBitmapFromUri(
                        context = context,
                        uri = uri,
                        maxDimensionPx = UiConfig.Scanner.BatchBitmapMaxDimPx
                    )
                }
                if (bmp == null) {
                    updateBatchItem(holder.id) { current ->
                        current.copy(
                            status = BatchItemStatus.FAILED,
                            errorMessage = if (_isArabic.value) {
                                "تعذّر فتح الصورة"
                            } else {
                                "Could not open image"
                            }
                        )
                    }
                } else {
                    processBatchBitmapItem(
                        itemId = holder.id,
                        quiz = quiz,
                        sequenceNumber = holder.sequenceNumber,
                        rawBitmap = bmp,
                        precomputedOut = null
                    )
                }
            }
        }
    }

    fun enqueueSampleScanInBatch(quiz: QuizTemplate) {
        if (_batchQueue.value.size >= UiConfig.Scanner.MaxBatchQueueSize) return
        val itemId = UUID.randomUUID().toString()
        val seq = nextBatchSequence++
        _lastBatchCapturedSeq.value = seq

        val placeholder = BatchScanQueueItem(
            id = itemId,
            quiz = quiz,
            sequenceNumber = seq,
            status = BatchItemStatus.QUEUED,
            studentName = if (_isArabic.value) "طالب #$seq" else "Student #$seq",
            studentCode = "STU-${quiz.studentCount + seq + 100}"
        )
        _batchQueue.value = _batchQueue.value + placeholder

        batchJobChannel.trySend {
            updateBatchItem(itemId) { it.copy(status = BatchItemStatus.PROCESSING) }
            val spec = SheetSpec.fromQuiz(quiz)
            val simBundle = withContext(Dispatchers.Default) {
                val simulatedAnswers = linkedMapOf<Int, List<String>>()
                val simulatedTextAnswers = linkedMapOf<Int, String>()
                for (q in 1..spec.questionCount) {
                    val fmt = quiz.resolveQuestionFormat(q)
                    when {
                        fmt.isTextAnswer -> {
                            val expected = quiz.textAnswerKeys[q.toString()]
                                ?.split('|', ',')
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                                .ifBlank { "Sample Answer" }
                            simulatedAnswers[q] = emptyList()
                            simulatedTextAnswers[q] = if ((q + seq) % 5 == 0) "Wrong response" else expected
                        }
                        fmt.isYesNo -> {
                            val keyChoices = quiz.answerKey[q.toString()].orEmpty().ifEmpty { listOf("Y") }
                            simulatedAnswers[q] = if ((q + seq) % 5 == 0) {
                                listOf(if (keyChoices.first() == "Y") "N" else "Y")
                            } else {
                                keyChoices
                            }
                        }
                        else -> {
                            val opts = fmt.options
                            val keyChoices = quiz.answerKey[q.toString()].orEmpty()
                                .filter { it in opts }
                                .ifEmpty { listOf(opts.firstOrNull() ?: "A") }
                            simulatedAnswers[q] = if ((q + seq) % 5 == 0) {
                                listOf(opts[(opts.indexOf(keyChoices.first()).coerceAtLeast(0) + 1) % opts.size])
                            } else {
                                keyChoices
                            }
                        }
                    }
                }
                val tilt = ((seq % 4) - 1.5f) * 1.4f
                val bmp = TemplateExporter.renderSimulatedFilledSheetBitmap(
                    quiz = quiz,
                    studentAnswers = simulatedAnswers,
                    studentTextAnswers = simulatedTextAnswers,
                    tiltDegrees = tilt,
                    addLightingGradient = true
                )
                bmp to simulatedTextAnswers
            }
            processBatchBitmapItem(
                itemId = itemId,
                quiz = quiz,
                sequenceNumber = seq,
                rawBitmap = simBundle.first,
                precomputedOut = null,
                initialTextAnswers = simBundle.second
            )
        }
    }

    private suspend fun processBatchBitmapItem(
        itemId: String,
        quiz: QuizTemplate,
        sequenceNumber: Int,
        rawBitmap: Bitmap,
        precomputedOut: OmrScanOutput?,
        initialTextAnswers: Map<Int, String> = emptyMap()
    ) {
        if (_batchQueue.value.none { it.id == itemId }) return
        updateBatchItem(itemId) { it.copy(status = BatchItemStatus.PROCESSING) }

        val spec = SheetSpec.fromQuiz(quiz)
        val assignment = allocateBatchRosterAssignment(quiz.id, itemId, sequenceNumber)

        val cvResult = withContext(Dispatchers.Default) {
            val initialOut = precomputedOut ?: OmrScannerEngine.scanBitmap(rawBitmap, spec)
            if (initialOut.status == ScanStatus.LOCKED_AND_GRADED) {
                val zoneBmp = OmrScannerEngine.extractAlignedSheetBitmap(rawBitmap, initialOut, spec)
                val finalOut = if (zoneBmp != null) {
                    OmrScannerEngine.scanBitmap(zoneBmp, spec).takeIf {
                        it.status == ScanStatus.LOCKED_AND_GRADED
                    } ?: initialOut
                } else {
                    initialOut
                }
                val displayBmp = if (zoneBmp != null && finalOut !== initialOut) zoneBmp else rawBitmap
                val crops = OmrScannerEngine.cropTextBoxSnapshots(displayBmp, finalOut, spec)
                val annotated = TemplateExporter.renderAnnotatedSheetBitmap(
                    displayBmp, finalOut, quiz, finalOut.detectedAnswers
                )
                val eval = OmrGrader.grade(quiz, finalOut.detectedAnswers, initialTextAnswers)
                Triple(finalOut, Triple(displayBmp, crops, annotated), eval)
            } else {
                Triple(initialOut, Triple(rawBitmap, emptyMap<Int, Bitmap>(), null), null)
            }
        }

        val (finalOut, visuals, eval) = cvResult
        val (displayBmp, crops, annotated) = visuals
        updateBatchItem(itemId) { current ->
            if (finalOut.status == ScanStatus.LOCKED_AND_GRADED && eval != null) {
                val needsCheck = finalOut.ambiguousQuestions.isNotEmpty() || finalOut.confidence < 0.72f
                current.copy(
                    status = if (needsCheck) BatchItemStatus.NEEDS_CHECK else BatchItemStatus.READY,
                    scanOutput = finalOut,
                    previewBitmap = displayBmp,
                    annotatedBitmap = annotated,
                    editableAnswers = finalOut.detectedAnswers,
                    editableTextAnswers = initialTextAnswers,
                    croppedTextBoxes = crops,
                    studentName = assignment.studentName,
                    studentCode = assignment.studentCode,
                    classId = assignment.classId,
                    className = assignment.className,
                    studentId = assignment.studentId,
                    score = eval.score,
                    maxScore = eval.maxScore,
                    percentage = eval.percentage,
                    errorMessage = null
                )
            } else {
                current.copy(
                    status = BatchItemStatus.FAILED,
                    scanOutput = finalOut,
                    previewBitmap = displayBmp,
                    errorMessage = if (_isArabic.value) {
                        "تعذّر قفل الزوايا الأربع للورقة #$sequenceNumber"
                    } else {
                        "4 corner markers not locked for sheet #$sequenceNumber"
                    }
                )
            }
        }
    }

    private data class BatchRosterAssignment(
        val studentName: String,
        val studentCode: String,
        val classId: String,
        val className: String,
        val studentId: String
    )

    private suspend fun allocateBatchRosterAssignment(
        quizId: String,
        currentItemId: String,
        sequenceNumber: Int
    ): BatchRosterAssignment {
        val preselected = selectedRosterStudent.value
        if (preselected != null) {
            _selectedRosterStudentId.value = null
            return BatchRosterAssignment(
                studentName = preselected.fullName,
                studentCode = preselected.studentCode,
                classId = preselected.classId,
                className = preselected.className,
                studentId = preselected.id
            )
        }

        val currentClsId = _selectedClassId.value
        val activeCls = selectedClass.value
        if (_batchAutoAssignRoster.value) {
            val allClasses = repository.getAllClassesOnce()
            val resolvedClass = activeCls
                ?: if (currentClsId != null) allClasses.firstOrNull { it.id == currentClsId }
                else allClasses.singleOrNull()
            if (resolvedClass != null) {
                val roster = repository.getStudentsForClassOnce(resolvedClass.id)
                if (roster.isNotEmpty()) {
                    val savedResults = repository.getResultsForQuizOnce(quizId)
                    val usedIds = (savedResults.mapNotNull { it.studentId.takeIf(String::isNotBlank) } +
                        _batchQueue.value
                            .filter { it.id != currentItemId && it.quiz.id == quizId && it.status != BatchItemStatus.FAILED }
                            .mapNotNull { it.studentId.takeIf(String::isNotBlank) })
                        .toSet()
                    val usedNames = (savedResults.map { it.studentName.trim().lowercase() } +
                        _batchQueue.value
                            .filter { it.id != currentItemId && it.quiz.id == quizId && it.status != BatchItemStatus.FAILED }
                            .map { it.studentName.trim().lowercase() })
                        .toSet()
                    val nextStudent = roster.firstOrNull { st ->
                        st.id !in usedIds && st.fullName.trim().lowercase() !in usedNames
                    }
                    if (nextStudent != null) {
                        return BatchRosterAssignment(
                            studentName = nextStudent.fullName,
                            studentCode = nextStudent.studentCode,
                            classId = nextStudent.classId,
                            className = nextStudent.className.ifBlank { resolvedClass.name },
                            studentId = nextStudent.id
                        )
                    }
                }
                return BatchRosterAssignment(
                    studentName = if (_isArabic.value) "طالب #$sequenceNumber" else "Student #$sequenceNumber",
                    studentCode = "STU-${sequenceNumber + 100}",
                    classId = resolvedClass.id,
                    className = resolvedClass.name,
                    studentId = ""
                )
            }
        }

        return BatchRosterAssignment(
            studentName = if (_isArabic.value) "طالب #$sequenceNumber" else "Student #$sequenceNumber",
            studentCode = "STU-${sequenceNumber + 100}",
            classId = activeCls?.id.orEmpty(),
            className = activeCls?.name.orEmpty(),
            studentId = ""
        )
    }

    private fun updateBatchItem(
        itemId: String,
        transform: (BatchScanQueueItem) -> BatchScanQueueItem
    ) {
        _batchQueue.value = _batchQueue.value.map { item ->
            if (item.id == itemId) transform(item) else item
        }
    }

    fun inspectBatchItem(itemId: String) {
        val item = _batchQueue.value.firstOrNull { it.id == itemId } ?: return
        val out = item.scanOutput ?: return
        _pendingReview.value = PendingScanReview(
            quiz = item.quiz,
            scanOutput = out,
            previewBitmap = item.previewBitmap,
            editableAnswers = item.editableAnswers,
            editableTextAnswers = item.editableTextAnswers,
            croppedTextBoxes = item.croppedTextBoxes,
            annotatedBitmap = item.annotatedBitmap,
            studentName = item.studentName,
            studentCode = item.studentCode,
            classId = item.classId,
            className = item.className,
            studentId = item.studentId,
            batchItemId = item.id
        )
    }

    fun removeBatchItem(itemId: String) {
        _batchQueue.value = _batchQueue.value.filterNot { it.id == itemId }
        if (_pendingReview.value?.batchItemId == itemId) {
            _pendingReview.value = null
        }
    }

    fun clearBatchQueue(quizId: String? = null) {
        _batchQueue.value = if (quizId == null) {
            emptyList()
        } else {
            _batchQueue.value.filterNot { it.quiz.id == quizId }
        }
        val activePendingBatch = _pendingReview.value?.batchItemId
        if (activePendingBatch != null && (quizId == null || _pendingReview.value?.quiz?.id == quizId)) {
            _pendingReview.value = null
        }
    }

    fun commitBatchQueueToAnalytics(
        quizId: String? = null,
        onComplete: (Int) -> Unit = {}
    ) {
        if (_isBusy.value) return
        val targets = _batchQueue.value.filter { item ->
            (quizId == null || item.quiz.id == quizId) &&
                (item.status == BatchItemStatus.READY || item.status == BatchItemStatus.NEEDS_CHECK)
        }
        if (targets.isEmpty()) {
            _statusMessage.value = if (_isArabic.value) {
                "لا توجد أوراق جاهزة في قائمة انتظار الدفعة"
            } else {
                "No ready sheets in batch queue to sync"
            }
            return
        }

        viewModelScope.launch {
            _isBusy.value = true
            val committedIds = mutableSetOf<String>()
            var lastFailure: Throwable? = null

            for (item in targets) {
                val resultId = UUID.randomUUID().toString()
                val savedPath = withContext(Dispatchers.IO) {
                    item.previewBitmap?.let { bmp ->
                        runCatching { TemplateExporter.saveCapturedSheetBitmap(appContext, resultId, bmp) }
                            .getOrDefault("")
                    }.orEmpty()
                }
                val resolvedName = item.studentName.trim().ifBlank {
                    if (_isArabic.value) "طالب #${item.sequenceNumber}" else "Student #${item.sequenceNumber}"
                }
                val scanResult = OmrGrader.toScanResult(
                    quiz = item.quiz,
                    studentName = resolvedName,
                    studentCode = item.studentCode.trim(),
                    answers = item.editableAnswers,
                    confidence = item.scanOutput?.confidence?.toDouble() ?: 0.9,
                    textAnswers = item.editableTextAnswers,
                    sheetImagePath = savedPath,
                    existingId = resultId,
                    classId = item.classId,
                    className = item.className,
                    studentId = item.studentId
                )
                val saveRes = repository.saveScanResult(scanResult)
                if (saveRes.isSuccess) {
                    committedIds += item.id
                } else {
                    lastFailure = saveRes.exceptionOrNull()
                }
            }

            if (committedIds.isNotEmpty()) {
                _batchQueue.value = _batchQueue.value.filterNot { it.id in committedIds }
                val activeBatchReview = _pendingReview.value?.batchItemId
                if (activeBatchReview != null && activeBatchReview in committedIds) {
                    _pendingReview.value = null
                }
            }
            _isBusy.value = false

            if (committedIds.isNotEmpty()) {
                _statusMessage.value = if (_isArabic.value) {
                    formatArabicNumerals(
                        "تمت مزامنة ${committedIds.size} ورقة مع النتائج والتحليلات",
                        _arabicNumeralStyle.value
                    )
                } else {
                    "Synced ${committedIds.size} sheet(s) to Results & Analytics"
                }
                onComplete(committedIds.size)
            } else {
                _statusMessage.value = lastFailure?.localizedMessage ?: "Failed to sync batch queue"
            }
        }
    }

    fun updateExistingResult(
        quiz: QuizTemplate,
        existing: ScanResult,
        studentName: String,
        studentCode: String,
        updatedAnswers: Map<Int, List<String>>,
        updatedTextAnswers: Map<Int, String> = emptyMap(),
        onComplete: () -> Unit = {}
    ) {
        val recomputed = OmrGrader.toScanResult(
            quiz = quiz,
            studentName = studentName,
            studentCode = studentCode,
            answers = updatedAnswers,
            confidence = existing.confidence,
            textAnswers = updatedTextAnswers,
            sheetImagePath = existing.sheetImagePath,
            existingId = existing.id,
            classId = existing.classId,
            className = existing.className,
            studentId = existing.studentId
        )
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.updateScanResult(recomputed)
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = if (_isArabic.value) {
                    "تم تحديث النتيجة (${recomputed.percentage}%)"
                } else {
                    "Result updated (${recomputed.percentage}%)"
                }
                onComplete()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to update result"
            }
        }
    }

    fun deleteResult(result: ScanResult) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteScanResult(result.id, result.quizId)
            if (res.isSuccess && result.sheetImagePath.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching { File(result.sheetImagePath).delete() }
                }
            }
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = if (_isArabic.value) {
                    "تم حذف ورقة ${result.studentName}"
                } else {
                    "Removed ${result.studentName}'s sheet"
                }
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete result"
            }
        }
    }

    fun exportQuizPng(context: Context, quiz: QuizTemplate, shareImmediately: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportSheetPng(
                        context = context,
                        quiz = quiz,
                        fallbackSchoolName = _defaultSchoolName.value,
                        fallbackSubject = _defaultSubject.value,
                        fallbackExamTime = _defaultExamTime.value,
                        arabicNumeralStyle = _arabicNumeralStyle.value
                    )
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                _statusMessage.value = if (out.savedToPublicFolder) {
                    "PNG -> Pictures/OptiGrade/${out.fileName}"
                } else {
                    "PNG: ${out.fileName}"
                }
                if (shareImmediately) TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export PNG"
            }
        }
    }

    fun exportQuizPdf(context: Context, quiz: QuizTemplate, shareImmediately: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportSheetPdf(
                        context = context,
                        quiz = quiz,
                        fallbackSchoolName = _defaultSchoolName.value,
                        fallbackSubject = _defaultSubject.value,
                        fallbackExamTime = _defaultExamTime.value,
                        arabicNumeralStyle = _arabicNumeralStyle.value
                    )
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                _statusMessage.value = if (out.savedToPublicFolder) {
                    "PDF -> Downloads/OptiGrade/${out.fileName}"
                } else {
                    "PDF: ${out.fileName}"
                }
                if (shareImmediately) TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export PDF"
            }
        }
    }

    fun exportExamDocumentPdf(
        context: Context,
        quiz: QuizTemplate,
        includeOmrSheetPage: Boolean,
        includeAnswerKeyPage: Boolean,
        shareImmediately: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportExamDocumentPdf(
                        context = context,
                        quiz = quiz,
                        fallbackSchoolName = _defaultSchoolName.value,
                        fallbackSubject = _defaultSubject.value,
                        fallbackExamTime = _defaultExamTime.value,
                        includeOmrSheetPage = includeOmrSheetPage,
                        includeAnswerKeyPage = includeAnswerKeyPage,
                        arabicNumeralStyle = _arabicNumeralStyle.value,
                        fallbackCurriculum = _defaultCurriculum.value
                    )
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                _statusMessage.value = if (out.savedToPublicFolder) {
                    "A4 Exam -> Downloads/OptiGrade/${out.fileName}"
                } else {
                    "A4 Exam: ${out.fileName}"
                }
                if (shareImmediately) TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export A4 exam PDF"
            }
        }
    }

    fun exportExamDocx(
        context: Context,
        quiz: QuizTemplate,
        includeOmrSheetImage: Boolean,
        includeAnswerKeyPage: Boolean,
        shareImmediately: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportExamDocx(
                        context = context,
                        quiz = quiz,
                        fallbackSchoolName = _defaultSchoolName.value,
                        fallbackSubject = _defaultSubject.value,
                        fallbackCurriculum = _defaultCurriculum.value,
                        fallbackExamTime = _defaultExamTime.value,
                        includeOmrSheetImage = includeOmrSheetImage,
                        includeAnswerKeyPage = includeAnswerKeyPage,
                        arabicNumeralStyle = _arabicNumeralStyle.value
                    )
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                _statusMessage.value = if (out.savedToPublicFolder) {
                    "Word (.docx) -> Downloads/OptiGrade/${out.fileName}"
                } else {
                    "Word (.docx): ${out.fileName}"
                }
                if (shareImmediately) TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export Word (.docx)"
            }
        }
    }

    fun exportAnalyticsPdf(context: Context, quiz: QuizTemplate, analytics: QuizAnalytics, results: List<ScanResult>) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportAnalyticsPdf(context, quiz, analytics, results)
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                _statusMessage.value = if (_isArabic.value) "تم تصدير تقرير PDF" else "Analytics PDF exported"
                TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export report"
            }
        }
    }

    fun exportAnalyticsCsv(context: Context, quiz: QuizTemplate, results: List<ScanResult>) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportAnalyticsCsv(context, quiz, results)
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                _statusMessage.value = if (_isArabic.value) "تم تصدير جدول CSV" else "CSV gradesheet exported"
                TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export CSV"
            }
        }
    }

    fun exportExamExcelTemplate(
        context: Context,
        quiz: QuizTemplate,
        asXlsx: Boolean = true,
        shareImmediately: Boolean = false
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportExamSpreadsheetTemplate(context, quiz, asXlsx = asXlsx)
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                val fmtLabel = if (asXlsx) "Excel (.xlsx)" else "CSV"
                _statusMessage.value = if (out.savedToPublicFolder) {
                    "$fmtLabel -> Downloads/OptiGrade/${out.fileName}"
                } else {
                    "$fmtLabel: ${out.fileName}"
                }
                if (shareImmediately) TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export template"
            }
        }
    }

    fun copyAiTemplatePrompt(
        context: Context,
        quiz: QuizTemplate,
        overrideSubject: String? = null,
        overrideCurriculum: String? = null
    ) {
        val effectiveQuiz = quiz.copy(
            subject = overrideSubject?.trim()?.takeIf { it.isNotBlank() } ?: quiz.subject,
            curriculum = overrideCurriculum?.trim()?.takeIf { it.isNotBlank() } ?: quiz.curriculum
        )
        val text = ExamSpreadsheetCodec.buildAiPromptTemplate(
            quiz = effectiveQuiz,
            isArabic = _isArabic.value,
            fallbackSubject = _defaultSubject.value,
            fallbackCurriculum = _defaultCurriculum.value,
            fallbackSchoolName = _defaultSchoolName.value,
            fallbackExamTime = _defaultExamTime.value
        )
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("OptiGrade AI Template", text))
        _statusMessage.value = if (_isArabic.value) {
            "تم نسخ قالب الأسئلة وتعليمات المادة والمنهج"
        } else {
            "AI prompt with subject, curriculum & table copied"
        }
    }

    fun parseExamSpreadsheetDraft(
        context: Context,
        uri: Uri,
        draftQuiz: QuizTemplate,
        onParsed: (ImportedExamResult) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val parsedRes = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to open selected file")
                    ExamSpreadsheetCodec.parseSpreadsheetBytes(
                        bytes = bytes,
                        currentQuiz = draftQuiz,
                        availableCustomTypes = customTypesState.value
                    ).getOrThrow()
                }
            }
            _isBusy.value = false
            parsedRes.onSuccess { result ->
                _statusMessage.value = if (_isArabic.value) {
                    formatArabicNumerals("تم استيراد ${result.importedCount} سؤال في المسودة", _arabicNumeralStyle.value)
                } else {
                    "Loaded ${result.importedCount} questions into editor"
                }
                onParsed(result)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Could not parse Excel / CSV file"
            }
        }
    }

    fun importExamSpreadsheetIntoQuiz(
        context: Context,
        uri: Uri,
        targetQuiz: QuizTemplate,
        onComplete: (QuizTemplate) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val baseTarget = if (targetQuiz.id.isBlank() && _defaultExamLayout.value != null) {
                targetQuiz.applyingLayout(_defaultExamLayout.value!!)
            } else {
                targetQuiz
            }
            val parsedRes = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to open selected file")
                    ExamSpreadsheetCodec.parseSpreadsheetBytes(
                        bytes = bytes,
                        currentQuiz = baseTarget,
                        availableCustomTypes = customTypesState.value
                    ).getOrThrow()
                }
            }
            if (parsedRes.isFailure) {
                _isBusy.value = false
                _statusMessage.value = parsedRes.exceptionOrNull()?.localizedMessage
                    ?: "Could not import Excel / CSV file"
                return@launch
            }
            val imported = parsedRes.getOrThrow()
            val updated = imported.updatedQuiz.copy(
                schoolName = imported.updatedQuiz.schoolName.ifBlank { _defaultSchoolName.value.trim() },
                subject = imported.updatedQuiz.subject.ifBlank { _defaultSubject.value.trim() },
                curriculum = imported.updatedQuiz.curriculum.ifBlank { _defaultCurriculum.value.trim() },
                examTime = imported.updatedQuiz.examTime.ifBlank { _defaultExamTime.value.trim() }
            )
            val saveRes = if (updated.id.isBlank()) {
                repository.saveQuiz(updated).map { newId ->
                    _selectedQuizId.value = newId
                    repository.getQuizById(newId) ?: updated.copy(id = newId)
                }
            } else {
                repository.updateQuiz(updated).map {
                    repository.getQuizById(updated.id) ?: updated
                }
            }
            _isBusy.value = false
            saveRes.onSuccess { savedQuiz ->
                _statusMessage.value = if (_isArabic.value) {
                    formatArabicNumerals(
                        "تم تحديث الاختبار بـ ${imported.importedCount} سؤال من الملف",
                        _arabicNumeralStyle.value
                    )
                } else {
                    "Updated exam with ${imported.importedCount} questions from spreadsheet"
                }
                onComplete(savedQuiz)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to save imported exam"
            }
        }
    }

    // -------------------------------------------------------------------------
    // Exam Shuffled Multi-Version Generator (Anti-Cheating)
    // -------------------------------------------------------------------------

    fun generateShuffledVersions(
        context: Context,
        baseQuiz: QuizTemplate,
        versionCount: Int,
        keepVersionAOriginal: Boolean,
        shuffleOptions: Boolean,
        exportMultiPdf: Boolean,
        includeOmrPage: Boolean,
        includeAnswerKeyPage: Boolean,
        shareImmediately: Boolean,
        onComplete: (List<QuizTemplate>) -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val enrichedBase = baseQuiz.copy(
                schoolName = baseQuiz.schoolName.ifBlank { _defaultSchoolName.value.trim() },
                subject = baseQuiz.subject.ifBlank { _defaultSubject.value.trim() },
                curriculum = baseQuiz.curriculum.ifBlank { _defaultCurriculum.value.trim() },
                examTime = baseQuiz.examTime.ifBlank { _defaultExamTime.value.trim() }
            )
            val generated = withContext(Dispatchers.Default) {
                ExamVersionGenerator.generateVersions(
                    baseQuiz = enrichedBase,
                    versionCount = versionCount,
                    keepVersionAOriginal = keepVersionAOriginal,
                    shuffleOptions = shuffleOptions,
                    isArabic = _isArabic.value
                )
            }
            val savedVersions = mutableListOf<QuizTemplate>()
            var saveError: Throwable? = null
            for (ver in generated) {
                val res = repository.saveQuiz(ver)
                if (res.isSuccess) {
                    val newId = res.getOrThrow()
                    savedVersions += repository.getQuizById(newId) ?: ver.copy(id = newId)
                } else {
                    saveError = res.exceptionOrNull()
                    break
                }
            }
            if (saveError != null || savedVersions.isEmpty()) {
                _isBusy.value = false
                _statusMessage.value = saveError?.localizedMessage ?: "Failed to generate exam versions"
                return@launch
            }
            _selectedQuizId.value = savedVersions.first().id

            if (exportMultiPdf) {
                val exportOutcome = runCatching {
                    withContext(Dispatchers.IO) {
                        TemplateExporter.exportMultiVersionExamPdf(
                            context = context,
                            quizzes = savedVersions,
                            fallbackSchoolName = _defaultSchoolName.value,
                            fallbackSubject = _defaultSubject.value,
                            fallbackExamTime = _defaultExamTime.value,
                            includeOmrSheetPage = includeOmrPage,
                            includeAnswerKeyPage = includeAnswerKeyPage,
                            arabicNumeralStyle = _arabicNumeralStyle.value,
                            fallbackCurriculum = _defaultCurriculum.value
                        )
                    }
                }
                _isBusy.value = false
                exportOutcome.onSuccess { out ->
                    _latestExport.value = out
                    _statusMessage.value = if (_isArabic.value) {
                        formatArabicNumerals(
                            "تم إنشاء ${savedVersions.size} نماذج وتصدير PDF: ${out.fileName}",
                            _arabicNumeralStyle.value
                        )
                    } else {
                        "Generated ${savedVersions.size} versions -> ${out.fileName}"
                    }
                    if (shareImmediately) TemplateExporter.shareFile(context, out)
                    onComplete(savedVersions)
                }.onFailure { err ->
                    _statusMessage.value = err.localizedMessage ?: "Versions saved, but PDF export failed"
                    onComplete(savedVersions)
                }
            } else {
                _isBusy.value = false
                _statusMessage.value = if (_isArabic.value) {
                    formatArabicNumerals(
                        "تم إنشاء وحفظ ${savedVersions.size} نماذج للاختبار",
                        _arabicNumeralStyle.value
                    )
                } else {
                    "Generated & saved ${savedVersions.size} shuffled exam versions"
                }
                onComplete(savedVersions)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Classes & Student Roster CRUD + Excel Import / Export
    // -------------------------------------------------------------------------

    fun saveClass(schoolClass: SchoolClass, onComplete: (SchoolClass) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val isNew = schoolClass.id.isBlank()
            val res = repository.saveClass(schoolClass)
            _isBusy.value = false
            res.onSuccess { newId ->
                _selectedClassId.value = newId
                val saved = repository.getAllClassesOnce().firstOrNull { it.id == newId }
                    ?: schoolClass.copy(id = newId)
                _statusMessage.value = if (isNew) {
                    if (_isArabic.value) "تمت إضافة القسم" else "Class added"
                } else {
                    if (_isArabic.value) "تم تحديث القسم" else "Class updated"
                }
                onComplete(saved)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to save class"
            }
        }
    }

    fun deleteClass(classId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteClass(classId)
            _isBusy.value = false
            res.onSuccess {
                if (_selectedClassId.value == classId) {
                    _selectedClassId.value = null
                    _selectedRosterStudentId.value = null
                }
                _statusMessage.value = if (_isArabic.value) "تم حذف القسم وطلبته" else "Class and roster removed"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete class"
            }
        }
    }

    fun saveStudent(student: RosterStudent, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val isNew = student.id.isBlank()
            val res = repository.saveStudent(student)
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = if (isNew) {
                    if (_isArabic.value) "تمت إضافة الطالب" else "Student added to class"
                } else {
                    if (_isArabic.value) "تم تحديث بيانات الطالب" else "Student updated"
                }
                onComplete()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Unable to save student"
            }
        }
    }

    fun deleteStudent(student: RosterStudent) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = repository.deleteStudent(student.id, student.classId)
            _isBusy.value = false
            res.onSuccess {
                if (_selectedRosterStudentId.value == student.id) {
                    _selectedRosterStudentId.value = null
                }
                _statusMessage.value = if (_isArabic.value) "تم حذف الطالب" else "Student removed"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete student"
            }
        }
    }

    fun exportRosterTemplate(context: Context, asXlsx: Boolean = true, shareImmediately: Boolean = false) {
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    TemplateExporter.exportRosterSpreadsheetTemplate(context, asXlsx = asXlsx)
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                val fmt = if (asXlsx) "Excel (.xlsx)" else "CSV"
                _statusMessage.value = if (out.savedToPublicFolder) {
                    "$fmt -> Downloads/OptiGrade/${out.fileName}"
                } else {
                    "$fmt: ${out.fileName}"
                }
                if (shareImmediately) TemplateExporter.shareFile(context, out)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to export roster template"
            }
        }
    }

    fun parseRosterSpreadsheet(
        context: Context,
        uri: Uri,
        fallbackClassName: String = if (_isArabic.value) "القسم 1" else "Class A",
        onParsed: (ParsedRosterPreview) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to open selected file")
                    RosterSpreadsheetCodec.parseSpreadsheetBytes(
                        bytes = bytes,
                        fallbackClassName = fallbackClassName
                    ).getOrThrow()
                }
            }
            _isBusy.value = false
            res.onSuccess { preview ->
                onParsed(preview)
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Could not parse roster Excel / CSV file"
            }
        }
    }

    fun importRosterPreview(
        preview: ParsedRosterPreview,
        fallbackClassName: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val normalizedEntries = if (!preview.hasExplicitClassColumn && fallbackClassName.isNotBlank()) {
                val trimmed = fallbackClassName.trim()
                preview.entries.map { entry ->
                    if (entry.className.isBlank() || entry.className == preview.detectedClassNames.firstOrNull()) {
                        entry.copy(className = trimmed)
                    } else {
                        entry
                    }
                }
            } else {
                preview.entries
            }
            val res = repository.importRosterEntries(
                entries = normalizedEntries,
                fallbackClassName = fallbackClassName.ifBlank { "Class A" }
            )
            _isBusy.value = false
            res.onSuccess { summary ->
                val allClasses = repository.getAllClassesOnce()
                val targetName = normalizedEntries.firstOrNull()?.className
                val matchedCls = allClasses.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                    ?: allClasses.firstOrNull()
                if (matchedCls != null) {
                    _selectedClassId.value = matchedCls.id
                }
                _statusMessage.value = if (_isArabic.value) {
                    formatArabicNumerals(
                        "تم استيراد ${summary.studentsImported} طالب في ${summary.classesCreated + summary.classesMatched} قسم",
                        _arabicNumeralStyle.value
                    )
                } else {
                    "Imported ${summary.studentsImported} students across ${summary.classesCreated + summary.classesMatched} class(es)"
                }
                onComplete()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to import student roster"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        hostServer.stop()
    }

    private companion object {
        const val TAG = "OptiGradeVM"
        const val PREFS_NAME = "optigrade_prefs"
        const val KEY_IS_ARABIC = "pref_arabic"
        const val KEY_ARABIC_NUMERAL_STYLE = "pref_arabic_numeral_style"
        const val KEY_DEFAULT_SCORING = "pref_default_scoring"
        const val KEY_DEFAULT_POINTS = "pref_default_points"
        const val KEY_SCHOOL_NAME = "pref_school_name"
        const val KEY_DEFAULT_SUBJECT = "pref_default_subject"
        const val KEY_DEFAULT_CURRICULUM = "pref_default_curriculum"
        const val KEY_EXAM_TIME = "pref_exam_time"
        const val KEY_EXAM_TIME_PRESETS = "pref_exam_time_presets"
        const val KEY_DEFAULT_EXAM_LAYOUT = "pref_default_exam_layout"
        const val KEY_SAVED_LAYOUT_TEMPLATES = "pref_saved_layout_templates"
        const val KEY_THEME_MODE = "pref_theme_mode"
        const val STOP_TIMEOUT_MILLIS = 5000L

        fun defaultExamTimeFor(arabic: Boolean): String =
            if (arabic) "ساعة واحدة" else "1 hour"

        fun defaultExamTimePresetsFor(arabic: Boolean): List<String> =
            if (arabic) listOf("ساعة واحدة", "ساعة ونصف", "ساعتين", "3 ساعات")
            else listOf("1 hour", "1.5 hours", "2 hours", "3 hours")

        fun resolveInitialExamTime(saved: String?, arabic: Boolean): String {
            val trimmed = saved?.trim().orEmpty()
            if (trimmed.isEmpty()) return defaultExamTimeFor(arabic)
            if (arabic && (trimmed.equals("60 min", ignoreCase = true) || trimmed == "60 دقيقة" || trimmed.equals("1 hour", ignoreCase = true))) {
                return "ساعة واحدة"
            }
            return trimmed
        }

        fun mapStandardExamTime(current: String, toArabic: Boolean): String? {
            val c = current.trim()
            return when {
                c.isEmpty() || c.equals("60 min", true) || c == "60 دقيقة" || c.equals("1 hour", true) || c == "ساعة واحدة" ->
                    if (toArabic) "ساعة واحدة" else "1 hour"
                c.equals("90 min", true) || c == "90 دقيقة" || c.equals("1.5 hours", true) || c == "ساعة ونصف" ->
                    if (toArabic) "ساعة ونصف" else "1.5 hours"
                c.equals("120 min", true) || c == "120 دقيقة" || c.equals("2 hours", true) || c == "ساعتين" ->
                    if (toArabic) "ساعتين" else "2 hours"
                c.equals("180 min", true) || c.equals("3 hours", true) || c == "3 ساعات" ->
                    if (toArabic) "3 ساعات" else "3 hours"
                else -> null
            }
        }

        fun loadExamTimePresets(rawJson: String?, arabic: Boolean): List<String> {
            if (rawJson.isNullOrBlank()) return defaultExamTimePresetsFor(arabic)
            return try {
                val arr = JSONArray(rawJson)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optString(i).trim().take(40).takeIf { it.isNotEmpty() }
                }.distinct()
            } catch (_: Exception) {
                defaultExamTimePresetsFor(arabic)
            }
        }
    }
}
