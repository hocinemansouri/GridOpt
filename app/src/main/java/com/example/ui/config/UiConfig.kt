package com.example.ui.config

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.unit.dp
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLabelId
import com.example.data.model.ExamLabelZone
import com.example.data.model.ExamQuestionContent
import com.example.data.model.OmrFieldConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single centralized UI configuration for layout geometry, shapes, spacing, input bounds,
 * presets, score thresholds, MIME types, and Bundle-safe Compose state savers.
 */
@Immutable
object UiConfig {

    @Immutable
    object Layout {
        val CompactRailBreakpoint = 720.dp
        val MaxContentWidth = 760.dp
        val MinTouchTarget = 48.dp
        const val NavTransitionDurationMs = 120
        val TopAppBarBadgeCorner = 8.dp
        val ScreenHorizontalPadding = 16.dp
        val ScreenVerticalPadding = 12.dp
        val FabBottomPadding = 96.dp
        val FabEdgePadding = 20.dp
    }

    @Immutable
    object Dialog {
        const val StandardWidthFraction = 0.94f
        const val WideWidthFraction = 0.95f
        const val ViewerWidthFraction = 0.96f
        const val CompactWidthFraction = 0.92f
        val CornerRadius = 24.dp
        val Padding = 18.dp
        val HeaderHorizontalPadding = 20.dp
        val HeaderVerticalPadding = 14.dp
        val StandardMaxHeight = 760.dp
        val MediumMaxHeight = 700.dp
        val ViewerMaxHeight = 780.dp
        val RosterMaxHeight = 720.dp
        val PhotoViewerHeight = 520.dp
        val DocPreviewMinHeight = 260.dp
        val DocPreviewMaxHeight = 420.dp
        val OmrLivePreviewHeight = 260.dp
        val ThumbnailHeight = 170.dp
    }

    @Immutable
    object Shapes {
        val CardLarge = 20.dp
        val CardMedium = 18.dp
        val CardSmall = 16.dp
        val SubCard = 14.dp
        val ButtonPrimary = 14.dp
        val ButtonSecondary = 12.dp
        val ButtonCompact = 10.dp
        val Chip = 10.dp
        val Badge = 8.dp
        val Pill = 999.dp
    }

    @Immutable
    object Spacing {
        val Xxs = 4.dp
        val Xs = 6.dp
        val Sm = 8.dp
        val Md = 12.dp
        val Lg = 16.dp
        val Xl = 20.dp
        val SectionGap = 14.dp
        val ListGap = 12.dp
        val EmptyCardPadding = 28.dp
        val ButtonHeight = 48.dp
        val PrimaryCtaHeight = 50.dp
        val SmallPillBubble = 28.dp
        val MediumPillBubble = 34.dp
        val ChoiceChipSize = 38.dp
    }

    @Immutable
    object Borders {
        val Thin = 1.dp
        val BlueprintHighlight = 1.5.dp
        val Selected = 2.dp
    }

    @Immutable
    object Inputs {
        const val MaxTitleLength = 100
        const val MaxShortNameLength = 80
        const val MaxCurriculumLength = 120
        const val MaxExamTimeLength = 40
        const val MaxNotesLength = 120
        const val MaxCodeLength = 24
        const val MaxTextAnswerLength = 180
        const val MaxPromptLength = 600
        const val MaxOptionTextLength = 200
        const val MaxPortDigits = 5
        const val MaxPinDigits = 8
        const val MaxCustomTypeNameLength = 40
        const val MaxCustomOptionsFieldLength = 60
        const val MaxCustomOmrLabelLength = 28
    }

    @Immutable
    object ExamBounds {
        const val MinQuestions = 1
        const val MaxQuestions = 60
        const val DefaultQuestionCount = 10
        val QuestionPresets = listOf(5, 10, 15, 20, 30, 40, 60)

        const val MinChoices = 3
        const val MaxChoices = 5
        val ChoicePresets = listOf(3, 4, 5)

        const val MinColumns = 1
        const val MaxColumns = 3
        val ColumnPresets = listOf(1, 2, 3)

        const val MinPages = 0
        const val MaxPages = 12
        val PagePresets = listOf(1, 2, 3, 4, 5, 6)

        const val MinOmrWidthCm = 8.0f
        const val DefaultOmrWidthCm = 8.5f
        const val MaxOmrWidthCm = 9.5f
        val OmrWidthPresetsCm = listOf(8.0f, 8.5f, 9.0f, 9.5f)

        const val MinPoints = 0.25
        const val MaxPoints = 100.0
        const val DefaultPoints = 1.0

