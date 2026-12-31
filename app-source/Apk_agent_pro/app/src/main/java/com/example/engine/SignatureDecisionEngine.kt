package com.example.engine

import com.example.domain.model.ApkAnalysisReport
import java.util.Locale

enum class SignatureAction(val label: String) {
    PRESERVED_ORIGINAL("PRESERVED_ORIGINAL"),
    RESIGNED_WITH_ORIGINAL_IDENTITY("RESIGNED_WITH_ORIGINAL_IDENTITY"),
    RESIGNED_WITH_NEW_IDENTITY("RESIGNED_WITH_NEW_IDENTITY"),
    BLOCKED("BLOCKED")
}

enum class DependencyStatus {
    CONFIRMED,
    POTENTIAL,
    NONE_DETECTED,
    NOT_VERIFIABLE
}

enum class OperationIntent {
    ANALYSIS_ONLY,
    EXTRACTION_ONLY,
    COMPARISON_ONLY,
    CONTENT_MODIFICATION
}

data class SignatureDependencyFinding(
    val category: String,
    val status: DependencyStatus,
    val evidence: String
)

data class SignatureDecisionResult(
    val operationIntent: OperationIntent,
    val contentsModified: Boolean,
    val resignRequired: Boolean,
    val originalSignatureValid: Boolean?,
    val originalCertFingerprint: String?,
    val originalPrivateKeyAvailable: Boolean,
    val newIdentityAuthorized: Boolean,
    val signingToolAvailable: Boolean,
    val signatureAction: SignatureAction,
    val finalCertFingerprint: String?,
    val identityChanged: Boolean,
    val installable: Boolean,
    val dependencyFindings: List<SignatureDependencyFinding>,
    val installationConsequences: List<String>,
    val summary: String
) {
    fun toReportBlock(): String = buildString {
        appendLine("SIGNATURE_ACTION: ${signatureAction.label}")
        appendLine("Operation Intent: ${operationIntent.name}")
        appendLine("Contents Modified: $contentsModified")
        appendLine("Resign Required: $resignRequired")
        appendLine("Original Signature Valid: ${originalSignatureValid ?: "NOT_VERIFIABLE"}")
        appendLine("Original Cert SHA-256: ${originalCertFingerprint ?: "UNAVAILABLE"}")
        appendLine("Original Private Key Available: $originalPrivateKeyAvailable")
        appendLine("Final Cert SHA-256: ${finalCertFingerprint ?: "NONE"}")
        appendLine("Signing Identity Changed: $identityChanged")
        appendLine("Output Installable: $installable")
        appendLine("\n[Signature Dependency Analysis]")
        dependencyFindings.forEach {
            appendLine("- [${it.status.name}] ${it.category}: ${it.evidence}")
        }
        if (installationConsequences.isNotEmpty()) {
            appendLine("\n[Installation Consequences]")
            installationConsequences.forEach { appendLine("- $it") }
        }
    }
}

/**
 * Phase 7: Intelligent Signature Preservation & Conditional APK Resigning Engine.
 * Determines whether resigning is needed, never claims original identity preservation
 * without the original private signing key, analyzes certificate dependencies honestly,
 * and explains installation/update consequences clearly.
 */
object SignatureDecisionEngine {

