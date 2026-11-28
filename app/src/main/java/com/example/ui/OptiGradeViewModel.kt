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
import com.example.data.local.LocalOptiGradeRepository
import com.example.data.model.AppThemeMode
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CustomQuestionType
import com.example.data.model.QuestionType
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.data.model.ScoringMode
import com.example.i18n.formatArabicNumerals
import com.example.omr.ExamSpreadsheetCodec
import com.example.omr.ExportOutcome
import com.example.omr.ImportedExamResult
import com.example.omr.OmrGrader
import com.example.omr.OmrScanOutput
import com.example.omr.OmrScannerEngine
import com.example.omr.ScanStatus
import com.example.omr.SheetSpec
import com.example.omr.TemplateExporter
import com.example.server.HostServerState
import com.example.server.MobileHostServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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

data class PendingScanReview(
    val quiz: QuizTemplate,
    val scanOutput: OmrScanOutput,
    val previewBitmap: Bitmap?,
    val editableAnswers: Map<Int, List<String>>,
    val editableTextAnswers: Map<Int, String> = emptyMap(),
    val croppedTextBoxes: Map<Int, Bitmap> = emptyMap(),
    val annotatedBitmap: Bitmap? = null,
    val studentName: String = "",
    val studentCode: String = ""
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
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null
    )

    private val _pendingReview = MutableStateFlow<PendingScanReview?>(null)
    val pendingReview: StateFlow<PendingScanReview?> = _pendingReview.asStateFlow()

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
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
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

    fun updateExamHeaderDefaults(schoolName: String, subject: String, examTime: String) {
        val cleanSchool = schoolName.take(80)
        val cleanSubject = subject.take(80)
        val cleanTime = examTime.take(40)
        _defaultSchoolName.value = cleanSchool
        _defaultSubject.value = cleanSubject
        _defaultExamTime.value = cleanTime
        prefs.edit()
            .putString(KEY_SCHOOL_NAME, cleanSchool)
            .putString(KEY_DEFAULT_SUBJECT, cleanSubject)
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

    fun saveOrUpdateQuiz(quiz: QuizTemplate, onComplete: (QuizTemplate) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val isNew = quiz.id.isBlank()
            val normalized = quiz.copy(
                schoolName = quiz.schoolName.ifBlank { _defaultSchoolName.value.trim() },
                subject = quiz.subject.ifBlank { _defaultSubject.value.trim() },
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
                _statusMessage.value = if (_isArabic.value) "تم حذف الاختبار ونتائجه" else "Quiz and associated results deleted"
            }.onFailure { err ->
                _statusMessage.value = err.localizedMessage ?: "Failed to delete quiz"
            }
        }
    }

    fun processBitmapForGrading(bitmap: Bitmap, quiz: QuizTemplate) {
        viewModelScope.launch {
            _isBusy.value = true
            val spec = SheetSpec.fromQuiz(quiz)
            val triple = withContext(Dispatchers.Default) {
                val scanOut = OmrScannerEngine.scanBitmap(bitmap, spec)
                if (scanOut.status == ScanStatus.LOCKED_AND_GRADED) {
                    val crops = OmrScannerEngine.cropTextBoxSnapshots(bitmap, scanOut, spec)
                    val annotated = TemplateExporter.renderAnnotatedSheetBitmap(
                        bitmap, scanOut, quiz, scanOut.detectedAnswers
                    )
                    Triple(scanOut, crops, annotated)
                } else {
                    Triple(scanOut, emptyMap<Int, Bitmap>(), null)
                }
            }
            _isBusy.value = false
            val (scanOut, crops, annotated) = triple
            if (scanOut.status == ScanStatus.LOCKED_AND_GRADED) {
                _pendingReview.value = PendingScanReview(
                    quiz = quiz,
                    scanOutput = scanOut,
                    previewBitmap = bitmap,
                    editableAnswers = scanOut.detectedAnswers,
                    croppedTextBoxes = crops,
                    annotatedBitmap = annotated
                )
            } else {
                _statusMessage.value = if (_isArabic.value) {
                    "تعذّر اكتشاف علامات الزوايا الأربع. ضع الورقة داخل الإطار وحاول مجدداً."
                } else {
                    "Could not detect all 4 corner markers. Align sheet inside frame and try again."
                }
            }
        }
    }

    fun setPendingScanFromLiveFrame(quiz: QuizTemplate, scanOut: OmrScanOutput, capturedBitmap: Bitmap?) {
        if (scanOut.status != ScanStatus.LOCKED_AND_GRADED) return
        viewModelScope.launch {
            val spec = SheetSpec.fromQuiz(quiz)
            val (crops, annotated) = withContext(Dispatchers.Default) {
                if (capturedBitmap != null) {
                    val c = OmrScannerEngine.cropTextBoxSnapshots(capturedBitmap, scanOut, spec)
                    val a = TemplateExporter.renderAnnotatedSheetBitmap(
                        capturedBitmap, scanOut, quiz, scanOut.detectedAnswers
                    )
                    c to a
                } else {
                    emptyMap<Int, Bitmap>() to null
                }
            }
            _pendingReview.value = PendingScanReview(
                quiz = quiz,
                scanOutput = scanOut,
                previewBitmap = capturedBitmap,
                editableAnswers = scanOut.detectedAnswers,
                croppedTextBoxes = crops,
                annotatedBitmap = annotated
            )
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
            if (scanOut.status == ScanStatus.LOCKED_AND_GRADED) {
                _pendingReview.value = PendingScanReview(
                    quiz = quiz,
                    scanOutput = scanOut,
                    previewBitmap = bmp,
                    editableAnswers = scanOut.detectedAnswers,
                    editableTextAnswers = simText,
                    croppedTextBoxes = crops,
                    annotatedBitmap = annotated,
                    studentName = if (_isArabic.value) "طالب تجريبي" else "Sample Student",
                    studentCode = "STU-${quiz.studentCount + 101}"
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
        val baseBmp = current.previewBitmap
        val newAnnotated = if (baseBmp != null) {
            TemplateExporter.renderAnnotatedSheetBitmap(baseBmp, current.scanOutput, current.quiz, updated)
        } else {
            current.annotatedBitmap
        }
        _pendingReview.value = current.copy(
            editableAnswers = updated,
            annotatedBitmap = newAnnotated
        )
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
        _pendingReview.value = current.copy(studentName = name, studentCode = code)
    }

    fun dismissPendingReview() {
        _pendingReview.value = null
    }

    fun commitPendingScanResult() {
        val review = _pendingReview.value ?: return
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
                existingId = resultId
            )
            val res = repository.saveScanResult(scanResult)
            _isBusy.value = false
            res.onSuccess {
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
            existingId = existing.id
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
                withContext(Dispatchers.IO) { TemplateExporter.exportSheetPng(context, quiz) }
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
                withContext(Dispatchers.IO) { TemplateExporter.exportSheetPdf(context, quiz) }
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
                        arabicNumeralStyle = _arabicNumeralStyle.value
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

    fun copyAiTemplatePrompt(context: Context, quiz: QuizTemplate) {
        val text = ExamSpreadsheetCodec.buildAiPromptTemplate(quiz, isArabic = _isArabic.value)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("OptiGrade AI Template", text))
        _statusMessage.value = if (_isArabic.value) {
            "تم نسخ قالب الأسئلة وتعليمات الذكاء الاصطناعي"
        } else {
            "AI template prompt & columns copied to clipboard"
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
            val parsedRes = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Unable to open selected file")
                    ExamSpreadsheetCodec.parseSpreadsheetBytes(
                        bytes = bytes,
                        currentQuiz = targetQuiz,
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
        const val KEY_EXAM_TIME = "pref_exam_time"
        const val KEY_EXAM_TIME_PRESETS = "pref_exam_time_presets"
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