        const val MinVersions = 2
        const val MaxVersions = 26
        const val DefaultVersionCount = 3
        val VersionPresets = listOf(2, 3, 4, 6, 8)

        val CustomOptionCounts = listOf(2, 3, 4, 5, 6)
        const val MinCustomOptions = 2
        const val MaxCustomOptions = 6
    }

    @Immutable
    object Host {
        const val DefaultPort = 8080
        const val MinPort = 1024
        const val MaxPort = 65535
        val PortPresets = listOf(8080, 8888, 9000)
        const val MinPinLength = 4
    }

    @Immutable
    object ScoreThresholds {
        const val Excellent = 80.0
        const val Pass = 60.0
        const val Borderline = 40.0
        const val HardQuestion = 65.0
        const val AnalyticsGood = 75.0
        const val AnalyticsMid = 45.0
        const val ConfidenceGoodPct = 80
    }

    @Immutable
    object Scanner {
        const val SingleReviewCooldownMs = 1400L
        const val BatchCaptureCooldownMs = 1500L
        const val BatchFlashBannerDurationMs = 1300L
        const val BatchMaxMultiSelectPhotos = 30
        const val MaxBatchQueueSize = 100
        const val BatchBitmapMaxDimPx = 1280
        const val BatchStabilityFramesRequired = 3
        const val BatchSwapAbsentFramesRequired = 2
        const val BatchSameSheetShiftThreshold = 0.16f
        val BatchThumbSize = 52.dp
        val QueueTrayMaxHeight = 220.dp
    }

    @Immutable
    object History {
        const val MaxHistoryQueryLimit = 300
        val EventBadgeCorner = 8.dp
        val KpiCardCorner = 16.dp
    }

    val SpreadsheetMimeTypes = arrayOf(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-excel",
        "text/csv",
        "text/comma-separated-values",
        "application/csv",
        "text/plain",
        "*/*"
    )
}

/**
 * Bundle-safe Compose [Saver] helpers so complex editor maps, configurations, and filters
 * survive configuration changes and process death cleanly.
 */
object UiStateSavers {

    val StringSetSaver: Saver<Set<String>, List<String>> = Saver(
        save = { it.toList() },
        restore = { it.toSet() }
    )

