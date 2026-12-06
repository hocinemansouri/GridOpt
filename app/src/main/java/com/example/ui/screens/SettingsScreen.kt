package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.backup.DriveBackupState
import com.example.data.model.AppThemeMode
import com.example.data.model.ArabicNumeralStyle
import com.example.data.model.CustomQuestionType
import com.example.data.model.ExamLayoutTemplate
import com.example.data.model.OmrBoxPlacement
import com.example.data.model.QuestionType
import com.example.data.model.ScoringMode
import com.example.i18n.LocalAppStrings
import com.example.server.HostSecurity
import com.example.server.HostServerState
import com.example.ui.DrivePendingAction
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.QuestionTypePill
import com.example.ui.components.SyncDialogWindowLayoutDirection
import com.example.ui.config.UiConfig
import com.example.ui.theme.EmeraldGrade
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val backupDateFormatter = ThreadLocal<Pair<Boolean, SimpleDateFormat>>()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    isArabic: Boolean,
    arabicNumeralStyle: ArabicNumeralStyle = ArabicNumeralStyle.WESTERN,
    themeMode: AppThemeMode,
    defaultScoringMode: ScoringMode,
    defaultPointsPerQuestion: Double,
    defaultSchoolName: String,
    defaultSubject: String,
    defaultCurriculum: String = "",
    defaultExamTime: String,
    examTimePresets: List<String> = emptyList(),
    customTypes: List<CustomQuestionType>,
    hostState: HostServerState = HostServerState(),
    quizCount: Int = 0,
    resultCount: Int = 0,
    onSetLanguage: (Boolean) -> Unit,
    onSetArabicNumeralStyle: (ArabicNumeralStyle) -> Unit = {},
    onSetThemeMode: (AppThemeMode) -> Unit,
    onUpdateDefaults: (ScoringMode, Double) -> Unit,
    onUpdateExamDefaults: (String, String, String, String) -> Unit,
    onAddExamTimePreset: (String) -> Unit = {},
    onRemoveExamTimePreset: (String) -> Unit = {},
    onResetExamTimePresets: () -> Unit = {},
    defaultLayout: ExamLayoutTemplate? = null,
    savedLayoutTemplates: List<ExamLayoutTemplate> = emptyList(),
    onResetDefaultLayout: () -> Unit = {},
    onSetDefaultLayoutTemplate: (ExamLayoutTemplate) -> Unit = {},
    onDeleteLayoutTemplate: (String) -> Unit = {},
    onApplyLayoutToAllExams: (ExamLayoutTemplate) -> Unit = {},
    onSaveCustomType: (CustomQuestionType, () -> Unit) -> Unit,
    onDeleteCustomType: (String) -> Unit,
    onStartHost: (Int, Boolean, String) -> Unit = { _, _, _ -> },
    onStopHost: () -> Unit = {},
    onUpdatePin: (Boolean, String) -> Unit = { _, _ -> },
    onShowMessage: (String) -> Unit = {},
    onOpenHostConsole: () -> Unit = {},
    driveBackupState: DriveBackupState = DriveBackupState(),
    onRequestDriveAction: (DrivePendingAction, (IntentSenderRequest) -> Unit) -> Unit = { _, _ -> },
    onDriveAuthActivityResult: (Int, Intent?) -> Unit = { _, _ -> },
    onDisconnectDrive: () -> Unit = {},
    onToggleDriveAutoBackup: (Boolean) -> Unit = {},
    onExportBackupFile: (Uri) -> Unit = {},
    onImportBackupFile: (Uri) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var editingCustomTypeId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteConfirmTypeId by rememberSaveable { mutableStateOf<String?>(null) }
    var showRestoreDriveConfirm by rememberSaveable { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        onDriveAuthActivityResult(result.resultCode, result.data)
    }
    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) onExportBackupFile(uri)
    }
    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    var pointsInput by rememberSaveable { mutableStateOf(defaultPointsPerQuestion.toString()) }
    LaunchedEffect(defaultPointsPerQuestion) {
        if (pointsInput.toDoubleOrNull() != defaultPointsPerQuestion && !pointsInput.endsWith('.')) {
            pointsInput = defaultPointsPerQuestion.toString()
        }
    }

    var schoolInput by rememberSaveable { mutableStateOf(defaultSchoolName) }
    LaunchedEffect(defaultSchoolName) {
        if (schoolInput != defaultSchoolName) schoolInput = defaultSchoolName
    }

    var subjectInput by rememberSaveable { mutableStateOf(defaultSubject) }
    LaunchedEffect(defaultSubject) {
        if (subjectInput != defaultSubject) subjectInput = defaultSubject
    }

    var curriculumInput by rememberSaveable { mutableStateOf(defaultCurriculum) }
    LaunchedEffect(defaultCurriculum) {
        if (curriculumInput != defaultCurriculum) curriculumInput = defaultCurriculum
    }

    var examTimeInput by rememberSaveable { mutableStateOf(defaultExamTime) }
    LaunchedEffect(defaultExamTime) {
        if (examTimeInput != defaultExamTime) examTimeInput = defaultExamTime
    }

    var portInput by rememberSaveable { mutableStateOf(hostState.port.toString()) }
    LaunchedEffect(hostState.port) {
        if (portInput != hostState.port.toString()) portInput = hostState.port.toString()
    }
    var pinEnabled by rememberSaveable { mutableStateOf(hostState.pinEnabled) }
    LaunchedEffect(hostState.pinEnabled) {
        if (pinEnabled != hostState.pinEnabled) pinEnabled = hostState.pinEnabled
    }
    var pinCode by rememberSaveable { mutableStateOf(hostState.pinCode) }
    LaunchedEffect(hostState.pinCode) {
        if (pinCode != hostState.pinCode) pinCode = hostState.pinCode
    }

    val editingCustomType = editingCustomTypeId?.let { id -> customTypes.firstOrNull { it.id == id } }
    val deleteConfirmType = deleteConfirmTypeId?.let { id -> customTypes.firstOrNull { it.id == id } }

    val primaryLan = remember(hostState.interfaces) {
        hostState.interfaces.firstOrNull { !it.isLoopback } ?: hostState.interfaces.firstOrNull()
    }
    val primaryUrl = remember(primaryLan, hostState.boundPort, hostState.isRunning, portInput) {
        val ip = primaryLan?.ipAddress ?: "127.0.0.1"
        val port = if (hostState.isRunning) hostState.boundPort else (portInput.toIntOrNull() ?: UiConfig.Host.DefaultPort)
        "http://$ip:$port"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(UiConfig.Layout.ScreenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.SectionGap)
    ) {
        item(key = "settings_header", contentType = "header") {
            Column {
                Text(s.settingsHeading, style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = s.settingsSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Language Section
        item(key = "language", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Language,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(s.languageSectionTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = !isArabic,
                            onClick = { onSetLanguage(false) },
                            label = { Text("English") },
                            modifier = Modifier.testTag("settings_lang_en")
                        )
                        FilterChip(
                            selected = isArabic,
                            onClick = { onSetLanguage(true) },
                            label = { Text("العربية") },
                            modifier = Modifier.testTag("settings_lang_ar")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = s.arabicNumeralsLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = arabicNumeralStyle == ArabicNumeralStyle.WESTERN,
                            onClick = { onSetArabicNumeralStyle(ArabicNumeralStyle.WESTERN) },
                            label = { Text(s.numeralWesternLabel) },
                            modifier = Modifier.testTag("settings_numerals_western")
                        )
                        FilterChip(
                            selected = arabicNumeralStyle == ArabicNumeralStyle.EASTERN,
                            onClick = { onSetArabicNumeralStyle(ArabicNumeralStyle.EASTERN) },
                            label = { Text(s.numeralEasternLabel) },
                            modifier = Modifier.testTag("settings_numerals_eastern")
                        )
                    }
                }
            }
        }

        // Appearance & Theme Mode (Light / Dark / System)
        item(key = "appearance", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.LightMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(s.appearanceSectionTitle, style = MaterialTheme.typography.titleMedium)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = themeMode == AppThemeMode.LIGHT,
                            onClick = { onSetThemeMode(AppThemeMode.LIGHT) },
                            label = { Text(s.themeLight) },
                            modifier = Modifier.testTag("settings_theme_light")
                        )
                        FilterChip(
                            selected = themeMode == AppThemeMode.DARK,
                            onClick = { onSetThemeMode(AppThemeMode.DARK) },
                            label = { Text(s.themeDark) },
                            modifier = Modifier.testTag("settings_theme_dark")
                        )
                        FilterChip(
                            selected = themeMode == AppThemeMode.SYSTEM,
                            onClick = { onSetThemeMode(AppThemeMode.SYSTEM) },
                            label = { Text(s.themeSystem) },
                            modifier = Modifier.testTag("settings_theme_system")
                        )
                    }
                }
            }
        }

        // Google Drive Cloud Backup & Reinstall-Safe File Archive
        item(key = "drive_backup", contentType = "settings_card") {
            val formattedBackupTime = remember(driveBackupState.lastBackupAtMillis, s.isArabic) {
                if (driveBackupState.lastBackupAtMillis <= 0L) {
                    ""
                } else {
                    val cached = backupDateFormatter.get()
                    val fmt = if (cached != null && cached.first == s.isArabic) {
                        cached.second
                    } else {
                        val locale = if (s.isArabic) Locale("ar") else Locale.getDefault()
                        SimpleDateFormat("MMM d, yyyy • HH:mm", locale).also {
                            backupDateFormatter.set(s.isArabic to it)
                        }
                    }
                    s.localizedDigits(fmt.format(Date(driveBackupState.lastBackupAtMillis)))
                }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (driveBackupState.isConnected) EmeraldGrade.copy(alpha = 0.55f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_drive_backup_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (driveBackupState.isConnected) Icons.Rounded.CloudDone else Icons.Rounded.Backup,
                                contentDescription = null,
                                tint = if (driveBackupState.isConnected) EmeraldGrade else MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(s.driveBackupSectionTitle, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = s.driveBackupSectionSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (driveBackupState.isSyncing) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(999.dp))
                            )
                            Text(
                                text = s.driveSyncingLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Surface(
                        color = if (driveBackupState.isConnected) {
                            EmeraldGrade.copy(alpha = 0.10f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (driveBackupState.isConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                        contentDescription = null,
                                        tint = if (driveBackupState.isConnected) EmeraldGrade else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (driveBackupState.isConnected) {
                                            driveBackupState.connectedEmail.ifBlank { s.driveConnectedLabel }
                                        } else {
                                            s.driveNotConnectedLabel
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (driveBackupState.isConnected) {
                                    TextButton(
                                        onClick = onDisconnectDrive,
                                        enabled = !driveBackupState.isSyncing,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("settings_drive_disconnect_btn")
                                    ) {
                                        Text(s.driveDisconnectBtn, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            Text(
                                text = if (driveBackupState.lastBackupAtMillis > 0L) {
                                    val summaryPart = if (driveBackupState.lastBackupSummary.isNotBlank()) {
                                        " (${s.localizedDigits(driveBackupState.lastBackupSummary)})"
                                    } else {
                                        ""
                                    }
                                    "${s.driveLastBackupPrefix}: $formattedBackupTime$summaryPart"
                                } else {
                                    s.driveNeverBackedUp
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (driveBackupState.statusNote.isNotBlank()) {
                                Text(
                                    text = driveBackupState.statusNote,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (!driveBackupState.isConnected) {
                        Button(
                            onClick = {
                                onRequestDriveAction(DrivePendingAction.CONNECT_ONLY) { req ->
                                    driveAuthLauncher.launch(req)
                                }
                            },
                            enabled = !driveBackupState.isSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_drive_connect_btn")
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.driveConnectBtn)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onRequestDriveAction(DrivePendingAction.BACKUP) { req ->
                                        driveAuthLauncher.launch(req)
                                    }
                                },
                                enabled = !driveBackupState.isSyncing,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_drive_backup_btn")
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.driveBackupNowBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            FilledTonalButton(
                                onClick = { showRestoreDriveConfirm = true },
                                enabled = !driveBackupState.isSyncing,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_drive_restore_btn")
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.driveRestoreNowBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(s.driveAutoBackupTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = s.driveAutoBackupSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = driveBackupState.autoBackupEnabled,
                                onCheckedChange = onToggleDriveAutoBackup,
                                enabled = !driveBackupState.isSyncing,
                                modifier = Modifier.testTag("settings_drive_auto_switch")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = s.driveFileFallbackHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { exportBackupLauncher.launch("optigrade_backup.json") },
                            enabled = !driveBackupState.isSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_export_json_btn")
                        ) {
                            Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.driveExportJsonBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                            enabled = !driveBackupState.isSyncing,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_import_json_btn")
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.driveImportJsonBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // PC & LAN Sharing (Mobile Host) Section
        item(key = "mobile_host", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (hostState.isRunning) EmeraldGrade.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Rounded.WifiTethering,
                                contentDescription = null,
                                tint = if (hostState.isRunning) EmeraldGrade else MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(s.hostHeading, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (hostState.isRunning) "${s.hostingActivePrefix} :${hostState.boundPort}"
                                    else "$quizCount ${s.navQuizzes} • $resultCount ${s.gradedUnit}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            color = if (hostState.isRunning) EmeraldGrade.copy(alpha = 0.15f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = if (hostState.isRunning) s.hostLive else s.hostOff,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (hostState.isRunning) EmeraldGrade else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.browserUrlLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = primaryUrl,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("OptiGrade URL", primaryUrl))
                                    onShowMessage("Copied $primaryUrl")
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_copy_host_url_btn")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy host URL")
                            }
                            IconButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "OptiGrade Local Computer Portal")
                                        putExtra(Intent.EXTRA_TEXT, "Open OptiGrade on your computer browser: $primaryUrl")
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Share OptiGrade Host URL"))
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("settings_share_host_url_btn")
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share host URL")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(8080, 8888, 9000).forEach { preset ->
                            FilterChip(
                                selected = portInput == preset.toString(),
                                onClick = { portInput = preset.toString() },
                                label = { Text(":$preset") }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = portInput,
                        onValueChange = { raw -> portInput = raw.filter { it.isDigit() }.take(5) },
                        label = { Text(s.customPortLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_host_port_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(s.requirePinTitle, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = s.requirePinSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = pinEnabled,
                            onCheckedChange = { enabled ->
                                pinEnabled = enabled
                                onUpdatePin(enabled, pinCode)
                            },
                            modifier = Modifier.testTag("settings_host_pin_switch")
                        )
                    }

                    if (pinEnabled) {
                        OutlinedTextField(
                            value = pinCode,
                            onValueChange = { raw ->
                                val filtered = raw.filter { it.isDigit() }.take(8)
                                pinCode = filtered
                                if (filtered.isNotBlank()) onUpdatePin(pinEnabled, filtered)
                            },
                            label = { Text(s.browserPinLabel) },
                            isError = pinCode.length < HostSecurity.MIN_PIN_LENGTH,
                            supportingText = if (pinCode.length < HostSecurity.MIN_PIN_LENGTH) {
                                { Text(s.pinTooShortHint) }
                            } else {
                                null
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_host_pin_input")
                        )
                    }

                    Button(
                        onClick = {
                            if (hostState.isRunning) {
                                onStopHost()
                            } else {
                                val parsedPort = (portInput.toIntOrNull() ?: 8080).coerceIn(1024, 65535)
                                portInput = parsedPort.toString()
                                onStartHost(parsedPort, pinEnabled, pinCode)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (hostState.isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_toggle_host_button")
                    ) {
                        Icon(
                            imageVector = if (hostState.isRunning) Icons.Rounded.StopCircle else Icons.Rounded.PowerSettingsNew,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (hostState.isRunning) s.stopHostBtn else s.startHostBtn,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenHostConsole,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_host_console_button")
                    ) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(s.openHostConsoleBtn)
                    }
                }
            }
        }

        // School, Subject & Exam Time Header Defaults
        item(key = "exam_defaults", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.School,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(s.examDefaultsTitle, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = s.examDefaultsSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = schoolInput,
                        onValueChange = { txt ->
                            if (txt.length <= UiConfig.Inputs.MaxShortNameLength) {
                                schoolInput = txt
                                onUpdateExamDefaults(txt, subjectInput, examTimeInput, curriculumInput)
                            }
                        },
                        label = { Text(s.schoolNameLabel) },
                        placeholder = { Text(s.schoolNamePlaceholder) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_school_name_input")
                    )

                    OutlinedTextField(
                        value = subjectInput,
                        onValueChange = { txt ->
                            if (txt.length <= UiConfig.Inputs.MaxShortNameLength) {
                                subjectInput = txt
                                onUpdateExamDefaults(schoolInput, txt, examTimeInput, curriculumInput)
                            }
                        },
                        label = { Text(s.defaultSubjectLabel) },
                        placeholder = { Text(s.defaultSubjectPlaceholder) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_default_subject_input")
                    )

                    OutlinedTextField(
                        value = curriculumInput,
                        onValueChange = { txt ->
                            if (txt.length <= UiConfig.Inputs.MaxCurriculumLength) {
                                curriculumInput = txt
                                onUpdateExamDefaults(schoolInput, subjectInput, examTimeInput, txt)
                            }
                        },
                        label = { Text(s.curriculumLabel) },
                        placeholder = { Text(s.curriculumPlaceholder) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_curriculum_input")
                    )

                    Text(
                        text = s.curriculumPresetsHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        s.curriculumDefaultPresets.forEachIndexed { idx, preset ->
                            FilterChip(
                                selected = curriculumInput.trim().equals(preset, ignoreCase = true),
                                onClick = {
                                    curriculumInput = preset
                                    onUpdateExamDefaults(schoolInput, subjectInput, examTimeInput, preset)
                                },
                                label = { Text(preset) },
                                modifier = Modifier.testTag("settings_curriculum_preset_$idx")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = examTimeInput,
                            onValueChange = { txt ->
                                if (txt.length <= UiConfig.Inputs.MaxExamTimeLength) {
                                    examTimeInput = txt
                                    onUpdateExamDefaults(schoolInput, subjectInput, txt, curriculumInput)
                                }
                            },
                            label = { Text(s.examTimeLabel) },
                            placeholder = { Text(s.examTimePlaceholder) },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_exam_time_input")
                        )
                        val trimmedTime = examTimeInput.trim()
                        val effectivePresets = examTimePresets.ifEmpty { emptyList() }
                        FilledTonalButton(
                            onClick = { onAddExamTimePreset(trimmedTime) },
                            enabled = trimmedTime.isNotEmpty() && !effectivePresets.contains(trimmedTime),
                            shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("settings_add_exam_time_preset_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(s.addPresetLabel, maxLines = 1)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = s.examTimePresetsHint,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onResetExamTimePresets,
                            modifier = Modifier.testTag("settings_reset_exam_time_presets_btn")
                        ) {
                            Text(s.resetPresetsLabel)
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                        verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                    ) {
                        examTimePresets.forEach { preset ->
                            FilterChip(
                                selected = examTimeInput.trim() == preset,
                                onClick = {
                                    examTimeInput = preset
                                    onUpdateExamDefaults(schoolInput, subjectInput, preset, curriculumInput)
                                },
                                label = { Text(s.localizedDigits(preset)) },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = s.removePresetDesc,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { onRemoveExamTimePreset(preset) }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        // Saved Exam Layouts & Templates
        item(key = "layout_templates", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("settings_layout_templates_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.DashboardCustomize,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(s.settingsSavedLayoutsTitle, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = s.settingsSavedLayoutsSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    fun layoutSummary(tpl: ExamLayoutTemplate): String {
                        val pgLabel = if (tpl.examPageCount == 0) s.examPagesAuto else s.localizedNumber(tpl.examPageCount)
                        val placeLabel = when (tpl.omrPlacementEnum()) {
                            OmrBoxPlacement.TOP_RIGHT -> s.omrPosTopRight
                            OmrBoxPlacement.TOP_LEFT -> s.omrPosTopLeft
                            OmrBoxPlacement.BOTTOM_RIGHT -> s.omrPosBottomRight
                            OmrBoxPlacement.BOTTOM_LEFT -> s.omrPosBottomLeft
                            OmrBoxPlacement.OFF -> s.omrPosOff
                        }
                        return "$pgLabel • ${s.localizedNumber(tpl.examColumnCount)} ${s.columnsLabel} • $placeLabel"
                    }

                    if (defaultLayout != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.BookmarkAdded,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = s.defaultLayoutActiveBadge,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    TextButton(
                                        onClick = onResetDefaultLayout,
                                        modifier = Modifier.testTag("settings_reset_default_layout_btn")
                                    ) {
                                        Text(s.resetDefaultLayoutBtn)
                                    }
                                }
                                Text(
                                    text = layoutSummary(defaultLayout),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (quizCount > 0) {
                                    OutlinedButton(
                                        onClick = { onApplyLayoutToAllExams(defaultLayout) },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.testTag("settings_apply_default_layout_all_btn")
                                    ) {
                                        Text(s.applyToAllExistingBtn, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = s.defaultLayoutNoneHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (savedLayoutTemplates.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            savedLayoutTemplates.forEach { tpl ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = tpl.name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = layoutSummary(tpl),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteLayoutTemplate(tpl.id) },
                                                modifier = Modifier.testTag("settings_delete_layout_${tpl.id}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = s.deleteTemplateDesc,
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            FilledTonalButton(
                                                onClick = { onSetDefaultLayoutTemplate(tpl) },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.testTag("settings_set_default_layout_${tpl.id}")
                                            ) {
                                                Text(s.setAsDefaultBtn, style = MaterialTheme.typography.labelSmall)
                                            }
                                            if (quizCount > 0) {
                                                OutlinedButton(
                                                    onClick = { onApplyLayoutToAllExams(tpl) },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.testTag("settings_apply_all_layout_${tpl.id}")
                                                ) {
                                                    Text(s.applyToAllExistingBtn, style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = s.noSavedTemplatesHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Default Quiz Preferences
        item(key = "default_quiz_prefs", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(s.defaultQuizSettingsTitle, style = MaterialTheme.typography.titleMedium)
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
                                selected = defaultScoringMode == mode,
                                onClick = {
                                    onUpdateDefaults(mode, pointsInput.toDoubleOrNull() ?: defaultPointsPerQuestion)
                                },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = pointsInput,
                        onValueChange = { txt ->
                            pointsInput = txt
                            txt.toDoubleOrNull()?.takeIf {
                                it in UiConfig.ExamBounds.MinPoints..UiConfig.ExamBounds.MaxPoints
                            }?.let { validPts ->
                                onUpdateDefaults(defaultScoringMode, validPts)
                            }
                        },
                        label = { Text(s.defaultPointsLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Built-In Question Types Overview
        item(key = "builtin_types", contentType = "settings_card") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(s.builtInTypesTitle, style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuestionTypePill(type = QuestionType.SINGLE_CHOICE)
                        QuestionTypePill(type = QuestionType.MULTI_CHOICE_3)
                        QuestionTypePill(type = QuestionType.MULTI_CHOICE)
                        QuestionTypePill(type = QuestionType.YES_NO)
                        QuestionTypePill(type = QuestionType.TEXT_ANSWER)
                    }
                    Text(
                        text = "${s.typeMultiChoice3}: A, B, C  •  ${s.typeMultiChoice4}: A, B, C, D",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Custom Question Types Header + Button
        item(key = "custom_types_header", contentType = "section_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(s.customTypesSectionTitle, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = s.customTypesSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("create_custom_type_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.createCustomType, maxLines = 1)
                }
            }
        }

        if (customTypes.isEmpty()) {
            item(key = "custom_types_empty", contentType = "empty_state") {
                EmptyStateCard(
                    icon = Icons.Rounded.Tune,
                    title = s.noCustomTypesTitle,
                    subtitle = s.noCustomTypesSubtitle
                )
            }
        } else {
            items(
                items = customTypes,
                key = { it.id },
                contentType = { "custom_type_card" }
            ) { customType ->
                val options = customType.sanitizedOptions()
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_type_card_${customType.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QuestionTypePill(
                                    type = if (customType.allowMultiple) QuestionType.MULTI_CHOICE else QuestionType.SINGLE_CHOICE,
                                    customName = customType.name
                                )
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = if (customType.allowMultiple) s.multiAnswerRule else s.singleAnswerRule,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                options.forEach { tok ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = tok,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        Row {
                            IconButton(
                                onClick = { editingCustomTypeId = customType.id },
                                modifier = Modifier.testTag("edit_custom_type_${customType.id}")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = s.editCustomType)
                            }
                            IconButton(
                                onClick = { deleteConfirmTypeId = customType.id },
                                modifier = Modifier.testTag("delete_custom_type_${customType.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = s.deleteCustomTypeTitle,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog || editingCustomType != null) {
        CustomTypeEditorDialog(
            initial = editingCustomType,
            onDismiss = {
                showCreateDialog = false
                editingCustomTypeId = null
            },
            onSave = { ct ->
                onSaveCustomType(ct) {
                    showCreateDialog = false
                    editingCustomTypeId = null
                }
            }
        )
    }

    deleteConfirmType?.let { ct ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTypeId = null },
            title = { Text(s.deleteCustomTypeTitle) },
            text = { Text(ct.name) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCustomType(ct.id)
                        deleteConfirmTypeId = null
                    }
                ) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTypeId = null }) {
                    Text(s.cancel)
                }
            }
        )
    }

    if (showRestoreDriveConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreDriveConfirm = false },
            title = { Text(s.driveConfirmRestoreTitle) },
            text = { Text(s.driveConfirmRestoreBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestoreDriveConfirm = false
                        onRequestDriveAction(DrivePendingAction.RESTORE) { req ->
                            driveAuthLauncher.launch(req)
                        }
                    },
                    modifier = Modifier.testTag("settings_confirm_drive_restore_btn")
                ) {
                    Text(s.driveRestoreNowBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDriveConfirm = false }) {
                    Text(s.cancel)
                }
            }
        )
    }

    pendingRestoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text(s.driveConfirmRestoreTitle) },
            text = { Text(s.driveConfirmRestoreBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRestoreUri = null
                        onImportBackupFile(uri)
                    },
                    modifier = Modifier.testTag("settings_confirm_file_restore_btn")
                ) {
                    Text(s.driveImportJsonBtn)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreUri = null }) {
                    Text(s.cancel)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomTypeEditorDialog(
    initial: CustomQuestionType?,
    onDismiss: () -> Unit,
    onSave: (CustomQuestionType) -> Unit
) {
    val s = LocalAppStrings.current
    val initialOpts = initial?.sanitizedOptions() ?: listOf("A", "B", "C", "D", "E")
    val stateKey = initial?.id.orEmpty()
    var name by rememberSaveable(stateKey) { mutableStateOf(initial?.name ?: "") }
    var optionCount by rememberSaveable(stateKey) {
        mutableIntStateOf(initialOpts.size.coerceIn(UiConfig.ExamBounds.MinCustomOptions, UiConfig.ExamBounds.MaxCustomOptions))
    }
    var labelsText by rememberSaveable(stateKey) { mutableStateOf(initialOpts.joinToString(", ")) }
    var allowMultiple by rememberSaveable(stateKey) { mutableStateOf(initial?.allowMultiple ?: true) }

    val parsedPreview = remember(labelsText, optionCount) {
        val raw = labelsText
            .split(',', ' ', ';', '|')
            .map { it.trim().uppercase().take(3) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(UiConfig.ExamBounds.MaxCustomOptions)
        if (raw.size >= UiConfig.ExamBounds.MinCustomOptions) raw else listOf("A", "B", "C", "D", "E", "F").take(optionCount)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.StandardWidthFraction)
                .heightIn(max = UiConfig.Dialog.MediumMaxHeight),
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
                    Text(
                        text = if (initial == null) s.createCustomType else s.editCustomType,
                        style = MaterialTheme.typography.titleLarge
                    )
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(UiConfig.Dialog.HeaderHorizontalPadding),
                    verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.SectionGap)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= UiConfig.Inputs.MaxCustomTypeNameLength) name = it },
                        label = { Text(s.customTypeNameLabel) },
                        placeholder = { Text("e.g. Multi (5) or Scale 1-5") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_type_name_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)) {
                        Text(s.optionCountLabel, style = MaterialTheme.typography.titleSmall)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                            verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Xs)
                        ) {
                            UiConfig.ExamBounds.CustomOptionCounts.forEach { cnt ->
                                FilterChip(
                                    selected = optionCount == cnt,
                                    onClick = {
                                        optionCount = cnt
                                        labelsText = listOf("A", "B", "C", "D", "E", "F")
                                            .take(cnt)
                                            .joinToString(", ")
                                    },
                                    label = { Text("$cnt") },
                                    modifier = Modifier.testTag("custom_option_count_$cnt")
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = labelsText,
                        onValueChange = { if (it.length <= 60) labelsText = it },
                        label = { Text(s.optionLabelsField) },
                        placeholder = { Text("A, B, C, D, E") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_type_options_input")
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.selectionRuleLabel, style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !allowMultiple,
                                onClick = { allowMultiple = false },
                                label = { Text(s.singleAnswerRule) },
                                modifier = Modifier.testTag("custom_rule_single")
                            )
                            FilterChip(
                                selected = allowMultiple,
                                onClick = { allowMultiple = true },
                                label = { Text(s.multiAnswerRule) },
                                modifier = Modifier.testTag("custom_rule_multi")
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.previewLabel, style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            parsedPreview.forEach { tok ->
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tok,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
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
                        .padding(16.dp)
                ) {
                    Button(
                        onClick = {
                            val cleanName = name.trim().ifBlank {
                                if (allowMultiple) "Multi (${parsedPreview.size})" else "Single (${parsedPreview.size})"
                            }
                            onSave(
                                CustomQuestionType(
                                    id = initial?.id.orEmpty(),
                                    name = cleanName,
                                    optionLabels = parsedPreview,
                                    allowMultiple = allowMultiple,
                                    createdAtMillis = initial?.createdAtMillis ?: System.currentTimeMillis()
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_custom_type_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(s.saveCustomType)
                    }
                }
            }
        }
    }
}
