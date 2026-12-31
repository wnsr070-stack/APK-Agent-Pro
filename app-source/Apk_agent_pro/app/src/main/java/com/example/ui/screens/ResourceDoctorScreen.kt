package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.ResourceDoctorReport
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun ResourceDoctorScreen(
    language: AppLanguage,
    activeTargetName: String,
    hasActiveApk: Boolean,
    report: ResourceDoctorReport?,
    isInspecting: Boolean,
    onInspect: () -> Unit,
    onImportApk: () -> Unit,
    onBack: () -> Unit
) {
    val isAr = language == AppLanguage.ARABIC
    var query by remember(report) { mutableStateOf("") }
    val resources = report?.table?.resources.orEmpty()
    val filteredResources = remember(resources, query) {
        if (query.isBlank()) resources else resources.filter { entry ->
            val term = query.trim().lowercase()
            entry.entryName.lowercase().contains(term) || entry.typeName.lowercase().contains(term) ||
                entry.value.lowercase().contains(term) || "0x${entry.resourceId.toString(16)}".contains(term)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = if (isAr) "رجوع" else "Back")
                Text(if (isAr) "رجوع" else "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(if (isAr) "Resource Doctor" else "Resource Doctor", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(if (isAr) "تحليل جدول موارد APK والقيم والمراجع" else "Decode APK resource tables, values and references", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (isAr) "ملف التحليل الحالي" else "Current analysis target", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(activeTargetName, style = MaterialTheme.typography.bodyMedium)
                        if (isInspecting) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator()
                                Text(if (isAr) "جاري فك وتحليل جدول الموارد..." else "Decoding and auditing resource table…")
                            }
                        } else {
                            Button(onClick = onInspect, enabled = hasActiveApk, modifier = Modifier.fillMaxWidth()) {
                                Text(if (isAr) "ابدأ فحص الموارد" else "Inspect APK resources")
                            }
                        }
                        if (!hasActiveApk) {
                            Text(if (isAr) "استورد APK أولاً لتشغيل الفحص." else "Import an APK first to run the inspection.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = onImportApk) { Text(if (isAr) "استيراد APK" else "Import APK") }
                        }
                    }
                }
            }
            if (report != null) {
                val references = report.table?.references.orEmpty()
                item {
                    Card(shape = RoundedCornerShape(18.dp)) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (isAr) "ملخص الفحص" else "Inspection summary", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("APK: ${report.apkName}", style = MaterialTheme.typography.bodySmall)
                            val table = report.table
                            Text(
                                text = if (!report.tableFound) "TABLE_NOT_FOUND" else if (table?.valid == true) "RESOURCE_TABLE_VALID" else "RESOURCE_TABLE_INVALID",
                                color = if (table?.valid == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold
                            )
                            Text("Packages: ${table?.packages?.size ?: 0}  •  Resources: ${table?.uniqueResourceCount ?: 0}  •  Decoded values: ${table?.resources?.size ?: 0}")
                            Text("References: ${table?.references?.size ?: 0}  •  Strings: ${table?.stringCount ?: 0}  •  Type specs: ${table?.typeSpecCount ?: 0}  •  Configs: ${table?.typeCount ?: 0}")
                            Text("res/ files: ${report.resourceFileCount}  •  Directories: ${report.resourceDirectories.size}")
                            table?.packages?.forEach { pkg ->
                                Text("Package 0x${pkg.packageId.toString(16)}  ${pkg.name}", fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                            }
                        }
                    }
                }
                if (report.errors.isNotEmpty()) {
                    item { FindingCard(title = if (isAr) "أخطاء" else "Errors", findings = report.errors, error = true) }
                }
                if (report.warnings.isNotEmpty()) {
                    item { FindingCard(title = if (isAr) "تحذيرات" else "Warnings", findings = report.warnings, error = false) }
                }
                item {
                    Text(if (isAr) "القيم والموارد المفكوكة" else "Decoded resources and values", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        label = { Text(if (isAr) "بحث بالاسم أو النوع أو القيمة أو Resource ID" else "Search name, type, value or resource ID") }
                    )
                    Text("Showing ${filteredResources.size} of ${resources.size} decoded values", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(filteredResources.take(500), key = { "${it.resourceId}:${it.configuration}:${it.value}" }) { entry ->
                    Card(shape = RoundedCornerShape(14.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("${entry.typeName}/${entry.entryName}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("ID: 0x${entry.resourceId.toString(16).padStart(8, '0')}  •  ${entry.configuration}", fontFamily = JetBrainsMonoFamily, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(entry.value, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp)
                            if (entry.isComplex) Text(if (isAr) "قيمة مركبة" else "Complex map value", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (filteredResources.isEmpty()) {
                    item { Text(if (isAr) "لا توجد قيم مطابقة للبحث." else "No matching decoded values.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (references.isNotEmpty()) {
                    item {
                        Text(if (isAr) "خريطة مراجع الموارد" else "Resource reference graph", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    items(references.take(300)) { reference ->
                        Card(shape = RoundedCornerShape(12.dp)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                                Text("0x${reference.fromResourceId.toString(16)}  →  0x${reference.toResourceId.toString(16)}", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                                Text(reference.kind, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                item {
                    Text(if (isAr) "مجلدات الموارد" else "Resource directories", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    report.resourceDirectories.forEach { (directory, count) ->
                        Text("$directory  •  $count files", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun FindingCard(title: String, findings: List<String>, error: Boolean) {
    Card(shape = RoundedCornerShape(16.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
            findings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}