    val StringMapSaver: Saver<Map<String, String>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k, v) }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<String, String>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out[k] = obj.optString(k, "")
                }
            }
            out
        }
    )

    val AnswerKeyMapSaver: Saver<Map<String, List<String>>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, list) -> obj.put(k, JSONArray(list)) }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<String, List<String>>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val arr = obj.optJSONArray(k)
                    if (arr != null) {
                        out[k] = (0 until arr.length()).mapNotNull { idx ->
                            arr.optString(idx).takeIf { it.isNotEmpty() }
                        }
                    }
                }
            }
            out
        }
    )

    val IntToStringListMapSaver: Saver<Map<Int, List<String>>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, list) -> obj.put(k.toString(), JSONArray(list)) }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<Int, List<String>>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val intKey = k.toIntOrNull() ?: continue
                    val arr = obj.optJSONArray(k)
                    out[intKey] = if (arr != null) {
                        (0 until arr.length()).mapNotNull { idx ->
                            arr.optString(idx).takeIf { it.isNotEmpty() }
                        }
                    } else emptyList()
                }
            }
            out
        }
    )

    val IntToStringMapSaver: Saver<Map<Int, String>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k.toString(), v) }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<Int, String>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val intKey = k.toIntOrNull() ?: continue
                    out[intKey] = obj.optString(k, "")
                }
            }
            out
        }
    )

    val CustomTypeDefsMapSaver: Saver<Map<String, CustomQuestionType>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, ct) ->
                obj.put(
                    k,
                    JSONObject().apply {
                        put("id", ct.id)
                        put("name", ct.name)
                        put("optionLabels", JSONArray(ct.optionLabels))
                        put("allowMultiple", ct.allowMultiple)
                        put("createdAtMillis", ct.createdAtMillis)
                    }
                )
            }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<String, CustomQuestionType>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val item = obj.optJSONObject(k) ?: continue
                    val arr = item.optJSONArray("optionLabels")
                    val opts = if (arr != null) {
                        (0 until arr.length()).mapNotNull { idx ->
                            arr.optString(idx).takeIf { it.isNotBlank() }
                        }
                    } else emptyList()
                    out[k] = CustomQuestionType(
                        id = item.optString("id", k),
                        name = item.optString("name", ""),
                        optionLabels = opts,
                        allowMultiple = item.optBoolean("allowMultiple", true),
                        createdAtMillis = item.optLong("createdAtMillis", 0L)
                    )
                }
            }
            out
        }
    )

    val QuestionContentMapSaver: Saver<Map<String, ExamQuestionContent>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, qc) ->
                val optsObj = JSONObject()
                qc.optionTexts.forEach { (ok, ov) -> optsObj.put(ok, ov) }
                obj.put(
                    k,
                    JSONObject().apply {
                        put("prompt", qc.prompt)
                        put("optionTexts", optsObj)
                    }
                )
            }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<String, ExamQuestionContent>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val item = obj.optJSONObject(k) ?: continue
                    val optsObj = item.optJSONObject("optionTexts")
                    val opts = linkedMapOf<String, String>()
                    if (optsObj != null) {
                        val ok = optsObj.keys()
                        while (ok.hasNext()) {
                            val optKey = ok.next()
                            opts[optKey] = optsObj.optString(optKey, "")
                        }
                    }
                    out[k] = ExamQuestionContent(
                        prompt = item.optString("prompt", ""),
                        optionTexts = opts
                    )
                }
            }
            out
        }
    )

    val LabelPlacementMapSaver: Saver<Map<ExamLabelId, ExamLabelZone>, String> = Saver(
        save = { map ->
            val obj = JSONObject()
            map.forEach { (k, v) -> obj.put(k.name, v.name) }
            obj.toString()
        },
        restore = { raw ->
            val out = linkedMapOf<ExamLabelId, ExamLabelZone>()
            runCatching {
                val obj = JSONObject(raw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val id = ExamLabelId.entries.firstOrNull { it.name == k } ?: continue
                    val zoneName = obj.optString(k, "")
                    val zone = ExamLabelZone.entries.firstOrNull { it.name == zoneName } ?: continue
                    out[id] = zone
                }
            }
            if (out.isEmpty()) com.example.data.model.defaultExamLabelPlacements()
            else com.example.data.model.QuizTemplate.sanitizeLabelPlacements(out)
        }
    )

    val OmrFieldConfigSaver: Saver<OmrFieldConfig, String> = Saver(
        save = { cfg ->
            JSONObject().apply {
                put("showSchoolName", cfg.showSchoolName)
                put("showTitle", cfg.showTitle)
                put("showCode", cfg.showCode)
                put("showSubject", cfg.showSubject)
                put("showExamTime", cfg.showExamTime)
                put("showQuestionSummary", cfg.showQuestionSummary)
                put("showStudentName", cfg.showStudentName)
                put("showStudentId", cfg.showStudentId)
                put("showScoreBox", cfg.showScoreBox)
                put("showCurriculum", cfg.showCurriculum)
                put("showColumnHeaders", cfg.showColumnHeaders)
                put("showQuestionNumbers", cfg.showQuestionNumbers)
                put("showBubbleLetters", cfg.showBubbleLetters)
                put("customTitleLabel", cfg.customTitleLabel)
                put("customNameLabel", cfg.customNameLabel)
                put("customIdLabel", cfg.customIdLabel)
                put("customScoreLabel", cfg.customScoreLabel)
            }.toString()
        },
        restore = { raw ->
            runCatching {
                val o = JSONObject(raw)
                OmrFieldConfig(
                    showSchoolName = o.optBoolean("showSchoolName", true),
                    showTitle = o.optBoolean("showTitle", true),
                    showCode = o.optBoolean("showCode", true),
                    showSubject = o.optBoolean("showSubject", true),
                    showExamTime = o.optBoolean("showExamTime", true),
                    showQuestionSummary = o.optBoolean("showQuestionSummary", true),
                    showStudentName = o.optBoolean("showStudentName", true),
                    showStudentId = o.optBoolean("showStudentId", true),
                    showScoreBox = o.optBoolean("showScoreBox", false),
                    showCurriculum = o.optBoolean("showCurriculum", false),
                    showColumnHeaders = o.optBoolean("showColumnHeaders", true),
                    showQuestionNumbers = o.optBoolean("showQuestionNumbers", true),
                    showBubbleLetters = o.optBoolean("showBubbleLetters", true),
                    customTitleLabel = o.optString("customTitleLabel", ""),
                    customNameLabel = o.optString("customNameLabel", ""),
                    customIdLabel = o.optString("customIdLabel", ""),
                    customScoreLabel = o.optString("customScoreLabel", "")
                )
            }.getOrElse { OmrFieldConfig() }
        }
    )
}
