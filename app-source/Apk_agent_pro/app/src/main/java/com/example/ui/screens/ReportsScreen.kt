package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ExecutionReportEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReportsScreen(
    language: AppLanguage,
    reports: List<ExecutionReportEntity>,
    onBack: () -> Unit,
    onDeleteReport: (String) -> Unit,
    onExportReport: (title: String, body: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val context = LocalContext.current
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "تقارير التنفيذ" else "Execution Reports",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (reports.isEmpty()) {
                item {
                    EmptyStatePanel(
                        title = if (isAr) "لا توجد تقارير بعد" else "No execution reports yet",
                        subtitle = if (isAr) "شغّل مهمة داخل مساحة الوكلاء لتوليد تقرير تنفيذ فعلي." else "Run a task inside Agents Studio to record a real execution report."
                    )
                }
            } else {
                items(reports, key = { it.id }) { r ->
                    val formatted = buildString {
                        appendLine("=== APK AGENT PRO EXECUTION REPORT ===")
                        appendLine("Operation: ${r.operationName}")
                        appendLine("Agent: ${r.agentName}")
                        appendLine("Time: ${fmt.format(Date(r.createdAt))} (${r.durationMs}ms)")
                        appendLine("Status: ${if (r.isSuccess) "SUCCESS" else "FAILED / ISSUES"}")
                        appendLine("Build Status: ${r.buildStatus}")
                        appendLine("Output Path: ${r.outputPath}")
                        appendLine("Tests: ${r.testResults}")
                        if (r.inspectedFiles.isNotBlank()) appendLine("\n[Inspected]\n${r.inspectedFiles}")
                        if (r.modifiedFiles.isNotBlank()) appendLine("\n[Modified]\n${r.modifiedFiles}")
                        if (r.warnings.isNotBlank()) appendLine("\n[Warnings]\n${r.warnings}")
                        if (r.errors.isNotBlank()) appendLine("\n[Errors]\n${r.errors}")
                        if (r.skippedOperations.isNotBlank()) appendLine("\n[Skipped]\n${r.skippedOperations}")
                    }

                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(r.operationName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                PillBadge(
                                    text = if (r.isSuccess) "SUCCESS" else "ISSUES",
                                    containerColor = if (r.isSuccess) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    contentColor = if (r.isSuccess) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                text = formatted,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("APK Agent Pro Report", formatted))
                                        Toast.makeText(
                                            context,
                                            if (isAr) "تم نسخ التقرير بالكامل" else "Report copied to clipboard",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                    modifier = Modifier.testTag("copy_report_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null)
                                    Text(" COPY REPORT")
                                }
                                OutlinedButton(
                                    onClick = { onExportReport(r.operationName, formatted) },
                                    modifier = Modifier.testTag("export_report_button")
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null)
                                    Text(" .TXT")
                                }
                                IconButton(onClick = { onDeleteReport(r.id) }) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
