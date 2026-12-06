package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.QuestionAnalytics
import com.example.data.model.QuestionType
import com.example.data.model.QuizAnalytics
import com.example.data.model.QuizTemplate
import com.example.data.model.ScanResult
import com.example.data.model.ScoreBucket
import com.example.i18n.LocalAppStrings
import com.example.ui.components.BatchPendingAnalyticsBanner
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MetricPillCard
import com.example.ui.components.QuestionTypePill
import com.example.ui.components.QuizSelectorDropdown
import com.example.ui.config.UiConfig
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.OpticalTeal
import com.example.ui.theme.RoseError

@Composable
fun AnalyticsScreen(
    quizzes: List<QuizTemplate>,
    selectedQuiz: QuizTemplate?,
    analytics: QuizAnalytics?,
    results: List<ScanResult>,
    pendingBatchCount: Int = 0,
    isBusy: Boolean = false,
    onSelectQuiz: (String) -> Unit,
    onNavigateToScan: () -> Unit,
    onSyncBatchToAnalytics: () -> Unit = {},
    onExportPdfReport: (QuizTemplate, QuizAnalytics, List<ScanResult>) -> Unit,
    onExportCsvReport: (QuizTemplate, List<ScanResult>) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    if (quizzes.isEmpty() || selectedQuiz == null) {
        Box(modifier = modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            EmptyStateCard(
                icon = Icons.Rounded.Analytics,
                title = s.noAnalyticsTitle,
                subtitle = s.noAnalyticsSubtitle
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(UiConfig.Layout.ScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.SectionGap)
    ) {
        item(key = "analytics_header", contentType = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s.analyticsHeading, style = MaterialTheme.typography.headlineSmall)
                QuizSelectorDropdown(
                    quizzes = quizzes,
                    selectedQuiz = selectedQuiz,
                    onSelectQuiz = onSelectQuiz
                )
            }
        }

        if (pendingBatchCount > 0) {
            item(key = "pending_batch_banner", contentType = "banner") {
                BatchPendingAnalyticsBanner(
                    pendingCount = pendingBatchCount,
                    isBusy = isBusy,
                    onSyncBatchNow = onSyncBatchToAnalytics
                )
            }
        }

        if (analytics == null || analytics.totalStudents == 0) {
            item(key = "analytics_empty", contentType = "empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.BarChart,
                    title = s.noGradedPapersTitle,
                    subtitle = selectedQuiz.title,
                    action = {
                        Button(onClick = onNavigateToScan) {
                            Text(s.scanFirstSheet)
                        }
                    }
                )
            }
        } else {
            item(key = "analytics_export_actions", contentType = "export_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onExportPdfReport(selectedQuiz, analytics, results) },
                        modifier = Modifier
                            .weight(1f)
                            .height(UiConfig.Spacing.ButtonHeight)
                            .testTag("export_analytics_pdf_button"),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.pdfReport, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { onExportCsvReport(selectedQuiz, results) },
                        modifier = Modifier
                            .weight(1f)
                            .height(UiConfig.Spacing.ButtonHeight)
                            .testTag("export_analytics_csv_button"),
                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                    ) {
                        Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.exportCsv, maxLines = 1)
                    }
                }
            }

            item(key = "analytics_kpis", contentType = "kpi_grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricPillCard(
                            label = s.classMean,
                            value = "${analytics.meanPercentage}%",
                            accent = OpticalTeal,
                            icon = Icons.AutoMirrored.Rounded.TrendingUp,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillCard(
                            label = s.passRateLabel,
                            value = "${analytics.passRate}%",
                            accent = EmeraldGrade,
                            icon = Icons.Rounded.CheckCircle,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricPillCard(
                            label = s.medianStdDev,
                            value = "${analytics.medianPercentage}% ±${analytics.stdDeviation}",
                            accent = MaterialTheme.colorScheme.secondary,
                            icon = Icons.Rounded.Assessment,
                            modifier = Modifier.weight(1f)
                        )
                        MetricPillCard(
                            label = "${s.scoreRangeLabel} (${analytics.totalStudents})",
                            value = "${analytics.lowestPercentage.toInt()}–${analytics.highestPercentage.toInt()}%",
                            accent = AmberWarn,
                            icon = Icons.Rounded.BarChart,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(key = "analytics_histogram", contentType = "histogram") {
                ScoreHistogramCard(buckets = analytics.buckets)
            }

            item(key = "analytics_challenging", contentType = "challenging_card") {
                val challenging = remember(analytics.hardestQuestions) {
                    analytics.hardestQuestions.filter {
                        it.correctRate < UiConfig.ScoreThresholds.HardQuestion
                    }
                }
                if (challenging.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = AmberWarn.copy(alpha = 0.09f)),
                        border = BorderStroke(UiConfig.Borders.Thin, AmberWarn.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(UiConfig.Shapes.CardMedium)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = AmberWarn)
                                Spacer(Modifier.width(8.dp))
                                Text(s.needsReviewTitle, style = MaterialTheme.typography.titleMedium)
                            }
                            challenging.take(3).forEach { q ->
                                val distInfo = q.topDistractor?.let { " • $it" } ?: ""
                                Text(
                                    text = "Q${q.questionNumber}: ${q.correctRate}% ${s.correctRateSuffix} (${s.expectedKeyPrefix} ${q.correctOptions.joinToString(",")})$distInfo",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }

            item(key = "analytics_items_heading", contentType = "section_header") {
                Text(
                    text = s.itemBreakdownHeading,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(
                items = analytics.questionStats,
                key = { it.questionNumber },
                contentType = { "question_stat_card" }
            ) { stat ->
                QuestionItemAnalysisCard(
                    stat = stat,
                    totalStudents = analytics.totalStudents
                )
            }
        }
    }
}

@Composable
private fun ScoreHistogramCard(buckets: List<ScoreBucket>) {
    val s = LocalAppStrings.current
    val maxCount = (buckets.maxOfOrNull { it.count } ?: 1).coerceAtLeast(1)
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(s.scoreDistribution, style = MaterialTheme.typography.titleMedium)
            Text(
                s.scoreDistributionSub,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
            ) {
                val n = buckets.size
                val slotW = size.width / n
                val barW = slotW * 0.56f
                val corner = CornerRadius(12f, 12f)
                buckets.forEachIndexed { idx, bucket ->
                    val left = idx * slotW + (slotW - barW) / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = corner
                    )
                    val ratio = bucket.count.toFloat() / maxCount.toFloat()
                    val h = (size.height * ratio).coerceAtLeast(if (bucket.count > 0) 10f else 0f)
                    if (h > 0f) {
                        val color = when (idx) {
                            4 -> EmeraldGrade
                            3 -> barColor
                            2 -> AmberWarn
                            else -> RoseError
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, size.height - h),
                            size = Size(barW, h),
                            cornerRadius = corner
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                buckets.forEach { bucket ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${bucket.count}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionItemAnalysisCard(
    stat: QuestionAnalytics,
    totalStudents: Int
) {
    val s = LocalAppStrings.current
    val rateColor = when {
        stat.correctRate >= UiConfig.ScoreThresholds.AnalyticsGood -> EmeraldGrade
        stat.correctRate >= UiConfig.ScoreThresholds.AnalyticsMid -> AmberWarn
        else -> RoseError
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(UiConfig.Shapes.CardSmall)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "Q${stat.questionNumber.toString().padStart(2, '0')}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    QuestionTypePill(
                        type = stat.questionType,
                        customName = stat.customTypeName
                    )
                    Text(
                        text = "${s.expectedKeyPrefix} ${stat.correctOptions.joinToString(", ")}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = "${stat.correctRate}% ${s.correctRateSuffix}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = rateColor
                )
            }

            LinearProgressIndicator(
                progress = { (stat.correctRate / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(99.dp)),
                color = rateColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            if (stat.questionType != QuestionType.TEXT_ANSWER && stat.optionCounts.isNotEmpty()) {
                val renderOptionPill: @Composable (Map.Entry<String, Int>) -> Unit = { (letter, count) ->
                    val isKey = letter in stat.correctOptions
                    val pct = if (totalStudents > 0) (count * 100 / totalStudents) else 0
                    val displayOption = when {
                        stat.questionType == QuestionType.YES_NO && letter == "Y" -> s.yesLabel
                        stat.questionType == QuestionType.YES_NO && letter == "N" -> s.noLabel
                        else -> letter
                    }
                    Surface(
                        color = if (isKey) EmeraldGrade.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = displayOption,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isKey) EmeraldGrade else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (stat.optionCounts.size <= 5) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        stat.optionCounts.entries.forEach { entry ->
                            renderOptionPill(entry)
                        }
                    }
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        stat.optionCounts.entries.forEach { entry ->
                            renderOptionPill(entry)
                        }
                    }
                }
            }
        }
    }
}
