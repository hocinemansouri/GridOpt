package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.CUSTOM_QUESTION_TYPE_PREFIX
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.OmrFieldConfig
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.data.model.ScoringMode
import com.example.data.model.defaultExamLabelPlacements
import com.example.i18n.LocalAppStrings
import com.example.omr.ImportedExamResult
import com.example.ui.components.BubbleToggleChip
import com.example.ui.components.QuestionTypePill
import com.example.ui.config.UiConfig
import com.example.ui.config.UiStateSavers
import kotlin.random.Random

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizEditorScreen(
    initial: QuizTemplate?,
    customTypes: List<CustomQuestionType>,
    defaultScoringMode: ScoringMode,
    defaultPointsPerQuestion: Double,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultCurriculum: String = "",
    defaultExamTime: String,
    defaultLayout: ExamLayoutTemplate? = null,
    savedTemplates: List<ExamLayoutTemplate> = emptyList(),
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
    onSave: (QuizTemplate, Boolean) -> Unit,
    onExportExcelTemplate: (QuizTemplate, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onCopyAiPrompt: (QuizTemplate) -> Unit = {},
    onParseExcelIntoDraft: (Uri, QuizTemplate, (ImportedExamResult) -> Unit) -> Unit = { _, _, _ -> },
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val s = LocalAppStrings.current
    val initialKey = initial?.id.orEmpty()
    val initialCount = (initial?.questionCount?.toInt() ?: UiConfig.ExamBounds.DefaultQuestionCount)
        .coerceIn(UiConfig.ExamBounds.MinQuestions, UiConfig.ExamBounds.MaxQuestions)

    var title by rememberSaveable(initialKey) { mutableStateOf(initial?.title ?: "") }
    val resolvedSchool = remember(initialKey, initial?.schoolName, defaultSchoolName) {
        initial?.schoolName?.ifBlank { defaultSchoolName } ?: defaultSchoolName
    }
    var subjectInput by rememberSaveable(initialKey) {
        mutableStateOf(initial?.subject?.ifBlank { defaultSubject } ?: defaultSubject)
    }
    var curriculumInput by rememberSaveable(initialKey) {
        mutableStateOf(initial?.curriculum?.ifBlank { defaultCurriculum } ?: defaultCurriculum)
    }
    val resolvedExamTime = remember(initialKey, initial?.examTime, defaultExamTime) {
        initial?.examTime?.ifBlank { defaultExamTime } ?: defaultExamTime
    }

    var questionCount by rememberSaveable(initialKey) { mutableIntStateOf(initialCount) }
    var activeQuestion by rememberSaveable(initialKey) { mutableIntStateOf(1) }
    var stepperMode by rememberSaveable(initialKey) { mutableStateOf(true) }
    var choicesCount by rememberSaveable(initialKey) {
        mutableIntStateOf(
            (initial?.choicesPerQuestion?.toInt() ?: 4)
                .coerceIn(UiConfig.ExamBounds.MinChoices, UiConfig.ExamBounds.MaxChoices)
        )
    }
    var columnsCount by rememberSaveable(initialKey) {
        mutableIntStateOf(
            initial?.columnsCount?.toInt() ?: when {
                initialCount <= 15 -> 1
                initialCount <= 40 -> 2
                else -> 3
            }
        )
    }
    val scoringModeSaver = remember(defaultScoringMode) {
        Saver<ScoringMode, String>(
            save = { it.name },
            restore = { raw -> ScoringMode.entries.firstOrNull { it.name == raw } ?: defaultScoringMode }
        )
    }
    var scoringMode by rememberSaveable(initialKey, stateSaver = scoringModeSaver) {
        mutableStateOf(initial?.scoringModeEnum() ?: defaultScoringMode)
    }
    var pointsText by rememberSaveable(initialKey) {
        mutableStateOf((initial?.pointsPerQuestion ?: defaultPointsPerQuestion).toString())
    }
    val templateCode = rememberSaveable(initialKey) {
        initial?.templateCode ?: "QG-${Random.nextInt(1000, 9999)}"
    }
    var answerKey by rememberSaveable(initialKey, stateSaver = UiStateSavers.AnswerKeyMapSaver) {
        mutableStateOf(
            initial?.answerKey?.mapValues { it.value.toList() }
                ?: (1..UiConfig.ExamBounds.MaxQuestions).associate { it.toString() to listOf("A") }
        )
    }
    var questionTypes by rememberSaveable(initialKey, stateSaver = UiStateSavers.StringMapSaver) {
        mutableStateOf(
            initial?.questionTypes?.toMap()
                ?: (1..UiConfig.ExamBounds.MaxQuestions).associate { it.toString() to QuestionType.MULTI_CHOICE.name }
        )
    }
    var textAnswerKeys by rememberSaveable(initialKey, stateSaver = UiStateSavers.StringMapSaver) {
        mutableStateOf(initial?.textAnswerKeys?.toMap() ?: emptyMap())
    }
    var quizCustomDefs by rememberSaveable(initialKey, stateSaver = UiStateSavers.CustomTypeDefsMapSaver) {
        mutableStateOf(initial?.customTypeDefs?.toMap() ?: emptyMap())
    }
    var questionContents by rememberSaveable(initialKey, stateSaver = UiStateSavers.QuestionContentMapSaver) {
        mutableStateOf(initial?.questionContents?.toMap() ?: emptyMap())
    }
    var examPageCount by rememberSaveable(initialKey) {
        mutableIntStateOf(
            (initial?.examPageCount ?: defaultLayout?.examPageCount ?: 0)
                .coerceIn(UiConfig.ExamBounds.MinPages, UiConfig.ExamBounds.MaxPages)
        )
    }
    var examColumnCount by rememberSaveable(initialKey) {
        mutableIntStateOf(
            (initial?.examColumnCount ?: defaultLayout?.examColumnCount ?: 2)
                .coerceIn(UiConfig.ExamBounds.MinColumns, UiConfig.ExamBounds.MaxColumns)
        )
    }
    var omrWidthCm by rememberSaveable(initialKey) {
        mutableFloatStateOf(
            (initial?.omrWidthCm ?: defaultLayout?.omrWidthCm ?: UiConfig.ExamBounds.DefaultOmrWidthCm)
                .coerceIn(UiConfig.ExamBounds.MinOmrWidthCm, UiConfig.ExamBounds.MaxOmrWidthCm)
        )
    }
    val omrPlacementSaver = remember(initialKey) {
        Saver<OmrBoxPlacement, String>(
            save = { it.name },
            restore = { raw ->
                OmrBoxPlacement.entries.firstOrNull { it.name == raw }
                    ?: (initial?.omrPlacementEnum() ?: defaultLayout?.omrPlacementEnum() ?: OmrBoxPlacement.TOP_RIGHT)
            }
        )
    }
    var omrPlacement by rememberSaveable(initialKey, stateSaver = omrPlacementSaver) {
        mutableStateOf(
            initial?.omrPlacementEnum() ?: defaultLayout?.omrPlacementEnum() ?: OmrBoxPlacement.TOP_RIGHT
        )
    }
    var labelPlacements by rememberSaveable(initialKey, stateSaver = UiStateSavers.LabelPlacementMapSaver) {
        mutableStateOf(
            QuizTemplate.sanitizeLabelPlacements(
                initial?.labelPlacements?.takeIf { it.isNotEmpty() }
                    ?: defaultLayout?.labelPlacements?.takeIf { it.isNotEmpty() }
                    ?: defaultExamLabelPlacements(rtl = s.isArabic)
            )
        )
    }
    var omrFieldCfg by rememberSaveable(initialKey, stateSaver = UiStateSavers.OmrFieldConfigSaver) {
        mutableStateOf(initial?.effectiveOmrFieldConfig() ?: defaultLayout?.omrFieldConfig ?: OmrFieldConfig())
    }
    var omrCustomizeExpanded by rememberSaveable(initialKey) { mutableStateOf(false) }
    var lastImportSummary by rememberSaveable(initialKey) { mutableStateOf<String?>(null) }

    val mergedCustomDefs = remember(quizCustomDefs, customTypes) {
        val merged = quizCustomDefs.toMutableMap()
        customTypes.forEach { merged[it.id] = it }
        merged.toMap()
    }

    val validOptions = remember(choicesCount) {
        listOf("A", "B", "C", "D", "E").take(choicesCount.coerceIn(3, 5))
    }

    val questionIndices = remember(questionCount) { (1..questionCount).toList() }

    val currentAllRaw = remember(questionTypes, questionCount) {
        (1..questionCount)
            .map { questionTypes[it.toString()] ?: QuestionType.MULTI_CHOICE.name }
            .distinct()
            .singleOrNull()
    }

    fun updateQuestionCount(nextCount: Int) {
        val clamped = nextCount.coerceIn(UiConfig.ExamBounds.MinQuestions, UiConfig.ExamBounds.MaxQuestions)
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
        val pts = pointsText.toDoubleOrNull()?.coerceIn(
            UiConfig.ExamBounds.MinPoints,
            UiConfig.ExamBounds.MaxPoints
        ) ?: UiConfig.ExamBounds.DefaultPoints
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
            subject = subjectInput.trim().ifBlank { defaultSubject.trim() },
            curriculum = curriculumInput.trim().ifBlank { defaultCurriculum.trim() },
            examTime = resolvedExamTime.trim(),
            questionCount = questionCount.toLong(),
            choicesPerQuestion = choicesCount.toLong(),
            columnsCount = columnsCount.toLong(),
            scoringMode = scoringMode.name,
            pointsPerQuestion = pts,
            templateCode = templateCode.ifBlank { "QG-1001" },
            examPageCount = examPageCount.coerceIn(UiConfig.ExamBounds.MinPages, UiConfig.ExamBounds.MaxPages),
            examColumnCount = examColumnCount.coerceIn(UiConfig.ExamBounds.MinColumns, UiConfig.ExamBounds.MaxColumns),
            omrWidthCm = omrWidthCm.coerceIn(UiConfig.ExamBounds.MinOmrWidthCm, UiConfig.ExamBounds.MaxOmrWidthCm),
            omrPlacement = omrPlacement.name,
            labelPlacements = QuizTemplate.sanitizeLabelPlacements(labelPlacements),
            answerKey = cleanedKey,
            questionTypes = cleanedTypes,
            textAnswerKeys = cleanedTextKeys,
            customTypeDefs = cleanedCustomDefs,
            questionContents = cleanedContents
        ).withOmrFieldConfig(omrFieldCfg)
    }

    val draftImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onParseExcelIntoDraft(uri, buildQuizTemplate()) { imported ->
                val u = imported.updatedQuiz
                questionCount = u.questionCount.toInt().coerceIn(
                    UiConfig.ExamBounds.MinQuestions,
                    UiConfig.ExamBounds.MaxQuestions
                )
                choicesCount = u.choicesPerQuestion.toInt().coerceIn(
                    UiConfig.ExamBounds.MinChoices,
                    UiConfig.ExamBounds.MaxChoices
                )
                columnsCount = u.columnsCount.toInt().coerceIn(
                    UiConfig.ExamBounds.MinColumns,
                    UiConfig.ExamBounds.MaxColumns
                )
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Screen Header Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("quiz_editor_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = s.cancel
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (initial == null) s.newQuizTemplate else s.editQuizTemplate,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = templateCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(s.cancel)
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = UiConfig.Layout.MaxContentWidth)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = UiConfig.Layout.ScreenHorizontalPadding,
                    vertical = UiConfig.Spacing.SectionGap
                ),
                verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.SectionGap)
            ) {
                item(key = "header_defaults") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(UiConfig.Shapes.SubCard),
                        border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = UiConfig.Spacing.Md, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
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
                                    val summaryParts = listOf(
                                        resolvedSchool,
                                        subjectInput,
                                        curriculumInput,
                                        resolvedExamTime
                                    ).filter { it.isNotBlank() }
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
                }

                item(key = "title_and_points") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { if (it.length <= UiConfig.Inputs.MaxTitleLength) title = it },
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
                            modifier = Modifier.width(96.dp)
                        )
                    }
                }

                item(key = "subject_and_curriculum") {
                    Column(verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)) {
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
                                .testTag("quiz_subject_input")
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
                                .testTag("quiz_curriculum_input")
                        )
                        Text(
                            text = s.curriculumPresetsHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    modifier = Modifier.testTag("quiz_curriculum_preset_$idx")
                                )
                            }
                        }
                    }
                }

                item(key = "question_count_and_grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${s.questionsLabel} (${s.localizedNumber(questionCount)})",
                                style = MaterialTheme.typography.titleMedium
                            )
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
                                    text = s.localizedNumber(questionCount),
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
                            horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                            verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                        ) {
                            UiConfig.ExamBounds.QuestionPresets.forEach { preset ->
                                FilterChip(
                                    selected = questionCount == preset,
                                    onClick = { updateQuestionCount(preset) },
                                    label = { Text("${s.localizedNumber(preset)} ${s.questionsShort}") }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Md)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.choicesLabel, style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(UiConfig.Spacing.Xxs))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)) {
                                    UiConfig.ExamBounds.ChoicePresets.forEach { ch ->
                                        val endLetter = ('A' + ch - 1)
                                        FilterChip(
                                            selected = choicesCount == ch,
                                            onClick = { choicesCount = ch },
                                            label = { Text("A - $endLetter") }
                                        )
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.columnsLabel, style = MaterialTheme.typography.labelLarge)
                                Spacer(Modifier.height(UiConfig.Spacing.Xxs))
                                Row(horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)) {
                                    UiConfig.ExamBounds.ColumnPresets.forEach { cols ->
                                        FilterChip(
                                            selected = columnsCount == cols,
                                            onClick = { columnsCount = cols },
                                            label = { Text(s.localizedNumber(cols)) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "scoring_and_bulk_type") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    }
                }

                item(key = "omr_customize_fields") {
                    val activeOmrFieldCount = listOf(
                        omrFieldCfg.showSchoolName,
                        omrFieldCfg.showTitle,
                        omrFieldCfg.showCode,
                        omrFieldCfg.showSubject,
                        omrFieldCfg.showCurriculum,
                        omrFieldCfg.showExamTime,
                        omrFieldCfg.showQuestionSummary,
                        omrFieldCfg.showStudentName,
                        omrFieldCfg.showStudentId,
                        omrFieldCfg.showScoreBox,
                        omrFieldCfg.showColumnHeaders,
                        omrFieldCfg.showQuestionNumbers,
                        omrFieldCfg.showBubbleLetters
                    ).count { it }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(UiConfig.Borders.Thin, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(UiConfig.Shapes.CardMedium),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(UiConfig.Spacing.Md),
                            verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clickable { omrCustomizeExpanded = !omrCustomizeExpanded }
                                    .testTag("editor_omr_customize_header"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.DashboardCustomize,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = s.omrCustomizeFieldsTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${s.localizedNumber(activeOmrFieldCount)} / ${s.localizedNumber(13)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = if (omrCustomizeExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = s.omrCustomizeFieldsTitle
                                )
                            }

                            if (omrCustomizeExpanded) {
                                if (defaultLayout != null || savedTemplates.isNotEmpty()) {
                                    Text(
                                        text = s.layoutTemplatesTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (defaultLayout != null) {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    examPageCount = defaultLayout.examPageCount
                                                    examColumnCount = defaultLayout.examColumnCount
                                                    omrWidthCm = defaultLayout.omrWidthCm
                                                    omrPlacement = defaultLayout.omrPlacementEnum()
                                                    labelPlacements = QuizTemplate.sanitizeLabelPlacements(defaultLayout.labelPlacements)
                                                    omrFieldCfg = defaultLayout.omrFieldConfig
                                                },
                                                label = { Text(s.defaultLayoutActiveBadge, style = MaterialTheme.typography.labelSmall) },
                                                modifier = Modifier.testTag("editor_apply_default_layout_chip")
                                            )
                                        }
                                        savedTemplates.forEach { tpl ->
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    examPageCount = tpl.examPageCount
                                                    examColumnCount = tpl.examColumnCount
                                                    omrWidthCm = tpl.omrWidthCm
                                                    omrPlacement = tpl.omrPlacementEnum()
                                                    labelPlacements = QuizTemplate.sanitizeLabelPlacements(tpl.labelPlacements)
                                                    omrFieldCfg = tpl.omrFieldConfig
                                                },
                                                label = { Text(tpl.name, style = MaterialTheme.typography.labelSmall) },
                                                modifier = Modifier.testTag("editor_apply_template_${tpl.id}")
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = s.omrCustomizeFieldsSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            omrFieldCfg = OmrFieldConfig(
                                                customTitleLabel = omrFieldCfg.customTitleLabel,
                                                customNameLabel = omrFieldCfg.customNameLabel,
                                                customIdLabel = omrFieldCfg.customIdLabel,
                                                customScoreLabel = omrFieldCfg.customScoreLabel
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("editor_omr_preset_all")
                                    ) {
                                        Text(s.omrPresetShowAll, style = MaterialTheme.typography.labelSmall)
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
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.testTag("editor_omr_preset_minimal")
                                    ) {
                                        Text(s.omrPresetMinimal, style = MaterialTheme.typography.labelSmall)
                                    }
                                }

                                val omrToggles = listOf(
                                    Triple("editor_omr_toggle_school", s.omrFieldSchoolName, omrFieldCfg.showSchoolName to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showSchoolName = v) }),
                                    Triple("editor_omr_toggle_title", s.omrFieldExamTitle, omrFieldCfg.showTitle to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showTitle = v) }),
                                    Triple("editor_omr_toggle_code", s.omrFieldTemplateCode, omrFieldCfg.showCode to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showCode = v) }),
                                    Triple("editor_omr_toggle_subject", s.omrFieldSubject, omrFieldCfg.showSubject to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showSubject = v) }),
                                    Triple("editor_omr_toggle_curriculum", s.omrFieldCurriculum, omrFieldCfg.showCurriculum to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showCurriculum = v) }),
                                    Triple("editor_omr_toggle_time", s.omrFieldExamTime, omrFieldCfg.showExamTime to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showExamTime = v) }),
                                    Triple("editor_omr_toggle_summary", s.omrFieldQuestionSummary, omrFieldCfg.showQuestionSummary to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showQuestionSummary = v) }),
                                    Triple("editor_omr_toggle_name", s.omrFieldStudentName, omrFieldCfg.showStudentName to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showStudentName = v) }),
                                    Triple("editor_omr_toggle_id", s.omrFieldStudentId, omrFieldCfg.showStudentId to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showStudentId = v) }),
                                    Triple("editor_omr_toggle_score", s.omrFieldScoreBox, omrFieldCfg.showScoreBox to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showScoreBox = v) }),
                                    Triple("editor_omr_toggle_headers", s.omrFieldColHeaders, omrFieldCfg.showColumnHeaders to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showColumnHeaders = v) }),
                                    Triple("editor_omr_toggle_qnums", s.omrFieldQuestionNums, omrFieldCfg.showQuestionNumbers to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showQuestionNumbers = v) }),
                                    Triple("editor_omr_toggle_letters", s.omrFieldBubbleLetters, omrFieldCfg.showBubbleLetters to { v: Boolean -> omrFieldCfg = omrFieldCfg.copy(showBubbleLetters = v) })
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    omrToggles.forEach { (tag, label, statePair) ->
                                        val (enabled, updater) = statePair
                                        FilterChip(
                                            selected = enabled,
                                            onClick = { updater(!enabled) },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                            modifier = Modifier.testTag(tag)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "excel_ai_and_mode_switch") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(s.answerKeyHeading, style = MaterialTheme.typography.titleMedium)
                        Text(
                            s.answerKeyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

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
                                        onClick = { draftImportLauncher.launch(UiConfig.SpreadsheetMimeTypes) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("editor_import_excel_btn"),
                                        shape = RoundedCornerShape(UiConfig.Shapes.ButtonCompact),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(UiConfig.Spacing.Xxs))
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
                }

                if (stepperMode) {
                    item(key = "stepper_editor") {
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

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(questionIndices, key = { it }) { qIdx ->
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
                                    item(key = "add_q_chip") {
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
                                            if (activeMenuExpanded) {
                                                DropdownMenu(
                                                    expanded = true,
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
                        }
                    }
                } else {
                    items(
                        count = questionCount,
                        key = { "quick_q_${it + 1}" },
                        contentType = { "quick_question_row" }
                    ) { idx ->
                        val q = idx + 1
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

                        QuickQuestionRow(
                            q = q,
                            baseType = baseType,
                            customDef = customDef,
                            qOptions = qOptions,
                            allowMult = allowMult,
                            selectedAnswers = answerKey[keyStr].orEmpty(),
                            textAnswer = textAnswerKeys[keyStr].orEmpty(),
                            customTypes = customTypes,
                            onApplyRawType = { raw, custom ->
                                applyRawTypeToQuestion(q, raw, custom)
                            },
                            onUpdateAnswers = { nextList ->
                                answerKey = answerKey.toMutableMap().apply {
                                    put(keyStr, nextList)
                                }
                            },
                            onUpdateTextAnswer = { txt ->
                                if (txt.length <= 180) {
                                    textAnswerKeys = textAnswerKeys.toMutableMap().apply {
                                        if (txt.isBlank()) remove(keyStr) else put(keyStr, txt)
                                    }
                                }
                            },
                            onOpenSettings = onOpenSettings
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Surface(color = MaterialTheme.colorScheme.surface) {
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
                    .height(UiConfig.Spacing.ButtonHeight)
                    .testTag("save_quiz_button"),
                shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary),
                contentPadding = PaddingValues(horizontal = UiConfig.Spacing.Sm)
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
                    .height(UiConfig.Spacing.ButtonHeight)
                    .testTag("save_and_generate_exam_button"),
                shape = RoundedCornerShape(UiConfig.Shapes.ButtonPrimary),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(UiConfig.Spacing.Xs))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickQuestionRow(
    q: Int,
    baseType: QuestionType,
    customDef: CustomQuestionType?,
    qOptions: List<String>,
    allowMult: Boolean,
    selectedAnswers: List<String>,
    textAnswer: String,
    customTypes: List<CustomQuestionType>,
    onApplyRawType: (String, CustomQuestionType?) -> Unit,
    onUpdateAnswers: (List<String>) -> Unit,
    onUpdateTextAnswer: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val s = LocalAppStrings.current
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
                    if (menuExpanded) {
                        DropdownMenu(
                            expanded = true,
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
                                        onApplyRawType(qt.name, null)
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
                                            onApplyRawType("$CUSTOM_QUESTION_TYPE_PREFIX${ct.id}", ct)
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
            }

            when {
                customDef == null && baseType == QuestionType.YES_NO -> {
                    val selectedVal = selectedAnswers.firstOrNull { it == "Y" || it == "N" } ?: "Y"
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BubbleToggleChip(
                            letter = "Y",
                            displayLabel = s.yesLabel,
                            isWidePill = true,
                            selected = selectedVal == "Y",
                            onClick = { onUpdateAnswers(listOf("Y")) }
                        )
                        BubbleToggleChip(
                            letter = "N",
                            displayLabel = s.noLabel,
                            isWidePill = true,
                            selected = selectedVal == "N",
                            onClick = { onUpdateAnswers(listOf("N")) }
                        )
                    }
                }
                customDef == null && baseType == QuestionType.TEXT_ANSWER -> {
                    Spacer(Modifier.width(1.dp))
                }
                !allowMult -> {
                    val selectedSingle = selectedAnswers.firstOrNull { it in qOptions } ?: qOptions.first()
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        qOptions.forEach { letter ->
                            BubbleToggleChip(
                                letter = letter,
                                selected = letter == selectedSingle,
                                onClick = { onUpdateAnswers(listOf(letter)) }
                            )
                        }
                    }
                }
                else -> {
                    val selectedSet = selectedAnswers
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
                                    onUpdateAnswers(next.sorted())
                                }
                            )
                        }
                    }
                }
            }
        }

        if (customDef == null && baseType == QuestionType.TEXT_ANSWER) {
            OutlinedTextField(
                value = textAnswer,
                onValueChange = onUpdateTextAnswer,
                placeholder = { Text(s.expectedTextKeyPlaceholder) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("text_key_input_$q")
            )
        }
    }
}
