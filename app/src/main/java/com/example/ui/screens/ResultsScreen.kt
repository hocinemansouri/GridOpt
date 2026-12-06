package com.example.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.data.model.SchoolClass
import com.example.i18n.LocalAppStrings
import com.example.omr.OmrGrader
import com.example.omr.QuestionGradeStatus
import com.example.omr.TemplateExporter
import com.example.ui.UiState
import com.example.ui.components.BubbleToggleChip
import com.example.ui.components.ConfidenceBadge
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.QuestionTypePill
import com.example.ui.components.QuizSelectorDropdown
import com.example.ui.components.ScoreBadge
import com.example.ui.components.SheetPhotoViewerDialog
import com.example.ui.components.SyncDialogWindowLayoutDirection
import com.example.ui.config.UiConfig
import com.example.ui.config.UiStateSavers
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.RoseError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ResultsScreen(
    quizzes: List<QuizTemplate>,
    selectedQuiz: QuizTemplate?,
    classes: List<SchoolClass> = emptyList(),
    selectedClass: SchoolClass? = null,
    resultsState: UiState<List<ScanResult>>,
    onSelectQuiz: (String) -> Unit,
    onNavigateToScan: () -> Unit,
    onUpdateResult: (QuizTemplate, ScanResult, String, String, Map<Int, List<String>>, Map<Int, String>, () -> Unit) -> Unit,
    onDeleteResult: (ScanResult) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterBySelectedQuiz by rememberSaveable { mutableStateOf(true) }
    var filterClassId by rememberSaveable(selectedClass?.id) { mutableStateOf(selectedClass?.id.orEmpty()) }
    var inspectingResultId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingResultId by rememberSaveable { mutableStateOf<String?>(null) }
    val activeResults = (resultsState as? UiState.Success)?.data.orEmpty()
    val inspectingResult = inspectingResultId?.let { id -> activeResults.firstOrNull { it.id == id } }
    val deletingResult = deletingResultId?.let { id -> activeResults.firstOrNull { it.id == id } }

    when (resultsState) {
        is UiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(modifier = modifier.padding(16.dp)) {
                ErrorBanner(message = resultsState.message)
            }
        }
        is UiState.Success -> {
            val allResults = resultsState.data
            val filtered = remember(allResults, selectedQuiz, filterBySelectedQuiz, filterClassId, searchQuery) {
                val q = searchQuery.trim().lowercase()
                allResults.filter { res ->
                    val matchesQuiz = !filterBySelectedQuiz || selectedQuiz == null || res.quizId == selectedQuiz.id
                    val matchesClass = filterClassId.isBlank() || res.classId == filterClassId
                    val matchesSearch = q.isEmpty() ||
                        res.studentName.lowercase().contains(q) ||
                        res.studentCode.lowercase().contains(q) ||
                        res.className.lowercase().contains(q) ||
                        res.quizTitle.lowercase().contains(q)
                    matchesQuiz && matchesClass && matchesSearch
                }
            }

            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(UiConfig.Layout.ScreenHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.ListGap)
            ) {
                item(key = "results_header", contentType = "header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(s.studentResultsHeading, style = MaterialTheme.typography.headlineSmall)
                        if (quizzes.isNotEmpty()) {
                            QuizSelectorDropdown(
                                quizzes = quizzes,
                                selectedQuiz = selectedQuiz,
                                onSelectQuiz = onSelectQuiz
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = filterBySelectedQuiz,
                                onClick = { filterBySelectedQuiz = true },
                                label = { Text(s.activeQuizFilter) }
                            )
                            FilterChip(
                                selected = !filterBySelectedQuiz,
                                onClick = { filterBySelectedQuiz = false },
                                label = { Text("${s.allQuizzesFilter} (${allResults.size})") }
                            )
                        }
                        if (classes.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                item(key = "all_classes", contentType = "class_filter_chip") {
                                    FilterChip(
                                        selected = filterClassId.isBlank(),
                                        onClick = { filterClassId = "" },
                                        label = { Text(s.allClassesFilter) },
                                        modifier = Modifier.testTag("results_filter_all_classes")
                                    )
                                }
                                items(
                                    items = classes,
                                    key = { it.id },
                                    contentType = { "class_filter_chip" }
                                ) { cls ->
                                    FilterChip(
                                        selected = filterClassId == cls.id,
                                        onClick = { filterClassId = cls.id },
                                        label = { Text(cls.name) },
                                        modifier = Modifier.testTag("results_filter_class_${cls.id}")
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            placeholder = { Text(s.searchResultsPlaceholder) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_results_input")
                        )
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "results_empty", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.AutoMirrored.Rounded.FactCheck,
                            title = s.noResultsTitle,
                            subtitle = s.noResultsSubtitle,
                            action = {
                                Button(onClick = onNavigateToScan) {
                                    Text(s.openScanner)
                                }
                            }
                        )
                    }
                } else {
                    items(
                        items = filtered,
                        key = { it.id },
                        contentType = { "result_row" }
                    ) { res ->
                        val onClickCb = remember(res.id) { { inspectingResultId = res.id } }
                        val onDeleteCb = remember(res.id) { { deletingResultId = res.id } }
                        ResultRowCard(
                            result = res,
                            onClick = onClickCb,
                            onDelete = onDeleteCb
                        )
                    }
                }
            }
        }
    }

    inspectingResult?.let { res ->
        val parentQuiz = quizzes.firstOrNull { it.id == res.quizId }
        if (parentQuiz != null) {
            ResultDetailEditDialog(
                quiz = parentQuiz,
                result = res,
                onDismiss = { inspectingResultId = null },
                onSave = { name, code, answers, textAnswers ->
                    onUpdateResult(parentQuiz, res, name, code, answers, textAnswers) {
                        inspectingResultId = null
                    }
                }
            )
        }
    }

    deletingResult?.let { res ->
        AlertDialog(
            onDismissRequest = { deletingResultId = null },
            title = { Text(s.deleteResultTitle) },
            text = { Text("${res.studentName} (${res.score}/${res.maxScore})") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteResult(res)
                        deletingResultId = null
                    }
                ) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingResultId = null }) { Text(s.cancel) }
            }
        )
    }
}