    fun evaluate(
        intent: OperationIntent,
        originalSignatureValid: Boolean?,
        originalCertFingerprint: String?,
        originalPrivateKeyAvailable: Boolean,
        originalKeyMatchesFingerprint: Boolean = false,
        newIdentityAuthorized: Boolean = false,
        newCertFingerprint: String? = null,
        signingToolAvailable: Boolean = false,
        dependencyFindings: List<SignatureDependencyFinding> = emptyList()
    ): SignatureDecisionResult {
        val contentsModified = intent == OperationIntent.CONTENT_MODIFICATION

        // CASE 1: Read-only operation — ALWAYS preserve original APK & signature
        if (!contentsModified) {
            val statusNote = when (originalSignatureValid) {
                true -> "Original APK signature verified valid and preserved untouched."
                false -> "Original APK signature verification failed (invalid/corrupted); no resigning performed."
                null -> "Original APK signature could not be verified in this context; original file left untouched."
            }
            return SignatureDecisionResult(
                operationIntent = intent,
                contentsModified = false,
                resignRequired = false,
                originalSignatureValid = originalSignatureValid,
                originalCertFingerprint = originalCertFingerprint,
                originalPrivateKeyAvailable = originalPrivateKeyAvailable,
                newIdentityAuthorized = false,
                signingToolAvailable = signingToolAvailable,
                signatureAction = SignatureAction.PRESERVED_ORIGINAL,
                finalCertFingerprint = originalCertFingerprint,
                identityChanged = false,
                installable = originalSignatureValid == true,
                dependencyFindings = dependencyFindings,
                installationConsequences = listOf("No resigning performed; original installation/update compatibility is unchanged."),
                summary = statusNote
            )
        }

        // CASE 2: Content modified + authorized original private signing key available & verified
        if (originalPrivateKeyAvailable && originalKeyMatchesFingerprint && signingToolAvailable) {
            return SignatureDecisionResult(
                operationIntent = intent,
                contentsModified = true,
                resignRequired = true,
                originalSignatureValid = originalSignatureValid,
                originalCertFingerprint = originalCertFingerprint,
                originalPrivateKeyAvailable = true,
                newIdentityAuthorized = newIdentityAuthorized,
                signingToolAvailable = true,
                signatureAction = SignatureAction.RESIGNED_WITH_ORIGINAL_IDENTITY,
                finalCertFingerprint = originalCertFingerprint,
                identityChanged = false,
                installable = true,
                dependencyFindings = dependencyFindings,
                installationConsequences = listOf(
                    "Original signing identity matched via authorized private signing key.",
                    "In-place update compatibility is preserved when versionCode >= installed version."
                ),
                summary = "Resigned using the authorized original signing identity; certificate fingerprint matches original."
            )
        }

        // CASE 3: Content modified + original private key unavailable + new identity authorized + signing tool ready
        if (!originalPrivateKeyAvailable && newIdentityAuthorized && signingToolAvailable && !newCertFingerprint.isNullOrBlank()) {
            val changed = !compareFingerprints(originalCertFingerprint, newCertFingerprint)
            return SignatureDecisionResult(
                operationIntent = intent,
                contentsModified = true,
                resignRequired = true,
                originalSignatureValid = originalSignatureValid,
                originalCertFingerprint = originalCertFingerprint,
                originalPrivateKeyAvailable = false,
                newIdentityAuthorized = true,
                signingToolAvailable = true,
                signatureAction = SignatureAction.RESIGNED_WITH_NEW_IDENTITY,
                finalCertFingerprint = newCertFingerprint,
                identityChanged = changed,
                installable = true,
                dependencyFindings = dependencyFindings,
                installationConsequences = changedIdentityConsequences(),
                summary = "Original private key is unavailable. Resigned with a new authorized signing identity; identity changed."
            )
        }

        // CASE 4: Signing impossible (missing tool, unauthorized, or missing new cert)
        val reason = when {
            !signingToolAvailable -> "No compatible APK signing tool is available in this runtime environment."
            originalPrivateKeyAvailable && !originalKeyMatchesFingerprint ->
                "Provided private key does not match the original APK certificate fingerprint."
            else -> "New signing identity is not authorized."
        }
        return SignatureDecisionResult(
            operationIntent = intent,
            contentsModified = true,
            resignRequired = true,
            originalSignatureValid = originalSignatureValid,
            originalCertFingerprint = originalCertFingerprint,
            originalPrivateKeyAvailable = originalPrivateKeyAvailable,
            newIdentityAuthorized = newIdentityAuthorized,
            signingToolAvailable = signingToolAvailable,
            signatureAction = SignatureAction.BLOCKED,
            finalCertFingerprint = null,
            identityChanged = false,
            installable = false,
            dependencyFindings = dependencyFindings,
            installationConsequences = listOf(
                "Output is NOT installable because a valid signature could not be produced.",
                "Original APK and backup remain preserved untouched.",
                "Never attempt to install an unsigned or unverified modified package."
            ),
            summary = "Signing blocked: $reason"
        )
    }

    fun compareFingerprints(original: String?, candidate: String?): Boolean {
        if (original.isNullOrBlank() || candidate.isNullOrBlank()) return false
        val normA = original.replace(":", "").trim().lowercase(Locale.US)
        val normB = candidate.replace(":", "").trim().lowercase(Locale.US)
        return normA == normB
    }

