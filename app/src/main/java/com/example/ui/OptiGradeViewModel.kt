package com.example.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.analytics.AnalyticsCalculator
import com.example.backup.BackupRestoreCounts
import com.example.backup.DriveBackupState
import com.example.backup.GoogleDriveBackupClient
import com.example.backup.OptiGradeBackupCodec
import com.example.backup.OptiGradeBackupPreferencesSnapshot
import com.example.backup.OptiGradeBackupSnapshot
import com.example.data.local.JsonMapCodec
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.model.AppThemeMode
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamHistoryEntry
import com.example.data.model.ExamHistoryEventType
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.QuestionType
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.RosterStudent
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.data.model.ScoringMode
import com.example.i18n.formatArabicNumerals
import com.example.omr.BoundedIo
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.ExamVersions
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
import com.example.omr.StudentMatching
import com.example.omr.TemplateExporter
import com.example.server.HostServerState
import com.example.server.MobileHostServer
import com.example.share.ExamImportChoice
import com.example.share.ExamQrPayload
import com.example.share.ExamSharePlanner
import com.example.share.SharedExamCodec
import com.example.share.SharedExamError
import com.example.share.SharedExamResult
import com.example.ui.config.UiConfig
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.nio.charset.StandardCharsets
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

@Immutable
data class BatchScanQueueItem(
    val id: String,
    val quiz: QuizTemplate,
    val sequenceNumber: Int,
    val status: BatchItemStatus = BatchItemStatus.QUEUED,
    val scanOutput: OmrScanOutput? = null,
    /** Full-size sheet image saved on disk by [BatchImageStore]; "" when there is none. */
    val imagePath: String = "",
    /** Small preview kept in memory for the queue tray (full images stay on disk). */
    val thumbnail: Bitmap? = null,
    val editableAnswers: Map<Int, List<String>> = emptyMap(),
    val editableTextAnswers: Map<Int, String> = emptyMap(),
    val studentName: String = "",
    val studentCode: String = "",
    val classId: String = "",
    val className: String = "",
    val studentId: String = "",
    val score: Double = 0.0,
    val maxScore: Double = 0.0,
    val percentage: Double = 0.0,
    val errorMessage: String? = null,
    /**
     * The student was picked automatically as the next unscanned name on the roster. The sheet
     * itself doesn't identify the student, so this is only right if the stack is in roster order.
     * Cleared once the teacher reviews and saves the sheet.
     */
    val assignedByScanOrder: Boolean = false,
    /** This student already has a result for this exam, saved or elsewhere in the queue. */
    val duplicateStudent: Boolean = false,
    val capturedAtMillis: Long = System.currentTimeMillis()
)

@Immutable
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

/** A received exam file or code, decoded and waiting for the teacher; nothing is saved before that. */
@Immutable
data class PendingExamImport(
    val exams: List<QuizTemplate>,
    /** The incoming exams whose id is already on this phone. */
    val alreadyHere: List<QuizTemplate>,
    /** From an exam code, which doesn't carry the exam paper (question texts, layout); false for a file. */
    val fromCode: Boolean
)

