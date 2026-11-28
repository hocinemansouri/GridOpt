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
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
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
import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import com.example.i18n.LocalAppStrings
import com.example.omr.ImportedExamResult
import com.example.omr.OmrSheetGeometry
import com.example.omr.TemplateExporter
import com.example.ui.UiState
import com.example.ui.components.BubbleToggleChip
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.QuestionTypePill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.random.Random

private val SPREADSHEET_MIME_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.ms-excel",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "text/plain",
    "*/*"
)

@Composable
fun QuizzesScreen(
    quizzesState: UiState<List<QuizTemplate>>,
    selectedQuiz: QuizTemplate?,
    customTypes: List<CustomQuestionType> = emptyList(),
    defaultScoringMode: ScoringMode = ScoringMode.PARTIAL_CREDIT,
    defaultPointsPerQuestion: Double = 1.0,
    defaultSchoolName: String = "",
    defaultSubject: String = "",
    defaultExamTime: String = "",
    pendingPreviewQuizId: String? = null,
    onConsumePendingPreview: () -> Unit = {},
    onSelectQuiz: (String) -> Unit,
    onNavigateToScan: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    onEditTemplateLayout: (QuizTemplate) -> Unit = {},
    onSaveQuiz: (QuizTemplate, (QuizTemplate) -> Unit) -> Unit,
    onDeleteQuiz: (String) -> Unit,
    onExportPng: (QuizTemplate, Boolean) -> Unit,
    onExportPdf: (QuizTemplate, Boolean) -> Unit,
    onExportExamDocPdf: (QuizTemplate, Boolean, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onExportExcelTemplate: (QuizTemplate, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onCopyAiPrompt: (QuizTemplate) -> Unit = {},
    onImportExcelIntoQuiz: (Uri, QuizTemplate) -> Unit = { _, _ -> },
    onParseExcelIntoDraft: (Uri, QuizTemplate, (ImportedExamResult) -> Unit) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var editingQuiz by remember { mutableStateOf<QuizTemplate?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var templatePreviewQuiz by remember { mutableStateOf<QuizTemplate?>(null) }
    var examDocPreviewQuiz by remember { mutableStateOf<QuizTemplate?>(null) }
    var excelAiDialogQuiz by remember { mutableStateOf<QuizTemplate?>(null) }
    var deleteConfirmQuiz by remember { mutableStateOf<QuizTemplate?>(null) }

    LaunchedEffect(pendingPreviewQuizId, quizzesState) {
        val targetId = pendingPreviewQuizId ?: return@LaunchedEffect
        val quiz = (quizzesState as? UiState.Success)?.data?.firstOrNull { it.id == targetId }
        if (quiz != null) {
            examDocPreviewQuiz = quiz
            onConsumePendingPreview()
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
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Column(modifier = Modifier.padding(bottom = 4.dp)) {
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
                    }

                    if (quizzes.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.Quiz,
                                title = s.noQuizzesTitle,
                                subtitle = s.noQuizzesSubtitle,
                                action = {
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        modifier = Modifier.testTag("empty_create_quiz_button")
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(s.createQuizTemplate)
                                    }
                                }
                            )
                        }
                    } else {
                        items(quizzes, key = { it.id }) { quiz ->
                            val isSelected = selectedQuiz?.id == quiz.id
                            QuizCard(
                                quiz = quiz,
                                isSelected = isSelected,
                                defaultSchoolName = defaultSchoolName,
                                defaultSubject = defaultSubject,
                                defaultExamTime = defaultExamTime,
                                onSelect = { onSelectQuiz(quiz.id) },
                                onScan = {
                                    onSelectQuiz(quiz.id)
                                    onNavigateToScan(quiz.id)
                                },
                                onPreviewTemplate = { templatePreviewQuiz = quiz },
                                onPreviewExamDoc = { examDocPreviewQuiz = quiz },
                                onOpenExcelAi = { excelAiDialogQuiz = quiz },
                                onEditTemplateLayout = { onEditTemplateLayout(quiz) },
                                onEdit = { editingQuiz = quiz },
                                onDelete = { deleteConfirmQuiz = quiz }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("create_quiz_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = s.createQuizTemplate)
        }
    }

    if (showCreateDialog || editingQuiz != null) {
        QuizEditorDialog(
            initial = editingQuiz,
            customTypes = customTypes,
            defaultScoringMode = defaultScoringMode,
            defaultPointsPerQuestion = defaultPointsPerQuestion,
            defaultSchoolName = defaultSchoolName,
            defaultSubject = defaultSubject,
            defaultExamTime = defaultExamTime,
            onOpenSettings = {
                showCreateDialog = false
                editingQuiz = null
                onOpenSettings()
            },
            onDismiss = {
                showCreateDialog = false
                editingQuiz = null
            },
            onSave = { quiz, openExamDocAfter ->
                onSaveQuiz(quiz) { savedQuiz ->
                    showCreateDialog = false
                    editingQuiz = null
                    if (openExamDocAfter) {
                        examDocPreviewQuiz = savedQuiz
                    }
                }
            },
            onExportExcelTemplate = onExportExcelTemplate,
            onCopyAiPrompt = onCopyAiPrompt,
            onParseExcelIntoDraft = onParseExcelIntoDraft
        )
    }

    templatePreviewQuiz?.let { quiz ->
        TemplateExportDialog(
            quiz = quiz,
            onDismiss = { templatePreviewQuiz = null },
            onExportPng = { share -> onExportPng(quiz, share) },
            onExportPdf = { share -> onExportPdf(quiz, share) }
        )
    }

    excelAiDialogQuiz?.let { quiz ->
        ExcelAiWorkflowDialog(
            quiz = quiz,
            onDismiss = { excelAiDialogQuiz = null },
            onExportExcel = { asXlsx, share -> onExportExcelTemplate(quiz, asXlsx, share) },
            onCopyAiPrompt = { onCopyAiPrompt(quiz) },
            onImportFile = { uri ->
                onImportExcelIntoQuiz(uri, quiz)
                excelAiDialogQuiz = null
            }
        )
    }

    examDocPreviewQuiz?.let { quiz ->
        ExamDocumentExportDialog(
            quiz = quiz,
            defaultSchoolName = defaultSchoolName,
            defaultSubject = defaultSubject,
            defaultExamTime = defaultExamTime,
            onOpenTemplateEditor = {
                examDocPreviewQuiz = null
                onEditTemplateLayout(quiz)
            },
            onDismiss = { examDocPreviewQuiz = null },
            onExportExamPdf = { includeOmr, includeKey, share ->
                onExportExamDocPdf(quiz, includeOmr, includeKey, share)
            }
        )
    }

    deleteConfirmQuiz?.let { quiz ->
        AlertDialog(
            onDismissRequest = { deleteConfirmQuiz = null },
            title = { Text(s.deleteQuizTitle) },
            text = {
                Text("\"${quiz.title}\" (${quiz.studentCount} ${s.gradedUnit})")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteQuiz(quiz.id)
                        deleteConfirmQuiz = null
                    }
                ) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmQuiz = null }) {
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
    defaultExamTime: String,
    onSelect: () -> Unit,
    onScan: () -> Unit,
    onPreviewTemplate: () -> Unit,
    onPreviewExamDoc: () -> Unit,
    onOpenExcelAi: () -> Unit,
    onEditTemplateLayout: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    val border = if (isSelected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    val scoringLabel = when (quiz.scoringModeEnum()) {
        ScoringMode.ALL_OR_NOTHING -> s.scoreExactMatch
        ScoringMode.PARTIAL_CREDIT -> s.scorePartialCredit
        ScoringMode.PENALTY_WRONG -> s.scoreNegativePenalty
    }

    val displaySchool = quiz.schoolName.ifBlank { defaultSchoolName }
    val displaySubject = quiz.subject.ifBlank { defaultSubject }
    val displayTime = s.localizedExamTime(quiz.examTime.ifBlank { defaultExamTime })
    val headerSub = listOf(displaySchool, displaySubject, displayTime)
        .filter { it.isNotBlank() }
        .joinToString(" • ")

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
                        if (quiz.hasMultiAnswerQuestions()) {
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
                        if (quiz.hasMixedQuestionTypes()) {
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
                val writtenCnt = quiz.writtenQuestionsCount()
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
                val optsBadge = if (quiz.customTypeDefs.isNotEmpty()) {
                    quiz.customTypeDefs.values.joinToString(", ") { it.name }
                } else {
                    val types = (1..quiz.questionCount.toInt()).map { quiz.typeFor(it) }.toSet()
                    if (types.size == 1 && types.first() == QuestionType.MULTI_CHOICE_3) "A-C (3)"
                    else "${quiz.optionLetters().first()}-${quiz.optionLetters().last()}"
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

            FilledTonalButton(
                onClick = onOpenExcelAi,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("excel_ai_btn_${quiz.templateCode}"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Icon(Icons.Rounded.TableView, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${s.excelAiBtn}  •  ${s.saveXlsxBtn} / ${s.importExcelCsvBtn}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
private fun QuizEditorDialog(
    initial: QuizTemplate?,
    customTypes: List<CustomQuestionType>,
    defaultScoringMode: ScoringMode,
    defaultPointsPerQuestion: Double,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultExamTime: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (QuizTemplate, Boolean) -> Unit,
    onExportExcelTemplate: (QuizTemplate, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onCopyAiPrompt: (QuizTemplate) -> Unit = {},
    onParseExcelIntoDraft: (Uri, QuizTemplate, (ImportedExamResult) -> Unit) -> Unit = { _, _, _ -> }
) {
    val s = LocalAppStrings.current
    val initialCount = (initial?.questionCount?.toInt() ?: 10).coerceIn(1, 60)
    var title by remember { mutableStateOf(initial?.title ?: "") }
    val resolvedSchool = remember(initial, defaultSchoolName) {
        initial?.schoolName?.ifBlank { defaultSchoolName } ?: defaultSchoolName
    }
    val resolvedSubject = remember(initial, defaultSubject) {
        initial?.subject?.ifBlank { defaultSubject } ?: defaultSubject
    }
    val resolvedExamTime = remember(initial, defaultExamTime) {
        initial?.examTime?.ifBlank { defaultExamTime } ?: defaultExamTime
    }

    var questionCount by remember { mutableIntStateOf(initialCount) }
    var activeQuestion by remember { mutableIntStateOf(1) }
    var stepperMode by remember { mutableStateOf(true) }
    var choicesCount by remember { mutableIntStateOf(initial?.choicesPerQuestion?.toInt()?.coerceIn(3, 5) ?: 4) }
    var columnsCount by remember {
        mutableIntStateOf(
            initial?.columnsCount?.toInt() ?: when {
                initialCount <= 15 -> 1
                initialCount <= 40 -> 2
                else -> 3
            }
        )
    }
    var scoringMode by remember { mutableStateOf(initial?.scoringModeEnum() ?: defaultScoringMode) }
    var pointsText by remember { mutableStateOf((initial?.pointsPerQuestion ?: defaultPointsPerQuestion).toString()) }
    var templateCode by remember {
        mutableStateOf(
            initial?.templateCode ?: "QG-${Random.nextInt(1000, 9999)}"
        )
    }
    var answerKey by remember {
        mutableStateOf(
            initial?.answerKey?.mapValues { it.value.toList() }
                ?: (1..60).associate { it.toString() to listOf("A") }
        )
    }
    var questionTypes by remember {
        mutableStateOf(
            initial?.questionTypes?.toMap()
                ?: (1..60).associate { it.toString() to QuestionType.MULTI_CHOICE.name }
        )
    }
    var textAnswerKeys by remember {
        mutableStateOf(initial?.textAnswerKeys?.toMap() ?: emptyMap())
    }
    var quizCustomDefs by remember {
        mutableStateOf(initial?.customTypeDefs?.toMap() ?: emptyMap())
    }
    var questionContents by remember {
        mutableStateOf(initial?.questionContents?.toMap() ?: emptyMap())
    }

    val mergedCustomDefs = remember(quizCustomDefs, customTypes) {
        val merged = quizCustomDefs.toMutableMap()
        customTypes.forEach { merged[it.id] = it }
        merged.toMap()
    }

    val validOptions = remember(choicesCount) {
        listOf("A", "B", "C", "D", "E").take(choicesCount.coerceIn(3, 5))
    }

    fun updateQuestionCount(nextCount: Int) {
        val clamped = nextCount.coerceIn(1, 60)
        questionCount = clamped
        if (activeQuestion > clamped) activeQuestion = clamped
        columnsCount = when {
            clamped <= 15 -> 1
            clamped <= 40 -> 2
            else -> 3
        }
    }

    fun optionsForRawType(rawType: String): List<String> {
        if (rawType.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
            val cid = rawType.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)
            val def = mergedCustomDefs[cid]
            if (def != null) return def.sanitizedOptions()
        }
        return when (QuestionType.fromRaw(rawType)) {
            QuestionType.YES_NO -> listOf("Y", "N")
            QuestionType.MULTI_CHOICE_3 -> listOf("A", "B", "C")
            QuestionType.MULTI_CHOICE -> listOf("A", "B", "C", "D")
            QuestionType.SINGLE_CHOICE -> validOptions
            QuestionType.TEXT_ANSWER -> emptyList()
        }
    }

    fun allowMultipleForRawType(rawType: String): Boolean {
        if (rawType.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
            val cid = rawType.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)
            return mergedCustomDefs[cid]?.allowMultiple ?: true
        }
        return when (QuestionType.fromRaw(rawType)) {
            QuestionType.MULTI_CHOICE_3, QuestionType.MULTI_CHOICE -> true
            QuestionType.SINGLE_CHOICE, QuestionType.YES_NO, QuestionType.TEXT_ANSWER -> false
        }
    }

    fun applyRawTypeToQuestion(qNum: Int, rawType: String, customDef: CustomQuestionType? = null) {
        val k = qNum.toString()
        if (customDef != null) {
            quizCustomDefs = quizCustomDefs.toMutableMap().apply { put(customDef.id, customDef) }
        }
        questionTypes = questionTypes.toMutableMap().apply { put(k, rawType) }
        val opts = if (customDef != null) customDef.sanitizedOptions() else optionsForRawType(rawType)
        val allowMult = customDef?.allowMultiple ?: allowMultipleForRawType(rawType)
        answerKey = answerKey.toMutableMap().apply {
            if (rawType == QuestionType.TEXT_ANSWER.name) {
                put(k, emptyList())
            } else {
                val cur = get(k).orEmpty().filter { it in opts }
                val adjusted = if (!allowMult) cur.take(1) else cur
                put(k, adjusted.ifEmpty { listOf(opts.first()) })
            }
        }
    }

    fun applyRawTypeToAll(rawType: String, customDef: CustomQuestionType? = null) {
        if (customDef != null) {
            quizCustomDefs = quizCustomDefs.toMutableMap().apply { put(customDef.id, customDef) }
        }
        val opts = if (customDef != null) customDef.sanitizedOptions() else optionsForRawType(rawType)
        val allowMult = customDef?.allowMultiple ?: allowMultipleForRawType(rawType)
        val nextTypes = linkedMapOf<String, String>()
        val nextKey = answerKey.toMutableMap()
        for (q in 1..60) {
            val k = q.toString()
            nextTypes[k] = rawType
            if (rawType == QuestionType.TEXT_ANSWER.name) {
                nextKey[k] = emptyList()
            } else {
                val cur = nextKey[k].orEmpty().filter { it in opts }
                val adjusted = if (!allowMult) cur.take(1) else cur
                nextKey[k] = adjusted.ifEmpty { listOf(opts.first()) }
            }
        }
        questionTypes = nextTypes
        answerKey = nextKey
    }

    fun buildQuizTemplate(): QuizTemplate {
        val pts = pointsText.toDoubleOrNull()?.coerceIn(0.25, 100.0) ?: 1.0
        val cleanedTitle = title.trim().ifBlank { "Untitled Exam" }
        val cleanedTypes = QuizTemplate.sanitizeQuestionTypes(
            raw = questionTypes,
            questionCount = questionCount,
            customTypeDefs = mergedCustomDefs
        )
        val cleanedCustomDefs = QuizTemplate.sanitizeCustomTypeDefs(
            rawDefs = mergedCustomDefs,
            questionTypes = cleanedTypes
        )
        val cleanedKey = QuizTemplate.sanitizeAnswerKey(
            raw = answerKey,
            questionCount = questionCount,
            validOptions = validOptions,
            questionTypes = cleanedTypes,
            customTypeDefs = cleanedCustomDefs
        )
        val cleanedTextKeys = QuizTemplate.sanitizeTextAnswerKeys(
            raw = textAnswerKeys,
            questionCount = questionCount,
            questionTypes = cleanedTypes
        )
        val cleanedContents = QuizTemplate.sanitizeQuestionContents(
            raw = questionContents,
            questionCount = questionCount
        )
        return (initial ?: QuizTemplate()).copy(
            title = cleanedTitle,
            schoolName = resolvedSchool.trim(),
            subject = resolvedSubject.trim(),
            examTime = resolvedExamTime.trim(),
            questionCount = questionCount.toLong(),
            choicesPerQuestion = choicesCount.toLong(),
            columnsCount = columnsCount.toLong(),
            scoringMode = scoringMode.name,
            pointsPerQuestion = pts,
            templateCode = templateCode.ifBlank { "QG-1001" },
            answerKey = cleanedKey,
            questionTypes = cleanedTypes,
            textAnswerKeys = cleanedTextKeys,
            customTypeDefs = cleanedCustomDefs,
            questionContents = cleanedContents
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 780.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initial == null) s.newQuizTemplate else s.editQuizTemplate,
                        style = MaterialTheme.typography.titleLarge
                    )
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header metadata inherited from Settings
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.School,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = s.usingSettingsDefaultsHint,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val summaryParts = listOf(resolvedSchool, resolvedSubject, resolvedExamTime)
                                        .filter { it.isNotBlank() }
                                    Text(
                                        text = if (summaryParts.isNotEmpty()) summaryParts.joinToString(" • ") else "-",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            TextButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.testTag("editor_header_settings_link")
                            ) {
                                Text(s.editInSettings)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { if (it.length <= 100) title = it },
                            label = { Text(s.quizTitleLabel) },
                            placeholder = { Text("e.g. Midterm Cell Biology") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("quiz_title_input")
                        )
                        OutlinedTextField(
                            value = pointsText,
                            onValueChange = { pointsText = it },
                            label = { Text(s.ptsPerQuestion) },
                            singleLine = true,
                            modifier = Modifier.width(92.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${s.questionsLabel} ($questionCount)", style = MaterialTheme.typography.titleMedium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { updateQuestionCount(questionCount - 1) },
                                enabled = questionCount > 1,
                                modifier = Modifier.testTag("dec_question_count_btn")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease questions")
                            }
                            Text(
                                text = "$questionCount",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { updateQuestionCount(questionCount + 1) },
                                enabled = questionCount < 60,
                                modifier = Modifier.testTag("inc_question_count_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase questions")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(5, 10, 15, 20, 30, 40, 60).forEach { preset ->
                            FilterChip(
                                selected = questionCount == preset,
                                onClick = { updateQuestionCount(preset) },
                                label = { Text("$preset ${s.questionsShort}") }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.choicesLabel, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = choicesCount == 3,
                                    onClick = { choicesCount = 3 },
                                    label = { Text("A - C") }
                                )
                                FilterChip(
                                    selected = choicesCount == 4,
                                    onClick = { choicesCount = 4 },
                                    label = { Text("A - D") }
                                )
                                FilterChip(
                                    selected = choicesCount == 5,
                                    onClick = { choicesCount = 5 },
                                    label = { Text("A - E") }
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.columnsLabel, style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1, 2, 3).forEach { cols ->
                                    FilterChip(
                                        selected = columnsCount == cols,
                                        onClick = { columnsCount = cols },
                                        label = { Text("$cols") }
                                    )
                                }
                            }
                        }
                    }

                    Text(s.scoringRuleLabel, style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ScoringMode.entries.forEach { mode ->
                            val lbl = when (mode) {
                                ScoringMode.ALL_OR_NOTHING -> s.scoreExactMatch
                                ScoringMode.PARTIAL_CREDIT -> s.scorePartialCredit
                                ScoringMode.PENALTY_WRONG -> s.scoreNegativePenalty
                            }
                            FilterChip(
                                selected = scoringMode == mode,
                                onClick = { scoringMode = mode },
                                label = { Text(lbl) }
                            )
                        }
                    }

                    Text(s.defaultTypeForAll, style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val currentAllRaw = (1..questionCount)
                            .map { questionTypes[it.toString()] ?: QuestionType.MULTI_CHOICE.name }
                            .distinct()
                            .singleOrNull()
                        QuestionType.entries.forEach { qType ->
                            val typeLabel = when (qType) {
                                QuestionType.SINGLE_CHOICE -> s.typeSingleChoice
                                QuestionType.MULTI_CHOICE_3 -> s.typeMultiChoice3
                                QuestionType.MULTI_CHOICE -> s.typeMultiChoice4
                                QuestionType.YES_NO -> s.typeYesNo
                                QuestionType.TEXT_ANSWER -> s.typeTextAnswer
                            }
                            FilterChip(
                                selected = currentAllRaw == qType.name,
                                onClick = { applyRawTypeToAll(qType.name) },
                                label = { Text(typeLabel) },
                                modifier = Modifier.testTag("bulk_type_${qType.name}")
                            )
                        }
                        customTypes.forEach { ct ->
                            val rawKey = "$CUSTOM_QUESTION_TYPE_PREFIX${ct.id}"
                            FilterChip(
                                selected = currentAllRaw == rawKey,
                                onClick = { applyRawTypeToAll(rawKey, ct) },
                                label = { Text(ct.name) },
                                modifier = Modifier.testTag("bulk_type_custom_${ct.id}")
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = onOpenSettings,
                            label = { Text(s.customTypesInSettings) },
                            modifier = Modifier.testTag("open_settings_from_editor_button")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    var lastImportSummary by remember { mutableStateOf<String?>(null) }
                    val draftImportLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.OpenDocument()
                    ) { uri ->
                        if (uri != null) {
                            onParseExcelIntoDraft(uri, buildQuizTemplate()) { imported ->
                                val u = imported.updatedQuiz
                                questionCount = u.questionCount.toInt().coerceIn(1, 60)
                                choicesCount = u.choicesPerQuestion.toInt().coerceIn(3, 5)
                                columnsCount = u.columnsCount.toInt().coerceIn(1, 3)
                                questionTypes = u.questionTypes
                                answerKey = u.answerKey
                                textAnswerKeys = u.textAnswerKeys
                                quizCustomDefs = u.customTypeDefs
                                questionContents = u.questionContents
                                activeQuestion = 1
                                stepperMode = true
                                lastImportSummary = s.formatText(
                                    s.importedSummaryFormat,
                                    imported.importedCount,
                                    imported.writtenPromptCount
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.answerKeyHeading, style = MaterialTheme.typography.titleMedium)
                        Text(
                            s.answerKeyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // AI Excel / CSV Template Export & Import bar
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.TableView,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = s.excelAiDialogTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = s.excelColumnsSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onExportExcelTemplate(buildQuizTemplate(), true, true) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("editor_export_xlsx_btn"),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.saveXlsxBtn, style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = { onCopyAiPrompt(buildQuizTemplate()) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("editor_copy_ai_prompt_btn"),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.copyAiPromptBtn, style = MaterialTheme.typography.labelMedium)
                                    }
                                    Button(
                                        onClick = { draftImportLauncher.launch(SPREADSHEET_MIME_TYPES) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("editor_import_excel_btn"),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.importExcelCsvBtn, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                lastImportSummary?.let { msg ->
                                    Text(
                                        text = "✓ $msg",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = stepperMode,
                                onClick = { stepperMode = true },
                                label = { Text(s.questionsModeStepper) },
                                modifier = Modifier.testTag("mode_write_one_by_one")
                            )
                            FilterChip(
                                selected = !stepperMode,
                                onClick = { stepperMode = false },
                                label = { Text(s.questionsModeQuickKey) },
                                modifier = Modifier.testTag("mode_quick_key_grid")
                            )
                        }
                    }

                    if (stepperMode) {
                        val safeActiveQ = activeQuestion.coerceIn(1, questionCount)
                        val keyStr = safeActiveQ.toString()
                        val rawTypeStr = questionTypes[keyStr] ?: QuestionType.MULTI_CHOICE.name
                        val customDef = if (rawTypeStr.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
                            mergedCustomDefs[rawTypeStr.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)]
                        } else null
                        val baseType = if (customDef != null) {
                            if (customDef.allowMultiple) QuestionType.MULTI_CHOICE else QuestionType.SINGLE_CHOICE
                        } else {
                            QuestionType.fromRaw(rawTypeStr)
                        }
                        val qOptions = customDef?.sanitizedOptions() ?: optionsForRawType(rawTypeStr)
                        val allowMult = customDef?.allowMultiple ?: allowMultipleForRawType(rawTypeStr)
                        val qContent = questionContents[keyStr] ?: ExamQuestionContent()
                        var activeMenuExpanded by remember(safeActiveQ) { mutableStateOf(false) }

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items((1..questionCount).toList()) { qIdx ->
                                val hasText = questionContents[qIdx.toString()]?.prompt?.isNotBlank() == true
                                FilterChip(
                                    selected = qIdx == safeActiveQ,
                                    onClick = { activeQuestion = qIdx },
                                    label = {
                                        Text(if (hasText) "Q$qIdx ✓" else "Q$qIdx")
                                    },
                                    modifier = Modifier.testTag("question_pill_$qIdx")
                                )
                            }
                            if (questionCount < 60) {
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            val nextQ = (questionCount + 1).coerceAtMost(60)
                                            updateQuestionCount(nextQ)
                                            activeQuestion = nextQ
                                        },
                                        label = { Text(s.addQuestionBtn) },
                                        modifier = Modifier.testTag("add_question_button")
                                    )
                                }
                            }
                        }

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = s.formatText(s.questionOfFormat, safeActiveQ, questionCount),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Box {
                                        Box(
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { activeMenuExpanded = true }
                                                .testTag("question_type_cycle_$safeActiveQ"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            QuestionTypePill(
                                                type = baseType,
                                                customName = customDef?.name
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = activeMenuExpanded,
                                            onDismissRequest = { activeMenuExpanded = false }
                                        ) {
                                            QuestionType.entries.forEach { qt ->
                                                val lbl = when (qt) {
                                                    QuestionType.SINGLE_CHOICE -> s.typeSingleChoice
                                                    QuestionType.MULTI_CHOICE_3 -> s.typeMultiChoice3
                                                    QuestionType.MULTI_CHOICE -> s.typeMultiChoice4
                                                    QuestionType.YES_NO -> s.typeYesNo
                                                    QuestionType.TEXT_ANSWER -> s.typeTextAnswer
                                                }
                                                DropdownMenuItem(
                                                    text = { Text(lbl) },
                                                    onClick = {
                                                        activeMenuExpanded = false
                                                        applyRawTypeToQuestion(safeActiveQ, qt.name)
                                                    }
                                                )
                                            }
                                            if (customTypes.isNotEmpty()) {
                                                HorizontalDivider()
                                                customTypes.forEach { ct ->
                                                    DropdownMenuItem(
                                                        text = { Text("${ct.name} (${ct.sanitizedOptions().joinToString(",")})") },
                                                        onClick = {
                                                            activeMenuExpanded = false
                                                            applyRawTypeToQuestion(
                                                                safeActiveQ,
                                                                "$CUSTOM_QUESTION_TYPE_PREFIX${ct.id}",
                                                                ct
                                                            )
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = qContent.prompt,
                                    onValueChange = { txt ->
                                        if (txt.length <= 600) {
                                            val updated = qContent.copy(prompt = txt)
                                            questionContents = questionContents.toMutableMap().apply {
                                                put(keyStr, updated)
                                            }
                                        }
                                    },
                                    label = { Text(s.questionPromptLabel) },
                                    placeholder = { Text(s.questionPromptPlaceholder) },
                                    minLines = 2,
                                    maxLines = 5,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("question_prompt_input")
                                )

                                when {
                                    customDef == null && baseType == QuestionType.TEXT_ANSWER -> {
                                        OutlinedTextField(
                                            value = textAnswerKeys[keyStr].orEmpty(),
                                            onValueChange = { txt ->
                                                if (txt.length <= 180) {
                                                    textAnswerKeys = textAnswerKeys.toMutableMap().apply {
                                                        if (txt.isBlank()) remove(keyStr) else put(keyStr, txt)
                                                    }
                                                }
                                            },
                                            placeholder = { Text(s.expectedTextKeyPlaceholder) },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("text_key_input_$safeActiveQ")
                                        )
                                    }
                                    customDef == null && baseType == QuestionType.YES_NO -> {
                                        Text(
                                            text = s.markCorrectHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val selectedVal = answerKey[keyStr]
                                            .orEmpty()
                                            .firstOrNull { it == "Y" || it == "N" } ?: "Y"
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            BubbleToggleChip(
                                                letter = "Y",
                                                displayLabel = s.yesLabel,
                                                isWidePill = true,
                                                selected = selectedVal == "Y",
                                                onClick = {
                                                    answerKey = answerKey.toMutableMap().apply {
                                                        put(keyStr, listOf("Y"))
                                                    }
                                                }
                                            )
                                            BubbleToggleChip(
                                                letter = "N",
                                                displayLabel = s.noLabel,
                                                isWidePill = true,
                                                selected = selectedVal == "N",
                                                onClick = {
                                                    answerKey = answerKey.toMutableMap().apply {
                                                        put(keyStr, listOf("N"))
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = s.markCorrectHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val selectedSet = answerKey[keyStr]
                                            .orEmpty()
                                            .filter { it in qOptions }
                                            .ifEmpty { listOf(qOptions.first()) }
                                            .toSet()

                                        qOptions.forEach { letter ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                BubbleToggleChip(
                                                    letter = letter,
                                                    selected = letter in selectedSet,
                                                    onClick = {
                                                        val next = if (!allowMult) {
                                                            setOf(letter)
                                                        } else {
                                                            val mutable = selectedSet.toMutableSet()
                                                            if (letter in mutable) {
                                                                if (mutable.size > 1) mutable.remove(letter)
                                                            } else {
                                                                mutable.add(letter)
                                                            }
                                                            mutable
                                                        }
                                                        answerKey = answerKey.toMutableMap().apply {
                                                            put(keyStr, next.sorted())
                                                        }
                                                    }
                                                )
                                                OutlinedTextField(
                                                    value = qContent.optionTexts[letter].orEmpty(),
                                                    onValueChange = { txt ->
                                                        if (txt.length <= 200) {
                                                            val nextOpts = qContent.optionTexts.toMutableMap().apply {
                                                                if (txt.isEmpty()) remove(letter) else put(letter, txt)
                                                            }
                                                            questionContents = questionContents.toMutableMap().apply {
                                                                put(keyStr, qContent.copy(optionTexts = nextOpts))
                                                            }
                                                        }
                                                    },
                                                    placeholder = { Text("${s.optionTextPlaceholder} $letter") },
                                                    singleLine = true,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .testTag("option_text_input_$letter")
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    OutlinedButton(
                                        onClick = { if (safeActiveQ > 1) activeQuestion = safeActiveQ - 1 },
                                        enabled = safeActiveQ > 1,
                                        modifier = Modifier.testTag("prev_question_button"),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowBack,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(s.prevQuestion)
                                    }

                                    Button(
                                        onClick = {
                                            if (safeActiveQ < questionCount) {
                                                activeQuestion = safeActiveQ + 1
                                            } else if (questionCount < 60) {
                                                val nextQ = questionCount + 1
                                                updateQuestionCount(nextQ)
                                                activeQuestion = nextQ
                                            }
                                        },
                                        enabled = safeActiveQ < 60,
                                        modifier = Modifier.testTag("next_question_button"),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(if (safeActiveQ == questionCount && questionCount < 60) s.addQuestionBtn else s.nextQuestion)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        for (q in 1..questionCount) {
                            val keyStr = q.toString()
                            val rawTypeStr = questionTypes[keyStr] ?: QuestionType.MULTI_CHOICE.name
                            val customDef = if (rawTypeStr.startsWith(CUSTOM_QUESTION_TYPE_PREFIX)) {
                                mergedCustomDefs[rawTypeStr.removePrefix(CUSTOM_QUESTION_TYPE_PREFIX)]
                            } else null
                            val baseType = if (customDef != null) {
                                if (customDef.allowMultiple) QuestionType.MULTI_CHOICE else QuestionType.SINGLE_CHOICE
                            } else {
                                QuestionType.fromRaw(rawTypeStr)
                            }
                            val qOptions = customDef?.sanitizedOptions() ?: optionsForRawType(rawTypeStr)
                            val allowMult = customDef?.allowMultiple ?: allowMultipleForRawType(rawTypeStr)
                            var menuExpanded by remember(q) { mutableStateOf(false) }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (q % 2 == 0) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                        else MaterialTheme.colorScheme.surface,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Q${q.toString().padStart(2, '0')}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.width(34.dp)
                                        )
                                        Box {
                                            Box(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { menuExpanded = true }
                                                    .testTag("question_type_cycle_$q"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                QuestionTypePill(
                                                    type = baseType,
                                                    customName = customDef?.name
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = menuExpanded,
                                                onDismissRequest = { menuExpanded = false }
                                            ) {
                                                QuestionType.entries.forEach { qt ->
                                                    val lbl = when (qt) {
                                                        QuestionType.SINGLE_CHOICE -> s.typeSingleChoice
                                                        QuestionType.MULTI_CHOICE_3 -> s.typeMultiChoice3
                                                        QuestionType.MULTI_CHOICE -> s.typeMultiChoice4
                                                        QuestionType.YES_NO -> s.typeYesNo
                                                        QuestionType.TEXT_ANSWER -> s.typeTextAnswer
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text(lbl) },
                                                        onClick = {
                                                            menuExpanded = false
                                                            applyRawTypeToQuestion(q, qt.name)
                                                        }
                                                    )
                                                }
                                                if (customTypes.isNotEmpty()) {
                                                    HorizontalDivider()
                                                    customTypes.forEach { ct ->
                                                        DropdownMenuItem(
                                                            text = { Text("${ct.name} (${ct.sanitizedOptions().joinToString(",")})") },
                                                            onClick = {
                                                                menuExpanded = false
                                                                applyRawTypeToQuestion(q, "$CUSTOM_QUESTION_TYPE_PREFIX${ct.id}", ct)
                                                            }
                                                        )
                                                    }
                                                }
                                                HorizontalDivider()
                                                DropdownMenuItem(
                                                    text = { Text(s.customTypesInSettings, color = MaterialTheme.colorScheme.primary) },
                                                    onClick = {
                                                        menuExpanded = false
                                                        onOpenSettings()
                                                    }
                                                )
                                            }
                                        }
                                    }

                                    when {
                                        customDef == null && baseType == QuestionType.YES_NO -> {
                                            val selectedVal = answerKey[keyStr]
                                                .orEmpty()
                                                .firstOrNull { it == "Y" || it == "N" } ?: "Y"
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                BubbleToggleChip(
                                                    letter = "Y",
                                                    displayLabel = s.yesLabel,
                                                    isWidePill = true,
                                                    selected = selectedVal == "Y",
                                                    onClick = {
                                                        answerKey = answerKey.toMutableMap().apply {
                                                            put(keyStr, listOf("Y"))
                                                        }
                                                    }
                                                )
                                                BubbleToggleChip(
                                                    letter = "N",
                                                    displayLabel = s.noLabel,
                                                    isWidePill = true,
                                                    selected = selectedVal == "N",
                                                    onClick = {
                                                        answerKey = answerKey.toMutableMap().apply {
                                                            put(keyStr, listOf("N"))
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                        customDef == null && baseType == QuestionType.TEXT_ANSWER -> {
                                            Spacer(Modifier.width(1.dp))
                                        }
                                        !allowMult -> {
                                            val selectedSingle = answerKey[keyStr]
                                                .orEmpty()
                                                .firstOrNull { it in qOptions } ?: qOptions.first()
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                qOptions.forEach { letter ->
                                                    BubbleToggleChip(
                                                        letter = letter,
                                                        selected = letter == selectedSingle,
                                                        onClick = {
                                                            answerKey = answerKey.toMutableMap().apply {
                                                                put(keyStr, listOf(letter))
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                        else -> {
                                            val selectedSet = answerKey[keyStr]
                                                .orEmpty()
                                                .filter { it in qOptions }
                                                .ifEmpty { listOf(qOptions.first()) }
                                                .toSet()
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                qOptions.forEach { letter ->
                                                    BubbleToggleChip(
                                                        letter = letter,
                                                        selected = letter in selectedSet,
                                                        onClick = {
                                                            val next = selectedSet.toMutableSet()
                                                            if (letter in next) {
                                                                if (next.size > 1) next.remove(letter)
                                                            } else {
                                                                next.add(letter)
                                                            }
                                                            answerKey = answerKey.toMutableMap().apply {
                                                                put(keyStr, next.sorted())
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (customDef == null && baseType == QuestionType.TEXT_ANSWER) {
                                    OutlinedTextField(
                                        value = textAnswerKeys[keyStr].orEmpty(),
                                        onValueChange = { txt ->
                                            if (txt.length <= 180) {
                                                textAnswerKeys = textAnswerKeys.toMutableMap().apply {
                                                    if (txt.isBlank()) remove(keyStr) else put(keyStr, txt)
                                                }
                                            }
                                        },
                                        placeholder = { Text(s.expectedTextKeyPlaceholder) },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("text_key_input_$q")
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSave(buildQuizTemplate(), false) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_quiz_button"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = if (initial == null) s.saveAndGenerateTemplate else s.updateTemplate,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onSave(buildQuizTemplate(), true) },
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("save_and_generate_exam_button"),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (initial == null) s.saveAndGenerateExam else s.updateAndGenerateExam,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplateExportDialog(
    quiz: QuizTemplate,
    onDismiss: () -> Unit,
    onExportPng: (Boolean) -> Unit,
    onExportPdf: (Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    val previewBitmap by produceState<Bitmap?>(initialValue = null, quiz) {
        value = withContext(Dispatchers.Default) {
            TemplateExporter.renderSheetPngBitmap(quiz, widthPx = 900)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 760.dp),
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 430.dp)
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

                Spacer(Modifier.height(12.dp))
                Text(
                    text = s.exportHelperText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportPng(false) },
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
                        onClick = { onExportPng(true) },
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
                        onClick = { onExportPdf(false) },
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
                        onClick = { onExportPdf(true) },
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
    defaultExamTime: String,
    onOpenTemplateEditor: () -> Unit,
    onDismiss: () -> Unit,
    onExportExamPdf: (includeOmrSheetPage: Boolean, includeAnswerKeyPage: Boolean, shareImmediately: Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    var includeOmrSheetPage by remember(quiz.id) {
        mutableStateOf(quiz.omrPlacementEnum() != OmrBoxPlacement.OFF)
    }
    var includeAnswerKeyPage by remember { mutableStateOf(false) }
    var currentPageIndex by remember { mutableIntStateOf(0) }

    val pages by produceState<List<Bitmap>?>(
        initialValue = null,
        quiz,
        defaultSchoolName,
        defaultSubject,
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
                arabicNumeralStyle = s.numeralStyle
            )
        }
    }

    val safePages = pages.orEmpty()
    val safeIndex = if (safePages.isEmpty()) 0 else currentPageIndex.coerceIn(0, safePages.lastIndex)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 780.dp),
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
                        Text(s.examDocumentTitle, style = MaterialTheme.typography.titleLarge)
                        val meta = listOf(
                            quiz.schoolName.ifBlank { defaultSchoolName },
                            quiz.subject.ifBlank { defaultSubject },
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
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExportExamPdf(includeOmrSheetPage, includeAnswerKeyPage, false) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_exam_a4_save_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.saveA4Pdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onExportExamPdf(includeOmrSheetPage, includeAnswerKeyPage, true) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_exam_a4_share_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.shareA4Pdf, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExcelAiWorkflowDialog(
    quiz: QuizTemplate,
    onDismiss: () -> Unit,
    onExportExcel: (asXlsx: Boolean, shareImmediately: Boolean) -> Unit,
    onCopyAiPrompt: () -> Unit,
    onImportFile: (Uri) -> Unit
) {
    val s = LocalAppStrings.current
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
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = s.excelColumnsSummary,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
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
                    onClick = onCopyAiPrompt,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("dialog_copy_ai_prompt_btn"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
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
                    onClick = { importLauncher.launch(SPREADSHEET_MIME_TYPES) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("dialog_import_excel_csv_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.importExcelCsvBtn)
                }
            }
        }
    }
}