private val resultDateFormat = ThreadLocal<SimpleDateFormat>()

@Composable
private fun ResultRowCard(
    result: ScanResult,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    val dateStr = remember(result.scannedAtMillis, result.createdAtMillis) {
        val ts = if (result.scannedAtMillis > 0L) result.scannedAtMillis else result.createdAtMillis
        val fmt = resultDateFormat.get() ?: SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).also {
            resultDateFormat.set(it)
        }
        fmt.format(Date(ts))
    }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("result_card_${result.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = result.studentName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (result.studentCode.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = result.studentCode,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (result.className.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = result.className,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (result.sheetImagePath.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = s.viewSheetPicture,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${result.quizTitle} • $dateStr",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${result.score} / ${result.maxScore}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "• ${result.correctCount}✓ ${result.wrongCount}✗ ${result.blankCount}○",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ConfidenceBadge(result.confidence)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                ScoreBadge(result.percentage)
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = s.delete,
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResultDetailEditDialog(
    quiz: QuizTemplate,
    result: ScanResult,
    onDismiss: () -> Unit,
    onSave: (String, String, Map<Int, List<String>>, Map<Int, String>) -> Unit
) {
    val s = LocalAppStrings.current
    var studentName by rememberSaveable(result.id) { mutableStateOf(result.studentName) }
    var studentCode by rememberSaveable(result.id) { mutableStateOf(result.studentCode) }
    var editableAnswers by rememberSaveable(
        result.id,
        stateSaver = UiStateSavers.IntToStringListMapSaver
    ) {
        mutableStateOf(
            (1..quiz.questionCount.toInt()).associateWith { q ->
                result.answers[q.toString()].orEmpty()
            }
        )
    }
    var editableTextAnswers by rememberSaveable(
        result.id,
        stateSaver = UiStateSavers.IntToStringMapSaver
    ) {
        mutableStateOf(
            (1..quiz.questionCount.toInt())
                .mapNotNull { q ->
                    val txt = result.textAnswers[q.toString()].orEmpty()
                    if (txt.isNotEmpty()) q to txt else null
                }
                .toMap()
        )
    }
    val sheetBitmap by produceState<Bitmap?>(initialValue = null, result.sheetImagePath) {
        value = withContext(Dispatchers.IO) {
            TemplateExporter.loadSheetBitmap(result.sheetImagePath)
        }
    }
    var showFullPhoto by rememberSaveable(result.id) { mutableStateOf(false) }

    val evaluation = remember(quiz, editableAnswers, editableTextAnswers) {
        OmrGrader.grade(quiz, editableAnswers, editableTextAnswers)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.WideWidthFraction)
                .heightIn(max = UiConfig.Dialog.StandardMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = UiConfig.Dialog.HeaderHorizontalPadding,
                            vertical = UiConfig.Dialog.HeaderVerticalPadding
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.sheetBreakdown, style = MaterialTheme.typography.titleLarge)
                        Text(quiz.title, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ScoreBadge(evaluation.percentage)
                        TextButton(onClick = onDismiss) { Text(s.close) }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        val bmp = sheetBitmap
                        if (bmp != null) {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Image,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = s.capturedSheetPhoto,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(175.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF0F172A))
                                            .clickable { showFullPhoto = true }
                                            .testTag("result_sheet_photo_preview"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = s.viewSheetPicture,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(99.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.ZoomIn,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = s.viewSheetPicture,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = s.noPhotoAttached,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }

                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = studentName,
                                onValueChange = { if (it.length <= UiConfig.Inputs.MaxShortNameLength) studentName = it },
                                label = { Text(s.studentNameRequired) },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = studentCode,
                                onValueChange = { if (it.length <= UiConfig.Inputs.MaxCodeLength) studentCode = it },
                                label = { Text(s.studentIdLabel) },
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    }

                    items(
                        count = evaluation.breakdowns.size,
                        key = { evaluation.breakdowns[it].questionNumber },
                        contentType = { "result_question_row" }
                    ) { idx ->
                        val item = evaluation.breakdowns[idx]
                        val qNum = item.questionNumber
                        val statusColor = when (item.status) {
                            QuestionGradeStatus.CORRECT -> EmeraldGrade
                            QuestionGradeStatus.PARTIAL -> AmberWarn
                            QuestionGradeStatus.WRONG -> RoseError
                            QuestionGradeStatus.BLANK -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Q${qNum.toString().padStart(2, '0')} (${item.earnedPoints}p)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        QuestionTypePill(
                                            type = item.questionType,
                                            customName = item.customTypeName
                                        )
                                    }
                                    val keyTxt = if (item.questionType == QuestionType.TEXT_ANSWER) {
                                        "${s.expectedKeyPrefix} ${item.expectedText.ifBlank { "-" }}"
                                    } else {
                                        "${s.expectedKeyPrefix} ${item.correctAnswers.joinToString("")}"
                                    }
                                    Text(
                                        text = keyTxt,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = statusColor
                                    )
                                }

                                when (item.questionType) {
                                    QuestionType.YES_NO -> {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            listOf("Y" to s.yesLabel, "N" to s.noLabel).forEach { (code, lbl) ->
                                                val isSel = code in item.studentAnswers
                                                val isKey = code in item.correctAnswers
                                                BubbleToggleChip(
                                                    letter = code,
                                                    displayLabel = lbl,
                                                    isWidePill = true,
                                                    selected = isSel,
                                                    isCorrectHighlight = when {
                                                        isSel && isKey -> true
                                                        isSel && !isKey -> false
                                                        !isSel && isKey -> true
                                                        else -> null
                                                    },
                                                    onClick = {
                                                        editableAnswers = editableAnswers.toMutableMap().apply {
                                                            if (isSel) put(qNum, emptyList()) else put(qNum, listOf(code))
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    QuestionType.SINGLE_CHOICE, QuestionType.MULTI_CHOICE_3, QuestionType.MULTI_CHOICE -> {
                                        val opts = item.validOptions.ifEmpty { quiz.validOptionsFor(qNum) }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            opts.forEach { letter ->
                                                val isSel = letter in item.studentAnswers
                                                val isKey = letter in item.correctAnswers
                                                BubbleToggleChip(
                                                    letter = letter,
                                                    selected = isSel,
                                                    isCorrectHighlight = when {
                                                        isSel && isKey -> true
                                                        isSel && !isKey -> false
                                                        !isSel && isKey -> true
                                                        else -> null
                                                    },
                                                    onClick = {
                                                        val current = editableAnswers[qNum].orEmpty().toMutableSet()
                                                        if (!item.allowMultiple) {
                                                            if (letter in current) current.clear()
                                                            else {
                                                                current.clear()
                                                                current.add(letter)
                                                            }
                                                        } else {
                                                            if (letter in current) current.remove(letter) else current.add(letter)
                                                        }
                                                        editableAnswers = editableAnswers.toMutableMap().apply {
                                                            put(qNum, current.sorted())
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                    QuestionType.TEXT_ANSWER -> Unit
                                }
                            }

                            if (item.questionType == QuestionType.TEXT_ANSWER) {
                                OutlinedTextField(
                                    value = editableTextAnswers[qNum].orEmpty(),
                                    onValueChange = { txt ->
                                        editableTextAnswers = editableTextAnswers.toMutableMap().apply {
                                            if (txt.isBlank()) remove(qNum) else put(qNum, txt.take(UiConfig.Inputs.MaxTextAnswerLength))
                                        }
                                    },
                                    label = { Text(s.typeStudentTextAnswer) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(modifier = Modifier.padding(UiConfig.Spacing.Lg)) {
                    Button(
                        onClick = {
                            onSave(
                                studentName.trim().ifBlank { "Student" },
                                studentCode.trim(),
                                editableAnswers,
                                editableTextAnswers
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(UiConfig.Spacing.ButtonHeight),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                    ) {
                        Text("${s.saveCorrections} (${evaluation.score}/${evaluation.maxScore})")
                    }
                }
            }
        }
    }

    val bmp = sheetBitmap
    if (showFullPhoto && bmp != null) {
        SheetPhotoViewerDialog(
            bitmap = bmp,
            title = studentName.ifBlank { result.studentName },
            subtitle = "${quiz.title} • ${evaluation.score}/${evaluation.maxScore} (${evaluation.percentage}%)",
            onDismiss = { showFullPhoto = false }
        )
    }
}