enum class DrivePendingAction {
    CONNECT_ONLY,
    BACKUP,
    RESTORE
}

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

    val examHistoryState: StateFlow<UiState<List<ExamHistoryEntry>>> = repository.observeExamHistory()
        .map<List<ExamHistoryEntry>, UiState<List<ExamHistoryEntry>>> { UiState.Success(it) }
        .catch { error ->
            if (error is CancellationException) throw error
            Log.w(TAG, "Error observing exam history", error)
            emit(UiState.Error(error.localizedMessage ?: "Failed to load exam history"))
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

    private val _isBatchPaused = MutableStateFlow(false)
    val isBatchPaused: StateFlow<Boolean> = _isBatchPaused.asStateFlow()

    private val _batchAutoAssignRoster = MutableStateFlow(true)
    val batchAutoAssignRoster: StateFlow<Boolean> = _batchAutoAssignRoster.asStateFlow()

    private val _batchQueue = MutableStateFlow<List<BatchScanQueueItem>>(emptyList())
    val batchQueue: StateFlow<List<BatchScanQueueItem>> = _batchQueue.asStateFlow()

    val readyBatchCount: StateFlow<Int> = _batchQueue
        .map { q -> q.count { it.status == BatchItemStatus.READY || it.status == BatchItemStatus.NEEDS_CHECK } }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = 0
        )

    private val _lastBatchCapturedSeq = MutableStateFlow(0)
    val lastBatchCapturedSeq: StateFlow<Int> = _lastBatchCapturedSeq.asStateFlow()

    private var nextBatchSequence = 1
    private val batchJobChannel = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val batchImageStore = BatchImageStore(File(appContext.cacheDir, "batch_queue"))

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _latestExport = MutableStateFlow<ExportOutcome?>(null)
    val latestExport: StateFlow<ExportOutcome?> = _latestExport.asStateFlow()

    private val driveBackupClient = GoogleDriveBackupClient()
    @Volatile
    private var cachedDriveAccessToken: String? = null
    @Volatile
    private var cachedDriveFileId: String? = null
    private var pendingDriveAction: DrivePendingAction? = null
    private var autoBackupJob: Job? = null

    private val _driveBackupState = MutableStateFlow(
        DriveBackupState(
            isConnected = !prefs.getString(KEY_DRIVE_CONNECTED_EMAIL, "").isNullOrBlank(),
            connectedEmail = prefs.getString(KEY_DRIVE_CONNECTED_EMAIL, "").orEmpty(),
            lastBackupAtMillis = prefs.getLong(KEY_DRIVE_LAST_BACKUP_MS, 0L),
            lastBackupSummary = prefs.getString(KEY_DRIVE_LAST_SUMMARY, "").orEmpty(),
            autoBackupEnabled = prefs.getBoolean(KEY_DRIVE_AUTO_BACKUP, false)
        )
    )
    val driveBackupState: StateFlow<DriveBackupState> = _driveBackupState.asStateFlow()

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
        restoreHostPinConfig()
        viewModelScope.launch(Dispatchers.IO) { batchImageStore.purgeOtherSessions() }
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
                scheduleAutoDriveBackup()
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
                scheduleAutoDriveBackup()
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
        persistHostPinConfig()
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
        persistHostPinConfig()
    }

    /**
     * Restores the saved portal PIN so it survives app restarts. On first run nothing is saved,
     * so the server's random PIN is kept (a value under 4 digits never replaces the active PIN).
     */
    private fun restoreHostPinConfig() {
        hostServer.updatePinConfig(
            pinEnabled = prefs.getBoolean(KEY_HOST_PIN_ENABLED, true),
            pinCode = prefs.getString(KEY_HOST_PIN, null).orEmpty()
        )
        persistHostPinConfig()
    }

    private fun persistHostPinConfig() {
        val s = hostServer.state.value
        prefs.edit()
            .putBoolean(KEY_HOST_PIN_ENABLED, s.pinEnabled)
            .putString(KEY_HOST_PIN, s.pinCode)
            .apply()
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
                logHistory(
                    quiz = savedQuiz,
                    eventType = if (isNew) ExamHistoryEventType.CREATED else ExamHistoryEventType.UPDATED,
                    details = "${savedQuiz.questionCount} Qs • ${savedQuiz.scoringModeEnum().label}"
                )
                val savedText = if (isNew) {
                    if (_isArabic.value) "تم إنشاء نموذج الاختبار" else "Quiz template created"
                } else {
                    if (_isArabic.value) "تم تحديث نموذج الاختبار" else "Quiz template updated"
                }
                val missing = savedQuiz.unkeyedQuestions()
                _statusMessage.value = when {
                    missing.isEmpty() -> savedText
                    _isArabic.value -> formatArabicNumerals(
                        "$savedText. لم تُحدَّد إجابة الأسئلة ${missing.joinToString(", ")} بعد",
                        _arabicNumeralStyle.value
                    )
                    else -> "$savedText. No answer set yet for question(s) ${missing.joinToString(", ")}"
                }
                scheduleAutoDriveBackup()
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
                removeBatchItemsWhere { it.quiz.id == quizId }
                _statusMessage.value = if (_isArabic.value) "تم حذف الاختبار ونتائجه" else "Quiz and associated results deleted"
                scheduleAutoDriveBackup()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete quiz"
            }
        }
    }

    /**
     * Runs before any sheet is graded. Refuses a quiz that has questions with no correct answer
     * set, and says which; otherwise a forgotten question would be graded against a default.
     * Also reminds the teacher, once per exam, when the exam has other versions.
     */
    private fun checkQuizBeforeGrading(quiz: QuizTemplate): Boolean {
        val missing = quiz.unkeyedQuestions()
        if (missing.isNotEmpty()) {
            val list = missing.joinToString(", ")
            _statusMessage.value = if (_isArabic.value) {
                formatArabicNumerals("حدّد الإجابة الصحيحة للأسئلة $list قبل التصحيح", _arabicNumeralStyle.value)
            } else {
                "Set the correct answer for question(s) $list before grading"
            }
            return false
        }
        warnIfVersionedExam(quiz)
        return true
    }

    private val versionWarnedQuizIds = mutableSetOf<String>()

    /**
     * The sheet doesn't say which version it is, so every sheet is graded against the selected
     * version's key. Remind the teacher (once per exam per session) to keep versions in separate stacks.
     */
    private fun warnIfVersionedExam(quiz: QuizTemplate) {
        val letter = ExamVersions.versionLetter(quiz) ?: return
        if (!versionWarnedQuizIds.add(quiz.id)) return
        viewModelScope.launch {
            val siblings = ExamVersions.siblings(quiz, repository.getAllQuizzesOnce())
            if (siblings.isEmpty()) return@launch
            val letters = (siblings.mapNotNull { ExamVersions.versionLetter(it) } + letter)
                .distinct()
                .sorted()
                .joinToString(", ")
            _statusMessage.value = if (_isArabic.value) {
                "لهذا الاختبار نماذج ($letters). امسح هنا أوراق النموذج $letter فقط، فالتطبيق لا يميّز النماذج"
            } else {
                "This exam has versions $letters. Scan only Version $letter sheets here; the app can't tell versions apart"
            }
        }
    }

    fun processPhotoUriForGrading(context: Context, uri: Uri, quiz: QuizTemplate) {
        if (_isBusy.value) return
        if (!checkQuizBeforeGrading(quiz)) return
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
        if (!checkQuizBeforeGrading(quiz)) return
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
        if (!checkQuizBeforeGrading(quiz)) return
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
        if (!checkQuizBeforeGrading(quiz)) return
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
                                ?.split('|')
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
            val updatedThumbnail = review.annotatedBitmap?.let { BatchImageStore.thumbnail(it) }
            _batchQueue.value = _batchQueue.value.map { item ->
                if (item.id == batchId) {
                    item.copy(
                        status = BatchItemStatus.READY,
                        editableAnswers = review.editableAnswers,
                        editableTextAnswers = review.editableTextAnswers,
                        thumbnail = updatedThumbnail ?: item.thumbnail,
                        studentName = review.studentName.trim().ifBlank { fallbackName },
                        studentCode = review.studentCode.trim(),
                        classId = review.classId,
                        className = review.className,
                        studentId = review.studentId,
                        score = eval.score,
                        maxScore = eval.maxScore,
                        percentage = eval.percentage,
                        errorMessage = null,
                        // The teacher has now looked at this sheet and confirmed the student.
                        assignedByScanOrder = false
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
            // The student may have been changed to one who already has a result.
            viewModelScope.launch {
                val item = _batchQueue.value.firstOrNull { it.id == batchId } ?: return@launch
                val duplicate = hasOtherResultForStudent(item.quiz.id, item.id, item.studentId, item.studentName)
                updateBatchItem(batchId) { current ->
                    current.copy(
                        duplicateStudent = duplicate,
                        status = if (duplicate) BatchItemStatus.NEEDS_CHECK else current.status
                    )
                }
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
            // Both results are kept; the teacher is told so they can delete one if the sheet was scanned twice.
            val duplicate = StudentMatching.findDuplicate(
                quizId = review.quiz.id,
                studentId = scanResult.studentId,
                studentName = scanResult.studentName,
                results = repository.getResultsForQuizOnce(review.quiz.id)
            )
            val res = repository.saveScanResult(scanResult)
            _isBusy.value = false
            res.onSuccess {
                logHistory(
                    quiz = review.quiz,
                    eventType = ExamHistoryEventType.SINGLE_SCAN,
                    className = scanResult.className,
                    sheetsProcessed = 1,
                    meanPercentage = scanResult.percentage,
                    passRate = if (scanResult.percentage >= UiConfig.ScoreThresholds.Pass) 100.0 else 0.0,
                    details = "${scanResult.studentName} (${scanResult.percentage}%)"
                )
                if (_selectedRosterStudentId.value == review.studentId && review.studentId.isNotBlank()) {
                    _selectedRosterStudentId.value = null
                }
                _pendingReview.value = null
                val savedText = if (_isArabic.value) {
                    "تم حفظ ${scanResult.studentName}: ${scanResult.score}/${scanResult.maxScore} (${scanResult.percentage}%)"
                } else {
                    "Saved ${scanResult.studentName}: ${scanResult.score}/${scanResult.maxScore} (${scanResult.percentage}%)"
                }
                _statusMessage.value = when {
                    duplicate == null -> savedText
                    _isArabic.value ->
                        "$savedText. تنبيه: لهذا الطالب نتيجة سابقة في هذا الاختبار، فاحذف إحداهما إن مُسحت الورقة مرتين"
                    else ->
                        "$savedText. Note: this student already had a result for this exam; delete one if the sheet was scanned twice"
                }
                scheduleAutoDriveBackup()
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
        _isBatchPaused.value = false
        if (!enabled) {
            _lastBatchCapturedSeq.value = 0
        }
    }

    fun setBatchPaused(paused: Boolean) {
        _isBatchPaused.value = paused
    }

    fun launchBatchScanForQuiz(quizId: String) {
        _selectedQuizId.value = quizId
        _isBatchMode.value = true
        _isBatchPaused.value = false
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
        if (!checkQuizBeforeGrading(quiz)) return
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
        if (!checkQuizBeforeGrading(quiz)) return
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
        if (!checkQuizBeforeGrading(quiz)) return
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
                                ?.split('|')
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
                val annotated = TemplateExporter.renderAnnotatedSheetBitmap(
                    displayBmp, finalOut, quiz, finalOut.detectedAnswers
                )
                val eval = OmrGrader.grade(quiz, finalOut.detectedAnswers, initialTextAnswers)
                Triple(finalOut, displayBmp to annotated, eval)
            } else {
                Triple(initialOut, rawBitmap to null, null)
            }
        }

        val (finalOut, visuals, eval) = cvResult
        val (displayBmp, annotated) = visuals
        val duplicate = hasOtherResultForStudent(quiz.id, itemId, assignment.studentId, assignment.studentName)
        // Keep only a thumbnail in memory; the full image goes to disk and is reloaded on inspect,
        // retry and sync. A failed sheet keeps its raw image so it can be retried.
        val (imagePath, thumbnail) = withContext(Dispatchers.IO) {
            batchImageStore.save(itemId, displayBmp) to BatchImageStore.thumbnail(annotated ?: displayBmp)
        }
        updateBatchItem(itemId) { current ->
            if (finalOut.status == ScanStatus.LOCKED_AND_GRADED && eval != null) {
                val needsCheck = finalOut.ambiguousQuestions.isNotEmpty() || finalOut.confidence < 0.72f || duplicate
                current.copy(
                    status = if (needsCheck) BatchItemStatus.NEEDS_CHECK else BatchItemStatus.READY,
                    assignedByScanOrder = assignment.byScanOrder,
                    duplicateStudent = duplicate,
                    scanOutput = finalOut,
                    imagePath = imagePath,
                    thumbnail = thumbnail,
                    editableAnswers = finalOut.detectedAnswers,
                    editableTextAnswers = initialTextAnswers,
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
                    imagePath = imagePath,
                    thumbnail = thumbnail,
                    errorMessage = if (_isArabic.value) {
                        "تعذّر قفل الزوايا الأربع للورقة #$sequenceNumber"
                    } else {
                        "4 corner markers not locked for sheet #$sequenceNumber"
                    }
                )
            }
        }
        // The item may have been removed while it was being processed.
        if (_batchQueue.value.none { it.id == itemId }) {
            withContext(Dispatchers.IO) { batchImageStore.delete(imagePath) }
        }
    }

    private data class BatchRosterAssignment(
        val studentName: String,
        val studentCode: String,
        val classId: String,
        val className: String,
        val studentId: String,
        /** Picked as the next unscanned roster name, not by anything on the sheet. */
        val byScanOrder: Boolean = false
    )

    /** True when this student already has a saved result for the exam, or another sheet in the queue. */
    private suspend fun hasOtherResultForStudent(
        quizId: String,
        itemId: String,
        studentId: String,
        studentName: String
    ): Boolean {
        val saved = repository.getResultsForQuizOnce(quizId)
        if (StudentMatching.findDuplicate(quizId, studentId, studentName, saved) != null) return true
        return _batchQueue.value.any { other ->
            other.id != itemId &&
                other.quiz.id == quizId &&
                other.status != BatchItemStatus.FAILED &&
                StudentMatching.sameStudent(studentId, studentName, other.studentId, other.studentName)
        }
    }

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
                            studentId = nextStudent.id,
                            byScanOrder = true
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

    /** Removes queue items matching [predicate] and deletes their image files in the background. */
    private fun removeBatchItemsWhere(predicate: (BatchScanQueueItem) -> Boolean) {
        val (removed, kept) = _batchQueue.value.partition(predicate)
        if (removed.isEmpty()) return
        _batchQueue.value = kept
        val paths = removed.map { it.imagePath }.filter { it.isNotBlank() }
        if (paths.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) { paths.forEach(batchImageStore::delete) }
        }
    }

    fun inspectBatchItem(itemId: String) {
        val item = _batchQueue.value.firstOrNull { it.id == itemId } ?: return
        val out = item.scanOutput ?: return
        viewModelScope.launch {
            // Reload the full-size sheet from disk; text crops and the overlay are cheap to rebuild.
            val sheet = withContext(Dispatchers.IO) { batchImageStore.load(item.imagePath) }
            val visuals = sheet?.let {
                withContext(Dispatchers.Default) {
                    val crops = OmrScannerEngine.cropTextBoxSnapshots(it, out, SheetSpec.fromQuiz(item.quiz))
                    val annotated = TemplateExporter.renderAnnotatedSheetBitmap(
                        it, out, item.quiz, item.editableAnswers
                    )
                    crops to annotated
                }
            }
            val latest = _batchQueue.value.firstOrNull { it.id == itemId } ?: return@launch
            _pendingReview.value = PendingScanReview(
                quiz = latest.quiz,
                scanOutput = out,
                previewBitmap = sheet,
                editableAnswers = latest.editableAnswers,
                editableTextAnswers = latest.editableTextAnswers,
                croppedTextBoxes = visuals?.first.orEmpty(),
                annotatedBitmap = visuals?.second,
                studentName = latest.studentName,
                studentCode = latest.studentCode,
                classId = latest.classId,
                className = latest.className,
                studentId = latest.studentId,
                batchItemId = latest.id
            )
        }
    }

    fun removeBatchItem(itemId: String) {
        removeBatchItemsWhere { it.id == itemId }
        if (_pendingReview.value?.batchItemId == itemId) {
            _pendingReview.value = null
        }
    }

    fun clearBatchQueue(quizId: String? = null) {
        removeBatchItemsWhere { quizId == null || it.quiz.id == quizId }
        val activePendingBatch = _pendingReview.value?.batchItemId
        if (activePendingBatch != null && (quizId == null || _pendingReview.value?.quiz?.id == quizId)) {
            _pendingReview.value = null
        }
    }

    fun retryFailedBatchItem(itemId: String) {
        val target = _batchQueue.value.firstOrNull { it.id == itemId && it.status == BatchItemStatus.FAILED }
            ?: return
        if (target.imagePath.isBlank()) return
        updateBatchItem(itemId) { it.copy(status = BatchItemStatus.QUEUED, errorMessage = null) }
        batchJobChannel.trySend {
            val rawBmp = withContext(Dispatchers.IO) { batchImageStore.load(target.imagePath) }
            if (rawBmp == null) {
                updateBatchItem(target.id) { current ->
                    current.copy(
                        status = BatchItemStatus.FAILED,
                        errorMessage = if (_isArabic.value) "تعذّر فتح الصورة" else "Could not open image"
                    )
                }
            } else {
                processBatchBitmapItem(
                    itemId = target.id,
                    quiz = target.quiz,
                    sequenceNumber = target.sequenceNumber,
                    rawBitmap = rawBmp,
                    precomputedOut = null,
                    initialTextAnswers = target.editableTextAnswers
                )
            }
        }
    }

    fun removeFailedBatchItems() {
        removeBatchItemsWhere { it.status == BatchItemStatus.FAILED }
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
            val committedByQuiz = linkedMapOf<String, Pair<QuizTemplate, MutableList<ScanResult>>>()
            var lastFailure: Throwable? = null

            for (item in targets) {
                val resultId = UUID.randomUUID().toString()
                val savedPath = withContext(Dispatchers.IO) {
                    batchImageStore.load(item.imagePath)?.let { bmp ->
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
                    val bucket = committedByQuiz.getOrPut(item.quiz.id) { item.quiz to mutableListOf() }
                    bucket.second.add(scanResult)
                } else {
                    lastFailure = saveRes.exceptionOrNull()
                }
            }

            if (committedIds.isNotEmpty()) {
                val (committedItems, remaining) = _batchQueue.value.partition { it.id in committedIds }
                _batchQueue.value = remaining
                // The result photo is now saved separately, so the queue copies can go.
                withContext(Dispatchers.IO) {
                    committedItems.forEach { batchImageStore.delete(it.imagePath) }
                }
                val activeBatchReview = _pendingReview.value?.batchItemId
                if (activeBatchReview != null && activeBatchReview in committedIds) {
                    _pendingReview.value = null
                }
                committedByQuiz.values.forEach { (q, resList) ->
                    val mean = (resList.map { it.percentage }.average() * 10.0).let { kotlin.math.round(it) / 10.0 }
                    val passCnt = resList.count { it.percentage >= UiConfig.ScoreThresholds.Pass }
                    val passPct = ((passCnt.toDouble() / resList.size.coerceAtLeast(1)) * 1000.0)
                        .let { kotlin.math.round(it) / 10.0 }
                    val classesText = resList.mapNotNull { it.className.takeIf(String::isNotBlank) }
                        .distinct()
                        .joinToString(", ")
                    logHistory(
                        quiz = q,
                        eventType = ExamHistoryEventType.BATCH_SCAN,
                        className = classesText,
                        sheetsProcessed = resList.size,
                        meanPercentage = mean,
                        passRate = passPct,
                        details = "${resList.size} sheets • Mean $mean%"
                    )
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
                scheduleAutoDriveBackup()
                onComplete(committedIds.size)
            } else {
                _statusMessage.value = lastFailure?.localizedMessage ?: "Failed to sync batch queue"
            }
        }
    }

    private fun logHistory(
        quiz: QuizTemplate,
        eventType: ExamHistoryEventType,
        className: String = "",
        sheetsProcessed: Int = 0,
        meanPercentage: Double? = null,
        passRate: Double? = null,
        details: String = ""
    ) {
        val entry = ExamHistoryEntry(
            quizId = quiz.id,
            quizTitle = quiz.title,
            templateCode = quiz.templateCode,
            subject = quiz.subject.ifBlank { _defaultSubject.value.trim() },
            schoolName = quiz.schoolName.ifBlank { _defaultSchoolName.value.trim() },
            eventType = eventType,
            className = className,
            sheetsProcessed = sheetsProcessed,
            meanPercentage = meanPercentage,
            passRate = passRate,
            details = details
        )
        viewModelScope.launch {
            repository.recordExamHistory(entry)
        }
    }

    fun deleteExamHistoryEntry(entryId: String) {
        viewModelScope.launch {
            repository.deleteExamHistory(entryId)
        }
    }

    fun clearExamHistory() {
        viewModelScope.launch {
            val res = repository.clearExamHistory()
            if (res.isSuccess) {
                _statusMessage.value = if (_isArabic.value) "تم مسح سجل الاختبارات" else "Exam history cleared"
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
                scheduleAutoDriveBackup()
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
                scheduleAutoDriveBackup()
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
                logHistory(
                    quiz = quiz,
                    eventType = ExamHistoryEventType.EXPORT_OMR,
                    details = out.fileName
                )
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
                logHistory(
                    quiz = quiz,
                    eventType = ExamHistoryEventType.EXPORT_OMR,
                    details = out.fileName
                )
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
                logHistory(
                    quiz = quiz,
                    eventType = ExamHistoryEventType.EXPORT_PDF,
                    details = out.fileName
                )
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
                logHistory(
                    quiz = quiz,
                    eventType = ExamHistoryEventType.EXPORT_DOCX,
                    details = out.fileName
                )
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
                    val bytes = context.contentResolver.openInputStream(uri)?.use { BoundedIo.readAtMost(it, BoundedIo.MAX_SPREADSHEET_FILE_BYTES) }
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
                    val bytes = context.contentResolver.openInputStream(uri)?.use { BoundedIo.readAtMost(it, BoundedIo.MAX_SPREADSHEET_FILE_BYTES) }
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
    // Exam Sharing: send as a file, receive a file or an exam code
    // -------------------------------------------------------------------------

    private val _pendingExamImport = MutableStateFlow<PendingExamImport?>(null)
    val pendingExamImport: StateFlow<PendingExamImport?> = _pendingExamImport.asStateFlow()

    // Assigned before the open/confirm calls return, so a code read twice in a row is seen as busy.
    private var examOpenJob: Job? = null
    private var examSaveJob: Job? = null

    fun shareExamFile(context: Context, exams: List<QuizTemplate>) {
        if (exams.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    val fileName = SharedExamCodec.fileNameFor(exams.first())
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, fileName)
                    file.writeText(SharedExamCodec.encodeFile(exams), Charsets.UTF_8)
                    ExportOutcome(
                        shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
                        fileName = fileName,
                        mimeType = "application/json",
                        savedToPublicFolder = false
                    )
                }
            }
            _isBusy.value = false
            outcome.onSuccess { out ->
                _latestExport.value = out
                TemplateExporter.shareFile(context, out)
            }.onFailure {
                _statusMessage.value = if (_isArabic.value) "تعذّر تجهيز ملف الاختبار" else "Couldn't prepare the exam file"
            }
        }
    }

    /** A file from the file picker, "Open with" or "Share to". The newest file replaces anything still opening. */
    fun openSharedExamFile(context: Context, uri: Uri) {
        examOpenJob?.cancel()
        examOpenJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { readSharedExamFile(context, uri) }
            if (result == null) {
                _statusMessage.value = if (_isArabic.value) "تعذّر فتح هذا الملف" else "Couldn't open this file"
            } else {
                offerExamImport(result, fromCode = false)
            }
        }
    }

    /**
     * Text read by the exam-code scanner. False when it isn't an OptiGrade code, so the scanner
     * can say so and keep looking.
     */
    fun openSharedExamCode(text: String): Boolean {
        if (!ExamQrPayload.isExamCode(text)) return false
        // The camera reads the same code many times a second: ignore codes while one is in hand.
        val busy = _pendingExamImport.value != null ||
            examOpenJob?.isActive == true ||
            examSaveJob?.isActive == true
        if (busy) return true
        examOpenJob = viewModelScope.launch {
            offerExamImport(withContext(Dispatchers.Default) { ExamQrPayload.decode(text) }, fromCode = true)
        }
        return true
    }

    /**
     * Saves the waiting exams. [onSaved] gets them as saved, on the main thread, only after a
     * successful save and just before the "Imported" message, so a caller can offer something with it.
     */
    fun confirmExamImport(choice: ExamImportChoice, onSaved: (List<QuizTemplate>) -> Unit = {}) {
        val pending = _pendingExamImport.value ?: return
        // Cleared first, so a second tap can't save the exams twice.
        _pendingExamImport.value = null
        examSaveJob = viewModelScope.launch {
            val saved = runCatching {
                // A fresh read: Keep both must rename exactly the exams that are on the phone now.
                val existing = repository.getAllQuizzesOnce().associateBy { it.id }
                val resolved = ExamSharePlanner.resolve(pending.exams, existing.keys, choice) {
                    UUID.randomUUID().toString()
                }
                // A code can't carry the exam paper, so Replace keeps the phone's question texts and layout (ruling R6).
                val toSave = if (choice == ExamImportChoice.REPLACE && pending.fromCode) {
                    resolved.map { incoming ->
                        existing[incoming.id]?.let { ExamSharePlanner.keepPaperLayout(incoming, it) } ?: incoming
                    }
                } else {
                    resolved
                }
                // saveQuiz keeps a replaced exam's graded count and creation date.
                toSave.forEach { repository.saveQuiz(it).getOrThrow() }
                toSave
            }
            saved.onSuccess { exams ->
                onSaved(exams)
                val count = exams.size
                _statusMessage.value = if (_isArabic.value) {
                    formatArabicNumerals("تم استيراد $count اختبار", _arabicNumeralStyle.value)
                } else {
                    "Imported $count exam(s)"
                }
                scheduleAutoDriveBackup()
            }.onFailure {
                _statusMessage.value = if (_isArabic.value) "تعذّر حفظ الاختبار المستلم" else "Couldn't save the received exam"
            }
        }
    }

    fun cancelExamImport() {
        _pendingExamImport.value = null
    }

    private suspend fun offerExamImport(result: SharedExamResult, fromCode: Boolean) {
        when (result) {
            is SharedExamResult.Failure -> {
                _statusMessage.value = sharedExamErrorText(result.error)
            }
            is SharedExamResult.Success -> {
                // The database, not quizzesState: after a cold start through "Open with" the list may not be loaded yet.
                val existing = repository.getAllQuizzesOnce()
                _pendingExamImport.value = PendingExamImport(
                    exams = result.exams,
                    alreadyHere = ExamSharePlanner.alreadyHere(result.exams, existing),
                    fromCode = fromCode
                )
            }
        }
    }

    /** Null when the file can't be read at all. */
    private fun readSharedExamFile(context: Context, uri: Uri): SharedExamResult? {
        val input = try {
            context.contentResolver.openInputStream(uri)
        } catch (_: Exception) {
            null
        }
        if (input == null) return null
        val bytes = try {
            input.use { BoundedIo.readAtMost(it, SharedExamCodec.MAX_FILE_BYTES + 1) }
        } catch (_: IllegalArgumentException) {
            // readAtMost stops a stream past the limit before decodeFile can classify it (ruling R3).
            return SharedExamResult.Failure(SharedExamError.TOO_LARGE)
        } catch (_: Exception) {
            return null
        }
        return SharedExamCodec.decodeFile(bytes)
    }

    private fun sharedExamErrorText(error: SharedExamError): String {
        val (en, ar) = when (error) {
            SharedExamError.NOT_AN_EXAM ->
                "This file isn't an OptiGrade exam" to "هذا الملف ليس اختبار OptiGrade"
            SharedExamError.NEWER_VERSION ->
                "This exam was made with a newer OptiGrade. Update the app to open it." to
                    "أُنشئ هذا الاختبار بإصدار أحدث من OptiGrade. حدّث التطبيق لفتحه."
            SharedExamError.TOO_LARGE ->
                "This file is too large to be an exam" to "هذا الملف أكبر من أن يكون اختبارًا"
            SharedExamError.TOO_MANY_EXAMS ->
                "This file has more exams than OptiGrade can open at once" to
                    "يحتوي هذا الملف على اختبارات أكثر مما يستطيع OptiGrade فتحه دفعة واحدة"
            SharedExamError.DAMAGED ->
                "This exam file or code is damaged" to "ملف الاختبار أو رمزه تالف"
        }
        return if (_isArabic.value) ar else en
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
            logHistory(
                quiz = enrichedBase,
                eventType = ExamHistoryEventType.VERSIONS_GENERATED,
                sheetsProcessed = savedVersions.size,
                details = savedVersions.joinToString(", ") { it.templateCode }
            )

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
                scheduleAutoDriveBackup()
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
                scheduleAutoDriveBackup()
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
                scheduleAutoDriveBackup()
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
                scheduleAutoDriveBackup()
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
                    val bytes = context.contentResolver.openInputStream(uri)?.use { BoundedIo.readAtMost(it, BoundedIo.MAX_SPREADSHEET_FILE_BYTES) }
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
                scheduleAutoDriveBackup()
                onComplete()
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to import student roster"
            }
        }
    }

    // -------------------------------------------------------------------------
    // Google Drive Backup & Reinstall-Safe JSON Archive
    // -------------------------------------------------------------------------

    fun setDriveAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DRIVE_AUTO_BACKUP, enabled).apply()
        _driveBackupState.update { it.copy(autoBackupEnabled = enabled) }
        if (enabled && !cachedDriveAccessToken.isNullOrBlank()) {
            scheduleAutoDriveBackup()
        }
    }

    fun disconnectGoogleDrive() {
        cachedDriveAccessToken = null
        cachedDriveFileId = null
        pendingDriveAction = null
        autoBackupJob?.cancel()
        prefs.edit()
            .remove(KEY_DRIVE_CONNECTED_EMAIL)
            .putBoolean(KEY_DRIVE_AUTO_BACKUP, false)
            .apply()
        _driveBackupState.update {
            it.copy(
                isConnected = false,
                connectedEmail = "",
                autoBackupEnabled = false,
                isSyncing = false,
                statusNote = if (_isArabic.value) "تم فصل Google Drive" else "Google Drive disconnected"
            )
        }
    }

    fun requestDriveAction(
        activityContext: Context,
        action: DrivePendingAction,
        onLaunchIntentSender: (IntentSenderRequest) -> Unit
    ) {
        val cached = cachedDriveAccessToken
        if (!cached.isNullOrBlank() && action != DrivePendingAction.CONNECT_ONLY) {
            executeDriveActionWithToken(cached, action)
            return
        }

        val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(GoogleDriveBackupClient.SCOPE_DRIVE_FILE),
                    Scope(GoogleDriveBackupClient.SCOPE_USERINFO_EMAIL)
                )
            )
            .build()

        _driveBackupState.update { it.copy(isSyncing = true, statusNote = "") }
        Identity.getAuthorizationClient(activityContext)
            .authorize(authRequest)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pi = result.pendingIntent
                    if (pi != null) {
                        pendingDriveAction = action
                        _driveBackupState.update { it.copy(isSyncing = false) }
                        onLaunchIntentSender(IntentSenderRequest.Builder(pi.intentSender).build())
                    } else {
                        _driveBackupState.update {
                            it.copy(isSyncing = false, statusNote = "Google authorization prompt unavailable")
                        }
                    }
                } else {
                    val token = result.accessToken.orEmpty()
                    if (token.isBlank()) {
                        _driveBackupState.update {
                            it.copy(isSyncing = false, statusNote = "No Drive access token returned")
                        }
                    } else {
                        cachedDriveAccessToken = token
                        executeDriveActionWithToken(token, action)
                    }
                }
            }
            .addOnFailureListener { exc ->
                val note = formatAuthFailureMessage(exc)
                _driveBackupState.update { it.copy(isSyncing = false, statusNote = note) }
                _statusMessage.value = note
            }
    }

    fun handleDriveAuthorizationResult(
        activityContext: Context,
        resultCode: Int,
        data: Intent?
    ) {
        val action = pendingDriveAction ?: DrivePendingAction.CONNECT_ONLY
        pendingDriveAction = null
        if (resultCode != Activity.RESULT_OK || data == null) {
            _driveBackupState.update {
                it.copy(
                    isSyncing = false,
                    statusNote = if (_isArabic.value) "تم إلغاء تفويض Google Drive" else "Google Drive sign-in cancelled"
                )
            }
            return
        }

        runCatching {
            Identity.getAuthorizationClient(activityContext).getAuthorizationResultFromIntent(data)
        }.onSuccess { authRes ->
            val token = authRes.accessToken.orEmpty()
            if (token.isBlank()) {
                val msg = if (_isArabic.value) "لم يتم منح إذن Google Drive" else "Google Drive permission was not granted"
                _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
                _statusMessage.value = msg
            } else {
                cachedDriveAccessToken = token
                executeDriveActionWithToken(token, action)
            }
        }.onFailure { exc ->
            val note = formatAuthFailureMessage(exc)
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = note) }
            _statusMessage.value = note
        }
    }

    private fun executeDriveActionWithToken(token: String, action: DrivePendingAction) {
        viewModelScope.launch {
            _driveBackupState.update { it.copy(isSyncing = true, statusNote = "") }
            val resolvedEmail = driveBackupClient.fetchAccountEmail(token).orEmpty()
            if (resolvedEmail.isNotBlank()) {
                prefs.edit().putString(KEY_DRIVE_CONNECTED_EMAIL, resolvedEmail).apply()
            }
            _driveBackupState.update {
                it.copy(
                    isConnected = true,
                    connectedEmail = resolvedEmail.ifBlank { it.connectedEmail }
                )
            }

            when (action) {
                DrivePendingAction.CONNECT_ONLY -> {
                    val existing = driveBackupClient.findLatestBackupFile(token).getOrNull()
                    if (existing != null) {
                        cachedDriveFileId = existing.fileId
                    }
                    val note = if (_isArabic.value) {
                        "تم الاتصال بـ Google Drive بنجاح"
                    } else {
                        "Connected to Google Drive"
                    }
                    _driveBackupState.update { it.copy(isSyncing = false, statusNote = note) }
                    _statusMessage.value = note
                }
                DrivePendingAction.BACKUP -> {
                    performDriveBackupWithToken(token, silent = false)
                }
                DrivePendingAction.RESTORE -> {
                    performDriveRestoreWithToken(token)
                }
            }
        }
    }

    private suspend fun performDriveBackupWithToken(token: String, silent: Boolean) {
        val snapshot = buildFullBackupSnapshot()
        val jsonBytes = withContext(Dispatchers.Default) {
            OptiGradeBackupCodec.encodeSnapshot(snapshot).toByteArray(StandardCharsets.UTF_8)
        }
        val existingId = cachedDriveFileId
            ?: driveBackupClient.findLatestBackupFile(token).getOrNull()?.fileId

        val uploadRes = driveBackupClient.uploadBackup(token, jsonBytes, existingId)
        uploadRes.onSuccess { meta ->
            cachedDriveFileId = meta.fileId
            val now = System.currentTimeMillis()
            val summary = formatBackupSummary(
                quizzes = snapshot.quizzes.size,
                results = snapshot.scanResults.size,
                classes = snapshot.schoolClasses.size
            )
            prefs.edit()
                .putLong(KEY_DRIVE_LAST_BACKUP_MS, now)
                .putString(KEY_DRIVE_LAST_SUMMARY, summary)
                .apply()
            val note = if (_isArabic.value) {
                "تم النسخ الاحتياطي إلى Google Drive ($summary)"
            } else {
                "Backed up to Google Drive ($summary)"
            }
            _driveBackupState.update {
                it.copy(
                    isConnected = true,
                    isSyncing = false,
                    lastBackupAtMillis = now,
                    lastBackupSummary = summary,
                    statusNote = note
                )
            }
            if (!silent) {
                _statusMessage.value = note
            }
        }.onFailure { err ->
            val rawMsg = err.localizedMessage ?: "Google Drive upload failed"
            if (rawMsg.contains("401")) cachedDriveAccessToken = null
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = rawMsg) }
            if (!silent) {
                _statusMessage.value = rawMsg
            }
        }
    }

    private suspend fun performDriveRestoreWithToken(token: String) {
        val lookupRes = driveBackupClient.findLatestBackupFile(token)
        lookupRes.onFailure { err ->
            val msg = err.localizedMessage ?: "Failed to check Google Drive"
            if (msg.contains("401")) cachedDriveAccessToken = null
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
            _statusMessage.value = msg
            return
        }
        val meta = lookupRes.getOrNull()
        if (meta == null) {
            val msg = if (_isArabic.value) {
                "لا توجد نسخة احتياطية محفوظة في Google Drive بعد"
            } else {
                "No OptiGrade backup file found in your Google Drive"
            }
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
            _statusMessage.value = msg
            return
        }
        cachedDriveFileId = meta.fileId
        val downloadRes = driveBackupClient.downloadBackup(token, meta.fileId)
        downloadRes.onFailure { err ->
            val msg = err.localizedMessage ?: "Failed to download Google Drive backup"
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
            _statusMessage.value = msg
            return
        }

        val rawJson = downloadRes.getOrThrow()
        applyRawBackupJson(rawJson, fromDrive = true)
    }

    fun exportBackupToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _driveBackupState.update { it.copy(isSyncing = true, statusNote = "") }
            val res = runCatching {
                val snapshot = buildFullBackupSnapshot()
                val jsonBytes = withContext(Dispatchers.Default) {
                    OptiGradeBackupCodec.encodeSnapshot(snapshot).toByteArray(StandardCharsets.UTF_8)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(jsonBytes)
                        out.flush()
                    } ?: error("Unable to write to selected file")
                }
                snapshot
            }
            res.onSuccess { snapshot ->
                val summary = formatBackupSummary(
                    quizzes = snapshot.quizzes.size,
                    results = snapshot.scanResults.size,
                    classes = snapshot.schoolClasses.size
                )
                val now = System.currentTimeMillis()
                prefs.edit()
                    .putLong(KEY_DRIVE_LAST_BACKUP_MS, now)
                    .putString(KEY_DRIVE_LAST_SUMMARY, summary)
                    .apply()
                val msg = if (_isArabic.value) {
                    "تم حفظ ملف النسخة الاحتياطية ($summary)"
                } else {
                    "Saved backup archive ($summary)"
                }
                _driveBackupState.update {
                    it.copy(
                        isSyncing = false,
                        lastBackupAtMillis = now,
                        lastBackupSummary = summary,
                        statusNote = msg
                    )
                }
                _statusMessage.value = msg
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Backup export failed"
                _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
                _statusMessage.value = msg
            }
        }
    }

    fun importBackupFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _driveBackupState.update { it.copy(isSyncing = true, statusNote = "") }
            val readRes = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { BoundedIo.readAtMost(it, OptiGradeBackupCodec.MAX_BACKUP_BYTES) }
                        ?: error("Unable to open backup file")
                    require(bytes.size <= OptiGradeBackupCodec.MAX_BACKUP_BYTES) {
                        "Backup file is too large"
                    }
                    String(bytes, StandardCharsets.UTF_8)
                }
            }
            readRes.onFailure { err ->
                val msg = err.localizedMessage ?: "Could not read backup file"
                _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
                _statusMessage.value = msg
                return@launch
            }
            applyRawBackupJson(readRes.getOrThrow(), fromDrive = false)
        }
    }

    private suspend fun applyRawBackupJson(rawJson: String, fromDrive: Boolean) {
        val decoded = withContext(Dispatchers.Default) {
            OptiGradeBackupCodec.decodeSnapshot(rawJson)
        }
        decoded.onFailure { err ->
            val msg = err.localizedMessage ?: "Invalid backup data"
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
            _statusMessage.value = msg
            return
        }
        val snapshot = decoded.getOrThrow()
        val restoreRes = repository.restoreBackupSnapshot(snapshot)
        restoreRes.onSuccess { counts ->
            restorePreferencesFromSnapshot(snapshot.preferences)
            val summary = formatBackupSummary(
                quizzes = counts.quizzesCount,
                results = counts.resultsCount,
                classes = counts.classesCount
            )
            val msg = if (_isArabic.value) {
                if (fromDrive) "تمت الاستعادة من Google Drive ($summary)"
                else "تمت استعادة البيانات من الملف ($summary)"
            } else {
                if (fromDrive) "Restored from Google Drive ($summary)"
                else "Restored backup archive ($summary)"
            }
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
            _statusMessage.value = msg
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Restore failed"
            _driveBackupState.update { it.copy(isSyncing = false, statusNote = msg) }
            _statusMessage.value = msg
        }
    }

    private suspend fun buildFullBackupSnapshot(): OptiGradeBackupSnapshot {
        val dbPart = repository.exportDatabaseBackupSnapshot()
        val prefsSnap = OptiGradeBackupPreferencesSnapshot(
            isArabic = _isArabic.value,
            arabicNumeralStyle = _arabicNumeralStyle.value.name,
            themeMode = _themeMode.value.name,
            defaultScoringMode = _defaultScoringMode.value.name,
            defaultPointsPerQuestion = _defaultPointsPerQuestion.value,
            defaultSchoolName = _defaultSchoolName.value,
            defaultSubject = _defaultSubject.value,
            defaultCurriculum = _defaultCurriculum.value,
            defaultExamTime = _defaultExamTime.value,
            examTimePresets = _examTimePresets.value,
            defaultExamLayout = _defaultExamLayout.value,
            savedLayoutTemplates = _savedLayoutTemplates.value
        )
        return dbPart.copy(preferences = prefsSnap)
    }

    private fun restorePreferencesFromSnapshot(prefsSnap: OptiGradeBackupPreferencesSnapshot?) {
        if (prefsSnap == null) return
        val editor = prefs.edit()
            .putString(KEY_DEFAULT_SCORING, ScoringMode.fromRaw(prefsSnap.defaultScoringMode).name)
            .putFloat(KEY_DEFAULT_POINTS, prefsSnap.defaultPointsPerQuestion.toFloat().coerceIn(0.25f, 100f))
            .putString(KEY_SCHOOL_NAME, prefsSnap.defaultSchoolName)
            .putString(KEY_DEFAULT_SUBJECT, prefsSnap.defaultSubject)
            .putString(KEY_DEFAULT_CURRICULUM, prefsSnap.defaultCurriculum)

        if (prefsSnap.defaultExamTime.isNotBlank()) {
            editor.putString(KEY_EXAM_TIME, prefsSnap.defaultExamTime)
        }
        if (prefsSnap.examTimePresets.isNotEmpty()) {
            editor.putString(KEY_EXAM_TIME_PRESETS, JSONArray(prefsSnap.examTimePresets).toString())
        }
        if (prefsSnap.defaultExamLayout != null) {
            editor.putString(KEY_DEFAULT_EXAM_LAYOUT, JsonMapCodec.encodeExamLayoutTemplate(prefsSnap.defaultExamLayout))
        }
        if (prefsSnap.savedLayoutTemplates.isNotEmpty()) {
            editor.putString(KEY_SAVED_LAYOUT_TEMPLATES, JsonMapCodec.encodeExamLayoutTemplateList(prefsSnap.savedLayoutTemplates))
        }
        editor.apply()

        _defaultScoringMode.value = ScoringMode.fromRaw(prefsSnap.defaultScoringMode)
        _defaultPointsPerQuestion.value = prefsSnap.defaultPointsPerQuestion.coerceIn(0.25, 100.0)
        _defaultSchoolName.value = prefsSnap.defaultSchoolName
        _defaultSubject.value = prefsSnap.defaultSubject
        _defaultCurriculum.value = prefsSnap.defaultCurriculum
        if (prefsSnap.defaultExamTime.isNotBlank()) {
            _defaultExamTime.value = prefsSnap.defaultExamTime
        }
        if (prefsSnap.examTimePresets.isNotEmpty()) {
            _examTimePresets.value = prefsSnap.examTimePresets
        }
        if (prefsSnap.defaultExamLayout != null) {
            _defaultExamLayout.value = prefsSnap.defaultExamLayout
        }
        if (prefsSnap.savedLayoutTemplates.isNotEmpty()) {
            _savedLayoutTemplates.value = prefsSnap.savedLayoutTemplates
        }
    }

    private fun scheduleAutoDriveBackup() {
        if (!_driveBackupState.value.autoBackupEnabled) return
        val token = cachedDriveAccessToken
        autoBackupJob?.cancel()
        autoBackupJob = viewModelScope.launch {
            delay(3500L)
            if (!token.isNullOrBlank()) {
                performDriveBackupWithToken(token, silent = true)
            } else {
                val authRequest = AuthorizationRequest.builder()
                    .setRequestedScopes(
                        listOf(
                            Scope(GoogleDriveBackupClient.SCOPE_DRIVE_FILE),
                            Scope(GoogleDriveBackupClient.SCOPE_USERINFO_EMAIL)
                        )
                    )
                    .build()
                Identity.getAuthorizationClient(appContext)
                    .authorize(authRequest)
                    .addOnSuccessListener { res ->
                        val silentToken = res.accessToken
                        if (!res.hasResolution() && !silentToken.isNullOrBlank()) {
                            cachedDriveAccessToken = silentToken
                            viewModelScope.launch {
                                performDriveBackupWithToken(silentToken, silent = true)
                            }
                        }
                    }
            }
        }
    }

    private fun formatBackupSummary(quizzes: Int, results: Int, classes: Int): String =
        if (_isArabic.value) {
            formatArabicNumerals("$quizzes اختبار • $classes قسم • $results نتيجة", _arabicNumeralStyle.value)
        } else {
            "$quizzes exams • $classes classes • $results results"
        }

    private fun formatAuthFailureMessage(exc: Throwable): String {
        val code = (exc as? ApiException)?.statusCode
        return when (code) {
            CommonStatusCodes.NETWORK_ERROR ->
                if (_isArabic.value) "تعذر الاتصال بالإنترنت لربط Google Drive" else "Network error connecting to Google Drive"
            CommonStatusCodes.DEVELOPER_ERROR ->
                if (_isArabic.value) {
                    "يتطلب هذا الإصدار ربط SHA-1 للعميل السحابي، أو استخدم حفظ/استعادة ملف النسخة أدناه عبر مجلد Google Drive."
                } else {
                    "Cloud OAuth client SHA-1 setup required for one-tap Drive sync. Use 'Save Backup File' below and pick Google Drive directly."
                }
            else -> exc.localizedMessage ?: "Google Drive authorization error"
        }
    }

    override fun onCleared() {
        super.onCleared()
        autoBackupJob?.cancel()
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        hostServer.stop()
        // The queue lives in memory only, so its images are useless once the ViewModel is gone.
        batchImageStore.clearSession()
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
        const val KEY_DRIVE_CONNECTED_EMAIL = "pref_drive_connected_email"
        const val KEY_DRIVE_LAST_BACKUP_MS = "pref_drive_last_backup_ms"
        const val KEY_DRIVE_LAST_SUMMARY = "pref_drive_last_summary"
        const val KEY_DRIVE_AUTO_BACKUP = "pref_drive_auto_backup"
        const val KEY_HOST_PIN = "pref_host_pin"
        const val KEY_HOST_PIN_ENABLED = "pref_host_pin_enabled"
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
