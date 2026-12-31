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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.model.CapabilityProbeReport
import com.example.engine.ApkVerificationResult
import com.example.engine.DependencyStatus
import com.example.engine.FindingSeverity
import com.example.engine.OperationIntent
import com.example.engine.SecurityFinding
import com.example.engine.SignatureAction
import com.example.engine.SignatureDecisionResult
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors

@Composable
fun SignatureSecurityScreen(
    language: AppLanguage,
    activeTargetName: String,
    signatureDecision: SignatureDecisionResult?,
    apkVerification: ApkVerificationResult? = null,
    capabilityProbe: CapabilityProbeReport? = null,
    securityFindings: List<SecurityFinding>,
    onBack: () -> Unit,
    onRunAudit: (OperationIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current
    var selectedIntent by remember { mutableStateOf(OperationIntent.ANALYSIS_ONLY) }

    LaunchedEffect(selectedIntent) {
        onRunAudit(selectedIntent)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "سياسة التوقيع والأمان الدفاعي" else "Signature & Security Audit",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Operating modes honesty strip (Phase 5 & 9)
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semantic.statusInfoBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "MODE_A: ACTIVE • MODE_B: ACTIVE • ROOTED_ANDROID_13_LAB: NOT AVAILABLE",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = semantic.statusInfo,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Operation intent switcher to test Phase 7 conditional signing rules
            item {
                WarmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${if (isAr) "نوع العملية للهدف:" else "Operation Intent:"} $activeTargetName",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedIntent == OperationIntent.ANALYSIS_ONLY,
                                onClick = { selectedIntent = OperationIntent.ANALYSIS_ONLY },
                                label = { Text(if (isAr) "تحليل فقط" else "Analysis Only") }
                            )
                            FilterChip(
                                selected = selectedIntent == OperationIntent.CONTENT_MODIFICATION,
                                onClick = { selectedIntent = OperationIntent.CONTENT_MODIFICATION },
                                label = { Text(if (isAr) "تعديل محتوى" else "Modified APK") }
                            )
                        }
                    }
                }
            }

            // Real apksig Cryptographic Verification Card (distinct cert vs public-key SHA-256)
            apkVerification?.let { v ->
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("apksig Verification (Apache-2.0)", style = MaterialTheme.typography.titleSmall)
                                PillBadge(
                                    text = if (v.isVerified) "VERIFIED" else "FAILED",
                                    containerColor = (if (v.isVerified) semantic.statusSuccess else MaterialTheme.colorScheme.error).copy(alpha = 0.14f),
                                    contentColor = if (v.isVerified) semantic.statusSuccess else MaterialTheme.colorScheme.error
                                )
                            }
                            Text(
                                text = v.toSummaryText(),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Live Capability Probe Card (A-E)
            capabilityProbe?.let { probe ->
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isAr) "قدرات التوقيع وإعادة البناء (A–E)" else "Signing & Rebuild Capabilities (A–E)",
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

            // Signature Decision Result Card
            signatureDecision?.let { decision ->
                item {
                    val actionColor = when (decision.signatureAction) {
                        SignatureAction.PRESERVED_ORIGINAL,
                        SignatureAction.RESIGNED_WITH_ORIGINAL_IDENTITY -> MaterialTheme.colorScheme.secondary
                        SignatureAction.RESIGNED_WITH_NEW_IDENTITY -> semantic.statusWarning
                        SignatureAction.BLOCKED -> MaterialTheme.colorScheme.error
                    }
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("SIGNATURE_ACTION", style = MaterialTheme.typography.titleSmall)
                                PillBadge(
                                    text = decision.signatureAction.label,
                                    containerColor = actionColor.copy(alpha = 0.14f),
                                    contentColor = actionColor
                                )
                            }
                            Text(decision.summary, style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "Installable: ${decision.installable} • Identity Changed: ${decision.identityChanged}\nOriginal Cert: ${decision.originalCertFingerprint?.take(28) ?: "UNAVAILABLE"}",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (decision.installationConsequences.isNotEmpty()) {
                                Text(
                                    text = if (isAr) "آثار التثبيت والتحديث:" else "Installation Consequences:",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                decision.installationConsequences.forEach {
                                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // Signature Dependency Findings
                item {
                    Text(
                        text = if (isAr) "تحليل الاعتماديات على التوقيع" else "Signature Dependency Analysis",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                items(decision.dependencyFindings, key = { it.category }) { dep ->
                    val badgeColor = when (dep.status) {
                        DependencyStatus.CONFIRMED -> MaterialTheme.colorScheme.error
                        DependencyStatus.POTENTIAL -> semantic.statusWarning
                        DependencyStatus.NONE_DETECTED -> semantic.statusSuccess
                        DependencyStatus.NOT_VERIFIABLE -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(dep.category, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Spacer(modifier = Modifier.width(6.dp))
                                PillBadge(
                                    text = dep.status.name,
                                    containerColor = badgeColor.copy(alpha = 0.14f),
                                    contentColor = badgeColor
                                )
                            }
                            Text(dep.evidence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // Defensive Security Review Findings (Phase 10)
            item {
                Text(
                    text = if (isAr) "الفحص الأمني الدفاعي (${securityFindings.size})" else "Defensive Security Findings (${securityFindings.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(securityFindings, key = { "${it.title}_${it.evidence}" }) { f ->
                val sevColor = when (f.severity) {
                    FindingSeverity.HIGH -> MaterialTheme.colorScheme.error
                    FindingSeverity.MEDIUM -> semantic.statusWarning
                    FindingSeverity.LOW -> semantic.statusInfo
                    FindingSeverity.INFO -> semantic.statusSuccess
                }
                WarmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(f.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                            PillBadge(
                                text = f.severity.name,
                                containerColor = sevColor.copy(alpha = 0.14f),
                                contentColor = sevColor
                            )
                        }
                        Text(f.evidence, style = MaterialTheme.typography.bodySmall)
                        Text(f.recommendation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Button(
                    onClick = { onRunAudit(selectedIntent) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isAr) "إعادة الفحص الفعلي" else "Re-run Audit")
                }
            }
        }
    }
}