    fun changedIdentityConsequences(): List<String> = listOf(
        "Android normally blocks updating an existing app under the same package name when the signing certificate differs.",
        "Uninstalling the original app may be required before installing the re-signed APK.",
        "WARNING: Uninstalling the original app may permanently delete its local application data.",
        "Data preservation is NOT guaranteed. Do not uninstall without explicit user confirmation.",
        "Any original certificate-bound APIs, Play Integrity checks, or signature permissions may fail."
    )

    /**
     * Static signature dependency analysis based on real inspected APK metadata & source hints.
     * Never claims absence of a detected check proves zero signing dependency exists.
     */
    fun analyzeDependencies(
        report: ApkAnalysisReport?,
        workspaceTextSamples: List<String> = emptyList()
    ): List<SignatureDependencyFinding> {
        val findings = mutableListOf<SignatureDependencyFinding>()
        if (report == null) {
            findings.add(
                SignatureDependencyFinding(
                    "APK Metadata",
                    DependencyStatus.NOT_VERIFIABLE,
                    "No APK report loaded yet. Import an APK to evaluate signing dependencies."
                )
            )
            return findings
        }

        val combinedText = workspaceTextSamples.joinToString("\n").lowercase(Locale.US)
        val permNames = report.permissions.map { it.name.lowercase(Locale.US) }

        // 1. Signature permissions
        val hasSigPerm = permNames.any { it.contains("permission.") && (it.contains("signature") || it.contains("billing") || it.contains("check_license")) }
        findings.add(
            SignatureDependencyFinding(
                "Signature / Licensing Permissions",
                if (hasSigPerm) DependencyStatus.POTENTIAL else DependencyStatus.NONE_DETECTED,
                if (hasSigPerm) "Sensitive billing/license/signature-scoped permissions detected in manifest."
                else "No obvious licensing/signature-bound permission names detected (not proof of absence)."
            )
        )

        // 2. Google Play Integrity / SafetyNet
        val playIntegrityHint = combinedText.contains("integrity") || combinedText.contains("safetynet") ||
            report.detectedFrameworks.any { it.contains("Unity", true) }
        findings.add(
            SignatureDependencyFinding(
                "Google Play Integrity / Attestation",
                if (playIntegrityHint) DependencyStatus.POTENTIAL else DependencyStatus.NOT_VERIFIABLE,
                if (playIntegrityHint) "Integrity/attestation keywords or game engine patterns detected; resigning may fail server checks."
                else "Full DEX bytecode scan unavailable on-device; Play Integrity cannot be ruled out."
            )
        )

        // 3. Certificate-bound auth & API keys (Firebase / Google Maps / OAuth)
        val authBoundHint = combinedText.contains("firebase") || combinedText.contains("google_api_key") ||
            combinedText.contains("oauth") || combinedText.contains("getsigninginfo") || combinedText.contains("signatures")
        findings.add(
            SignatureDependencyFinding(
                "Certificate-Bound Auth & APIs",
                if (authBoundHint) DependencyStatus.POTENTIAL else DependencyStatus.NOT_VERIFIABLE,
                if (authBoundHint) "References to OAuth/Firebase/Google API or signingInfo APIs found in inspected workspace files."
                else "External server-side SHA-1/SHA-256 allowlists cannot be verified statically."
            )
        )

        // 4. Runtime signature check APIs
        val runtimeCheck = combinedText.contains("packagemanager.get_signatures") ||
            combinedText.contains("get_signing_certificates") ||
            combinedText.contains("apkcontentssigners")
        findings.add(
            SignatureDependencyFinding(
                "Runtime Certificate Verification",
                if (runtimeCheck) DependencyStatus.CONFIRMED else DependencyStatus.NOT_VERIFIABLE,
                if (runtimeCheck) "Confirmed runtime signing-certificate inspection API reference in readable workspace code."
                else "Requires full DEX/Smali decompilation to confirm or rule out runtime checks."
            )
        )

        // 5. Update & installation compatibility
        findings.add(
            SignatureDependencyFinding(
                "Update & Installation Compatibility",
                if (report.signatureSha256 != null) DependencyStatus.CONFIRMED else DependencyStatus.NOT_VERIFIABLE,
                if (report.signatureSha256 != null)
                    "Original cert fingerprint recorded (${report.signatureSha256.take(18)}…). Any different key breaks in-place updates."
                else "Original signing certificate unavailable for comparison."
            )
        )

        return findings
    }
}
