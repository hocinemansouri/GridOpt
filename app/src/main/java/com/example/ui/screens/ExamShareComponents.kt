package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Size
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.model.QuizTemplate
import com.example.i18n.AppStrings
import com.example.i18n.LocalAppStrings
import com.example.omr.ExamVersions
import com.example.share.ExamCodeScanning
import com.example.share.ExamImportChoice
import com.example.share.ExamQrCodes
import com.example.share.ExamQrPayload
import com.example.share.RejectedCodeFilter
import com.example.ui.PendingExamImport
import com.example.ui.components.SyncDialogWindowLayoutDirection
import com.example.ui.config.UiConfig
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.OptiGradeTheme
import com.google.zxing.WriterException
import com.google.zxing.common.BitMatrix
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------------------------
// Sending (sender's phone)
// ---------------------------------------------------------------------------------------------

/**
 * Which versions to send, then "Send as a file" or "Show QR code". [versions] comes from
 * ExamSharePlanner.versionsFor, in letter order; all start ticked.
 */
@Composable
fun ShareExamSheet(
    versions: List<QuizTemplate>,
    onSendFile: (List<QuizTemplate>) -> Unit,
    onShowQr: (List<QuizTemplate>) -> Unit,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    val versionIds = versions.map { it.id }
    var tickedIds by rememberSaveable(versionIds) { mutableStateOf(versionIds) }
    // Filter [versions], not the saved ids, so the ticked exams stay in letter order.
    val ticked = versions.filter { it.id in tickedIds }
    val tickedLetters = ticked.mapNotNull { ExamVersions.versionLetter(it) }
    val unkeyedNotes = ticked.mapNotNull { unkeyedNote(s, it, withVersion = versions.size > 1) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.CompactWidthFraction)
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.shareExamTitle, style = MaterialTheme.typography.titleLarge)
                        versions.firstOrNull()?.let { first ->
                            Text(
                                text = first.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }

                if (versions.size > 1) {
                    Text(
                        text = s.shareVersionsLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Column {
                        versions.forEach { exam ->
                            val checked = exam.id in tickedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = checked,
                                        role = Role.Checkbox,
                                        onValueChange = { tick ->
                                            tickedIds = if (tick) tickedIds + exam.id else tickedIds - exam.id
                                        }
                                    )
                                    .padding(vertical = UiConfig.Spacing.Xxs)
                                    .testTag("share_version_row_${exam.templateCode}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Spacer(Modifier.width(UiConfig.Spacing.Sm))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = exam.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = exam.templateCode,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (tickedLetters.isNotEmpty()) {
                        Text(
                            text = s.formatText(s.includesVersionsFormat, tickedLetters.joinToString(s.listSeparator)),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                unkeyedNotes.forEach { note ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(
                            text = note,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Button(
                    onClick = { onSendFile(ticked) },
                    enabled = ticked.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(UiConfig.Spacing.ButtonHeight)
                        .testTag("share_exam_send_file_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.sendAsFileBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { onShowQr(ticked) },
                    enabled = ticked.isNotEmpty(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(UiConfig.Spacing.ButtonHeight)
                        .testTag("share_exam_show_qr_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.showQrCodeBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = AmberWarn,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(UiConfig.Spacing.Xs))
                    Text(
                        text = s.shareAnswersWarning,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Full-screen QR codes, one per exam, with previous/next between versions. White page and full
 * screen brightness while shown; the brightness is put back when it closes.
 */
@Composable
fun ExamQrDialog(
    exams: List<QuizTemplate>,
    onDismiss: () -> Unit
) {
    if (exams.isEmpty()) return
    val s = LocalAppStrings.current

    // Read before Dialog: inside it, LocalContext is the dialog's own context.
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val window = activity?.window
        val previousBrightness = window?.attributes?.screenBrightness
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
            window.attributes = lp
        }
        onDispose {
            if (window != null && previousBrightness != null) {
                val lp = window.attributes
                lp.screenBrightness = previousBrightness
                window.attributes = lp
            }
        }
    }

    val examIds = exams.map { it.id }
    var index by rememberSaveable(examIds) { mutableIntStateOf(0) }
    val page = index.coerceIn(0, exams.lastIndex)
    val exam = exams[page]
    val letter = ExamVersions.versionLetter(exam)
    val versionLine = when {
        letter == null -> null
        exams.size > 1 -> s.formatText(s.versionOfFormat, letter, page + 1, exams.size)
        else -> s.formatText(s.versionLabelFormat, letter)
    }
    val payload = remember(exam) { ExamQrPayload.encode(exam) }
    val matrix = remember(payload) {
        payload?.let {
            try {
                ExamQrCodes.encode(it)
            } catch (_: WriterException) {
                null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        // Always the light theme: the code sits on a white page whatever the app theme is.
        OptiGradeTheme(darkTheme = false) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color.White,
                contentColor = Color.Black
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = exam.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (versionLine != null) {
                                Text(
                                    text = versionLine,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("exam_qr_close_btn")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = s.close)
                        }
                    }

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        if (matrix != null) {
                            // Whole pixels per module, so every module is the same square.
                            val sidePx = if (constraints.hasBoundedHeight) {
                                minOf(constraints.maxWidth, constraints.maxHeight)
                            } else {
                                constraints.maxWidth
                            }
                            val modulePx = (sidePx / matrix.width).coerceAtLeast(1)
                            val image = remember(matrix, modulePx) { matrix.toImageBitmap(modulePx) }
                            val sideDp = with(LocalDensity.current) { image.width.toDp() }
                            Image(
                                bitmap = image,
                                contentDescription = s.qrCodeImageDesc,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier
                                    .size(sideDp)
                                    .testTag("exam_qr_image")
                            )
                        } else {
                            Text(
                                text = s.qrTooBigMessage,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    }

                    if (exams.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Md)
                        ) {
                            OutlinedButton(
                                onClick = { index = page - 1 },
                                enabled = page > 0,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("exam_qr_prev_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(s.prevQuestion, maxLines = 1)
                            }
                            Button(
                                onClick = { index = page + 1 },
                                enabled = page < exams.lastIndex,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("exam_qr_next_btn")
                            ) {
                                Text(s.nextQuestion, maxLines = 1)
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Receiving (colleague's phone)
// ---------------------------------------------------------------------------------------------

/**
 * What a received file or code holds, before anything is saved. When none of it is on the phone:
 * Import / Cancel. Otherwise Replace my copy / Keep both / Cancel, with the warning that sheets
 * already graded keep their old scores.
 */
@Composable
fun ExamImportDialog(
    pending: PendingExamImport,
    onConfirm: (ExamImportChoice) -> Unit,
    onCancel: () -> Unit
) {
    val s = LocalAppStrings.current
    val exams = pending.exams
    val titles = exams.map { it.title }.distinct()
    val subjects = exams.map { it.subject.trim() }.filter { it.isNotEmpty() }.distinct()
    val questionCounts = exams.map { it.questionCount }.distinct()
    val letters = exams.mapNotNull { ExamVersions.versionLetter(it) }
    val versionsLine = when {
        letters.isEmpty() -> null
        exams.size == 1 -> s.formatText(s.versionLabelFormat, letters.first())
        else -> s.formatText(s.includesVersionsFormat, letters.joinToString(s.listSeparator))
    }
    // "Answer key included" would be untrue with answers missing, so those questions are named instead.
    val unkeyedNotes = exams.mapNotNull { unkeyedNote(s, it, withVersion = exams.size > 1) }

    Dialog(
        onDismissRequest = onCancel,
        // A stray tap must not throw away a received exam; Back and Cancel still cancel.
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.CompactWidthFraction)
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
                Text(s.importExamTitle, style = MaterialTheme.typography.titleLarge)

                Column(verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xxs)) {
                    titles.forEach { title ->
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (subjects.isNotEmpty()) {
                        Text(
                            text = "${s.subjectLabel}: ${subjects.joinToString(s.listSeparator)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${s.questionsLabel}: ${questionCounts.joinToString(s.listSeparator) { s.localizedNumber(it) }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (versionsLine != null) {
                        Text(
                            text = versionsLine,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (unkeyedNotes.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            tint = EmeraldGrade,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(s.answerKeyIncluded, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    unkeyedNotes.forEach { note ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = AmberWarn,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(UiConfig.Spacing.Xs))
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (pending.alreadyHere.isNotEmpty()) {
                    Text(
                        text = if (exams.size == 1) {
                            s.examAlreadyHereMessage
                        } else {
                            s.versionsAlreadyHereMessage(pending.alreadyHere.size, exams.size)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AmberWarn,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(UiConfig.Spacing.Xs))
                        Text(
                            text = s.gradedSheetsKeepScoresWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = { onConfirm(ExamImportChoice.REPLACE) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(UiConfig.Spacing.ButtonHeight)
                            .testTag("exam_import_replace_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(s.replaceMyCopyBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onConfirm(ExamImportChoice.KEEP_BOTH) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(UiConfig.Spacing.ButtonHeight)
                            .testTag("exam_import_keep_both_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(s.keepBothBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    // With nothing on the phone Keep both is the same as Replace, and it can't
                    // overwrite an exam that arrived after this dialog opened.
                    Button(
                        onClick = { onConfirm(ExamImportChoice.KEEP_BOTH) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(UiConfig.Spacing.ButtonHeight)
                            .testTag("exam_import_confirm_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(s.importBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exam_import_cancel_btn")
                ) {
                    Text(s.cancel)
                }
            }
        }
    }
}

private const val NOT_EXAM_CODE_SHOW_MILLIS = 2_000L

// Shorter than the message, so a non-code kept in view holds the message up without a flicker.
private const val NOT_EXAM_CODE_REPEAT_MILLIS = 1_500L

/**
 * Full-screen camera that reads exam codes. Each decoded text goes to [onCode] on the main thread:
 * true closes the scanner (the caller took the code, or shows its error); false shows
 * "This isn't an OptiGrade exam code" for 2 s and keeps looking.
 */
@Composable
fun ExamCodeScannerDialog(
    onCode: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    val s = LocalAppStrings.current
    // Read before Dialog: inside it, these come from the dialog's own window.
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }
    // The teacher just asked to scan, so ask for the camera at once, once per opening (not again
    // on rotation, while the first request may still be up); the button asks again.
    var askedForCamera by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !askedForCamera) {
            askedForCamera = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Set once a code is taken or the scanner closes. Frames and results after that are dropped.
    val closed = remember { AtomicBoolean(false) }
    val rejectedCodes = remember { RejectedCodeFilter(NOT_EXAM_CODE_REPEAT_MILLIS) }
    var notExamCodeCount by remember { mutableIntStateOf(0) }
    var showNotExamCode by remember { mutableStateOf(false) }
    LaunchedEffect(notExamCodeCount) {
        if (notExamCodeCount == 0) return@LaunchedEffect
        showNotExamCode = true
        delay(NOT_EXAM_CODE_SHOW_MILLIS)
        showNotExamCode = false
    }
    DisposableEffect(Unit) {
        onDispose { closed.set(true) }
    }

    val close = {
        closed.set(true)
        onDismiss()
    }
    // Called on the main thread with each decoded text.
    val handleText: (String) -> Unit = { text ->
        val now = SystemClock.elapsedRealtime()
        if (!closed.get() && rejectedCodes.shouldHandle(text, now)) {
            if (onCode(text)) {
                closed.set(true)
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onDismiss()
            } else {
                rejectedCodes.rejected(text, now)
                notExamCodeCount++
            }
        }
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black,
            contentColor = Color.White
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (hasCameraPermission) {
                    ExamCodeCameraPreview(
                        lifecycleOwner = lifecycleOwner,
                        closed = closed,
                        onText = handleText,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(24.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = if (showNotExamCode) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            Color.Black.copy(alpha = 0.6f)
                        },
                        contentColor = if (showNotExamCode) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            Color.White
                        }
                    ) {
                        Text(
                            text = if (showNotExamCode) s.notAnExamCodeMessage else s.scanExamCodeHint,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .testTag("exam_scanner_message")
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = s.cameraPermissionTitle,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = s.scanExamCodeCameraRationale,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            modifier = Modifier.testTag("exam_scanner_grant_camera_btn")
                        ) {
                            Text(s.enableCamera)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = s.scanExamCodeBtn,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = close,
                        modifier = Modifier.testTag("exam_scanner_close_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = s.close)
                    }
                }
            }
        }
    }
}

/**
 * The back camera with a QR analyzer. Decoding runs on its own thread; each text found is posted
 * to the main thread for [onText] unless [closed] is set by then.
 */
@Composable
private fun ExamCodeCameraPreview(
    lifecycleOwner: LifecycleOwner,
    closed: AtomicBoolean,
    onText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnText by rememberUpdatedState(onText)
    val executor = remember { Executors.newSingleThreadExecutor() }
    var providerRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var analysisRef by remember { mutableStateOf<ImageAnalysis?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            closed.set(true)
            analysisRef?.clearAnalyzer()
            runCatching { providerRef?.unbindAll() }
            executor.shutdownNow()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val mainExecutor = ContextCompat.getMainExecutor(ctx)

            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                if (closed.get()) return@addListener
                val provider = runCatching { cameraProviderFuture.get() }.getOrNull() ?: return@addListener
                providerRef = provider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                // A large exam code is 97 modules wide; low camera resolutions can't separate them.
                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 960),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysisRef = analysis

                analysis.setAnalyzer(executor) { imageProxy: ImageProxy ->
                    try {
                        if (!closed.get()) {
                            val text = readExamCodeText(imageProxy)
                            if (text != null) {
                                mainExecutor.execute {
                                    if (!closed.get()) currentOnText(text)
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // A bad frame (ExamQrCodes.decode can throw on odd input) must never take
                        // the camera thread down; the next frame tries again.
                    } finally {
                        imageProxy.close()
                    }
                }

                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis
                    )
                }
            }, mainExecutor)

            previewView
        },
        modifier = modifier
    )
}

/** The text of a QR code in the frame's grey (Y) plane, or null. Runs on the camera thread. */
private fun readExamCodeText(imageProxy: ImageProxy): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val width = imageProxy.width
    val height = imageProxy.height
    // Exactly width*height bytes: decode misreads or throws on a padded camera row.
    val luminance = ExamCodeScanning.packLuminance(
        plane.buffer,
        width,
        height,
        plane.rowStride,
        plane.pixelStride
    ) ?: return null
    return ExamQrCodes.decode(luminance, width, height)
}

/**
 * "Questions 2, 4 have no answer yet" for one exam, or null when every question has an answer.
 * Shuffled versions number their questions differently, so each version gets its own line.
 */
private fun unkeyedNote(s: AppStrings, exam: QuizTemplate, withVersion: Boolean): String? {
    val missing = exam.unkeyedQuestions()
    if (missing.isEmpty()) return null
    val format = if (missing.size == 1) s.unkeyedQuestionFormat else s.unkeyedQuestionsFormat
    val note = s.formatText(format, questionList(missing, s.listSeparator))
    val letter = ExamVersions.versionLetter(exam)
    return if (withVersion && letter != null) "${s.formatText(s.versionLabelFormat, letter)} • $note" else note
}

/** Ascending question numbers as text; runs of three or more become ranges: 1, 2, 3, 5 -> "1–3, 5". */
private fun questionList(questions: List<Int>, separator: String): String {
    val parts = mutableListOf<String>()
    var i = 0
    while (i < questions.size) {
        var j = i
        while (j + 1 < questions.size && questions[j + 1] == questions[j] + 1) j++
        if (j - i >= 2) {
            parts += "${questions[i]}–${questions[j]}"
        } else {
            for (k in i..j) parts += questions[k].toString()
        }
        i = j + 1
    }
    return parts.joinToString(separator)
}

private const val QR_DARK = 0xFF000000.toInt()
private const val QR_LIGHT = 0xFFFFFFFF.toInt()

/** ARGB pixels with one [modulePx] x [modulePx] square per module: black on white, never blurred. */
internal fun qrPixels(matrix: BitMatrix, modulePx: Int): IntArray {
    val scale = modulePx.coerceAtLeast(1)
    val w = matrix.width * scale
    val h = matrix.height * scale
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        val row = y / scale
        val offset = y * w
        for (x in 0 until w) {
            pixels[offset + x] = if (matrix.get(x / scale, row)) QR_DARK else QR_LIGHT
        }
    }
    return pixels
}

internal fun BitMatrix.toImageBitmap(modulePx: Int): ImageBitmap {
    val scale = modulePx.coerceAtLeast(1)
    return Bitmap.createBitmap(qrPixels(this, scale), width * scale, height * scale, Bitmap.Config.ARGB_8888)
        .asImageBitmap()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
