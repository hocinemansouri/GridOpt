package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuizTemplate
import com.example.data.model.defaultExamLabelPlacements
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.omr.OmrSheetGeometry
import com.example.omr.TemplateExporter
import com.example.ui.config.UiConfig
import com.example.ui.config.UiStateSavers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExamTemplateEditScreen(
    quiz: QuizTemplate?,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultCurriculum: String = "",
    defaultExamTime: String,
    defaultLayout: ExamLayoutTemplate? = null,
    savedTemplates: List<ExamLayoutTemplate> = emptyList(),
    onBack: () -> Unit,
    onSaveLayout: (QuizTemplate, Boolean, Boolean) -> Unit,
    onSaveAsTemplate: (String, QuizTemplate) -> Unit = { _, _ -> },
    onDeleteTemplate: (String) -> Unit = {},
    onApplyLayoutToAll: (QuizTemplate) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val s = LocalAppStrings.current
    if (quiz == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) {
                Text(s.close)
            }
        }
        return
    }

    val stateKey = "${quiz.id}_${quiz.updatedAtMillis}"
    var examPageCount by rememberSaveable(stateKey) {
        mutableIntStateOf(quiz.examPageCount.coerceIn(UiConfig.ExamBounds.MinPages, UiConfig.ExamBounds.MaxPages))
    }
    var examColumnCount by rememberSaveable(stateKey) {
        mutableIntStateOf(quiz.examColumnCount.coerceIn(UiConfig.ExamBounds.MinColumns, UiConfig.ExamBounds.MaxColumns))
    }
    var omrWidthCm by rememberSaveable(stateKey) {
        mutableFloatStateOf(
            quiz.omrWidthCm.coerceIn(UiConfig.ExamBounds.MinOmrWidthCm, UiConfig.ExamBounds.MaxOmrWidthCm)
        )
    }
    val placementSaver = remember(stateKey) {
        Saver<OmrBoxPlacement, String>(
            save = { it.name },
            restore = { raw -> OmrBoxPlacement.entries.firstOrNull { it.name == raw } ?: quiz.omrPlacementEnum() }
        )
    }
    var omrPlacement by rememberSaveable(stateKey, stateSaver = placementSaver) {
        mutableStateOf(quiz.omrPlacementEnum())
    }
    var placements by rememberSaveable(stateKey, stateSaver = UiStateSavers.LabelPlacementMapSaver) {
        mutableStateOf(QuizTemplate.sanitizeLabelPlacements(quiz.labelPlacements))
    }
    val labelIdSaver = remember {
        Saver<ExamLabelId, String>(
            save = { it.name },
            restore = { raw -> ExamLabelId.entries.firstOrNull { it.name == raw } ?: ExamLabelId.SCHOOL_NAME }
        )
    }
    var selectedLabel by rememberSaveable(stateKey, stateSaver = labelIdSaver) {
        mutableStateOf(ExamLabelId.SCHOOL_NAME)
    }
    var omrFieldCfg by rememberSaveable(stateKey, stateSaver = UiStateSavers.OmrFieldConfigSaver) {
        mutableStateOf(quiz.effectiveOmrFieldConfig())
    }
    var saveAsDefaultForUpcoming by rememberSaveable(stateKey) { mutableStateOf(true) }
    var showSaveTemplateDialog by rememberSaveable { mutableStateOf(false) }
    var templateNameInput by rememberSaveable { mutableStateOf("") }

    val omrDims = remember(quiz.questionCount, quiz.columnsCount, omrWidthCm, omrFieldCfg) {
        OmrSheetGeometry.computeStripDimensionsCm(
            questionCount = quiz.questionCount.toInt(),
            columnsCount = quiz.columnsCount.toInt(),
            omrWidthCm = omrWidthCm,
            showTitle = omrFieldCfg.showTitle || omrFieldCfg.showSchoolName,
            showSubject = omrFieldCfg.hasAnySubjectBand(),
            showStudentInfo = omrFieldCfg.studentLineCount() > 0,
            showCode = omrFieldCfg.showCode,
            studentLines = omrFieldCfg.studentLineCount(),
            showColumnHeaders = omrFieldCfg.showColumnHeaders
        )
    }

    val schoolPreview = quiz.schoolName.ifBlank { defaultSchoolName }.ifBlank { s.lblSchoolName }
    val subjectPreview = quiz.subject.ifBlank { defaultSubject }.ifBlank { s.lblSubject }
    val timePreview = s.localizedExamTime(quiz.examTime.ifBlank { defaultExamTime }).ifBlank { s.lblExamTime }

    fun labelName(id: ExamLabelId, strings: AppStrings): String = when (id) {
        ExamLabelId.SCHOOL_NAME -> strings.lblSchoolName
        ExamLabelId.EXAM_TITLE -> strings.lblExamTitle
        ExamLabelId.SUBJECT -> strings.lblSubject
        ExamLabelId.EXAM_TIME -> strings.lblExamTime
        ExamLabelId.TEMPLATE_CODE -> strings.lblTemplateCode
        ExamLabelId.STUDENT_NAME -> strings.lblStudentName
        ExamLabelId.STUDENT_ID -> strings.lblStudentId
        ExamLabelId.SCORE_BOX -> strings.lblScoreBox
        ExamLabelId.PAGE_NUMBER -> strings.lblPageNumber
    }

    fun labelPreviewValue(id: ExamLabelId): String = when (id) {
        ExamLabelId.SCHOOL_NAME -> schoolPreview.take(18)
        ExamLabelId.EXAM_TITLE -> quiz.title.ifBlank { s.lblExamTitle }.take(18)
        ExamLabelId.SUBJECT -> subjectPreview.take(16)
        ExamLabelId.EXAM_TIME -> timePreview.take(14)
        ExamLabelId.TEMPLATE_CODE -> quiz.templateCode
        ExamLabelId.STUDENT_NAME -> "${omrFieldCfg.customNameLabel.ifBlank { s.lblStudentName }}: ___"
        ExamLabelId.STUDENT_ID -> "${omrFieldCfg.customIdLabel.ifBlank { s.lblStudentId }}: ___"
        ExamLabelId.SCORE_BOX -> "${omrFieldCfg.customScoreLabel.ifBlank { s.lblScoreBox }}: __/${quiz.maxScore()}"
        ExamLabelId.PAGE_NUMBER -> if (examPageCount > 0) "1/$examPageCount" else "1/N"
    }

    fun placeSelectedIn(zone: ExamLabelZone) {
        placements = placements.toMutableMap().apply {
            put(selectedLabel, zone)
        }
    }

    fun applyLayoutTemplate(layout: ExamLayoutTemplate) {
        examPageCount = layout.examPageCount.coerceIn(UiConfig.ExamBounds.MinPages, UiConfig.ExamBounds.MaxPages)
        examColumnCount = layout.examColumnCount.coerceIn(UiConfig.ExamBounds.MinColumns, UiConfig.ExamBounds.MaxColumns)
        omrWidthCm = layout.omrWidthCm.coerceIn(UiConfig.ExamBounds.MinOmrWidthCm, UiConfig.ExamBounds.MaxOmrWidthCm)
        omrPlacement = layout.omrPlacementEnum()
        placements = QuizTemplate.sanitizeLabelPlacements(layout.labelPlacements)
        omrFieldCfg = layout.omrFieldConfig
    }

    fun buildUpdatedQuiz(): QuizTemplate = quiz.copy(
        examPageCount = examPageCount.coerceIn(UiConfig.ExamBounds.MinPages, UiConfig.ExamBounds.MaxPages),
        examColumnCount = examColumnCount.coerceIn(UiConfig.ExamBounds.MinColumns, UiConfig.ExamBounds.MaxColumns),
        omrWidthCm = omrWidthCm.coerceIn(UiConfig.ExamBounds.MinOmrWidthCm, UiConfig.ExamBounds.MaxOmrWidthCm),
        omrPlacement = omrPlacement.name,
        labelPlacements = QuizTemplate.sanitizeLabelPlacements(placements)
    ).withOmrFieldConfig(omrFieldCfg)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("template_editor_back_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = s.close)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = s.templateEditorHeading,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${quiz.title} • ${quiz.templateCode}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = s.templateEditorSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Reusable Layout Templates & Default Layout Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(UiConfig.Shapes.CardMedium)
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.layoutTemplatesTitle, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = s.layoutTemplatesSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                templateNameInput = ""
                                showSaveTemplateDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("save_reusable_template_btn")
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.saveAsReusableTemplateBtn, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (defaultLayout != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = s.defaultLayoutActiveBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            OutlinedButton(
                                onClick = { applyLayoutTemplate(defaultLayout) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.testTag("load_default_layout_btn")
                            ) {
                                Text(s.loadDefaultLayoutBtn, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    if (savedTemplates.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            savedTemplates.forEach { tpl ->
                                FilterChip(
                                    selected = false,
                                    onClick = { applyLayoutTemplate(tpl) },
                                    label = { Text(tpl.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = s.deleteTemplateDesc,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { onDeleteTemplate(tpl.id) }
                                        )
                                    },
                                    modifier = Modifier.testTag("apply_saved_template_${tpl.id}")
                                )
                            }
                        }
                    } else if (defaultLayout == null) {
                        Text(
                            text = s.noSavedTemplatesHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedButton(
                        onClick = { onApplyLayoutToAll(buildUpdatedQuiz()) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("apply_layout_all_exams_btn")
                    ) {
                        Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.applyToAllExistingBtn, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Exam Page Count & Exam Column Count Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(UiConfig.Shapes.CardMedium)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(UiConfig.Spacing.SectionGap),
                    verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Md)
                ) {
                    // Page Count row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.examPagesLabel, style = MaterialTheme.typography.titleMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { if (examPageCount > UiConfig.ExamBounds.MinPages) examPageCount-- },
                                enabled = examPageCount > UiConfig.ExamBounds.MinPages,
                                modifier = Modifier.testTag("dec_exam_pages_btn")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease pages")
                            }
                            Text(
                                text = if (examPageCount == 0) s.examPagesAuto else "$examPageCount",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(
                                onClick = { if (examPageCount < UiConfig.ExamBounds.MaxPages) examPageCount++ },
                                enabled = examPageCount < UiConfig.ExamBounds.MaxPages,
                                modifier = Modifier.testTag("inc_exam_pages_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase pages")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        FilterChip(
                            selected = examPageCount == 0,
                            onClick = { examPageCount = 0 },
                            label = { Text(s.examPagesAuto) },
                            modifier = Modifier.testTag("exam_pages_auto")
                        )
                        UiConfig.ExamBounds.PagePresets.forEach { pg ->
                            FilterChip(
                                selected = examPageCount == pg,
                                onClick = { examPageCount = pg },
                                label = { Text("$pg ${s.examPagesUnit}") },
                                modifier = Modifier.testTag("exam_pages_$pg")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Exam Columns row
                    Text(s.examColumnsLabel, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)) {
                        UiConfig.ExamBounds.ColumnPresets.forEach { col ->
                            FilterChip(
                                selected = examColumnCount == col,
                                onClick = { examColumnCount = col },
                                label = { Text("$col ${s.examColumnUnit}") },
                                modifier = Modifier.testTag("exam_columns_$col")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Compact 8-9 cm OMR Strip Width & Page 1 Corner Placement
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(s.omrSectionTitle, style = MaterialTheme.typography.titleMedium)
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(UiConfig.Shapes.Badge)
                        ) {
                            Text(
                                text = s.formatText(
                                    s.omrStripSizePreviewFormat,
                                    omrDims.totalWidthCm,
                                    omrDims.totalHeightCm
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = UiConfig.Spacing.Sm, vertical = 3.dp)
                            )
                        }
                    }

                    Text(
                        text = s.omrWidthLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)) {
                        UiConfig.ExamBounds.OmrWidthPresetsCm.forEach { wCm ->
                            FilterChip(
                                selected = kotlin.math.abs(omrWidthCm - wCm) < 0.05f,
                                onClick = { omrWidthCm = wCm },
                                label = { Text("${s.formatText("%.1f", wCm)} cm") },
                                modifier = Modifier.testTag("omr_width_${wCm.toString().replace('.', '_')}")
                            )
                        }
                    }

                    Text(
                        text = s.omrPlacementLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        val placeItems = listOf(
                            OmrBoxPlacement.TOP_RIGHT to s.omrPosTopRight,
                            OmrBoxPlacement.TOP_LEFT to s.omrPosTopLeft,
                            OmrBoxPlacement.BOTTOM_RIGHT to s.omrPosBottomRight,
                            OmrBoxPlacement.BOTTOM_LEFT to s.omrPosBottomLeft,
                            OmrBoxPlacement.OFF to s.omrPosOff
                        )
                        placeItems.forEach { (pos, lbl) ->
                            FilterChip(
                                selected = omrPlacement == pos,
                                onClick = { omrPlacement = pos },
                                label = { Text(lbl) },
                                modifier = Modifier.testTag("omr_place_${pos.name}")
                            )
                        }
                    }
                }
            }

            // Customizable OMR Fields, Labels & Live Preview Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(UiConfig.Shapes.CardMedium)
            ) {
                val previewQuiz = remember(
                    quiz,
                    omrFieldCfg,
                    defaultSchoolName,
                    defaultSubject,
                    defaultCurriculum,
                    defaultExamTime
                ) {
                    quiz.copy(
                        schoolName = quiz.schoolName.ifBlank { defaultSchoolName },
                        subject = quiz.subject.ifBlank { defaultSubject },
                        curriculum = quiz.curriculum.ifBlank { defaultCurriculum },
                        examTime = quiz.examTime.ifBlank { defaultExamTime }
                    ).withOmrFieldConfig(omrFieldCfg)
                }
                val liveOmrPreview by produceState<Bitmap?>(initialValue = null, previewQuiz, s.numeralStyle) {
                    value = withContext(Dispatchers.Default) {
                        TemplateExporter.renderSheetPngBitmap(
                            quiz = previewQuiz,
                            widthPx = 760,
                            arabicNumeralStyle = s.numeralStyle
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(UiConfig.Spacing.SectionGap),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(s.omrCustomizeFieldsTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = s.omrCustomizeFieldsSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)) {
                        OutlinedButton(
                            onClick = {
                                omrFieldCfg = OmrFieldConfig(
                                    customTitleLabel = omrFieldCfg.customTitleLabel,
                                    customNameLabel = omrFieldCfg.customNameLabel,
                                    customIdLabel = omrFieldCfg.customIdLabel,
                                    customScoreLabel = omrFieldCfg.customScoreLabel
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(UiConfig.Shapes.ButtonCompact),
                            modifier = Modifier.testTag("omr_preset_show_all")
                        ) {
                            Text(s.omrPresetShowAll, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                omrFieldCfg = OmrFieldConfig(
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
                                    customTitleLabel = omrFieldCfg.customTitleLabel,
                                    customNameLabel = omrFieldCfg.customNameLabel,
                                    customIdLabel = omrFieldCfg.customIdLabel,
                                    customScoreLabel = omrFieldCfg.customScoreLabel
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(UiConfig.Shapes.ButtonCompact),
                            modifier = Modifier.testTag("omr_preset_minimal")
                        ) {
                            Text(s.omrPresetMinimal, style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    val omrFieldToggles = listOf(
                        Triple(
                            "omr_toggle_school",
                            s.omrFieldSchoolName,
                            omrFieldCfg.showSchoolName to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showSchoolName = v) }
                        ),
                        Triple(
                            "omr_toggle_title",
                            s.omrFieldExamTitle,
                            omrFieldCfg.showTitle to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showTitle = v) }
                        ),
                        Triple(
                            "omr_toggle_code",
                            s.omrFieldTemplateCode,
                            omrFieldCfg.showCode to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showCode = v) }
                        ),
                        Triple(
                            "omr_toggle_subject",
                            s.omrFieldSubject,
                            omrFieldCfg.showSubject to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showSubject = v) }
                        ),
                        Triple(
                            "omr_toggle_curriculum",
                            s.omrFieldCurriculum,
                            omrFieldCfg.showCurriculum to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showCurriculum = v) }
                        ),
                        Triple(
                            "omr_toggle_time",
                            s.omrFieldExamTime,
                            omrFieldCfg.showExamTime to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showExamTime = v) }
                        ),
                        Triple(
                            "omr_toggle_q_summary",
                            s.omrFieldQuestionSummary,
                            omrFieldCfg.showQuestionSummary to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showQuestionSummary = v) }
                        ),
                        Triple(
                            "omr_toggle_student_name",
                            s.omrFieldStudentName,
                            omrFieldCfg.showStudentName to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showStudentName = v) }
                        ),
                        Triple(
                            "omr_toggle_student_id",
                            s.omrFieldStudentId,
                            omrFieldCfg.showStudentId to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showStudentId = v) }
                        ),
                        Triple(
                            "omr_toggle_score_box",
                            s.omrFieldScoreBox,
                            omrFieldCfg.showScoreBox to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showScoreBox = v) }
                        ),
                        Triple(
                            "omr_toggle_col_headers",
                            s.omrFieldColHeaders,
                            omrFieldCfg.showColumnHeaders to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showColumnHeaders = v) }
                        ),
                        Triple(
                            "omr_toggle_q_numbers",
                            s.omrFieldQuestionNums,
                            omrFieldCfg.showQuestionNumbers to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showQuestionNumbers = v) }
                        ),
                        Triple(
                            "omr_toggle_bubble_letters",
                            s.omrFieldBubbleLetters,
                            omrFieldCfg.showBubbleLetters to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showBubbleLetters = v) }
                        )
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        omrFieldToggles.forEach { (tag, label, statePair) ->
                            val (enabled, updater) = statePair
                            FilterChip(
                                selected = enabled,
                                onClick = { updater(!enabled) },
                                label = { Text(label) },
                                modifier = Modifier.testTag(tag)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(s.omrCustomLabelsTitle, style = MaterialTheme.typography.labelLarge)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
                    ) {
                        OutlinedTextField(
                            value = omrFieldCfg.customTitleLabel,
                            onValueChange = {
                                if (it.length <= UiConfig.Inputs.MaxCustomOmrLabelLength) {
                                    omrFieldCfg = omrFieldCfg.copy(customTitleLabel = it)
                                }
                            },
                            label = { Text(s.omrCustomTitlePlaceholder) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("omr_custom_title_input")
                        )
                        OutlinedTextField(
                            value = omrFieldCfg.customNameLabel,
                            onValueChange = {
                                if (it.length <= UiConfig.Inputs.MaxCustomOmrLabelLength) {
                                    omrFieldCfg = omrFieldCfg.copy(customNameLabel = it)
                                }
                            },
                            label = { Text(s.omrCustomNameLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("omr_custom_name_input")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
                    ) {
                        OutlinedTextField(
                            value = omrFieldCfg.customIdLabel,
                            onValueChange = {
                                if (it.length <= UiConfig.Inputs.MaxCustomOmrLabelLength) {
                                    omrFieldCfg = omrFieldCfg.copy(customIdLabel = it)
                                }
                            },
                            label = { Text(s.omrCustomIdLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("omr_custom_id_input")
                        )
                        OutlinedTextField(
                            value = omrFieldCfg.customScoreLabel,
                            onValueChange = {
                                if (it.length <= UiConfig.Inputs.MaxCustomOmrLabelLength) {
                                    omrFieldCfg = omrFieldCfg.copy(customScoreLabel = it)
                                }
                            },
                            label = { Text(s.omrCustomScoreLabel) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("omr_custom_score_input")
                        )
                    }

                    Text(
                        text = s.omrLivePreviewTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = UiConfig.Dialog.OmrLivePreviewHeight)
                            .clip(RoundedCornerShape(UiConfig.Shapes.SubCard))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        val bmp = liveOmrPreview
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = s.omrLivePreviewTitle,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(bmp.width.toFloat() / bmp.height.toFloat())
                                    .padding(UiConfig.Spacing.Sm)
                            )
                        } else {
                            CircularProgressIndicator(modifier = Modifier.padding(UiConfig.Spacing.Lg))
                        }
                    }
                }
            }

            // Label Placement Section
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(UiConfig.Shapes.CardMedium)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(s.labelPlacementTitle, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = s.labelPlacementHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Presets + Hide button
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                placements = defaultExamLabelPlacements(rtl = false)
                                if (omrPlacement != OmrBoxPlacement.OFF) {
                                    omrPlacement = OmrBoxPlacement.TOP_RIGHT
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("preset_ltr_button")
                        ) {
                            Text(s.resetLtrPreset, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                placements = defaultExamLabelPlacements(rtl = true)
                                if (omrPlacement != OmrBoxPlacement.OFF) {
                                    omrPlacement = OmrBoxPlacement.TOP_LEFT
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("preset_rtl_button")
                        ) {
                            Text(s.rtlArabicPreset, style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { placeSelectedIn(ExamLabelZone.HIDDEN) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("hide_selected_label_button")
                        ) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${s.hideSelectedLabel}: ${labelName(selectedLabel, s)}",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    // Selectable label palette
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ExamLabelId.entries.forEach { id ->
                            val isSelected = selectedLabel == id
                            val isHidden = placements[id] == ExamLabelZone.HIDDEN
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedLabel = id },
                                label = {
                                    Text(
                                        text = if (isHidden) "${labelName(id, s)} (${s.hiddenZoneTag})" else labelName(id, s),
                                        maxLines = 1
                                    )
                                },
                                modifier = Modifier.testTag("palette_label_${id.name}")
                            )
                        }
                    }

                    // Active label indicator banner
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${s.tapZoneToPlaceHint} ${labelName(selectedLabel, s)}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }

                    // Visual A4 Paper Blueprint (always clean paper white with physical L-to-R paper coordinates)
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, Color(0xFF94A3B8)),
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = s.headerSectionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                fontWeight = FontWeight.SemiBold
                            )

                            // Header 3x3 interactive zone grid
                            Surface(
                                color = Color(0xFFF8FAFC),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val headerRows = listOf(
                                        listOf(
                                            ExamLabelZone.HEADER_TOP_LEFT,
                                            ExamLabelZone.HEADER_TOP_CENTER,
                                            ExamLabelZone.HEADER_TOP_RIGHT
                                        ),
                                        listOf(
                                            ExamLabelZone.HEADER_MID_LEFT,
                                            ExamLabelZone.HEADER_MID_CENTER,
                                            ExamLabelZone.HEADER_MID_RIGHT
                                        ),
                                        listOf(
                                            ExamLabelZone.HEADER_BOT_LEFT,
                                            ExamLabelZone.HEADER_BOT_CENTER,
                                            ExamLabelZone.HEADER_BOT_RIGHT
                                        )
                                    )
                                    headerRows.forEachIndexed { rIdx, rowZones ->
                                        if (rIdx == 2) {
                                            HorizontalDivider(color = Color(0xFFE2E8F0))
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            rowZones.forEach { zone ->
                                                val itemsInZone = ExamLabelId.entries.filter { placements[it] == zone }
                                                TemplateDropZoneCell(
                                                    zone = zone,
                                                    items = itemsInZone,
                                                    selectedLabel = selectedLabel,
                                                    labelTitle = { labelPreviewValue(it) },
                                                    onTapZone = { placeSelectedIn(zone) },
                                                    onTapLabel = { selectedLabel = it },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Questions Body Column Blueprint
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${s.questionsBodyPreviewLabel} (${examColumnCount} ${s.examColumnUnit})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF64748B),
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (examPageCount == 0) s.examPagesAuto else "$examPageCount ${s.examPagesUnit}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF0D9488),
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(124.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val visualCols = (1..examColumnCount).toList()
                                    visualCols.forEachIndexed { idx, _ ->
                                        if (idx > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.dp)
                                                    .height(104.dp)
                                                    .background(Color(0xFFCBD5E1))
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            for (line in 1..3) {
                                                val qNum = idx * 3 + line
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "Q$qNum",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color(0xFF0F172A),
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(6.dp)
                                                            .clip(RoundedCornerShape(3.dp))
                                                            .background(Color(0xFFCBD5E1))
                                                    )
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    repeat(4) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .border(1.dp, Color(0xFF64748B), CircleShape)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                if (omrPlacement != OmrBoxPlacement.OFF) {
                                    val boxAlign = when (omrPlacement) {
                                        OmrBoxPlacement.TOP_LEFT -> Alignment.TopStart
                                        OmrBoxPlacement.TOP_RIGHT -> Alignment.TopEnd
                                        OmrBoxPlacement.BOTTOM_LEFT -> Alignment.BottomStart
                                        OmrBoxPlacement.BOTTOM_RIGHT -> Alignment.BottomEnd
                                        OmrBoxPlacement.OFF -> Alignment.TopEnd
                                    }
                                    Surface(
                                        color = Color(0xFFCCFBF1),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.2.dp, Color(0xFF0D9488)),
                                        modifier = Modifier
                                            .align(boxAlign)
                                            .fillMaxWidth(0.42f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "OMR ${s.formatText("%.1f", omrWidthCm)}cm",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF0F172A),
                                                maxLines = 1
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                repeat(4) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(6.dp)
                                                            .border(1.dp, Color(0xFF0D9488), CircleShape)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Footer 1x3 interactive zone row
                            Text(
                                text = s.footerSectionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF64748B),
                                fontWeight = FontWeight.SemiBold
                            )
                            HorizontalDivider(color = Color(0xFFCBD5E1))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    ExamLabelZone.FOOTER_LEFT,
                                    ExamLabelZone.FOOTER_CENTER,
                                    ExamLabelZone.FOOTER_RIGHT
                                ).forEach { zone ->
                                    val itemsInZone = ExamLabelId.entries.filter { placements[it] == zone }
                                    TemplateDropZoneCell(
                                        zone = zone,
                                        items = itemsInZone,
                                        selectedLabel = selectedLabel,
                                        labelTitle = { labelPreviewValue(it) },
                                        onTapZone = { placeSelectedIn(zone) },
                                        onTapLabel = { selectedLabel = it },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = UiConfig.Spacing.SectionGap, vertical = UiConfig.Spacing.Sm),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.applyDefaultForUpcomingLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = s.applyDefaultForUpcomingHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = saveAsDefaultForUpcoming,
                    onCheckedChange = { saveAsDefaultForUpcoming = it },
                    modifier = Modifier.testTag("save_layout_as_default_switch")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onSaveLayout(buildUpdatedQuiz(), false, saveAsDefaultForUpcoming) },
                    modifier = Modifier
                        .weight(1f)
                        .height(UiConfig.Spacing.ButtonHeight)
                        .testTag("save_template_layout_button"),
                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                ) {
                    Text(s.saveTemplateLayout, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = { onSaveLayout(buildUpdatedQuiz(), true, saveAsDefaultForUpcoming) },
                    modifier = Modifier
                        .weight(1.25f)
                        .height(UiConfig.Spacing.ButtonHeight)
                        .testTag("save_and_preview_a4_button"),
                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary)
                ) {
                    Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(UiConfig.Spacing.Xs))
                    Text(s.saveAndPreviewA4, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showSaveTemplateDialog) {
        AlertDialog(
            onDismissRequest = { showSaveTemplateDialog = false },
            title = { Text(s.saveLayoutTemplateDialogTitle) },
            text = {
                OutlinedTextField(
                    value = templateNameInput,
                    onValueChange = { if (it.length <= 60) templateNameInput = it },
                    label = { Text(s.templateNameLabel) },
                    placeholder = { Text(s.templateNamePlaceholder) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_template_name_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveAsTemplate(templateNameInput, buildUpdatedQuiz())
                        showSaveTemplateDialog = false
                    },
                    modifier = Modifier.testTag("confirm_save_template_btn")
                ) {
                    Text(s.saveActionBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveTemplateDialog = false }) {
                    Text(s.cancel)
                }
            }
        )
    }
}

@Composable
private fun TemplateDropZoneCell(
    zone: ExamLabelZone,
    items: List<ExamLabelId>,
    selectedLabel: ExamLabelId,
    labelTitle: (ExamLabelId) -> String,
    onTapZone: () -> Unit,
    onTapLabel: (ExamLabelId) -> Unit,
    modifier: Modifier = Modifier
) {
    val containsSelected = selectedLabel in items
    val alignment = when (zone.col) {
        0 -> Alignment.Start
        1 -> Alignment.CenterHorizontally
        else -> Alignment.End
    }
    val textAlign = when (zone.col) {
        0 -> TextAlign.Start
        1 -> TextAlign.Center
        else -> TextAlign.End
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (containsSelected) Color(0xFFCCFBF1).copy(alpha = 0.6f)
                else Color.White
            )
            .border(
                width = if (containsSelected) 1.5.dp else 1.dp,
                color = if (containsSelected) Color(0xFF0D9488) else Color(0xFFCBD5E1),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onTapZone() }
            .padding(horizontal = 5.dp, vertical = 6.dp)
            .testTag("zone_${zone.name}"),
        contentAlignment = when (zone.col) {
            0 -> Alignment.CenterStart
            1 -> Alignment.Center
            else -> Alignment.CenterEnd
        }
    ) {
        if (items.isEmpty()) {
            Text(
                text = "+",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Column(
                horizontalAlignment = alignment,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items.forEach { lblId ->
                    val isSel = lblId == selectedLabel
                    Surface(
                        onClick = { onTapLabel(lblId) },
                        color = if (isSel) Color(0xFF0D9488) else Color(0xFFE2E8F0),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.testTag("placed_${lblId.name}")
                    ) {
                        Text(
                            text = labelTitle(lblId),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSel) Color.White else Color(0xFF0F172A),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = textAlign,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
