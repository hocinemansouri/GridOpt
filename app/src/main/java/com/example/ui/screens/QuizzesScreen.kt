package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import com.example.i18n.LocalAppStrings
import com.example.omr.TemplateExporter
import com.example.share.ExamSharePlanner
import com.example.ui.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SyncDialogWindowLayoutDirection
import com.example.ui.config.UiConfig
import com.example.ui.config.UiStateSavers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun QuizzesScreen(
    quizzesState: UiState<List<QuizTemplate>>,
    selectedQuiz: QuizTemplate?,
    defaultSchoolName: String = "",
    defaultSubject: String = "",
    defaultCurriculum: String = "",
    defaultExamTime: String = "",
    pendingPreviewQuizId: String? = null,
    onConsumePendingPreview: () -> Unit = {},
    onSelectQuiz: (String) -> Unit,
    onNavigateToScan: (String) -> Unit,
    onBatchScan: (QuizTemplate) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onCreateQuiz: () -> Unit = {},
    onEditQuiz: (QuizTemplate) -> Unit = {},
    onEditTemplateLayout: (QuizTemplate) -> Unit = {},
    onUpdateOmrFieldConfig: (QuizTemplate, OmrFieldConfig) -> Unit = { _, _ -> },
    onDeleteQuiz: (String) -> Unit,
    onExportPng: (QuizTemplate, Boolean) -> Unit,
    onExportPdf: (QuizTemplate, Boolean) -> Unit,
    onExportExamDocPdf: (QuizTemplate, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onExportExamDocx: (QuizTemplate, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onExportExcelTemplate: (QuizTemplate, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onCopyAiPrompt: (QuizTemplate, String?, String?) -> Unit = { _, _, _ -> },
    onImportExcelIntoQuiz: (Uri, QuizTemplate) -> Unit = { _, _ -> },
    onShareExamFile: (List<QuizTemplate>) -> Unit = {},
    onOpenSharedExamFile: (Uri) -> Unit = {},
    onOpenSharedExamCode: (String) -> Boolean = { false },
    examScanRequested: Boolean = false,
    onExamScanRequestConsumed: () -> Unit = {},
    onGenerateShuffledVersions: (
        baseQuiz: QuizTemplate,
        versionCount: Int,
        keepVersionAOriginal: Boolean,
        shuffleOptions: Boolean,
        exportMultiPdf: Boolean,
        includeOmrPage: Boolean,
        includeAnswerKeyPage: Boolean,
        shareImmediately: Boolean,
        onComplete: () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var templatePreviewQuizId by rememberSaveable { mutableStateOf<String?>(null) }
    var examDocPreviewQuizId by rememberSaveable { mutableStateOf<String?>(null) }
    var excelAiDialogQuizId by rememberSaveable { mutableStateOf<String?>(null) }
    var shuffleDialogQuizId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteConfirmQuizId by rememberSaveable { mutableStateOf<String?>(null) }
    var shareSheetQuizId by rememberSaveable { mutableStateOf<String?>(null) }
    var qrExamIds by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var importMenuOpen by remember { mutableStateOf(false) }
    var showExamScanner by rememberSaveable { mutableStateOf(false) }
    val examFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        // Any file type: a received exam is recognised by its content, not its name or type.
        if (uri != null) onOpenSharedExamFile(uri)
    }

    val activeQuizzes = (quizzesState as? UiState.Success)?.data.orEmpty()
    val templatePreviewQuiz = templatePreviewQuizId?.let { id -> activeQuizzes.firstOrNull { it.id == id } }
    val examDocPreviewQuiz = examDocPreviewQuizId?.let { id -> activeQuizzes.firstOrNull { it.id == id } }
    val excelAiDialogQuiz = excelAiDialogQuizId?.let { id -> activeQuizzes.firstOrNull { it.id == id } }
    val shuffleDialogQuiz = shuffleDialogQuizId?.let { id -> activeQuizzes.firstOrNull { it.id == id } }
    val deleteConfirmQuiz = deleteConfirmQuizId?.let { id -> activeQuizzes.firstOrNull { it.id == id } }
    val shareSheetQuiz = shareSheetQuizId?.let { id -> activeQuizzes.firstOrNull { it.id == id } }
    val qrExams = qrExamIds.mapNotNull { id -> activeQuizzes.firstOrNull { it.id == id } }

    LaunchedEffect(pendingPreviewQuizId, quizzesState) {
        val targetId = pendingPreviewQuizId ?: return@LaunchedEffect
        val quiz = (quizzesState as? UiState.Success)?.data?.firstOrNull { it.id == targetId }
        if (quiz != null) {
            examDocPreviewQuizId = quiz.id
            onConsumePendingPreview()
        }
    }

    // "Scan the next version" after a scanned import (ruling R4).
    LaunchedEffect(examScanRequested) {
        if (examScanRequested) {
            showExamScanner = true
            onExamScanRequestConsumed()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (quizzesState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(modifier = Modifier.padding(16.dp)) {
                    ErrorBanner(message = quizzesState.message)
                }
            }
            is UiState.Success -> {
                val quizzes = quizzesState.data
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = UiConfig.Layout.ScreenHorizontalPadding,
                        end = UiConfig.Layout.ScreenHorizontalPadding,
                        top = UiConfig.Layout.ScreenVerticalPadding,
                        bottom = UiConfig.Layout.FabBottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.ListGap)
                ) {
                    item(key = "quizzes_header", contentType = "header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = UiConfig.Spacing.Xxs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = s.quizzesHeading,
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    text = s.quizzesSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            // Icon only: a second labelled button would squeeze the heading on a phone.
                            Box {
                                FilledTonalButton(
                                    onClick = { importMenuOpen = true },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("quizzes_import_exam_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = s.importExamTitle,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = importMenuOpen,
                                    onDismissRequest = { importMenuOpen = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(s.importFromFileBtn) },
                                        leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                        onClick = {
                                            importMenuOpen = false
                                            examFileLauncher.launch(arrayOf("*/*"))
                                        },
                                        modifier = Modifier.testTag("import_exam_from_file_item")
                                    )
                                    DropdownMenuItem(
                                        text = { Text(s.scanExamCodeBtn) },
                                        leadingIcon = { Icon(Icons.Rounded.QrCode2, contentDescription = null) },
                                        onClick = {
                                            importMenuOpen = false
                                            showExamScanner = true
                                        },
                                        modifier = Modifier.testTag("import_exam_scan_code_item")
                                    )
                                }
                            }
                            Spacer(Modifier.width(UiConfig.Spacing.Sm))
                            FilledTonalButton(
                                onClick = onOpenHistory,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("quizzes_open_history_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = s.navExamHistory,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (quizzes.isEmpty()) {
                        item(key = "quizzes_empty", contentType = "empty") {
                            EmptyStateCard(
                                icon = Icons.Rounded.Quiz,
                                title = s.noQuizzesTitle,
                                subtitle = s.noQuizzesSubtitle,
                                action = {
                                    Button(
                                        onClick = onCreateQuiz,
                                        modifier = Modifier.testTag("empty_create_quiz_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null)
                                        Spacer(Modifier.width(UiConfig.Spacing.Sm))
                                        Text(s.createQuizTemplate)
                                    }
                                }
                            )
                        }
                    } else {
                        items(
                            items = quizzes,
                            key = { it.id },
                            contentType = { "quiz_card" }
                        ) { quiz ->
                            val isSelected = selectedQuiz?.id == quiz.id
                            val onSelectCb = remember(quiz.id) { { onSelectQuiz(quiz.id) } }
                            val onScanCb = remember(quiz.id) {
                                {
                                    onSelectQuiz(quiz.id)
                                    onNavigateToScan(quiz.id)
                                }
                            }
                            val onBatchScanCb = remember(quiz) { { onBatchScan(quiz) } }
                            val onPreviewTemplateCb = remember(quiz.id) { { templatePreviewQuizId = quiz.id } }
                            val onPreviewExamDocCb = remember(quiz.id) { { examDocPreviewQuizId = quiz.id } }
                            val onOpenExcelAiCb = remember(quiz.id) { { excelAiDialogQuizId = quiz.id } }
                            val onOpenShuffleCb = remember(quiz.id) { { shuffleDialogQuizId = quiz.id } }
                            val onEditLayoutCb = remember(quiz) { { onEditTemplateLayout(quiz) } }
                            val onShareCb = remember(quiz.id) { { shareSheetQuizId = quiz.id } }
                            val onEditCb = remember(quiz) { { onEditQuiz(quiz) } }
                            val onDeleteCb = remember(quiz.id) { { deleteConfirmQuizId = quiz.id } }
                            QuizCard(
                                quiz = quiz,
                                isSelected = isSelected,
                                defaultSchoolName = defaultSchoolName,
                                defaultSubject = defaultSubject,
                                defaultCurriculum = defaultCurriculum,
                                defaultExamTime = defaultExamTime,
                                onSelect = onSelectCb,
                                onScan = onScanCb,
                                onBatchScan = onBatchScanCb,
                                onPreviewTemplate = onPreviewTemplateCb,
                                onPreviewExamDoc = onPreviewExamDocCb,
                                onOpenExcelAi = onOpenExcelAiCb,
                                onOpenShuffle = onOpenShuffleCb,
                                onEditTemplateLayout = onEditLayoutCb,
                                onShare = onShareCb,
                                onEdit = onEditCb,
                                onDelete = onDeleteCb
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onCreateQuiz,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(UiConfig.Layout.FabEdgePadding)
                .testTag("create_quiz_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = s.createQuizTemplate)
        }
    }

    templatePreviewQuiz?.let { quiz ->
        TemplateExportDialog(
            quiz = quiz,
            defaultSchoolName = defaultSchoolName,
            defaultSubject = defaultSubject,
            defaultExamTime = defaultExamTime,
            onDismiss = { templatePreviewQuizId = null },
            onOpenTemplateEditor = {
                templatePreviewQuizId = null
                onEditTemplateLayout(quiz)
            },
            onUpdateOmrFieldConfig = { cfg -> onUpdateOmrFieldConfig(quiz, cfg) },
            onExportPng = { updatedQuiz, share -> onExportPng(updatedQuiz, share) },
            onExportPdf = { updatedQuiz, share -> onExportPdf(updatedQuiz, share) }
        )
    }

    excelAiDialogQuiz?.let { quiz ->
        ExcelAiWorkflowDialog(
            quiz = quiz,
            defaultSubject = defaultSubject,
            defaultCurriculum = defaultCurriculum,
            onDismiss = { excelAiDialogQuizId = null },
            onExportExcel = { asXlsx, share -> onExportExcelTemplate(quiz, asXlsx, share) },
            onCopyAiPrompt = { subOverride, currOverride ->
                onCopyAiPrompt(quiz, subOverride, currOverride)
            },
            onImportFile = { uri ->
                onImportExcelIntoQuiz(uri, quiz)
                excelAiDialogQuizId = null
            }
        )
    }

    examDocPreviewQuiz?.let { quiz ->
        ExamDocumentExportDialog(
            quiz = quiz,
            defaultSchoolName = defaultSchoolName,
            defaultSubject = defaultSubject,
            defaultCurriculum = defaultCurriculum,
            defaultExamTime = defaultExamTime,
            onOpenTemplateEditor = {
                examDocPreviewQuizId = null
                onEditTemplateLayout(quiz)
            },
            onOpenShuffleVersions = {
                examDocPreviewQuizId = null
                shuffleDialogQuizId = quiz.id
            },
            onDismiss = { examDocPreviewQuizId = null },
            onExportExamPdf = { includeOmr, includeKey, share ->
                onExportExamDocPdf(quiz, includeOmr, includeKey, share)
            },
            onExportExamDocx = { includeOmr, includeKey, share ->
                onExportExamDocx(quiz, includeOmr, includeKey, share)
            }
        )
    }

    shareSheetQuiz?.let { quiz ->
        val versions = remember(quiz, activeQuizzes) { ExamSharePlanner.versionsFor(quiz, activeQuizzes) }
        ShareExamSheet(
            versions = versions,
            onSendFile = { exams ->
                shareSheetQuizId = null
                onShareExamFile(exams)
            },
            onShowQr = { exams ->
                shareSheetQuizId = null
                qrExamIds = exams.map { it.id }
            },
            onDismiss = { shareSheetQuizId = null }
        )
    }

    if (qrExams.isNotEmpty()) {
        ExamQrDialog(
            exams = qrExams,
            onDismiss = { qrExamIds = emptyList() }
        )
    }

    // The import confirmation itself is hosted by OptiGradeApp, so it shows on any screen (ruling R8).
    if (showExamScanner) {
        ExamCodeScannerDialog(
            onCode = onOpenSharedExamCode,
            onDismiss = { showExamScanner = false }
        )
    }

    shuffleDialogQuiz?.let { quiz ->
        ShuffleVersionsDialog(
            quiz = quiz,
            onDismiss = { shuffleDialogQuizId = null },
            onGenerate = { versionCount, keepOriginal, shuffleOpts, exportPdf, includeOmr, includeKey, share ->
                onGenerateShuffledVersions(
                    quiz,
                    versionCount,
                    keepOriginal,
                    shuffleOpts,
                    exportPdf,
                    includeOmr,
                    includeKey,
                    share
                ) {
                    shuffleDialogQuizId = null
                }
            }
        )
    }

    deleteConfirmQuiz?.let { quiz ->
        AlertDialog(
            onDismissRequest = { deleteConfirmQuizId = null },
            title = { Text(s.deleteQuizTitle) },
            text = {
                Text("\"${quiz.title}\" (${quiz.studentCount} ${s.gradedUnit})")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteQuiz(quiz.id)
                        deleteConfirmQuizId = null
                    }
                ) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmQuizId = null }) {
                    Text(s.cancel)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuizCard(
    quiz: QuizTemplate,
    isSelected: Boolean,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultCurriculum: String,
    defaultExamTime: String,
    onSelect: () -> Unit,
    onScan: () -> Unit,
    onBatchScan: () -> Unit,
    onPreviewTemplate: () -> Unit,
    onPreviewExamDoc: () -> Unit,
    onOpenExcelAi: () -> Unit,
    onOpenShuffle: () -> Unit,
    onEditTemplateLayout: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    val border = if (isSelected) {
        BorderStroke(UiConfig.Borders.Selected, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant)
    }

    val scoringLabel = when (quiz.scoringModeEnum()) {
        ScoringMode.ALL_OR_NOTHING -> s.scoreExactMatch
        ScoringMode.PARTIAL_CREDIT -> s.scorePartialCredit
        ScoringMode.PENALTY_WRONG -> s.scoreNegativePenalty
    }

    val displaySchool = quiz.schoolName.ifBlank { defaultSchoolName }
    val displaySubject = quiz.subject.ifBlank { defaultSubject }
    val displayCurriculum = quiz.curriculum.ifBlank { defaultCurriculum }
    val displayTime = s.localizedExamTime(quiz.examTime.ifBlank { defaultExamTime })
    val headerSub = remember(displaySchool, displaySubject, displayCurriculum, displayTime) {
        listOf(displaySchool, displaySubject, displayCurriculum, displayTime)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
    }
    val hasMultiAnswer = remember(quiz) { quiz.hasMultiAnswerQuestions() }
    val hasMixedTypes = remember(quiz) { quiz.hasMixedQuestionTypes() }
    val writtenCnt = remember(quiz) { quiz.writtenQuestionsCount() }
    val optsBadge = remember(quiz) {
        if (quiz.customTypeDefs.isNotEmpty()) {
            quiz.customTypeDefs.values.joinToString(", ") { it.name }
        } else {
            val types = (1..quiz.questionCount.toInt()).map { quiz.typeFor(it) }.toSet()
            if (types.size == 1 && types.first() == QuestionType.MULTI_CHOICE_3) "A-C (3)"
            else "${quiz.optionLetters().first()}-${quiz.optionLetters().last()}"
        }
    }

    Card(
        onClick = onSelect,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quiz_card_${quiz.templateCode}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = quiz.templateCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (hasMultiAnswer) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = s.multiAnswerBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (hasMixedTypes) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = s.mixedTypesBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = quiz.title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (headerSub.isNotBlank()) {
                        Text(
                            text = headerSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row {
                    IconButton(
                        onClick = onEditTemplateLayout,
                        modifier = Modifier.testTag("edit_template_layout_btn_${quiz.templateCode}")
                    ) {
                        Icon(
                            Icons.Rounded.DashboardCustomize,
                            contentDescription = s.editTemplateLayout,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onShare,
                        modifier = Modifier.testTag("share_exam_btn_${quiz.templateCode}")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = s.shareExamTitle)
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = s.editQuizTemplate)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = s.deleteQuizTitle,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetaTag("${quiz.questionCount} ${s.questionsShort}")
                if (writtenCnt > 0) {
                    MetaTag("$writtenCnt ${s.writtenQuestionsBadge}")
                }
                if (quiz.examPageCount > 0) {
                    MetaTag("${quiz.examPageCount} ${s.examPagesUnit}")
                }
                if (quiz.examColumnCount > 1) {
                    MetaTag("${quiz.examColumnCount} ${s.examColumnUnit}")
                }
                if (quiz.omrPlacementEnum() != OmrBoxPlacement.OFF) {
                    MetaTag("OMR ${s.formatText("%.1f", quiz.omrWidthCm)}cm")
                }
                MetaTag(optsBadge)
                MetaTag(scoringLabel)
                MetaTag("${quiz.studentCount} ${s.gradedUnit}")
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPreviewExamDoc,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_exam_doc_btn_${quiz.templateCode}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(s.a4ExamPdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = onPreviewTemplate,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_template_btn_${quiz.templateCode}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(s.pngPdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Button(
                    onClick = onScan,
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("scan_quiz_btn_${quiz.templateCode}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(s.scanSheets, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onBatchScan,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("batch_scan_quiz_btn_${quiz.templateCode}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.DynamicFeed, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = s.batchScanBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onOpenExcelAi,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("excel_ai_btn_${quiz.templateCode}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.TableView, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = s.excelAiBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FilledTonalButton(
                    onClick = onOpenShuffle,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("shuffle_versions_btn_${quiz.templateCode}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = s.shuffleVersionsBtn,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun MetaTag(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateExportDialog(
    quiz: QuizTemplate,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultExamTime: String,
    onDismiss: () -> Unit,
    onOpenTemplateEditor: () -> Unit,
    onUpdateOmrFieldConfig: (OmrFieldConfig) -> Unit,
    onExportPng: (QuizTemplate, Boolean) -> Unit,
    onExportPdf: (QuizTemplate, Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    var localCfg by rememberSaveable(quiz.id, stateSaver = UiStateSavers.OmrFieldConfigSaver) {
        mutableStateOf(quiz.effectiveOmrFieldConfig())
    }
    LaunchedEffect(quiz.omrFieldConfig, quiz.omrShowTitle, quiz.omrShowSubject, quiz.omrShowStudentInfo, quiz.omrShowCode) {
        localCfg = quiz.effectiveOmrFieldConfig()
    }

    val effectiveQuiz = remember(quiz, localCfg, defaultSchoolName, defaultSubject, defaultExamTime) {
        quiz.copy(
            schoolName = quiz.schoolName.ifBlank { defaultSchoolName },
            subject = quiz.subject.ifBlank { defaultSubject },
            examTime = quiz.examTime.ifBlank { defaultExamTime }
        ).withOmrFieldConfig(localCfg)
    }

    val previewBitmap by produceState<Bitmap?>(initialValue = null, effectiveQuiz, s.numeralStyle) {
        value = withContext(Dispatchers.Default) {
            TemplateExporter.renderSheetPngBitmap(
                quiz = effectiveQuiz,
                widthPx = 900,
                arabicNumeralStyle = s.numeralStyle
            )
        }
    }

    fun applyCfg(next: OmrFieldConfig) {
        localCfg = next
        onUpdateOmrFieldConfig(next)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = UiConfig.Dialog.ViewerMaxHeight),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.sheetTemplateTitle, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${quiz.title} • ${quiz.templateCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onOpenTemplateEditor,
                            modifier = Modifier.testTag("template_export_edit_omr_btn")
                        ) {
                            Icon(Icons.Rounded.DashboardCustomize, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.editTemplateLayout)
                        }
                        TextButton(onClick = onDismiss) { Text(s.close) }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 210.dp, max = 330.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = previewBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = s.sheetTemplateTitle,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                                    .padding(8.dp)
                            )
                        } else {
                            CircularProgressIndicator()
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = s.omrCustomizeFieldsTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            applyCfg(
                                                OmrFieldConfig(
                                                    customTitleLabel = localCfg.customTitleLabel,
                                                    customNameLabel = localCfg.customNameLabel,
                                                    customIdLabel = localCfg.customIdLabel,
                                                    customScoreLabel = localCfg.customScoreLabel
                                                )
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("dialog_omr_preset_all")
                                    ) {
                                        Text(s.omrPresetShowAll, style = MaterialTheme.typography.labelSmall)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            applyCfg(
                                                OmrFieldConfig(
                                                    showSchoolName = false,
                                                    showTitle = false,
                                                    showCode = false,
                                                    showSubject = false,
                                                    showExamTime = false,
                                                    showQuestionSummary = false,
                                                    showStudentName = false,
                                                    showStudentId = false,
                                                    showScoreBox = false,
                                                    showColumnHeaders = false,
                                                    showQuestionNumbers = false,
                                                    showBubbleLetters = false,
                                                    customTitleLabel = localCfg.customTitleLabel,
                                                    customNameLabel = localCfg.customNameLabel,
                                                    customIdLabel = localCfg.customIdLabel,
                                                    customScoreLabel = localCfg.customScoreLabel
                                                )
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("dialog_omr_preset_minimal")
                                    ) {
                                        Text(s.omrPresetMinimal, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }

                            val toggleItems = listOf(
                                Triple("dialog_omr_toggle_school", s.omrFieldSchoolName, localCfg.showSchoolName to { v: Boolean -> applyCfg(localCfg.copy(showSchoolName = v)) }),
                                Triple("dialog_omr_toggle_title", s.omrFieldExamTitle, localCfg.showTitle to { v: Boolean -> applyCfg(localCfg.copy(showTitle = v)) }),
                                Triple("dialog_omr_toggle_code", s.omrFieldTemplateCode, localCfg.showCode to { v: Boolean -> applyCfg(localCfg.copy(showCode = v)) }),
                                Triple("dialog_omr_toggle_subject", s.omrFieldSubject, localCfg.showSubject to { v: Boolean -> applyCfg(localCfg.copy(showSubject = v)) }),
                                Triple("dialog_omr_toggle_curriculum", s.omrFieldCurriculum, localCfg.showCurriculum to { v: Boolean -> applyCfg(localCfg.copy(showCurriculum = v)) }),
                                Triple("dialog_omr_toggle_time", s.omrFieldExamTime, localCfg.showExamTime to { v: Boolean -> applyCfg(localCfg.copy(showExamTime = v)) }),
                                Triple("dialog_omr_toggle_summary", s.omrFieldQuestionSummary, localCfg.showQuestionSummary to { v: Boolean -> applyCfg(localCfg.copy(showQuestionSummary = v)) }),
                                Triple("dialog_omr_toggle_name", s.omrFieldStudentName, localCfg.showStudentName to { v: Boolean -> applyCfg(localCfg.copy(showStudentName = v)) }),
                                Triple("dialog_omr_toggle_id", s.omrFieldStudentId, localCfg.showStudentId to { v: Boolean -> applyCfg(localCfg.copy(showStudentId = v)) }),
                                Triple("dialog_omr_toggle_score", s.omrFieldScoreBox, localCfg.showScoreBox to { v: Boolean -> applyCfg(localCfg.copy(showScoreBox = v)) }),
                                Triple("dialog_omr_toggle_col_headers", s.omrFieldColHeaders, localCfg.showColumnHeaders to { v: Boolean -> applyCfg(localCfg.copy(showColumnHeaders = v)) }),
                                Triple("dialog_omr_toggle_q_nums", s.omrFieldQuestionNums, localCfg.showQuestionNumbers to { v: Boolean -> applyCfg(localCfg.copy(showQuestionNumbers = v)) }),
                                Triple("dialog_omr_toggle_bubble_letters", s.omrFieldBubbleLetters, localCfg.showBubbleLetters to { v: Boolean -> applyCfg(localCfg.copy(showBubbleLetters = v)) })
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                toggleItems.forEach { (tag, label, statePair) ->
                                    val (enabled, onToggle) = statePair
                                    FilterChip(
                                        selected = enabled,
                                        onClick = { onToggle(!enabled) },
                                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag(tag)
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        text = s.exportHelperText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportPng(effectiveQuiz, false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_png_save_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.savePng, maxLines = 1)
                    }
                    Button(
                        onClick = { onExportPng(effectiveQuiz, true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_png_share_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sharePng, maxLines = 1)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportPdf(effectiveQuiz, false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_pdf_save_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.savePdf, maxLines = 1)
                    }
                    Button(
                        onClick = { onExportPdf(effectiveQuiz, true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_pdf_share_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.sharePdf, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamDocumentExportDialog(
    quiz: QuizTemplate,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultCurriculum: String,
    defaultExamTime: String,
    onOpenTemplateEditor: () -> Unit,
    onOpenShuffleVersions: () -> Unit,
    onDismiss: () -> Unit,
    onExportExamPdf: (includeOmrSheetPage: Boolean, includeAnswerKeyPage: Boolean, shareImmediately: Boolean) -> Unit,
    onExportExamDocx: (includeOmrSheetPage: Boolean, includeAnswerKeyPage: Boolean, shareImmediately: Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    var includeOmrSheetPage by rememberSaveable(quiz.id) {
        mutableStateOf(quiz.omrPlacementEnum() != OmrBoxPlacement.OFF)
    }
    LaunchedEffect(quiz.id, quiz.omrPlacement) {
        includeOmrSheetPage = quiz.omrPlacementEnum() != OmrBoxPlacement.OFF
    }
    var includeAnswerKeyPage by rememberSaveable(quiz.id) { mutableStateOf(false) }
    var currentPageIndex by rememberSaveable(quiz.id) { mutableIntStateOf(0) }

    val pages by produceState<List<Bitmap>?>(
        initialValue = null,
        quiz,
        defaultSchoolName,
        defaultSubject,
        defaultCurriculum,
        defaultExamTime,
        includeOmrSheetPage,
        includeAnswerKeyPage
    ) {
        value = withContext(Dispatchers.Default) {
            TemplateExporter.renderExamDocumentPages(
                quiz = quiz,
                fallbackSchoolName = defaultSchoolName,
                fallbackSubject = defaultSubject,
                fallbackExamTime = defaultExamTime,
                includeOmrSheetPage = includeOmrSheetPage,
                includeAnswerKeyPage = includeAnswerKeyPage,
                pageWidth = 840,
                arabicNumeralStyle = s.numeralStyle,
                fallbackCurriculum = defaultCurriculum
            )
        }
    }

    val safePages = pages.orEmpty()
    val safeIndex = if (safePages.isEmpty()) 0 else currentPageIndex.coerceIn(0, safePages.lastIndex)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.WideWidthFraction)
                .heightIn(max = UiConfig.Dialog.ViewerMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(UiConfig.Dialog.Padding)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.examDocumentTitle, style = MaterialTheme.typography.titleLarge)
                        val meta = listOf(
                            quiz.schoolName.ifBlank { defaultSchoolName },
                            quiz.subject.ifBlank { defaultSubject },
                            quiz.curriculum.ifBlank { defaultCurriculum },
                            s.localizedExamTime(quiz.examTime.ifBlank { defaultExamTime }),
                            quiz.templateCode
                        ).filter { it.isNotBlank() }.joinToString(" • ")
                        Text(
                            text = if (meta.isNotBlank()) meta else quiz.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = onOpenTemplateEditor,
                            modifier = Modifier.testTag("exam_doc_edit_template_btn")
                        ) {
                            Icon(Icons.Rounded.DashboardCustomize, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.editTemplateLayout)
                        }
                        TextButton(onClick = onDismiss) { Text(s.close) }
                    }
                }

                Spacer(Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = includeOmrSheetPage,
                        onClick = { includeOmrSheetPage = !includeOmrSheetPage },
                        label = { Text(s.includeOmrPage) },
                        modifier = Modifier.testTag("toggle_include_omr_page")
                    )
                    FilterChip(
                        selected = includeAnswerKeyPage,
                        onClick = { includeAnswerKeyPage = !includeAnswerKeyPage },
                        label = { Text(s.includeAnswerKeyPage) },
                        modifier = Modifier.testTag("toggle_include_key_page")
                    )
                    FilterChip(
                        selected = false,
                        onClick = onOpenShuffleVersions,
                        leadingIcon = {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(s.shuffleVersionsBtn) },
                        modifier = Modifier.testTag("exam_doc_shuffle_btn")
                    )
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 260.dp, max = 420.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = safePages.getOrNull(safeIndex)
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = s.examDocumentTitle,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                                .padding(8.dp)
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }

                if (safePages.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { if (safeIndex > 0) currentPageIndex = safeIndex - 1 },
                            enabled = safeIndex > 0,
                            modifier = Modifier.testTag("exam_doc_prev_page")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.prevQuestion)
                        }
                        Text(
                            text = s.formatText(s.pageOfFormat, safeIndex + 1, safePages.size),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        IconButton(
                            onClick = { if (safeIndex < safePages.lastIndex) currentPageIndex = safeIndex + 1 },
                            enabled = safeIndex < safePages.lastIndex,
                            modifier = Modifier.testTag("exam_doc_next_page")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = s.nextQuestion)
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = s.examDocHelperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(UiConfig.Spacing.Md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportExamPdf(includeOmrSheetPage, includeAnswerKeyPage, false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_exam_a4_save_button"),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.saveA4Pdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onExportExamPdf(includeOmrSheetPage, includeAnswerKeyPage, true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_exam_a4_share_button"),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.shareA4Pdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(UiConfig.Spacing.Sm))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportExamDocx(includeOmrSheetPage, includeAnswerKeyPage, false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_exam_docx_save_button"),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.saveWordDocx, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = { onExportExamDocx(includeOmrSheetPage, includeAnswerKeyPage, true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_exam_docx_share_button"),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.shareWordDocx, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(UiConfig.Spacing.Xs))
                Text(
                    text = s.examDocWordNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExcelAiWorkflowDialog(
    quiz: QuizTemplate,
    defaultSubject: String,
    defaultCurriculum: String,
    onDismiss: () -> Unit,
    onExportExcel: (asXlsx: Boolean, shareImmediately: Boolean) -> Unit,
    onCopyAiPrompt: (overrideSubject: String?, overrideCurriculum: String?) -> Unit,
    onImportFile: (Uri) -> Unit
) {
    val s = LocalAppStrings.current
    var subjectInput by rememberSaveable(quiz.id) {
        mutableStateOf(quiz.subject.ifBlank { defaultSubject })
    }
    var curriculumInput by rememberSaveable(quiz.id) {
        mutableStateOf(quiz.curriculum.ifBlank { defaultCurriculum })
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportFile(uri)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.StandardWidthFraction)
                .heightIn(max = UiConfig.Dialog.ViewerMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(UiConfig.Dialog.Padding),
                verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.SectionGap)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.excelAiDialogTitle, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${quiz.title} • ${quiz.templateCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }

                Text(
                    text = s.excelAiDialogSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(UiConfig.Shapes.SubCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(UiConfig.Spacing.Md),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
                    ) {
                        Text(
                            text = s.aiContextHint,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        OutlinedTextField(
                            value = subjectInput,
                            onValueChange = {
                                if (it.length <= UiConfig.Inputs.MaxShortNameLength) subjectInput = it
                            },
                            label = { Text(s.subjectLabel) },
                            placeholder = { Text(s.defaultSubjectPlaceholder) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_dialog_subject_input")
                        )
                        OutlinedTextField(
                            value = curriculumInput,
                            onValueChange = {
                                if (it.length <= UiConfig.Inputs.MaxCurriculumLength) curriculumInput = it
                            },
                            label = { Text(s.curriculumLabel) },
                            placeholder = { Text(s.curriculumPlaceholder) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_dialog_curriculum_input")
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs),
                            verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xxs)
                        ) {
                            s.curriculumDefaultPresets.forEachIndexed { idx, preset ->
                                FilterChip(
                                    selected = curriculumInput.equals(preset, ignoreCase = true),
                                    onClick = { curriculumInput = preset },
                                    label = { Text(preset) },
                                    modifier = Modifier.testTag("ai_dialog_curriculum_preset_$idx")
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(UiConfig.Shapes.SubCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = s.excelColumnsSummary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(UiConfig.Spacing.Md)
                    )
                }

                // Step 1: Export Template for AI
                Text(s.exportExcelTemplateTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportExcel(true, false) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dialog_save_xlsx_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.saveXlsxBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onExportExcel(true, true) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dialog_share_xlsx_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.shareXlsxBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportExcel(false, false) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dialog_save_csv_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.saveCsvTemplateBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onExportExcel(false, true) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("dialog_share_csv_btn"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.shareCsvTemplateBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                FilledTonalButton(
                    onClick = {
                        onCopyAiPrompt(
                            subjectInput.trim().ifBlank { null },
                            curriculumInput.trim().ifBlank { null }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("dialog_copy_ai_prompt_btn"),
                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(UiConfig.Spacing.Sm))
                    Text(s.copyAiPromptBtn)
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Step 2: Import AI-Filled Excel / CSV
                Text(s.importExcelCsvTitle, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    text = s.importExcelCsvSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { importLauncher.launch(UiConfig.SpreadsheetMimeTypes) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = UiConfig.Spacing.PrimaryCtaHeight)
                        .testTag("dialog_import_excel_csv_btn"),
                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(UiConfig.Spacing.Sm))
                    Text(s.importExcelCsvBtn)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShuffleVersionsDialog(
    quiz: QuizTemplate,
    onDismiss: () -> Unit,
    onGenerate: (
        versionCount: Int,
        keepVersionAOriginal: Boolean,
        shuffleOptions: Boolean,
        exportMultiPdf: Boolean,
        includeOmrPage: Boolean,
        includeAnswerKeyPage: Boolean,
        shareImmediately: Boolean
    ) -> Unit
) {
    val s = LocalAppStrings.current
    var versionCount by rememberSaveable(quiz.id) { mutableIntStateOf(UiConfig.ExamBounds.DefaultVersionCount) }
    var keepVersionAOriginal by rememberSaveable(quiz.id) { mutableStateOf(true) }
    var shuffleOptions by rememberSaveable(quiz.id) { mutableStateOf(true) }
    var includeOmrPage by rememberSaveable(quiz.id) {
        mutableStateOf(quiz.omrPlacementEnum() != OmrBoxPlacement.OFF)
    }
    var includeAnswerKeyPage by rememberSaveable(quiz.id) { mutableStateOf(true) }

    val versionLettersPreview = remember(versionCount) {
        (0 until versionCount).joinToString(", ") { ('A' + it).toString() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.StandardWidthFraction)
                .heightIn(max = UiConfig.Dialog.StandardMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(UiConfig.Dialog.Padding),
                verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.shuffleVersionsTitle, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${quiz.title} • ${quiz.questionCount} ${s.questionsShort}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }

                Text(
                    text = s.shuffleVersionsSubtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.versionCountLabel, style = MaterialTheme.typography.titleMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        IconButton(
                            onClick = { if (versionCount > UiConfig.ExamBounds.MinVersions) versionCount-- },
                            enabled = versionCount > UiConfig.ExamBounds.MinVersions,
                            modifier = Modifier.testTag("dec_version_count_btn")
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease versions")
                        }
                        Text(
                            text = s.localizedNumber(versionCount),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = { if (versionCount < UiConfig.ExamBounds.MaxVersions) versionCount++ },
                            enabled = versionCount < UiConfig.ExamBounds.MaxVersions,
                            modifier = Modifier.testTag("inc_version_count_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase versions")
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                    verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                ) {
                    UiConfig.ExamBounds.VersionPresets.forEach { preset ->
                        FilterChip(
                            selected = versionCount == preset,
                            onClick = { versionCount = preset },
                            label = { Text(s.localizedNumber(preset)) },
                            modifier = Modifier.testTag("version_preset_$preset")
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = versionLettersPreview,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = s.shuffleOptionsHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = keepVersionAOriginal,
                        onClick = { keepVersionAOriginal = !keepVersionAOriginal },
                        label = { Text(s.keepVersionAOriginalLabel) },
                        modifier = Modifier.testTag("toggle_keep_version_a_original")
                    )
                    FilterChip(
                        selected = shuffleOptions,
                        onClick = { shuffleOptions = !shuffleOptions },
                        label = { Text(s.shuffleOptionsLabel) },
                        modifier = Modifier.testTag("toggle_shuffle_options")
                    )
                    FilterChip(
                        selected = includeOmrPage,
                        onClick = { includeOmrPage = !includeOmrPage },
                        label = { Text(s.includeOmrPage) }
                    )
                    FilterChip(
                        selected = includeAnswerKeyPage,
                        onClick = { includeAnswerKeyPage = !includeAnswerKeyPage },
                        label = { Text(s.includeAnswerKeyPage) }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onGenerate(
                                versionCount,
                                keepVersionAOriginal,
                                shuffleOptions,
                                false,
                                includeOmrPage,
                                includeAnswerKeyPage,
                                false
                            )
                        },
                        modifier = Modifier
                            .weight(0.95f)
                            .height(48.dp)
                            .testTag("save_shuffled_versions_btn"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(s.saveVersionsBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            onGenerate(
                                versionCount,
                                keepVersionAOriginal,
                                shuffleOptions,
                                true,
                                includeOmrPage,
                                includeAnswerKeyPage,
                                true
                            )
                        },
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("save_export_shuffled_pdf_btn"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.saveAndExportMultiPdfBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
