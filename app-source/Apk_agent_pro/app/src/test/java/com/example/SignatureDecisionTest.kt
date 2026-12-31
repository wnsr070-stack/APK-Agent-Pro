package com.example

import com.example.domain.model.ApkAnalysisReport
import com.example.domain.model.DexInfo
import com.example.domain.model.ElfInfo
import com.example.domain.model.PermissionAnalysis
import com.example.engine.ApkCompareEngine
import com.example.engine.DependencyStatus
import com.example.engine.FindingSeverity
import com.example.engine.OperationIntent
import com.example.engine.SecurityReviewEngine
import com.example.engine.SignatureAction
import com.example.engine.SignatureDecisionEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SignatureDecisionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // --- 10 Mandatory Signature Decision Scenarios ---

    @Test
    fun scenario01_analysisOnly_preservesOriginal() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.ANALYSIS_ONLY,
            originalSignatureValid = true,
            originalCertFingerprint = "AA:BB:CC:DD",
            originalPrivateKeyAvailable = false,
            signingToolAvailable = false
        )
        assertEquals(SignatureAction.PRESERVED_ORIGINAL, result.signatureAction)
        assertFalse(result.contentsModified)
        assertFalse(result.resignRequired)
        assertFalse(result.identityChanged)
        assertTrue(result.installable)
        assertEquals("AA:BB:CC:DD", result.finalCertFingerprint)
    }

    @Test
    fun scenario02_extractionOnly_preservesOriginal() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.EXTRACTION_ONLY,
            originalSignatureValid = true,
            originalCertFingerprint = "11:22:33:44",
            originalPrivateKeyAvailable = false,
            signingToolAvailable = true
        )
        assertEquals(SignatureAction.PRESERVED_ORIGINAL, result.signatureAction)
        assertFalse(result.resignRequired)
        assertFalse(result.identityChanged)
    }

    @Test
    fun scenario03_comparisonOnly_preservesOriginal() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.COMPARISON_ONLY,
            originalSignatureValid = true,
            originalCertFingerprint = "55:66:77:88",
            originalPrivateKeyAvailable = false,
            signingToolAvailable = true
        )
        assertEquals(SignatureAction.PRESERVED_ORIGINAL, result.signatureAction)
        assertFalse(result.resignRequired)
        assertTrue(result.toReportBlock().contains("SIGNATURE_ACTION: PRESERVED_ORIGINAL"))
    }

    @Test
    fun scenario04_modifiedWithMatchingOriginalKey_resignsWithOriginalIdentity() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.CONTENT_MODIFICATION,
            originalSignatureValid = true,
            originalCertFingerprint = "AA:BB:CC:11:22",
            originalPrivateKeyAvailable = true,
            originalKeyMatchesFingerprint = true,
            signingToolAvailable = true
        )
        assertEquals(SignatureAction.RESIGNED_WITH_ORIGINAL_IDENTITY, result.signatureAction)
        assertTrue(result.resignRequired)
        assertFalse(result.identityChanged)
        assertTrue(result.installable)
        assertEquals("AA:BB:CC:11:22", result.finalCertFingerprint)
    }

    @Test
    fun scenario05_modifiedWithoutOriginalKey_withAuthorizedNewIdentity_resignsWithNewIdentity() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.CONTENT_MODIFICATION,
            originalSignatureValid = true,
            originalCertFingerprint = "AA:BB:CC:11:22",
            originalPrivateKeyAvailable = false,
            newIdentityAuthorized = true,
            newCertFingerprint = "FF:EE:DD:99:88",
            signingToolAvailable = true
        )
        assertEquals(SignatureAction.RESIGNED_WITH_NEW_IDENTITY, result.signatureAction)
        assertTrue(result.resignRequired)
        assertTrue(result.identityChanged)
        assertTrue(result.installable)
        assertEquals("FF:EE:DD:99:88", result.finalCertFingerprint)
        val joined = result.installationConsequences.joinToString(" ").lowercase()
        assertTrue(joined.contains("uninstall"))
        assertTrue(joined.contains("data"))
    }

    @Test
    fun scenario06_modifiedWithSigningUnavailable_isBlocked() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.CONTENT_MODIFICATION,
            originalSignatureValid = true,
            originalCertFingerprint = "AA:BB:CC:11:22",
            originalPrivateKeyAvailable = false,
            newIdentityAuthorized = true,
            newCertFingerprint = "FF:EE:DD:99:88",
            signingToolAvailable = false
        )
        assertEquals(SignatureAction.BLOCKED, result.signatureAction)
        assertTrue(result.resignRequired)
        assertFalse(result.installable)
        assertNull(result.finalCertFingerprint)
    }

    @Test
    fun scenario07_invalidOriginalSignature_onAnalysisOnly_isPreservedAndNotInstallable() {
        val result = SignatureDecisionEngine.evaluate(
            intent = OperationIntent.ANALYSIS_ONLY,
            originalSignatureValid = false,
            originalCertFingerprint = "AA:BB:CC:11:22",
            originalPrivateKeyAvailable = false,
            signingToolAvailable = false
        )
        assertEquals(SignatureAction.PRESERVED_ORIGINAL, result.signatureAction)
        assertEquals(false, result.originalSignatureValid)
        assertFalse(result.installable)
    }

    @Test
    fun scenario08_fingerprintComparison_stripsColonsAndIgnoresCase() {
        assertTrue(SignatureDecisionEngine.compareFingerprints("AA:BB:CC:DD", "aabbccdd"))
        assertTrue(SignatureDecisionEngine.compareFingerprints("aa:bb:cc:dd ", "AA:BB:CC:DD"))
        assertFalse(SignatureDecisionEngine.compareFingerprints("AA:BB:CC:DD", "AA:BB:CC:DE"))
        assertFalse(SignatureDecisionEngine.compareFingerprints(null, "AA:BB:CC:DD"))
    }

    @Test
    fun scenario09_dependencyAnalysis_classifiesAllFourStatuses() {
        val sampleReport = ApkAnalysisReport(
            sourceName = "sample.apk",
            sourcePath = "/tmp/sample.apk",
            sourceKind = "APK",
            packageName = "com.example.sample",
            versionName = "1.0",
            versionCode = 1L,
            minSdk = 26,
            targetSdk = 34,
            fileSizeBytes = 1024L,
            sha256 = "deadbeef",
            entryCount = 10,
            manifestEntries = 1,
            dexFiles = emptyList(),
            nativeLibs = emptyList(),
            permissions = listOf(
                PermissionAnalysis("com.android.vending.BILLING", "BILLING", "normal", true)
            ),
            detectedFrameworks = emptyList(),
            resourceCount = 4,
            assetCount = 1,
            smaliCount = 0,
            sourceCodeCount = 0,
            signatureSha256 = "AA:BB:CC:DD:EE:FF",
            isDebuggable = false,
            issues = emptyList(),
            inspectedItems = emptyList(),
            skippedItems = emptyList()
        )
        val findings = SignatureDecisionEngine.analyzeDependencies(
            report = sampleReport,
            workspaceTextSamples = listOf(
                "val check = PackageManager.GET_SIGNING_CERTIFICATES",
                "fun callOAuth() { /* firebase */ }"
            )
        )
        val statuses = findings.map { it.status }.toSet()
        assertTrue(statuses.contains(DependencyStatus.CONFIRMED))
        assertTrue(statuses.contains(DependencyStatus.POTENTIAL))
        assertNotNull(findings.firstOrNull { it.category.contains("Update") })

        val noSigReport = sampleReport.copy(
            signatureSha256 = null,
            permissions = emptyList()
        )
        val cleanFindings = SignatureDecisionEngine.analyzeDependencies(noSigReport, emptyList())
        val cleanStatuses = cleanFindings.map { it.status }.toSet()
        assertTrue(cleanStatuses.contains(DependencyStatus.NONE_DETECTED))
        assertTrue(cleanStatuses.contains(DependencyStatus.NOT_VERIFIABLE))
    }

    @Test
    fun scenario10_changedIdentityConsequences_warnsAboutUpdateBlockUninstallAndDataLoss() {
        val notes = SignatureDecisionEngine.changedIdentityConsequences().joinToString("\n").lowercase()
        assertTrue(notes.contains("blocks updating"))
        assertTrue(notes.contains("uninstalling"))
        assertTrue(notes.contains("permanently delete"))
        assertTrue(notes.contains("do not uninstall without explicit user confirmation"))
    }

    // --- Phase 10: Defensive Security Review Tests ---

    @Test
    fun securityReview_detectsDebuggableCleartextMissingArm64AndRedactsSecrets() {
        val report = ApkAnalysisReport(
            sourceName = "risky.apk",
            sourcePath = "/tmp/risky.apk",
            sourceKind = "APK",
            packageName = "com.example.risky",
            versionName = "1.0",
            versionCode = 1L,
            minSdk = 26,
            targetSdk = 29,
            fileSizeBytes = 2048L,
            sha256 = "00112233",
            entryCount = 5,
            manifestEntries = 1,
            dexFiles = listOf(
                DexInfo(
                    fileName = "classes.dex",
                    magicVersion = "bad",
                    fileSize = 100,
                    headerSize = 112,
                    stringIdsSize = 0,
                    typeIdsSize = 0,
                    protoIdsSize = 0,
                    fieldIdsSize = 0,
                    methodIdsSize = 0,
                    classDefsSize = 0,
                    isValid = false,
                    endianTag = "0x12345678"
                )
            ),
            nativeLibs = listOf(
                ElfInfo(
                    fileName = "libfoo.so",
                    abiFolder = "armeabi-v7a",
                    elfClass = "ELF32",
                    endianness = "LE",
                    machineArch = "ARM",
                    sizeBytes = 512L,
                    isValid = true
                )
            ),
            permissions = listOf(
                PermissionAnalysis("android.permission.CAMERA", "CAMERA", "dangerous", true)
            ),
            detectedFrameworks = emptyList(),
            resourceCount = 2,
            assetCount = 0,
            smaliCount = 0,
            sourceCodeCount = 0,
            signatureSha256 = "AA:BB",
            isDebuggable = true,
            issues = emptyList(),
            inspectedItems = emptyList(),
            skippedItems = emptyList()
        )
        val fakeSecretValue = "SuperSecretValue1234567890"
        val workspaceFiles = mapOf(
            "AndroidManifest.xml" to """<application android:usesCleartextTraffic="true" android:allowBackup="true" />""",
            "config.properties" to """api_key="$fakeSecretValue""""
        )

        val findings = SecurityReviewEngine.audit(report, workspaceFiles)
        assertTrue(findings.any { it.title.contains("Debuggable") && it.severity == FindingSeverity.HIGH })
        assertTrue(findings.any { it.title.contains("Missing ARM64") && it.severity == FindingSeverity.HIGH })
        assertTrue(findings.any { it.title.contains("Cleartext") && it.severity == FindingSeverity.MEDIUM })
        assertTrue(findings.any { it.title.contains("Auto Backup") && it.severity == FindingSeverity.LOW })
        assertTrue(findings.any { it.title.contains("Outdated targetSdk") })
        assertTrue(findings.any { it.title.contains("Corrupted") })

        val secretFinding = findings.firstOrNull { it.title.contains("API Key") }
        assertNotNull(secretFinding)
        assertFalse(secretFinding!!.evidence.contains(fakeSecretValue))
        assertTrue(secretFinding.evidence.contains("redacted"))
    }

    // --- Phase 6 / Mode B: Real Two-Archive Comparison Test ---

    @Test
    fun apkCompare_detectsAddedRemovedModifiedAndUnchangedEntries() = runBlocking {
        val leftZip = createZip(
            "left.apk",
            mapOf(
                "AndroidManifest.xml" to "v1-manifest",
                "classes.dex" to "same-dex-bytes",
                "res/old.txt" to "removed-in-right"
            )
        )
        val rightZip = createZip(
            "right.apk",
            mapOf(
                "AndroidManifest.xml" to "v2-manifest-updated",
                "classes.dex" to "same-dex-bytes",
                "res/new.txt" to "added-in-right"
            )
        )

        val result = ApkCompareEngine.compare(leftZip, rightZip)
        assertFalse(result.identicalArchives)
        assertEquals(listOf("res/new.txt"), result.addedEntries)
        assertEquals(listOf("res/old.txt"), result.removedEntries)
        assertEquals(listOf("AndroidManifest.xml"), result.modifiedEntries)
        assertEquals(1, result.unchangedCount)

        val sameResult = ApkCompareEngine.compare(leftZip, leftZip)
        assertTrue(sameResult.identicalArchives)
        assertTrue(sameResult.addedEntries.isEmpty())
        assertTrue(sameResult.removedEntries.isEmpty())
        assertTrue(sameResult.modifiedEntries.isEmpty())
        assertEquals(3, sameResult.unchangedCount)
    }

    private fun createZip(name: String, entries: Map<String, String>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(file.outputStream()).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return file
    }
}
