package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.HashUtils
import com.example.domain.model.ApkAnalysisReport
import com.example.engine.DexInspectionResult
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors

@Composable
fun ApkAnalysisScreen(
    language: AppLanguage,
    report: ApkAnalysisReport?,
    isAnalyzing: Boolean,
    dexInspection: DexInspectionResult? = null,
    onRunDexlib2Inspection: () -> Unit = {},
    onDisassembleClass: (String) -> Unit = {},
    onBack: () -> Unit,
    onImportArchive: () -> Unit,
    onOpenInspector: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "تقرير تحليل APK" else "APK Analysis Toolkit",
            onBack = onBack,
            action = {
                androidx.compose.material3.TextButton(onClick = onImportArchive) {
                    Text(if (isAr) "استيراد" else "Import", color = MaterialTheme.colorScheme.secondary)
                }
            }
        )

        if (isAnalyzing) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
            }
        } else if (report == null) {
            Box(modifier = Modifier.padding(20.dp)) {
                EmptyStatePanel(
                    title = if (isAr) "لم يتم تحليل أي APK بعد" else "No APK analyzed yet",
                    subtitle = if (isAr) "اختر تطبيقاً مثبتاً أو استورد ملف APK/ZIP لبدء الفحص الفعلي." else "Pick an installed app or import an APK/ZIP to start real inspection.",
                    action = {
                        Button(
                            onClick = onImportArchive,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Text(if (isAr) "استيراد APK / ZIP" else "Import APK / ZIP")
                        }
                    }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Summary Card
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(report.sourceName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                PillBadge(
                                    text = report.sourceKind,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            Text("${if (isAr) "الحزمة:" else "Package:"} ${report.packageName}", style = MaterialTheme.typography.bodySmall)
                            Text("${if (isAr) "الإصدار:" else "Version:"} ${report.versionName} (${report.versionCode}) • SDK ${report.minSdk} → ${report.targetSdk}", style = MaterialTheme.typography.bodySmall)
                            Text("${if (isAr) "الحجم:" else "Size:"} ${HashUtils.formatFileSize(report.fileSizeBytes)} • ${report.entryCount} files", style = MaterialTheme.typography.bodySmall)
                            Text("Frameworks: ${report.detectedFrameworks.joinToString(", ")}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                            Text("SHA-256: ${report.sha256}", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            report.signatureSha256?.let {
                                Text("Cert SHA-256: ${it.take(36)}…", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(
                                onClick = onOpenInspector,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
                                Text(if (isAr) "فتح في Code Inspector" else "Open in Code Inspector")
                            }
                        }
                    }
                }

                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val audit = report.archiveSafety
                            Text(if (isAr) "سلامة أرشيف APK" else "APK Archive Safety",
                                style = MaterialTheme.typography.titleSmall)
                            if (audit == null) {
                                Text(if (isAr) "بيانات فحص الأرشيف غير متاحة." else "Archive safety data unavailable.",
                                    style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text((if (audit.isSafe) "SAFE" else "REVIEW REQUIRED") +
                                    " • " + audit.entryCount + " entries • " +
                                    HashUtils.formatFileSize(audit.totalUncompressedBytes),
                                    fontWeight = FontWeight.Bold,
                                    color = if (audit.isSafe) semantic.statusSuccess else MaterialTheme.colorScheme.error)
                                Text("Duplicates: ${audit.duplicateEntries.size} • Unsafe paths: ${audit.unsafePaths.size} • Oversized: ${audit.oversizedEntries.size} • High ratio: ${audit.extremeCompressionEntries.size}",
                                    fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                                (audit.duplicateEntries + audit.unsafePaths + audit.oversizedEntries +
                                    audit.extremeCompressionEntries).take(8).forEach { finding ->
                                    Text("• " + finding, fontFamily = JetBrainsMonoFamily, fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                // DEX Header Inspector
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("DEX Inspector (${report.dexFiles.size})", style = MaterialTheme.typography.titleSmall)
                            if (report.dexFiles.isEmpty()) {
                                Text(if (isAr) "لا توجد ملفات DEX." else "No DEX files found.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                report.dexFiles.forEach { d ->
                                    Text(
                                        text = "${d.fileName} • DEX v${d.magicVersion} (${if (d.isValid) "VALID" else d.integrityStatus})\nStrings: ${d.stringIdsSize} | Classes: ${d.classDefsSize} | Methods: ${d.methodIdsSize}\nSize match: ${d.declaredSizeMatchesEntry} | Tables: ${d.tableOffsetsValid} | Data: ${d.dataSectionValid}",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        color = if (d.isValid) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                    )
                                }
                                Button(
                                    onClick = onRunDexlib2Inspection,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                                ) {
                                    Text(if (isAr) "فحص عميق عبر dexlib2 3.0.9" else "Deep Inspect via dexlib2 3.0.9")
                                }
                                dexInspection?.let { dx ->
                                    if (dx.success) {
                                        Text(
                                            text = "dexlib2 OK (API ${dx.apiLevel}): ${dx.totalClasses} classes | ${dx.totalMethods} methods | ${dx.totalFields} fields",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = semantic.statusSuccess
                                        )
                                        dx.classes.take(15).forEach { cls ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "${cls.descriptor.substringAfterLast('/')} (${cls.methodCount}m)",
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 9.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                androidx.compose.material3.TextButton(onClick = { onDisassembleClass(cls.descriptor) }) {
                                                    Text(if (isAr) "تفكيك Smali" else "baksmali", fontSize = 10.sp)
                                                }
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "dexlib2 Error: ${dx.error}",
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Native ELF Inspector
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Native Libraries / ELF (${report.nativeLibs.size})", style = MaterialTheme.typography.titleSmall)
                            if (report.nativeLibs.isEmpty()) {
                                Text(if (isAr) "لا توجد مكتبات .so." else "No .so native libraries found.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                report.nativeLibs.take(25).forEach { elf ->
                                    Text(
                                        text = "${elf.abiFolder}/${elf.fileName} • ${elf.elfClass} ${elf.machineArch} (${HashUtils.formatFileSize(elf.sizeBytes)})",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Permissions Analyzer
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Permissions Analyzer (${report.permissions.size})", style = MaterialTheme.typography.titleSmall)
                            if (report.permissions.isEmpty()) {
                                Text(if (isAr) "لم يتم العثور على أذونات." else "No permissions reported.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                report.permissions.forEach { p ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(p.shortName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        PillBadge(
                                            text = if (p.isSensitive) "Sensitive" else "Normal",
                                            containerColor = if (p.isSensitive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = if (p.isSensitive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                (if (isAr) "مكوّنات Manifest" else "Manifest Components") +
                                    " (" + report.manifestComponents.size + ")",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (report.manifestComponents.isEmpty()) {
                                Text(
                                    if (isAr) "لم تُستخرج مكوّنات Manifest من PackageManager." else "No manifest components were returned by PackageManager.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                report.manifestComponents.take(60).forEach { component ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            component.componentType + " • " + component.className,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            "exported=" + component.exported + " • enabled=" + component.enabled +
                                                (component.permission?.let { " • permission=" + it } ?: "") +
                                                (component.processName?.let { " • process=" + it } ?: ""),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.sp,
                                            color = if (component.exported) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (report.manifestComponents.size > 60) {
                                    Text("Showing 60 of " + report.manifestComponents.size + " components.", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                // Honest Inspected vs Skipped breakdown
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (isAr) "ما تم فحصه فعلياً" else "Actually Inspected", style = MaterialTheme.typography.titleSmall, color = semantic.statusSuccess)
                            report.inspectedItems.forEach {
                                Text("✓ $it", style = MaterialTheme.typography.bodySmall)
                            }
                            if (report.issues.isNotEmpty()) {
                                Text(if (isAr) "المشكلات والتنبيهات" else "Warnings & Issues", style = MaterialTheme.typography.titleSmall, color = semantic.statusWarning, modifier = Modifier.padding(top = 6.dp))
                                report.issues.forEach {
                                    Text("⚠ $it", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (report.skippedItems.isNotEmpty()) {
                                Text(if (isAr) "ما تعذّر فحصه / تم تخطيه" else "Skipped / Unavailable", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                                report.skippedItems.forEach {
                                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
