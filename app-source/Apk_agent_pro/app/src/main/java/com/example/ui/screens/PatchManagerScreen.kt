package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.PatchEntity
import com.example.engine.PatchValidationResult
import com.example.ui.components.DiffViewerBlock
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch

import com.example.engine.PatchComparisonResult
import com.example.engine.PatchLabEngine

@Composable
fun PatchManagerScreen(
    language: AppLanguage,
    patches: List<PatchEntity>,
    targetPackageName: String?,
    targetVersionName: String?,
    onBack: () -> Unit,
    onAddPatch: (title: String, pkg: String, ver: String, file: String, find: String, replace: String, desc: String) -> Unit,
    onToggleTrusted: (PatchEntity) -> Unit,
    onDeletePatch: (String) -> Unit,
    onPreviewPatch: suspend (PatchEntity) -> PatchValidationResult,
    onApplyPatch: (PatchEntity) -> Unit,
    onRollbackPatch: (PatchEntity) -> Unit,
    onExportPatchJson: (PatchEntity) -> String,
    onImportPatchJson: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var exportedJson by remember { mutableStateOf<String?>(null) }
    var previewResult by remember { mutableStateOf<Pair<PatchEntity, PatchValidationResult>?>(null) }
    var compareSelection by remember { mutableStateOf<PatchEntity?>(null) }
    var compareResult by remember { mutableStateOf<PatchComparisonResult?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "مختبر الباتش (Patch Lab)" else "Patch Lab",
            onBack = onBack,
            action = {
                Row {
                    if (patches.size >= 2) {
                        TextButton(onClick = {
                            compareResult = PatchLabEngine.comparePatches(patches[0], patches[1])
                        }) {
                            Text(if (isAr) "مقارنة" else "Compare", color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    IconButton(onClick = { showImportDialog = true }) {
                        Icon(Icons.Filled.FileUpload, contentDescription = "Import JSON")
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add Patch", tint = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
        )

        Text(
            text = "Target: " + (targetPackageName ?: "No APK selected") + " " + (targetVersionName?.let { "v" + it } ?: ""),
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (patches.isEmpty()) {
                item {
                    EmptyStatePanel(
                        title = if (isAr) "لا توجد باتشات مسجلة" else "No patches yet",
                        subtitle = if (isAr) "أضف باتش لمشروعك المصرح به مع فحص SHA-256 ومعاينة Diff قبل التطبيق."
                        else "Add a patch for your workspace with SHA-256 check, diff preview, and rollback.",
                        action = {
                            Button(
                                onClick = { showAddDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                            ) {
                                Text(if (isAr) "إضافة باتش جديد" else "Add Patch")
                            }
                        }
                    )
                }
            } else {
                items(patches, key = { it.id }) { patch ->
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(patch.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                PillBadge(
                                    text = if (patch.isApplied) (if (isAr) "مطبّق" else "APPLIED")
                                    else if (patch.isTrusted) (if (isAr) "موثوق" else "TRUSTED")
                                    else (if (isAr) "غير موثوق" else "UNTRUSTED"),
                                    containerColor = if (patch.isApplied) MaterialTheme.colorScheme.secondaryContainer
                                    else if (patch.isTrusted) MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.errorContainer,
                                    contentColor = if (patch.isApplied) MaterialTheme.colorScheme.onSecondaryContainer
                                    else if (patch.isTrusted) MaterialTheme.colorScheme.onTertiaryContainer
                                    else MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                text = "${patch.targetAppPackage} v${patch.targetVersion} • ${patch.targetFilePath}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "SHA-256: ${patch.expectedSha256.take(24)}…",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isAr) "اعتماد الباتش بعد المراجعة" else "Mark Trusted", style = MaterialTheme.typography.labelMedium)
                                Switch(checked = patch.isTrusted, onCheckedChange = { onToggleTrusted(patch) })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch { previewResult = patch to onPreviewPatch(patch) }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (isAr) "معاينة Diff" else "Preview")
                                }
                                if (patch.isApplied) {
                                    OutlinedButton(
                                        onClick = { onRollbackPatch(patch) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (isAr) "تراجع" else "Rollback")
                                    }
                                } else {
                                    Button(
                                        onClick = { onApplyPatch(patch) },
                                        enabled = patch.isTrusted,
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(if (isAr) "تطبيق" else "Apply")
                                    }
                                }
                                IconButton(onClick = { exportedJson = onExportPatchJson(patch) }) {
                                    Icon(Icons.Filled.FileDownload, contentDescription = "Export")
                                }
                                IconButton(onClick = { onDeletePatch(patch.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var targetFile by remember { mutableStateOf("assets/config.cfg") }
        var findText by remember { mutableStateOf("feature=false") }
        var replaceText by remember { mutableStateOf("feature=true") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "إضافة باتش جديد" else "New Patch") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text(if (isAr) "العنوان" else "Title") }, singleLine = true)
                    OutlinedTextField(value = targetFile, onValueChange = { targetFile = it }, label = { Text(if (isAr) "مسار الملف" else "Target File") }, singleLine = true)
                    OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text(if (isAr) "النص الأصلي" else "Find Text") })
                    OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text(if (isAr) "النص البديل" else "Replace With") })
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text(if (isAr) "الوصف" else "Description") })
                }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text(if (isAr) "إلغاء" else "Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        if (title.isNotBlank() && targetFile.isNotBlank() && findText.isNotBlank()) {
                            onAddPatch(title, targetPackageName.orEmpty(), targetVersionName.orEmpty(), targetFile, findText, replaceText, desc)
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text(if (isAr) "حفظ" else "Save")
                }
            }
        )
    }

    if (showImportDialog) {
        var json by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "استيراد Patch JSON" else "Import Patch JSON") },
            text = {
                OutlinedTextField(
                    value = json,
                    onValueChange = { json = it },
                    label = { Text("JSON") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text(if (isAr) "إلغاء" else "Cancel") } },
            confirmButton = {
                Button(onClick = {
                    onImportPatchJson(json)
                    showImportDialog = false
                }) {
                    Text(if (isAr) "استيراد" else "Import")
                }
            }
        )
    }

    exportedJson?.let { json ->
        AlertDialog(
            onDismissRequest = { exportedJson = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Patch JSON") },
            text = {
                Text(json, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
            },
            confirmButton = {
                TextButton(onClick = { exportedJson = null }) { Text(if (isAr) "إغلاق" else "Close") }
            }
        )
    }

    previewResult?.let { (patch, res) ->
        AlertDialog(
            onDismissRequest = { previewResult = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("${if (isAr) "معاينة" else "Preview"}: ${patch.title}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(res.message, style = MaterialTheme.typography.bodySmall)
                    res.strategyPlan?.let { plan ->
                        Text("Strategy: " + plan.strategy, style = MaterialTheme.typography.labelMedium)
                        if (plan.requiredCapabilities.isNotEmpty()) {
                            Text("Requirements: " + plan.requiredCapabilities.joinToString(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (res.previewDiff.isNotEmpty()) {
                        DiffViewerBlock(diff = res.previewDiff, maxVisible = 20)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewResult = null }) { Text(if (isAr) "إغلاق" else "Close") }
            }
        )
    }

    compareResult?.let { cmp ->
        AlertDialog(
            onDismissRequest = { compareResult = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "مقارنة الباتش" else "Patch Comparison") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = cmp.summary,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp
                    )
                    if (cmp.replaceDiff.isNotEmpty()) {
                        Text(if (isAr) "الفرق في النص البديل:" else "Replace diff:", style = MaterialTheme.typography.labelMedium)
                        DiffViewerBlock(diff = cmp.replaceDiff, maxVisible = 16)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { compareResult = null }) { Text(if (isAr) "إغلاق" else "Close") }
            }
        )
    }
}
