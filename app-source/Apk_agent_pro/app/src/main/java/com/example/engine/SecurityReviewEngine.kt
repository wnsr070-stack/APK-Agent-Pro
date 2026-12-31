package com.example.engine

import com.example.domain.model.ApkAnalysisReport

enum class FindingSeverity {
    HIGH, MEDIUM, LOW, INFO
}

data class SecurityFinding(
    val title: String,
    val severity: FindingSeverity,
    val evidence: String,
    val recommendation: String
)

/**
 * Phase 10: Defensive Static Security Review Engine.
 * Audits authorized APKs and workspace files for common misconfigurations,
 * sensitive permissions, cleartext/debug flags, ABI gaps, and hardcoded secret patterns.
 * Never logs or exposes full secret values.
 */
object SecurityReviewEngine {

    private val secretPatterns = listOf(
        "Private Key Block" to Regex("-----BEGIN (RSA |EC |DSA )?PRIVATE KEY-----"),
        "Possible API Key Assignment" to Regex("""(?i)(api[_-]?key|secret[_-]?key|auth[_-]?token)\s*[:=]\s*["'][A-Za-z0-9_\-]{16,}["']"""),
        "Possible Bearer Token" to Regex("""(?i)bearer\s+[A-Za-z0-9\-._~+/]{20,}=*"""),
        "Possible Google AI/Cloud Key" to Regex("""AIza[0-9A-Za-z\-_]{35}""")
    )

    fun audit(
        report: ApkAnalysisReport?,
        workspaceFiles: Map<String, String>
    ): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()

        if (report != null) {
            if (report.isDebuggable) {
                findings.add(
                    SecurityFinding(
                        title = "Debuggable Build Enabled",
                        severity = FindingSeverity.HIGH,
                        evidence = "android:debuggable=true on ${report.packageName}",
                        recommendation = "Disable debuggable flag before shipping release builds."
                    )
                )
            }

            val sensitivePerms = report.permissions.filter { it.isSensitive }
            if (sensitivePerms.isNotEmpty()) {
                findings.add(
                    SecurityFinding(
                        title = "Sensitive Permissions Requested (${sensitivePerms.size})",
                        severity = FindingSeverity.MEDIUM,
                        evidence = sensitivePerms.joinToString(", ") { it.shortName },
                        recommendation = "Verify least-privilege compliance and prefer zero-permission pickers (SAF / Photo Picker)."
                    )
                )
            }

            if (report.nativeLibs.isNotEmpty()) {
                val abis = report.nativeLibs.map { it.abiFolder }.distinct()
                val hasArm64 = abis.any { it.contains("arm64") }
                findings.add(
                    SecurityFinding(
                        title = if (hasArm64) "ARM64 Native Support Verified" else "Missing ARM64 Native Libraries",
                        severity = if (hasArm64) FindingSeverity.INFO else FindingSeverity.HIGH,
                        evidence = "ABIs detected: ${abis.joinToString(", ")}",
                        recommendation = if (hasArm64) "Native libraries satisfy 64-bit ARM64 requirements."
                        else "Include arm64-v8a builds for Google Play and modern Android 13 devices."
                    )
                )
            }

            if (report.dexFiles.any { !it.isValid }) {
                findings.add(
                    SecurityFinding(
                        title = "Corrupted or Non-Standard DEX Header",
                        severity = FindingSeverity.HIGH,
                        evidence = report.dexFiles.filter { !it.isValid }.joinToString { it.fileName },
                        recommendation = "Re-check archive integrity and avoid modifying invalid DEX files."
                    )
                )
            }

            if (report.targetSdk in 1..30) {
                findings.add(
                    SecurityFinding(
                        title = "Outdated targetSdk (${report.targetSdk})",
                        severity = FindingSeverity.MEDIUM,
                        evidence = "targetSdkVersion=${report.targetSdk}",
                        recommendation = "Upgrade targetSdk to 33+ for modern Android 13 security protections."
                    )
                )
            }
        }

        workspaceFiles.forEach { (path, content) ->
            val lower = content.lowercase()
            if (path.endsWith("AndroidManifest.xml", true)) {
                if (lower.contains("usescleartexttraffic=\"true\"")) {
                    findings.add(
                        SecurityFinding(
                            title = "Cleartext HTTP Traffic Allowed",
                            severity = FindingSeverity.MEDIUM,
                            evidence = "$path enables android:usesCleartextTraffic=\"true\"",
                            recommendation = "Set usesCleartextTraffic=\"false\" and enforce HTTPS."
                        )
                    )
                }
                if (lower.contains("allowbackup=\"true\"")) {
                    findings.add(
                        SecurityFinding(
                            title = "Auto Backup Enabled",
                            severity = FindingSeverity.LOW,
                            evidence = "$path sets android:allowBackup=\"true\"",
                            recommendation = "Confirm sensitive credentials are excluded via backup rules or disable backup."
                        )
                    )
                }
                val exportedMatches = Regex("""android:exported\s*=\s*"true"""").findAll(content).count()
                if (exportedMatches > 1) {
                    findings.add(
                        SecurityFinding(
                            title = "Multiple Exported Components ($exportedMatches)",
                            severity = FindingSeverity.INFO,
                            evidence = "$path declares $exportedMatches exported components",
                            recommendation = "Review each exported component for proper permission guards."
                        )
                    )
                }
            }

            secretPatterns.forEach { (label, regex) ->
                if (regex.containsMatchIn(content)) {
                    findings.add(
                        SecurityFinding(
                            title = label,
                            severity = FindingSeverity.HIGH,
                            evidence = "Match detected in $path (value redacted for safety)",
                            recommendation = "Remove hardcoded secrets and inject via secure build config or Android Keystore."
                        )
                    )
                }
            }
        }

        if (findings.isEmpty()) {
            findings.add(
                SecurityFinding(
                    title = "No Static Issues Detected",
                    severity = FindingSeverity.INFO,
                    evidence = "Inspected metadata and ${workspaceFiles.size} readable workspace files.",
                    recommendation = "Static checks do not replace runtime testing or full bytecode audits."
                )
            )
        }
        return findings.sortedBy { it.severity.ordinal }
    }
}
