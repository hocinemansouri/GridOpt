package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DynamicFeed
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ExamHistoryEntry
import com.example.data.model.ExamHistoryEventType
import com.example.data.model.QuizTemplate
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.ui.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.config.UiConfig
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.OpticalTeal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private enum class HistoryFilterTab {
    ALL,
    SCANS_AND_BATCHES,
    EXPORTS,
    EXAMS
}

private val historyDateFormatter = ThreadLocal<Pair<Boolean, SimpleDateFormat>>()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExamHistoryScreen(
    historyState: UiState<List<ExamHistoryEntry>>,
    quizzes: List<QuizTemplate>,
    onOpenAnalytics: (String) -> Unit,
    onOpenResults: (String) -> Unit,
    onLaunchBatchScan: (String) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var selectedFilter by rememberSaveable { mutableStateOf(HistoryFilterTab.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }

    val activeQuizIds = remember(quizzes) { quizzes.map { it.id }.toSet() }
    val allEntries = (historyState as? UiState.Success)?.data.orEmpty()

    val filteredEntries = remember(allEntries, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        allEntries.filter { entry ->
            val matchesFilter = when (selectedFilter) {
                HistoryFilterTab.ALL -> true
                HistoryFilterTab.SCANS_AND_BATCHES -> entry.eventType == ExamHistoryEventType.SINGLE_SCAN ||
                    entry.eventType == ExamHistoryEventType.BATCH_SCAN
                HistoryFilterTab.EXPORTS -> entry.eventType == ExamHistoryEventType.EXPORT_DOCX ||
                    entry.eventType == ExamHistoryEventType.EXPORT_PDF ||
                    entry.eventType == ExamHistoryEventType.EXPORT_OMR
                HistoryFilterTab.EXAMS -> entry.eventType == ExamHistoryEventType.CREATED ||
                    entry.eventType == ExamHistoryEventType.UPDATED ||
                    entry.eventType == ExamHistoryEventType.VERSIONS_GENERATED
            }
            val matchesQuery = q.isEmpty() ||
                entry.quizTitle.lowercase(Locale.ROOT).contains(q) ||
                entry.templateCode.lowercase(Locale.ROOT).contains(q) ||
                entry.subject.lowercase(Locale.ROOT).contains(q) ||
                entry.className.lowercase(Locale.ROOT).contains(q) ||
                entry.details.lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesQuery
        }
    }

    val batchSessionsCount = remember(allEntries) {
        allEntries.count { it.eventType == ExamHistoryEventType.BATCH_SCAN }
    }
    val totalSheetsProcessed = remember(allEntries) {
        allEntries.sumOf { it.sheetsProcessed }
    }

    when (historyState) {
        is UiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(modifier = modifier.fillMaxSize().padding(16.dp)) {
                ErrorBanner(message = historyState.message)
            }
        }
        is UiState.Success -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = UiConfig.Layout.ScreenHorizontalPadding,
                    vertical = UiConfig.Layout.ScreenVerticalPadding
                ),
                verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.ListGap)
            ) {
                item(key = "history_header", contentType = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.examHistoryHeading,
                                style = MaterialTheme.typography.headlineSmall
                            )
                            Text(
                                text = s.examHistorySubtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (allEntries.isNotEmpty()) {
                            TextButton(
                                onClick = { showClearConfirm = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_exam_history_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = s.clearHistoryBtn,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                if (allEntries.isNotEmpty()) {
                    item(key = "history_kpis", contentType = "kpis") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HistoryKpiCard(
                                label = s.historyTotalEventsLabel,
                                value = s.localizedNumber(allEntries.size),
                                accent = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            HistoryKpiCard(
                                label = s.historyBatchSessionsLabel,
                                value = s.localizedNumber(batchSessionsCount),
                                accent = OpticalTeal,
                                modifier = Modifier.weight(1f)
                            )
                            HistoryKpiCard(
                                label = s.historySheetsGradedLabel,
                                value = s.localizedNumber(totalSheetsProcessed),
                                accent = EmeraldGrade,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                item(key = "history_search_filters", contentType = "search_filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(s.searchHistoryPlaceholder) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = s.clearStudentSelection)
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("history_search_field")
                        )

                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val chips = listOf(
                                HistoryFilterTab.ALL to s.historyFilterAll,
                                HistoryFilterTab.SCANS_AND_BATCHES to s.historyFilterScans,
                                HistoryFilterTab.EXPORTS to s.historyFilterExports,
                                HistoryFilterTab.EXAMS to s.historyFilterExams
                            )
                            items(chips, key = { it.first.name }, contentType = { "filter_chip" }) { (tab, label) ->
                                FilterChip(
                                    selected = selectedFilter == tab,
                                    onClick = { selectedFilter = tab },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("history_filter_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }

                if (filteredEntries.isEmpty()) {
                    item(key = "history_empty", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.History,
                            title = s.noExamHistoryTitle,
                            subtitle = s.noExamHistorySubtitle
                        )
                    }
                } else {
                    items(
                        items = filteredEntries,
                        key = { it.id },
                        contentType = { "history_card" }
                    ) { entry ->
                        val onOpenAnalyticsCb = remember(entry.quizId) { { onOpenAnalytics(entry.quizId) } }
                        val onOpenResultsCb = remember(entry.quizId) { { onOpenResults(entry.quizId) } }
                        val onLaunchBatchScanCb = remember(entry.quizId) { { onLaunchBatchScan(entry.quizId) } }
                        val onDeleteCb = remember(entry.id) { { onDeleteEntry(entry.id) } }
                        ExamHistoryCard(
                            entry = entry,
                            quizExists = entry.quizId.isNotBlank() && entry.quizId in activeQuizIds,
                            onOpenAnalytics = onOpenAnalyticsCb,
                            onOpenResults = onOpenResultsCb,
                            onLaunchBatchScan = onLaunchBatchScanCb,
                            onDelete = onDeleteCb
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(s.clearHistoryConfirmTitle) },
            text = { Text(s.clearHistoryConfirmBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(s.clearHistoryBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text(s.cancel)
                }
            }
        )
    }
}

@Composable
private fun HistoryKpiCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = accent.copy(alpha = 0.09f),
        border = BorderStroke(UiConfig.Borders.Thin, accent.copy(alpha = 0.30f)),
        shape = RoundedCornerShape(UiConfig.History.KpiCardCorner),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExamHistoryCard(
    entry: ExamHistoryEntry,
    quizExists: Boolean,
    onOpenAnalytics: () -> Unit,
    onOpenResults: () -> Unit,
    onLaunchBatchScan: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    val (eventLabel, eventIcon, accent) = historyVisualFor(entry.eventType, s)
    val formattedTime = remember(entry.createdAtMillis, s.isArabic) {
        val cached = historyDateFormatter.get()
        val fmt = if (cached != null && cached.first == s.isArabic) {
            cached.second
        } else {
            val locale = if (s.isArabic) Locale("ar") else Locale.getDefault()
            SimpleDateFormat("MMM d, yyyy • HH:mm", locale).also {
                historyDateFormatter.set(s.isArabic to it)
            }
        }
        s.localizedDigits(fmt.format(Date(entry.createdAtMillis)))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(UiConfig.Shapes.CardMedium),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_card_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = accent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(UiConfig.History.EventBadgeCorner)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = eventIcon,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = eventLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                            }
                        }

                        if (entry.templateCode.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(UiConfig.History.EventBadgeCorner)
                            ) {
                                Text(
                                    text = entry.templateCode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (!quizExists) {
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(UiConfig.History.EventBadgeCorner)
                            ) {
                                Text(
                                    text = s.historyDeletedExamTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = entry.quizTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_history_${entry.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = s.delete,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val metaLine = remember(entry.schoolName, entry.subject, entry.className, formattedTime) {
                listOf(entry.schoolName, entry.subject, entry.className, formattedTime)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
            }
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (entry.sheetsProcessed > 0 || entry.meanPercentage != null || entry.details.isNotBlank()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (entry.sheetsProcessed > 0) {
                        HistoryMetricPill(
                            text = "${s.localizedNumber(entry.sheetsProcessed)} ${s.sheetsUnitShort}",
                            color = OpticalTeal
                        )
                    }
                    entry.meanPercentage?.let { mean ->
                        HistoryMetricPill(
                            text = "${s.meanShortLabel}: ${s.localizedNumber(mean.roundToInt())}%",
                            color = EmeraldGrade
                        )
                    }
                    entry.passRate?.let { pass ->
                        HistoryMetricPill(
                            text = "${s.passShortLabel}: ${s.localizedNumber(pass.roundToInt())}%",
                            color = if (pass >= UiConfig.ScoreThresholds.Pass) EmeraldGrade else AmberWarn
                        )
                    }
                }
                if (entry.details.isNotBlank()) {
                    Text(
                        text = s.localizedDigits(entry.details),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (quizExists) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenResults,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("history_results_${entry.id}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Text(s.historyOpenResults, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = onOpenAnalytics,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("history_analytics_${entry.id}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Analytics, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.historyOpenAnalytics, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = onLaunchBatchScan,
                        modifier = Modifier
                            .weight(1.1f)
                            .testTag("history_batch_scan_${entry.id}"),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.DynamicFeed, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(s.batchScanBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMetricPill(
    text: String,
    color: Color
) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(UiConfig.History.EventBadgeCorner)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun historyVisualFor(
    type: ExamHistoryEventType,
    s: AppStrings
): Triple<String, ImageVector, Color> = when (type) {
    ExamHistoryEventType.CREATED -> Triple(s.historyEventCreated, Icons.Rounded.AddCircleOutline, Color(0xFF0284C7))
    ExamHistoryEventType.UPDATED -> Triple(s.historyEventUpdated, Icons.Rounded.EditNote, Color(0xFF6366F1))
    ExamHistoryEventType.SINGLE_SCAN -> Triple(s.historyEventSingleScan, Icons.Rounded.CheckCircleOutline, EmeraldGrade)
    ExamHistoryEventType.BATCH_SCAN -> Triple(s.historyEventBatchScan, Icons.Rounded.DynamicFeed, OpticalTeal)
    ExamHistoryEventType.EXPORT_DOCX -> Triple(s.historyEventExportDocx, Icons.Rounded.Description, Color(0xFF2563EB))
    ExamHistoryEventType.EXPORT_PDF -> Triple(s.historyEventExportPdf, Icons.Rounded.PictureAsPdf, Color(0xFFDC2626))
    ExamHistoryEventType.EXPORT_OMR -> Triple(s.historyEventExportOmr, Icons.Rounded.QrCode2, Color(0xFF0D9488))
    ExamHistoryEventType.VERSIONS_GENERATED -> Triple(s.historyEventVersions, Icons.Rounded.Shuffle, Color(0xFF9333EA))
}
