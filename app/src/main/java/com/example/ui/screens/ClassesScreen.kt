package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.RosterStudent
import com.example.data.model.SchoolClass
import com.example.i18n.LocalAppStrings
import com.example.omr.ParsedRosterPreview
import com.example.ui.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SyncDialogWindowLayoutDirection
import com.example.ui.config.UiConfig
import com.example.ui.config.UiStateSavers

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassesScreen(
    classesState: UiState<List<SchoolClass>>,
    studentsState: UiState<List<RosterStudent>>,
    selectedClass: SchoolClass?,
    isBusy: Boolean,
    onSelectClass: (String?) -> Unit,
    onScanClass: (SchoolClass) -> Unit,
    onSaveClass: (SchoolClass, (SchoolClass) -> Unit) -> Unit,
    onDeleteClass: (String) -> Unit,
    onSaveStudent: (RosterStudent, () -> Unit) -> Unit,
    onDeleteStudent: (RosterStudent) -> Unit,
    onExportRosterTemplate: (asXlsx: Boolean, shareImmediately: Boolean) -> Unit,
    onParseRosterFile: (Uri, String, (ParsedRosterPreview) -> Unit) -> Unit,
    onConfirmRosterImport: (ParsedRosterPreview, String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var expandedClassIds by rememberSaveable(stateSaver = UiStateSavers.StringSetSaver) {
        mutableStateOf(emptySet())
    }
    var editingClassId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateClass by rememberSaveable { mutableStateOf(false) }
    var deletingClassId by rememberSaveable { mutableStateOf<String?>(null) }
    var studentEditorClassId by rememberSaveable { mutableStateOf<String?>(null) }
    var studentEditorStudentId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingStudentId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTemplateDialog by rememberSaveable { mutableStateOf(false) }
    var pendingImportPreview by remember { mutableStateOf<ParsedRosterPreview?>(null) }

    val activeClasses = (classesState as? UiState.Success)?.data.orEmpty()
    val activeStudents = (studentsState as? UiState.Success)?.data.orEmpty()
    val editingClass = editingClassId?.let { id -> activeClasses.firstOrNull { it.id == id } }
    val deletingClass = deletingClassId?.let { id -> activeClasses.firstOrNull { it.id == id } }
    val studentEditorTarget = studentEditorClassId?.let { cid ->
        val cls = activeClasses.firstOrNull { it.id == cid } ?: return@let null
        val stu = studentEditorStudentId?.let { sid -> activeStudents.firstOrNull { it.id == sid } }
        cls to stu
    }
    val deletingStudent = deletingStudentId?.let { id -> activeStudents.firstOrNull { it.id == id } }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fallback = selectedClass?.name ?: if (s.isArabic) "القسم 1" else "Class A"
            onParseRosterFile(uri, fallback) { preview ->
                pendingImportPreview = preview
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (classesState) {
            is UiState.Loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            is UiState.Error -> {
                Box(modifier = Modifier.padding(16.dp)) {
                    ErrorBanner(message = classesState.message)
                }
            }
            is UiState.Success -> {
                val classes = classesState.data
                val allStudents = (studentsState as? UiState.Success)?.data.orEmpty()
                val studentsByClass = remember(allStudents) {
                    allStudents.groupBy { it.classId }
                }
                val q = searchQuery.trim().lowercase()
                val filteredClasses = remember(classes, studentsByClass, q) {
                    if (q.isEmpty()) {
                        classes
                    } else {
                        classes.filter { cls ->
                            val matchesClass = cls.name.lowercase().contains(q) ||
                                cls.subject.lowercase().contains(q) ||
                                cls.academicYear.lowercase().contains(q)
                            val clsStudents = studentsByClass[cls.id].orEmpty()
                            val matchesStudent = clsStudents.any { st ->
                                st.fullName.lowercase().contains(q) ||
                                    st.studentCode.lowercase().contains(q)
                            }
                            matchesClass || matchesStudent
                        }
                    }
                }

                val displayedStudentsByClass = remember(filteredClasses, studentsByClass, q) {
                    filteredClasses.associate { cls ->
                        val clsStudents = studentsByClass[cls.id].orEmpty()
                        val list = if (q.isEmpty() || cls.name.lowercase().contains(q)) {
                            clsStudents
                        } else {
                            clsStudents.filter { st ->
                                st.fullName.lowercase().contains(q) ||
                                    st.studentCode.lowercase().contains(q)
                            }
                        }
                        cls.id to list
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = UiConfig.Layout.ScreenHorizontalPadding,
                        end = UiConfig.Layout.ScreenHorizontalPadding,
                        top = UiConfig.Layout.ScreenVerticalPadding,
                        bottom = UiConfig.Layout.FabBottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "classes_header", contentType = "header") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column {
                                Text(s.classesHeading, style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    text = s.classesSubtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm),
                                verticalArrangement = Arrangement.spacedBy(UiConfig.Spacing.Sm)
                            ) {
                                Button(
                                    onClick = { importLauncher.launch(UiConfig.SpreadsheetMimeTypes) },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("import_roster_excel_btn"),
                                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                                ) {
                                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(UiConfig.Spacing.Xs))
                                    Text(s.importRosterBtn)
                                }

                                OutlinedButton(
                                    onClick = { showTemplateDialog = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("roster_template_dialog_btn"),
                                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                                ) {
                                    Icon(Icons.Rounded.TableView, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(UiConfig.Spacing.Xs))
                                    Text(s.exportRosterTemplateBtn)
                                }

                                FilledTonalButton(
                                    onClick = { showCreateClass = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("add_class_top_btn"),
                                    shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(UiConfig.Spacing.Xs))
                                    Text(s.addClassBtn)
                                }
                            }

                            if (classes.isNotEmpty()) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                    placeholder = { Text(s.searchClassesPlaceholder) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("search_classes_input")
                                )
                            }
                        }
                    }

                    if (filteredClasses.isEmpty()) {
                        item(key = "classes_empty", contentType = "empty") {
                            EmptyStateCard(
                                icon = Icons.Rounded.Groups,
                                title = s.noClassesTitle,
                                subtitle = s.noClassesSubtitle,
                                action = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { importLauncher.launch(UiConfig.SpreadsheetMimeTypes) },
                                            modifier = Modifier.testTag("empty_import_roster_btn")
                                        ) {
                                            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(UiConfig.Spacing.Xs))
                                            Text(s.importRosterBtn)
                                        }
                                        OutlinedButton(
                                            onClick = { showCreateClass = true },
                                            modifier = Modifier.testTag("empty_add_class_btn")
                                        ) {
                                            Text(s.addClassBtn)
                                        }
                                    }
                                }
                            )
                        }
                    } else {
                        filteredClasses.forEach { cls ->
                            val displayedStudents = displayedStudentsByClass[cls.id].orEmpty()
                            val isExpanded = cls.id in expandedClassIds ||
                                selectedClass?.id == cls.id ||
                                (q.isNotEmpty() && displayedStudents.isNotEmpty())
                            item(key = "class_hdr_${cls.id}", contentType = "class_header") {
                                val onToggleExpandCb = remember(cls.id) {
                                    {
                                        onSelectClass(cls.id)
                                        expandedClassIds = if (cls.id in expandedClassIds) {
                                            expandedClassIds - cls.id
                                        } else {
                                            expandedClassIds + cls.id
                                        }
                                    }
                                }
                                val onScanClassCb = remember(cls) { { onScanClass(cls) } }
                                val onEditClassCb = remember(cls.id) { { editingClassId = cls.id } }
                                val onDeleteClassCb = remember(cls.id) { { deletingClassId = cls.id } }
                                val onAddStudentCb = remember(cls.id) {
                                    {
                                        studentEditorClassId = cls.id
                                        studentEditorStudentId = null
                                    }
                                }
                                ClassRosterHeaderCard(
                                    schoolClass = cls,
                                    displayedStudentCount = displayedStudents.size,
                                    isSelected = selectedClass?.id == cls.id,
                                    isExpanded = isExpanded,
                                    onToggleExpand = onToggleExpandCb,
                                    onScanClass = onScanClassCb,
                                    onEditClass = onEditClassCb,
                                    onDeleteClass = onDeleteClassCb,
                                    onAddStudent = onAddStudentCb
                                )
                            }
                            if (isExpanded) {
                                if (displayedStudents.isEmpty()) {
                                    item(key = "class_empty_${cls.id}", contentType = "class_empty") {
                                        Surface(
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                            shape = RoundedCornerShape(UiConfig.Shapes.ButtonSecondary),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = UiConfig.Spacing.Xs)
                                        ) {
                                            Text(
                                                text = s.noStudentsInClass,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = UiConfig.Spacing.SectionGap, vertical = 10.dp)
                                            )
                                        }
                                    }
                                } else {
                                    itemsIndexed(
                                        items = displayedStudents,
                                        key = { _, st -> "student_${cls.id}_${st.id}" },
                                        contentType = { _, _ -> "student_row" }
                                    ) { idx, st ->
                                        val onEditStudentCb = remember(cls.id, st.id) {
                                            {
                                                studentEditorClassId = cls.id
                                                studentEditorStudentId = st.id
                                            }
                                        }
                                        val onDeleteStudentCb = remember(st.id) { { deletingStudentId = st.id } }
                                        StudentRosterRowCard(
                                            index = idx + 1,
                                            student = st,
                                            onEdit = onEditStudentCb,
                                            onDelete = onDeleteStudentCb
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateClass = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(UiConfig.Layout.FabEdgePadding)
                .testTag("create_class_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = s.addClassBtn)
        }
    }

    if (showCreateClass || editingClass != null) {
        ClassEditorDialog(
            initial = editingClass,
            onDismiss = {
                showCreateClass = false
                editingClassId = null
            },
            onSave = { cls ->
                onSaveClass(cls) { saved ->
                    expandedClassIds = expandedClassIds + saved.id
                    showCreateClass = false
                    editingClassId = null
                }
            }
        )
    }

    studentEditorTarget?.let { (cls, initialStudent) ->
        StudentEditorDialog(
            schoolClass = cls,
            initial = initialStudent,
            onDismiss = {
                studentEditorClassId = null
                studentEditorStudentId = null
            },
            onSave = { student ->
                onSaveStudent(student) {
                    expandedClassIds = expandedClassIds + cls.id
                    studentEditorClassId = null
                    studentEditorStudentId = null
                }
            }
        )
    }

    pendingImportPreview?.let { preview ->
        RosterImportPreviewDialog(
            preview = preview,
            initialFallbackClass = preview.detectedClassNames.firstOrNull()
                ?: selectedClass?.name
                ?: if (s.isArabic) "القسم 1" else "Class A",
            onDismiss = { pendingImportPreview = null },
            onConfirm = { fallbackClassName ->
                onConfirmRosterImport(preview, fallbackClassName) {
                    pendingImportPreview = null
                }
            }
        )
    }

    if (showTemplateDialog) {
        RosterTemplateDialog(
            onDismiss = { showTemplateDialog = false },
            onExport = { asXlsx, share -> onExportRosterTemplate(asXlsx, share) }
        )
    }

    deletingClass?.let { cls ->
        AlertDialog(
            onDismissRequest = { deletingClassId = null },
            title = { Text(s.deleteClassTitle) },
            text = { Text("${cls.name} (${s.formatText(s.studentsCountFormat, cls.studentCount)})") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteClass(cls.id)
                        deletingClassId = null
                    }
                ) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingClassId = null }) { Text(s.cancel) }
            }
        )
    }

    deletingStudent?.let { st ->
        AlertDialog(
            onDismissRequest = { deletingStudentId = null },
            title = { Text(s.deleteStudentTitle) },
            text = { Text("${st.fullName} (${st.className})") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteStudent(st)
                        deletingStudentId = null
                    }
                ) {
                    Text(s.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingStudentId = null }) { Text(s.cancel) }
            }
        )
    }
}

