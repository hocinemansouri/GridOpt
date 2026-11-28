package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.data.model.QuestionType
import com.example.data.model.QuizTemplate
import com.example.i18n.LocalAppStrings
import com.example.ui.config.UiConfig
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.RoseError

@Composable
fun SyncDialogWindowLayoutDirection() {
    val layoutDir = LocalLayoutDirection.current
    val view = LocalView.current
    SideEffect {
        val targetAndroidDir = if (layoutDir == LayoutDirection.Rtl) {
            android.util.LayoutDirection.RTL
        } else {
            android.util.LayoutDirection.LTR
        }
        if (view.layoutDirection != targetAndroidDir) {
            view.layoutDirection = targetAndroidDir
        }
        var parent = view.parent
        while (parent != null) {
            if (parent is DialogWindowProvider) {
                val decor = parent.window.decorView
                if (decor.layoutDirection != targetAndroidDir) {
                    decor.layoutDirection = targetAndroidDir
                }
                break
            }
            parent = (parent as? android.view.View)?.parent
        }
    }
}

@Composable
fun MetricPillCard(
    label: String,
    value: String,
    accent: Color = MaterialTheme.colorScheme.primary,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
fun ScoreBadge(percentage: Double, modifier: Modifier = Modifier) {
    val (bg, fg) = when {
        percentage >= UiConfig.ScoreThresholds.Excellent -> EmeraldGrade.copy(alpha = 0.14f) to EmeraldGrade
        percentage >= UiConfig.ScoreThresholds.Pass -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) to MaterialTheme.colorScheme.primary
        percentage >= UiConfig.ScoreThresholds.Borderline -> AmberWarn.copy(alpha = 0.15f) to AmberWarn
        else -> RoseError.copy(alpha = 0.14f) to RoseError
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(UiConfig.Shapes.Chip)
    ) {
        Text(
            text = "${percentage.toInt()}%",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuizSelectorDropdown(
    quizzes: List<QuizTemplate>,
    selectedQuiz: QuizTemplate?,
    onSelectQuiz: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selectedQuiz?.let { "${it.title} (${it.templateCode})" } ?: s.selectQuizLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(s.selectQuizLabel) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .testTag("quiz_selector_dropdown"),
            singleLine = true
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            quizzes.forEach { quiz ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(quiz.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${quiz.questionCount} ${s.questionsShort} • ${quiz.templateCode} • ${quiz.studentCount} ${s.gradedUnit}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = {
                        onSelectQuiz(quiz.id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun BubbleToggleChip(
    letter: String,
    selected: Boolean,
    isCorrectHighlight: Boolean? = null,
    displayLabel: String = letter,
    isWidePill: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        selected && isCorrectHighlight == true -> EmeraldGrade
        selected && isCorrectHighlight == false -> RoseError
        selected -> MaterialTheme.colorScheme.primary
        isCorrectHighlight == true -> EmeraldGrade.copy(alpha = 0.16f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = when {
        selected -> Color.White
        isCorrectHighlight == true -> EmeraldGrade
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderStroke = if (isCorrectHighlight == true && !selected) {
        BorderStroke(1.5.dp, EmeraldGrade)
    } else null

    val shape = if (isWidePill) RoundedCornerShape(UiConfig.Shapes.ButtonSecondary) else CircleShape
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .then(
                if (isWidePill) Modifier.height(UiConfig.Spacing.ChoiceChipSize)
                else Modifier.size(UiConfig.Spacing.ChoiceChipSize)
            )
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = bgColor,
        border = borderStroke
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = if (isWidePill) Modifier.padding(horizontal = 12.dp) else Modifier
        ) {
            Text(
                text = displayLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun QuestionTypePill(
    type: QuestionType,
    customName: String? = null,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val customLabel = customName?.takeIf { it.isNotBlank() }
    val hasCustom = customLabel != null
    val label = when {
        customLabel != null -> customLabel
        type == QuestionType.SINGLE_CHOICE -> s.typeSingleChoice
        type == QuestionType.MULTI_CHOICE_3 -> s.typeMultiChoice3
        type == QuestionType.MULTI_CHOICE -> s.typeMultiChoice4
        type == QuestionType.YES_NO -> s.typeYesNo
        else -> s.typeTextAnswer
    }
    val bg = when {
        hasCustom -> Color(0xFF7C3AED).copy(alpha = 0.14f)
        type == QuestionType.SINGLE_CHOICE -> MaterialTheme.colorScheme.secondaryContainer
        type == QuestionType.MULTI_CHOICE_3 -> MaterialTheme.colorScheme.primaryContainer
        type == QuestionType.MULTI_CHOICE -> MaterialTheme.colorScheme.tertiaryContainer
        type == QuestionType.YES_NO -> EmeraldGrade.copy(alpha = 0.14f)
        else -> AmberWarn.copy(alpha = 0.16f)
    }
    val fg = when {
        hasCustom -> Color(0xFF6D28D9)
        type == QuestionType.SINGLE_CHOICE -> MaterialTheme.colorScheme.onSecondaryContainer
        type == QuestionType.MULTI_CHOICE_3 -> MaterialTheme.colorScheme.onPrimaryContainer
        type == QuestionType.MULTI_CHOICE -> MaterialTheme.colorScheme.onTertiaryContainer
        type == QuestionType.YES_NO -> EmeraldGrade
        else -> AmberWarn
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SheetPhotoViewerDialog(
    bitmap: Bitmap,
    title: String,
    subtitle: String? = null,
    annotatedBitmap: Bitmap? = null,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    var showOverlay by remember { mutableStateOf(annotatedBitmap != null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }

    val activeBitmap = if (showOverlay && annotatedBitmap != null) annotatedBitmap else bitmap

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.ViewerWidthFraction)
                .heightIn(max = UiConfig.Dialog.ViewerMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (annotatedBitmap != null) {
                        FilterChip(
                            selected = showOverlay,
                            onClick = { showOverlay = !showOverlay },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Layers,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(s.showGradingOverlay, maxLines = 1) },
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = s.close)
                    }
                }

                var boxSize by remember { mutableStateOf(IntSize.Zero) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(UiConfig.Dialog.PhotoViewerHeight)
                        .background(Color(0xFF0F172A))
                        .clip(RoundedCornerShape(bottomStart = UiConfig.Dialog.CornerRadius, bottomEnd = UiConfig.Dialog.CornerRadius))
                        .onSizeChanged { boxSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                if (nextScale > 1f) {
                                    val maxOffsetX = (boxSize.width * (nextScale - 1f)) * 0.5f
                                    val maxOffsetY = (boxSize.height * (nextScale - 1f)) * 0.5f
                                    offsetX = (offsetX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                                    offsetY = (offsetY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = activeBitmap.asImageBitmap(),
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(UiConfig.Spacing.EmptyCardPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (action != null) {
                Spacer(modifier = Modifier.height(16.dp))
                action()
            }
        }
    }
}

@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
fun ConfidenceBadge(confidence: Double, modifier: Modifier = Modifier) {
    val s = LocalAppStrings.current
    val pct = (confidence * 100).toInt().coerceIn(0, 100)
    val color = if (pct >= UiConfig.ScoreThresholds.ConfidenceGoodPct) EmeraldGrade else AmberWarn
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.13f),
        shape = RoundedCornerShape(UiConfig.Shapes.Badge)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "$pct% ${s.lockSuffix}",
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
    }
}
