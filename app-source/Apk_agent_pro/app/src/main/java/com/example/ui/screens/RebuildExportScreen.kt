package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.HashUtils
import com.example.data.local.BuildRecordEntity
import com.example.engine.BuildActionResult
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors

@Composable
fun RebuildExportScreen(
    language: AppLanguage,
    activeTargetName: String,
    hasActiveArchive: Boolean,
    isBuilding: Boolean,
    lastResult: BuildActionResult?,
    buildHistory: List<BuildRecordEntity>,
    smaliBuildSummary: String? = null,
    repackSignSummary: String? = null,
    onAssembleWorkspaceSmali: () -> Unit = {},
    onRepackAndSignWithKeystore: () -> Unit = {},
    onBack: () -> Unit,
    onValidateWorkspace: () -> Unit,
    onExportWorkspaceZip: () -> Unit,
    onExportActiveApk: () -> Unit,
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
            title = if (isAr) "إعادة البناء والتوقيع والتصدير" else "Rebuild, Sign & Export",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semantic.statusInfoBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (isAr)
                            "مدمج فعلياً على الجهاز: تجميع Smali→DEX عبر Google Smali 3.0.9 مع التحقق بـ dexlib2، وإعادة حزم نسخة APK وإزالة التواقيع القديمة وتوقيعها بـ apksig (v1/v2/v3) بمفتاح keystore مصرح به. تجميع Kotlin/Gradle الكامل يتطلب بيئة SDK/JDK خارجية."
                        else
                            "Real on-device engines: Google Smali 3.0.9 → DEX assembly with dexlib2 validation, plus copy-only APK repack, signature stripping, alignment & apksig (v1/v2/v3) signing with an authorized keystore. Full Kotlin/Gradle/aapt2 resource compilation requires a host SDK toolchain.",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.statusInfo,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            item {
                WarmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "${if (isAr) "الهدف النشط:" else "Active Target:"} $activeTargetName",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (isBuilding) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                        } else {
                            Button(
                                onClick = onValidateWorkspace,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isAr) "التحقق من سلامة المشروع وXML" else "Validate Project & XML")
                            }
                            Button(
                                onClick = onAssembleWorkspaceSmali,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isAr) "تجميع ملفات Smali إلى DEX والتحقق (smali 3.0.9)" else "Assemble Workspace Smali → DEX (3.0.9)")
                            }
                            OutlinedButton(
                                onClick = onRepackAndSignWithKeystore,
                                enabled = hasActiveArchive,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isAr) "إعادة حزم وتوقيع نسخة APK (apksig + Keystore)" else "Repack & Sign APK Copy (apksig + Keystore)")
                            }
                            Button(
                                onClick = onExportWorkspaceZip,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isAr) "حزم وتصدير مساحة العمل (ZIP) إلى Downloads" else "Package & Export Workspace ZIP to Downloads")
                            }
                            OutlinedButton(
                                onClick = onExportActiveApk,
                                enabled = hasActiveArchive,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isAr) "تصدير ملف APK المقروء إلى Downloads" else "Export Source APK to Downloads")
                            }
                        }
                    }
                }
            }

            if (!smaliBuildSummary.isNullOrBlank()) {
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = smaliBuildSummary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            if (!repackSignSummary.isNullOrBlank()) {
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = repackSignSummary,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            lastResult?.let { res ->
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(if (isAr) "آخر نتيجة" else "Latest Result", style = MaterialTheme.typography.titleSmall)
                                PillBadge(
                                    text = res.status,
                                    containerColor = if (res.success) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    contentColor = if (res.success) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.error
                                )
                            }
                            if (res.outputPath.isNotBlank()) {
                                Text("Path: ${res.outputPath}", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                            }
                            if (res.sha256.isNotBlank()) {
                                Text("SHA-256: ${res.sha256}", fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                            }
                            res.logs.forEach { Text(it, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp) }
                            res.warnings.forEach { Text("⚠ $it", style = MaterialTheme.typography.labelSmall, color = semantic.statusWarning) }
                            res.errors.forEach { Text("✖ $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }

            if (buildHistory.isNotEmpty()) {
                item {
                    Text(
                        text = if (isAr) "سجل العمليات" else "Build History",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(buildHistory, key = { it.id }) { b ->
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${b.projectName} (${b.buildType})", style = MaterialTheme.typography.titleSmall)
                                PillBadge(
                                    text = b.status,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("${HashUtils.formatFileSize(b.outputSizeBytes)} • ${b.outputPath}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