@Composable
private fun ClassRosterHeaderCard(
    schoolClass: SchoolClass,
    displayedStudentCount: Int,
    isSelected: Boolean,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onScanClass: () -> Unit,
    onEditClass: () -> Unit,
    onDeleteClass: () -> Unit,
    onAddStudent: () -> Unit
) {
    val s = LocalAppStrings.current
    val border = if (isSelected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    }

    Card(
        onClick = onToggleExpand,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = border,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("class_card_${schoolClass.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = schoolClass.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = s.formatText(s.studentsCountFormat, displayedStudentCount.coerceAtLeast(schoolClass.studentCount.toInt())),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    val subtitle = listOf(schoolClass.subject, schoolClass.academicYear)
                        .filter { it.isNotBlank() }
                        .joinToString(" • ")
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEditClass) {
                        Icon(Icons.Rounded.Edit, contentDescription = s.editClassTitle)
                    }
                    IconButton(onClick = onDeleteClass) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = s.deleteClassTitle,
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onAddStudent,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("add_student_btn_${schoolClass.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.addStudentBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onScanClass,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("scan_class_btn_${schoolClass.id}"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(s.scanClassBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StudentRosterRowCard(
    index: Int,
    student: RosterStudent,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val s = LocalAppStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${s.localizedNumber(index)}. ${student.fullName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (student.studentCode.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = student.studentCode,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (student.notes.isNotBlank()) {
                    Text(
                        text = student.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = s.editStudentTitle,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = s.deleteStudentTitle,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ClassEditorDialog(
    initial: SchoolClass?,
    onDismiss: () -> Unit,
    onSave: (SchoolClass) -> Unit
) {
    val s = LocalAppStrings.current
    val key = initial?.id.orEmpty()
    var name by rememberSaveable(key) { mutableStateOf(initial?.name.orEmpty()) }
    var subject by rememberSaveable(key) { mutableStateOf(initial?.subject.orEmpty()) }
    var academicYear by rememberSaveable(key) { mutableStateOf(initial?.academicYear.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) s.addClassBtn else s.editClassTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= UiConfig.Inputs.MaxShortNameLength) name = it },
                    label = { Text(s.classNameLabel) },
                    placeholder = { Text("e.g. Grade 10-A") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("class_name_input")
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = { if (it.length <= UiConfig.Inputs.MaxShortNameLength) subject = it },
                    label = { Text(s.classSubjectLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = academicYear,
                    onValueChange = { if (it.length <= UiConfig.Inputs.MaxCodeLength) academicYear = it },
                    label = { Text(s.academicYearLabel) },
                    placeholder = { Text("2025-2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = name.trim()
                    if (clean.isNotEmpty()) {
                        onSave(
                            (initial ?: SchoolClass()).copy(
                                name = clean,
                                subject = subject.trim(),
                                academicYear = academicYear.trim()
                            )
                        )
                    }
                },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("save_class_button")
            ) {
                Text(if (initial == null) s.addClassBtn else s.editClassTitle)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun StudentEditorDialog(
    schoolClass: SchoolClass,
    initial: RosterStudent?,
    onDismiss: () -> Unit,
    onSave: (RosterStudent) -> Unit
) {
    val s = LocalAppStrings.current
    val studentKey = initial?.id.orEmpty()
    var fullName by rememberSaveable(schoolClass.id, studentKey) { mutableStateOf(initial?.fullName.orEmpty()) }
    var studentCode by rememberSaveable(schoolClass.id, studentKey) { mutableStateOf(initial?.studentCode.orEmpty()) }
    var notes by rememberSaveable(schoolClass.id, studentKey) { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(if (initial == null) s.addStudentBtn else s.editStudentTitle)
                Text(
                    text = schoolClass.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { if (it.length <= UiConfig.Inputs.MaxShortNameLength) fullName = it },
                    label = { Text(s.studentFullNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("roster_student_name_input")
                )
                OutlinedTextField(
                    value = studentCode,
                    onValueChange = { if (it.length <= UiConfig.Inputs.MaxCodeLength) studentCode = it },
                    label = { Text(s.studentIdLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("roster_student_code_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= UiConfig.Inputs.MaxNotesLength) notes = it },
                    label = { Text(s.studentNotesLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = fullName.trim()
                    if (cleanName.isNotEmpty()) {
                        onSave(
                            (initial ?: RosterStudent()).copy(
                                classId = schoolClass.id,
                                className = schoolClass.name,
                                fullName = cleanName,
                                studentCode = studentCode.trim(),
                                notes = notes.trim()
                            )
                        )
                    }
                },
                enabled = fullName.trim().isNotEmpty(),
                modifier = Modifier.testTag("save_roster_student_button")
            ) {
                Text(if (initial == null) s.addStudentBtn else s.editStudentTitle)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}

@Composable
private fun RosterImportPreviewDialog(
    preview: ParsedRosterPreview,
    initialFallbackClass: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val s = LocalAppStrings.current
    var fallbackClass by rememberSaveable(preview.entries.size) { mutableStateOf(initialFallbackClass) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier
                .fillMaxWidth(UiConfig.Dialog.StandardWidthFraction)
                .heightIn(max = UiConfig.Dialog.RosterMaxHeight),
            shape = RoundedCornerShape(UiConfig.Dialog.CornerRadius),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(UiConfig.Dialog.Padding)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.rosterImportPreviewTitle, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text(s.cancel) }
                }

                Spacer(Modifier.height(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val classCount = if (preview.hasExplicitClassColumn) {
                        preview.detectedClassNames.size
                    } else {
                        1
                    }
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = s.formatText(s.rosterPreviewSummaryFormat, preview.entries.size, classCount),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (preview.hasExplicitClassColumn && preview.detectedClassNames.isNotEmpty()) {
                            Text(
                                text = preview.detectedClassNames.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!preview.hasExplicitClassColumn) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = fallbackClass,
                        onValueChange = { if (it.length <= 80) fallbackClass = it },
                        label = { Text(s.fallbackClassPrompt) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("fallback_class_input")
                    )
                }

                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    preview.entries.take(25).forEachIndexed { idx, entry ->
                        val clsDisplay = if (preview.hasExplicitClassColumn) entry.className else fallbackClass.ifBlank { entry.className }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${s.localizedNumber(idx + 1)}. ${entry.fullName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOf(clsDisplay, entry.studentCode).filter { it.isNotBlank() }.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { onConfirm(fallbackClass.trim().ifBlank { "Class A" }) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("confirm_roster_import_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("${s.confirmImportBtn} (${s.localizedNumber(preview.entries.size)})")
                }
            }
        }
    }
}

@Composable
private fun RosterTemplateDialog(
    onDismiss: () -> Unit,
    onExport: (asXlsx: Boolean, shareImmediately: Boolean) -> Unit
) {
    val s = LocalAppStrings.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SyncDialogWindowLayoutDirection()
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(s.rosterTemplateDialogTitle, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text(s.close) }
                }
                Text(
                    text = s.rosterTemplateHelper,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onExport(true, false) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.saveXlsxBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { onExport(true, true) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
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
                        onClick = { onExport(false, false) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.saveCsvTemplateBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { onExport(false, true) },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.shareCsvTemplateBtn, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
