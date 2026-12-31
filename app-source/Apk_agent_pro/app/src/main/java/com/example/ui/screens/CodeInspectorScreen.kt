package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.HashUtils
import com.example.domain.model.DiffLine
import com.example.domain.model.WorkspaceFile
import com.example.ui.components.DiffViewerBlock
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PillBadge
import com.example.ui.components.WarmCard
import com.example.ui.components.highlightSyntax
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import java.io.File

@Composable
fun CodeInspectorScreen(
    language: AppLanguage,
    activeTargetName: String,
    workspaceFiles: List<File>,
    archiveEntries: List<WorkspaceFile>,
    searchQuery: String,
    selectedFilePath: String?,
    selectedFileIsArchive: Boolean,
    selectedFileText: String,
    selectedFileHex: String,
    selectedFileSha256: String,
    selectedFileSize: Long,
    editorDraft: String,
    editorDiffPreview: List<DiffLine>,
    getRelativePath: (File) -> String,
    onSearchChange: (String) -> Unit,
    onImportArchive: () -> Unit,
    onOpenWorkspaceFile: (String) -> Unit,
    onOpenArchiveEntry: (WorkspaceFile) -> Unit,
    onExtractArchiveEntry: () -> Unit,
    onDraftChange: (String) -> Unit,
    onSaveEdit: () -> Unit,
    onCreateFile: (String, String) -> Unit,
    onDeleteFile: (String) -> Unit,
    onCloseFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.ARABIC
    var listTab by remember { mutableIntStateOf(0) } // 0 = Workspace, 1 = Archive
    var viewMode by remember { mutableIntStateOf(0) } // 0 = Preview, 1 = Edit, 2 = Hex, 3 = Diff
    var showNewFileDialog by remember { mutableStateOf(false) }
    var deleteConfirmPath by remember { mutableStateOf<String?>(null) }

    val filteredWs = remember(workspaceFiles, searchQuery) {
        workspaceFiles.filter {
            val rel = getRelativePath(it)
            searchQuery.isBlank() || rel.contains(searchQuery, ignoreCase = true)
        }
    }
    val filteredArchive = remember(archiveEntries, searchQuery) {
        archiveEntries.filter {
            !it.isDirectory && (searchQuery.isBlank() || it.path.contains(searchQuery, ignoreCase = true))
        }.take(200)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Code Inspector",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = activeTargetName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onImportArchive, modifier = Modifier.testTag("inspector_import_button")) {
                Icon(Icons.Filled.FolderOpen, contentDescription = "Import APK/ZIP", tint = MaterialTheme.colorScheme.secondary)
            }
            IconButton(onClick = { showNewFileDialog = true }, modifier = Modifier.testTag("inspector_new_file_button")) {
                Icon(Icons.Filled.Add, contentDescription = "New File", tint = MaterialTheme.colorScheme.onBackground)
            }
        }

        // If a file is open, show full-screen Inspector / Editor panel with close bar
        if (selectedFilePath != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // File title bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedFilePath.substringAfterLast('/'),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${HashUtils.formatFileSize(selectedFileSize)} • SHA-256: ${selectedFileSha256.take(12)}…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selectedFileIsArchive) {
                            TextButton(onClick = onExtractArchiveEntry) {
                                Text(if (isAr) "استخراج" else "Extract", color = MaterialTheme.colorScheme.secondary)
                            }
                        } else if (viewMode == 1 || editorDiffPreview.isNotEmpty()) {
                            IconButton(onClick = onSaveEdit, modifier = Modifier.testTag("save_file_edit_button")) {
                                Icon(Icons.Filled.Save, contentDescription = "Save with backup", tint = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        if (!selectedFileIsArchive) {
                            IconButton(onClick = { deleteConfirmPath = selectedFilePath }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    TabRow(selectedTabIndex = viewMode) {
                        Tab(selected = viewMode == 0, onClick = { viewMode = 0 }, text = { Text(if (isAr) "معاينة" else "Code") })
                        Tab(selected = viewMode == 1, onClick = { viewMode = 1 }, enabled = !selectedFileIsArchive, text = { Text(if (isAr) "تحرير" else "Edit") })
                        Tab(selected = viewMode == 2, onClick = { viewMode = 2 }, text = { Text("Hex") })
                        Tab(selected = viewMode == 3, onClick = { viewMode = 3 }, text = { Text("Diff") })
                    }

                    when (viewMode) {
                        0 -> {
                            val ext = selectedFilePath.substringAfterLast('.', "")
                            val content = if (selectedFileText.isNotEmpty()) selectedFileText else selectedFileHex
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = if (selectedFileText.isNotEmpty()) highlightSyntax(content, ext)
                                    else androidx.compose.ui.text.AnnotatedString(content),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                        1 -> {
                            if (selectedFileIsArchive) {
                                EmptyStatePanel(
                                    title = if (isAr) "ملف للقراءة فقط داخل الأرشيف" else "Archive entry is read-only",
                                    subtitle = if (isAr) "اضغط 'استخراج' لنقله إلى مساحة العمل وتعديله بأمان." else "Tap 'Extract' to copy into your workspace safely.",
                                    modifier = Modifier.padding(16.dp)
                                )
                            } else {
                                OutlinedTextField(
                                    value = editorDraft,
                                    onValueChange = onDraftChange,
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                        .testTag("code_editor_input")
                                )
                            }
                        }
                        2 -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = selectedFileHex.ifBlank { "No binary bytes loaded." },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        3 -> {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                if (editorDiffPreview.isEmpty()) {
                                    Text(
                                        text = if (isAr) "لا توجد تعديلات غير محفوظة للمقارنة." else "No unsaved changes to diff.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    DiffViewerBlock(diff = editorDiffPreview, maxVisible = 120)
                                }
                            }
                        }
                    }

                    // Close file bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onCloseFile) {
                            Text(if (isAr) "إغلاق الملف" else "Close File", color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }
        }

        // File search & list
        Column(modifier = Modifier.weight(if (selectedFilePath != null) 0.55f else 1f)) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(if (isAr) "ابحث في الملفات..." else "Search files...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            TabRow(selectedTabIndex = listTab, containerColor = MaterialTheme.colorScheme.background) {
                Tab(
                    selected = listTab == 0,
                    onClick = { listTab = 0 },
                    text = { Text(if (isAr) "مساحة العمل (${filteredWs.size})" else "Workspace (${filteredWs.size})") }
                )
                Tab(
                    selected = listTab == 1,
                    onClick = { listTab = 1 },
                    text = { Text(if (isAr) "الأرشيف (${archiveEntries.count { !it.isDirectory }})" else "Archive (${archiveEntries.count { !it.isDirectory }})") }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (listTab == 0) {
                    if (filteredWs.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                title = if (isAr) "لا توجد ملفات مطابقة" else "No matching files",
                                subtitle = if (isAr) "أنشئ ملفاً جديداً أو استورد APK/ZIP." else "Create a file or import an APK/ZIP."
                            )
                        }
                    } else {
                        items(filteredWs, key = { it.absolutePath }) { file ->
                            val rel = getRelativePath(file)
                            val isSelected = selectedFilePath == rel && !selectedFileIsArchive
                            WarmCard(
                                cornerRadius = 16.dp,
                                onClick = {
                                    onOpenWorkspaceFile(rel)
                                    viewMode = 0
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent)
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(rel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(HashUtils.formatFileSize(file.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    PillBadge(
                                        text = file.extension.uppercase().ifBlank { "TXT" },
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (filteredArchive.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                title = if (isAr) "لا يوجد أرشيف مفتوح" else "No archive loaded",
                                subtitle = if (isAr) "استورد ملف APK أو ZIP من أيقونة المجلد بالأعلى." else "Import an APK or ZIP using the folder icon above."
                            )
                        }
                    } else {
                        items(filteredArchive, key = { it.path }) { entry ->
                            WarmCard(
                                cornerRadius = 16.dp,
                                onClick = {
                                    onOpenArchiveEntry(entry)
                                    viewMode = if (entry.isEditable) 0 else 2
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.isEditable) Icons.Filled.Visibility else Icons.Filled.Archive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.path, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(HashUtils.formatFileSize(entry.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    PillBadge(
                                        text = entry.category.name,
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        var newPath by remember { mutableStateOf("notes/custom.txt") }
        var newContent by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "إنشاء ملف جديد" else "Create New File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newPath,
                        onValueChange = { newPath = it },
                        label = { Text(if (isAr) "المسار داخل مساحة العمل" else "Relative Path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newContent,
                        onValueChange = { newContent = it },
                        label = { Text(if (isAr) "المحتوى" else "Content") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text(if (isAr) "إلغاء" else "Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPath.isNotBlank()) {
                            onCreateFile(newPath.trim(), newContent)
                            showNewFileDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text(if (isAr) "إنشاء" else "Create")
                }
            }
        )
    }

    deleteConfirmPath?.let { path ->
        AlertDialog(
            onDismissRequest = { deleteConfirmPath = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "تأكيد حذف الملف" else "Confirm File Delete") },
            text = {
                Text(
                    if (isAr) "هل تريد حذف $path؟ سيتم حفظ نسخة احتياطية تلقائياً قبل الحذف."
                    else "Delete $path? An automatic backup will be saved first."
                )
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmPath = null }) { Text(if (isAr) "إلغاء" else "Cancel") }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteFile(path)
                        deleteConfirmPath = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isAr) "حذف" else "Delete")
                }
            }
        )
    }
}
