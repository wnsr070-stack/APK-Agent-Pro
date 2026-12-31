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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.CapabilityClass
import com.example.domain.model.CapabilityProbeReport
import com.example.engine.ApkEngineDescriptor
import com.example.engine.RepoToolEntry
import com.example.engine.ToolInstallStatus
import com.example.engine.VirtualLabStatus
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.engine.GuestProfile

@Composable
fun ToolRepoLabScreen(
    language: AppLanguage,
    virtualLabStatus: VirtualLabStatus?,
    capabilityProbe: CapabilityProbeReport?,
    toolCatalog: List<RepoToolEntry>,
    engineDescriptors: List<ApkEngineDescriptor> = emptyList(),
    guestProfiles: List<GuestProfile> = emptyList(),
    guestLogs: List<String> = emptyList(),
    activeTransport: String = "QEMU_KVM",
    lastToolActionMessage: String? = null,
    onSelectTransport: (String) -> Unit = {},
    onGuestAction: (String) -> Unit = {},
    onCreateGuestProfile: (name: String, api: Int, transport: String) -> Unit = { _, _, _ -> },
    onRunToolSelfTest: (String) -> Unit = {},
    onUninstallTool: (String) -> Unit = {},
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current
    var newProfileName by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "مستودع الأدوات والمختبر الافتراضي" else "Tool Repository & Virtual Lab",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Virtual Android Lab Controller Card
            virtualLabStatus?.let { lab ->
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isAr) "المختبر الافتراضي (Android Guest Lab)" else "Virtual Android Lab",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                PillBadge(
                                    text = lab.guestLabStatus,
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = activeTransport == "QEMU_KVM",
                                    onClick = { onSelectTransport("QEMU_KVM") },
                                    label = { Text("QEMU/KVM") }
                                )
                                FilterChip(
                                    selected = activeTransport == "ADB_BRIDGE",
                                    onClick = { onSelectTransport("ADB_BRIDGE") },
                                    label = { Text("ADB Bridge") }
                                )
                            }
                            Text(lab.summary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "Host Android ${lab.hostAndroidVersion} (API ${lab.hostApiLevel})\nABIs: ${lab.supportedAbis.joinToString(", ")}\nsu present: ${lab.hostSuBinaryPresent} | Host Root Verified: ${lab.hostRootVerified}\nGuest Root Verified: ${lab.guestRootVerified} | Transport: $activeTransport" +
                                    (lab.preflight?.let { "\nPreflight: RAM=${it.availableRamMb}MB | Disk=${it.availableDiskMb}MB | KVM=${it.kvmPresent} | QEMU=${it.qemuPresent}\n${it.reason}" } ?: ""),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(onClick = { onGuestAction("start") }) { Text(if (isAr) "تشغيل" else "Start") }
                                OutlinedButton(onClick = { onGuestAction("stop") }) { Text(if (isAr) "إيقاف" else "Stop") }
                                OutlinedButton(onClick = { onGuestAction("restart") }) { Text(if (isAr) "إعادة" else "Restart") }
                                OutlinedButton(onClick = { onGuestAction("install_apk") }) { Text(if (isAr) "تثبيت APK" else "Install APK") }
                                OutlinedButton(onClick = { onGuestAction("processes") }) { Text(if (isAr) "العمليات" else "Processes") }
                                OutlinedButton(onClick = { onGuestAction("storage") }) { Text(if (isAr) "التخزين" else "Storage") }
                                OutlinedButton(onClick = { onGuestAction("logs") }) { Text(if (isAr) "السجلات" else "Logs") }
                                Button(
                                    onClick = { onGuestAction("verify_root") },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                                ) {
                                    Text(if (isAr) "فحص Root" else "Verify Root")
                                }
                            }
                            if (guestProfiles.isNotEmpty()) {
                                Text(
                                    text = "Profiles: " + guestProfiles.joinToString(" • ") { "${it.name} (API ${it.apiLevel}, ${it.transport})" },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                androidx.compose.material3.OutlinedTextField(
                                    value = newProfileName,
                                    onValueChange = { newProfileName = it },
                                    label = { Text(if (isAr) "اسم بيئة ضيف جديدة" else "New Guest Profile") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(onClick = {
                                    onCreateGuestProfile(newProfileName.ifBlank { "Android 13 Lab" }, 33, activeTransport)
                                    newProfileName = ""
                                }) {
                                    Text(if (isAr) "إضافة" else "Add")
                                }
                            }
                            if (guestLogs.isNotEmpty()) {
                                Text(
                                    text = guestLogs.takeLast(6).joinToString("\n"),
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 9.sp,
                                    lineHeight = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (!lastToolActionMessage.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = semantic.statusInfoBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = lastToolActionMessage,
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = semantic.statusInfo,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Live Capability Classification A-E Probe
            capabilityProbe?.let { probe ->
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = if (isAr) "فحص القدرات الفعلية (A–E)" else "Live Capability Probe (A–E)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = probe.toSummaryLines().joinToString("\n"),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Capability Legend
            item {
                Text(
                    text = if (isAr) "تصنيف القدرات (A–E)" else "Capability Classification Legend",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semantic.statusInfoBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CapabilityClass.entries.forEach { cls ->
                            Text(
                                text = "${cls.label}: ${cls.description}",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.statusInfo
                            )
                        }
                    }
                }
            }

            // Hybrid Engine Registry (Classes 1-3)
            if (engineDescriptors.isNotEmpty()) {
                item {
                    Text(
                        text = if (isAr) "سجل المحركات الهجين (${engineDescriptors.size})" else "Hybrid Engine Registry (${engineDescriptors.size})",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(engineDescriptors, key = { "eng_${it.id}" }) { eng ->
                    val badgeColor = if (eng.available) semantic.statusSuccess else MaterialTheme.colorScheme.error
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(eng.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                                Spacer(modifier = Modifier.width(6.dp))
                                PillBadge(
                                    text = eng.testStatus,
                                    containerColor = badgeColor.copy(alpha = 0.14f),
                                    contentColor = badgeColor
                                )
                            }
                            Text(
                                text = "${eng.executionClass.label} • ${eng.license} • ${eng.version}\n${eng.runtimeRequirements}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 9.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Open-Source Tool Repository
            item {
                Text(
                    text = if (isAr) "مستودع الأدوات مفتوحة المصدر (${toolCatalog.size})" else "Open-Source Tool Repository (${toolCatalog.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            items(toolCatalog, key = { it.id }) { tool ->
                val statusColor = when (tool.status) {
                    ToolInstallStatus.ENABLED, ToolInstallStatus.TESTED, ToolInstallStatus.INSTALLED, ToolInstallStatus.INTEGRATED, ToolInstallStatus.VERIFIED -> semantic.statusSuccess
                    ToolInstallStatus.TEST_ONLY, ToolInstallStatus.DOWNLOADED -> semantic.statusInfo
                    ToolInstallStatus.HOST_ONLY, ToolInstallStatus.DISCOVERED -> semantic.statusWarning
                    ToolInstallStatus.NOT_BUNDLED -> MaterialTheme.colorScheme.onSurfaceVariant
                    ToolInstallStatus.NOT_AVAILABLE, ToolInstallStatus.BLOCKED, ToolInstallStatus.FAILED -> MaterialTheme.colorScheme.error
                }
                WarmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${tool.name} (${tool.version})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            PillBadge(
                                text = tool.status.name,
                                containerColor = statusColor.copy(alpha = 0.14f),
                                contentColor = statusColor
                            )
                        }
                        Text(
                            text = "${tool.license} • ${tool.capabilityClass.label} • ${tool.supportedAbis} • minSdk ${tool.minSdk}\nSHA-256: ${tool.sha256.take(28)}${if (tool.sha256.length > 28) "…" else ""}",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(tool.integrityNote, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onRunToolSelfTest(tool.id) }) {
                                Text(if (isAr) "اختبار ذاتي" else "Self-Test")
                            }
                            if (tool.status == ToolInstallStatus.DOWNLOADED) {
                                androidx.compose.material3.TextButton(onClick = { onUninstallTool(tool.id) }) {
                                    Text(if (isAr) "إزالة" else "Remove", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = onRefresh,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isAr) "إعادة فحص البيئة والأدوات" else "Re-scan Environment & Tools")
                }
            }
        }
    }
}
