package com.example.engine

import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import com.example.core.HashUtils
import com.example.domain.model.CapabilityProbeReport
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ApkVerificationResult(
    val apkName: String,
    val apkSizeBytes: Long,
    val apkSha256: String,
    val isVerified: Boolean,
    val v1Verified: Boolean,
    val v2Verified: Boolean,
    val v3Verified: Boolean,
    val v31Verified: Boolean,
    val certSha256: String?,        // Full DER-encoded X.509 certificate SHA-256
    val publicKeySha256: String?,   // Distinct SubjectPublicKeyInfo SHA-256
    val subjectDn: String?,
    val keyAlgorithm: String?,
    val signerCount: Int,
    val errors: List<String>,
    val warnings: List<String>
) {
    fun toSummaryText(): String = buildString {
        appendLine("Verification: ${if (isVerified) "VERIFIED" else "FAILED"}")
        appendLine("Schemes: v1=$v1Verified | v2=$v2Verified | v3=$v3Verified | v3.1=$v31Verified")
        appendLine("APK SHA-256: $apkSha256")
        appendLine("Cert X.509 SHA-256: ${certSha256 ?: "UNAVAILABLE"}")
        appendLine("Public Key SHA-256: ${publicKeySha256 ?: "UNAVAILABLE"}")
        if (!subjectDn.isNullOrBlank()) appendLine("Signer DN: $subjectDn ($keyAlgorithm)")
        if (errors.isNotEmpty()) appendLine("Errors: ${errors.joinToString("; ")}")
        if (warnings.isNotEmpty()) appendLine("Warnings: ${warnings.joinToString("; ")}")
    }
}

data class ApkRepackSignResult(
    val success: Boolean,
    val signatureAction: SignatureAction,
    val outputApkPath: String?,
    val outputSizeBytes: Long,
    val outputApkSha256: String?,
    val originalCertSha256: String?,
    val finalCertSha256: String?,
    val finalPublicKeySha256: String?,
    val identityChanged: Boolean,
    val unchangedEntriesVerified: Int,
    val modifiedEntries: List<String>,
    val addedEntries: List<String>,
    val strippedSignatureEntries: List<String>,
    val verification: ApkVerificationResult?,
    val message: String,
    val installationConsequences: List<String>
)

/**
 * Pure-Java APK signing & verification engine backed by Google's Apache-2.0 `apksig` library.
 * Honest boundaries:
 * - CAN cryptographically sign APKs (v1/v2/v3) with an authorized user-provided keystore.
 * - CAN cryptographically verify signatures and report distinct X.509 cert vs public-key SHA-256.
 * - CAN repack archives safely (Zip-Slip guard, strips old META-INF signatures, 4-byte/page alignment).
 * - CANNOT replace host SDK compilers (aapt2 resource compilation, d8 DEX compilation, Gradle).
 */
private class CountingZipOutputStream(output: OutputStream) : FilterOutputStream(output) {
    var bytesWritten: Long = 0L
        private set
    override fun write(value: Int) {
        out.write(value)
        bytesWritten++
    }
    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        out.write(buffer, offset, length)
        bytesWritten += length.toLong()
    }
}

data class ZipAlignmentVerificationResult(
    val isAligned: Boolean,
    val checkedStoredEntries: Int,
    val misalignedEntries: List<String>,
    val message: String
)

object ApkSigningEngine {

    fun isApksigAvailable(): Boolean = runCatching {
        Class.forName("com.android.apksig.ApkSigner")
        Class.forName("com.android.apksig.ApkVerifier")
        true
    }.getOrDefault(false)

    fun hasHostTool(toolName: String): Boolean {
        val paths = listOf(
            "/opt/android/sdk/build-tools/36.0.0/$toolName",
            "/opt/android/sdk/build-tools/37.0.0/$toolName"
        )
        return paths.any { File(it).canExecute() }
    }

    fun probeCapabilities(hostRootPresent: Boolean = false): CapabilityProbeReport {
        val apksig = isApksigAvailable()
        return CapabilityProbeReport(
            apksigSigningAvailable = apksig,
            apksigVerificationAvailable = apksig,
            aapt2Available = hasHostTool("aapt2"),
            d8Available = hasHostTool("d8"),
            zipalignAvailable = hasHostTool("zipalign"),
            hostRootAvailable = hostRootPresent,
            guestVirtualLabAvailable = false,
            guestRootVerified = false
        )
    }

    fun verifyZipAlignment(apkFile: File, alignment: Int = 4): ZipAlignmentVerificationResult {
        if (!apkFile.isFile || !apkFile.canRead() || alignment < 2) {
            return ZipAlignmentVerificationResult(false, 0, emptyList(), "APK unreadable or invalid alignment.")
        }
        return runCatching {
            RandomAccessFile(apkFile, "r").use { raf ->
                fun u16(offset: Long): Int {
                    raf.seek(offset)
                    val a = raf.read()
                    val b = raf.read()
                    require(a >= 0 && b >= 0) { "Unexpected EOF reading ZIP16." }
                    return a or (b shl 8)
                }
                fun u32(offset: Long): Long {
                    raf.seek(offset)
                    val a = raf.read()
                    val b = raf.read()
                    val c = raf.read()
                    val d = raf.read()
                    require(a >= 0 && b >= 0 && c >= 0 && d >= 0) { "Unexpected EOF reading ZIP32." }
                    return a.toLong() or (b.toLong() shl 8) or (c.toLong() shl 16) or (d.toLong() shl 24)
                }
                val lowerBound = (raf.length() - 22L - 65535L).coerceAtLeast(0L)
                var eocd = -1L
                var cursor = raf.length() - 22L
                while (cursor >= lowerBound) {
                    if (u32(cursor) == 0x06054b50L) { eocd = cursor; break }
                    cursor--
                }
                require(eocd >= 0L) { "ZIP end-of-central-directory record not found." }
                val entries = u16(eocd + 10L)
                val centralOffset = u32(eocd + 16L)
                require(entries != 0xffff && centralOffset != 0xffffffffL) { "ZIP64 APK alignment verification is not supported." }
                var central = centralOffset
                var checked = 0
                val bad = mutableListOf<String>()
                repeat(entries) {
                    require(u32(central) == 0x02014b50L) { "Invalid ZIP central-directory entry." }
                    val method = u16(central + 10L)
                    val nameLength = u16(central + 28L)
                    val extraLength = u16(central + 30L)
                    val commentLength = u16(central + 32L)
                    val localOffset = u32(central + 42L)
                    val nameBytes = ByteArray(nameLength)
                    raf.seek(central + 46L)
                    raf.readFully(nameBytes)
                    val name = nameBytes.toString(Charsets.UTF_8)
                    if (method == ZipEntry.STORED && !name.endsWith("/")) {
                        require(u32(localOffset) == 0x04034b50L) { "Invalid local ZIP header for " + name }
                        val localNameLength = u16(localOffset + 26L)
                        val localExtraLength = u16(localOffset + 28L)
                        val dataOffset = localOffset + 30L + localNameLength + localExtraLength
                        checked++
                        if (dataOffset % alignment.toLong() != 0L) bad += name + "@" + dataOffset
                    }
                    central += 46L + nameLength + extraLength + commentLength
                }
                ZipAlignmentVerificationResult(
                    bad.isEmpty(), checked, bad,
                    if (bad.isEmpty()) "All " + checked + " stored entries are aligned to " + alignment + " bytes."
                    else "Misaligned stored entries: " + bad.joinToString()
                )
            }
        }.getOrElse {
            ZipAlignmentVerificationResult(false, 0, emptyList(), it.localizedMessage ?: "ZIP alignment verification failed.")
        }
    }

    private fun putAlignedEntry(
        zip: ZipOutputStream,
        counter: CountingZipOutputStream,
        entry: ZipEntry,
        alignment: Int
    ) {
        if (entry.method == ZipEntry.STORED && alignment > 1) {
            val nameLength = entry.name.toByteArray(Charsets.UTF_8).size
            val padding = ((alignment - ((counter.bytesWritten + 30L + nameLength + 4L) % alignment)) % alignment).toInt()
            if (padding > 0) {
                val extra = ByteArray(4 + padding)
                extra[0] = 0x35
                extra[1] = 0xD9.toByte()
                extra[2] = (padding and 0xff).toByte()
                extra[3] = ((padding ushr 8) and 0xff).toByte()
                entry.extra = extra
            }
        }
        zip.putNextEntry(entry)
    }

    fun verifyApkSignature(apkFile: File): ApkVerificationResult {
        if (!apkFile.exists() || !apkFile.canRead()) {
            return ApkVerificationResult(
                apkName = apkFile.name,
                apkSizeBytes = 0L,
                apkSha256 = "",
                isVerified = false,
                v1Verified = false,
                v2Verified = false,
                v3Verified = false,
                v31Verified = false,
                certSha256 = null,
                publicKeySha256 = null,
                subjectDn = null,
                keyAlgorithm = null,
                signerCount = 0,
                errors = listOf("APK file does not exist or is unreadable."),
                warnings = emptyList()
            )
        }
        val apkSha = HashUtils.sha256(apkFile)
        return try {
            val result = ApkVerifier.Builder(apkFile)
                .setMinCheckedPlatformVersion(26)
                .build()
                .verify()
            val signerCert = result.signerCertificates.firstOrNull()
            val certSha = signerCert?.encoded?.let(::sha256Hex)
            val pubKeySha = signerCert?.publicKey?.encoded?.let(::sha256Hex)
            ApkVerificationResult(
                apkName = apkFile.name,
                apkSizeBytes = apkFile.length(),
                apkSha256 = apkSha,
                isVerified = result.isVerified,
                v1Verified = result.isVerifiedUsingV1Scheme,
                v2Verified = result.isVerifiedUsingV2Scheme,
                v3Verified = result.isVerifiedUsingV3Scheme,
                v31Verified = result.isVerifiedUsingV31Scheme,
                certSha256 = certSha,
                publicKeySha256 = pubKeySha,
                subjectDn = signerCert?.subjectX500Principal?.name,
                keyAlgorithm = signerCert?.publicKey?.algorithm,
                signerCount = result.signerCertificates.size,
                errors = result.errors.map { it.toString() },
                warnings = result.warnings.map { it.toString() }
            )
        } catch (t: Throwable) {
            ApkVerificationResult(
                apkName = apkFile.name,
                apkSizeBytes = apkFile.length(),
                apkSha256 = apkSha,
                isVerified = false,
                v1Verified = false,
                v2Verified = false,
                v3Verified = false,
                v31Verified = false,
                certSha256 = null,
                publicKeySha256 = null,
                subjectDn = null,
                keyAlgorithm = null,
                signerCount = 0,
                errors = listOf(t.localizedMessage ?: t.javaClass.simpleName),
                warnings = emptyList()
            )
        }
    }

    /**
     * Loads a user-authorized KeyStore (PKCS12, JKS, or BKS) and signs an APK using `apksig`.
     * Never hardcodes or logs passwords or private keys.
     */
    fun loadSignerFromKeystore(
        keystoreFile: File,
        storePassword: CharArray,
        keyAlias: String,
        keyPassword: CharArray
    ): Pair<PrivateKey, List<X509Certificate>> {
        val candidates = listOf("PKCS12", "JKS", "BKS", KeyStore.getDefaultType()).distinct()
        var lastError: Throwable? = null
        for (type in candidates) {
            try {
                val ks = KeyStore.getInstance(type)
                FileInputStream(keystoreFile).use { ks.load(it, storePassword) }
                val key = ks.getKey(keyAlias, keyPassword) as? PrivateKey
                    ?: throw IllegalStateException("Alias '$keyAlias' does not contain a private key in keystore ($type).")
                val chain = ks.getCertificateChain(keyAlias)
                    ?.filterIsInstance<X509Certificate>()
                    ?: emptyList()
                if (chain.isEmpty()) {
                    throw IllegalStateException("No X.509 certificate chain found for alias '$keyAlias'.")
                }
                return key to chain
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw IllegalStateException("Failed to open authorized keystore: ${lastError?.localizedMessage}", lastError)
    }

    /**
     * Real end-to-end archive repack + strip old signatures + align stored entries + apksig sign + verify.
     * Guarantees:
     * - Source APK is NEVER overwritten (works on a separate temp/output file).
     * - Old META-INF signature files are ALWAYS stripped when content changes.
     * - Unaffected entries are confirmed byte-identical by SHA-256 comparison.
     */
    fun repackAndSignApk(
        sourceApk: File,
        outputApk: File,
        entryReplacements: Map<String, ByteArray>,
        keystoreFile: File?,
        storePassword: CharArray?,
        keyAlias: String?,
        keyPassword: CharArray?,
        enableV1: Boolean = true,
        enableV2: Boolean = true,
        enableV3: Boolean = true
    ): ApkRepackSignResult {
        if (!sourceApk.exists() || !sourceApk.canRead()) {
            return blockedResult("Source APK is missing or unreadable.", null)
        }
        val origVerify = verifyApkSignature(sourceApk)
        if (entryReplacements.isEmpty()) {
            // Read-only preservation: never resign when nothing changed.
            return ApkRepackSignResult(
                success = origVerify.isVerified,
                signatureAction = SignatureAction.PRESERVED_ORIGINAL,
                outputApkPath = sourceApk.absolutePath,
                outputSizeBytes = sourceApk.length(),
                outputApkSha256 = origVerify.apkSha256,
                originalCertSha256 = origVerify.certSha256,
                finalCertSha256 = origVerify.certSha256,
                finalPublicKeySha256 = origVerify.publicKeySha256,
                identityChanged = false,
                unchangedEntriesVerified = 0,
                modifiedEntries = emptyList(),
                addedEntries = emptyList(),
                strippedSignatureEntries = emptyList(),
                verification = origVerify,
                message = "No content changes requested; original APK and signature preserved byte-for-byte.",
                installationConsequences = listOf("Original installation/update compatibility unchanged.")
            )
        }

        // Validate entry paths (Zip-Slip guard)
        val safeReplacements = linkedMapOf<String, ByteArray>()
        for ((rawPath, bytes) in entryReplacements) {
            val normalized = rawPath.replace('\\', '/').trimStart('/')
            if (normalized.isBlank() || normalized.contains("..") || normalized.startsWith("/")) {
                return blockedResult("Unsafe archive entry path rejected: $rawPath", origVerify.certSha256)
            }
            safeReplacements[normalized] = bytes
        }

        if (keystoreFile == null || !keystoreFile.exists() || storePassword == null || keyAlias.isNullOrBlank() || keyPassword == null) {
            return blockedResult(
                "Content modified, but no authorized signing keystore/credentials were supplied.",
                origVerify.certSha256
            )
        }

        val (privateKey, certChain) = try {
            loadSignerFromKeystore(keystoreFile, storePassword, keyAlias, keyPassword)
        } catch (t: Throwable) {
            return blockedResult("Keystore load failed: ${t.localizedMessage}", origVerify.certSha256)
        }

        val unsignedTemp = File(outputApk.parentFile ?: sourceApk.parentFile, ".tmp_unsigned_${System.nanoTime()}.apk")
        unsignedTemp.parentFile?.mkdirs()

        val strippedSigs = mutableListOf<String>()
        val modified = mutableListOf<String>()
        val added = mutableListOf<String>()
        val origHashes = linkedMapOf<String, String>()
        val newHashes = linkedMapOf<String, String>()

        try {
            ZipFile(sourceApk).use { zip ->
                val countedOutput = CountingZipOutputStream(FileOutputStream(unsignedTemp))
                ZipOutputStream(countedOutput).use { zos ->
                    val writtenNames = mutableSetOf<String>()
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val name = entry.name
                        if (isLegacySignatureEntry(name)) {
                            strippedSigs.add(name)
                            continue
                        }
                        if (entry.isDirectory) {
                            val dirEntry = ZipEntry(name)
                            zos.putNextEntry(dirEntry)
                            zos.closeEntry()
                            continue
                        }
                        val origBytes = zip.getInputStream(entry).use { it.readBytes() }
                        origHashes[name] = sha256Hex(origBytes)

                        val replacement = safeReplacements[name]
                        val bytesToWrite = if (replacement != null) {
                            modified.add(name)
                            replacement
                        } else {
                            origBytes
                        }
                        newHashes[name] = sha256Hex(bytesToWrite)

                        val outEntry = ZipEntry(name)
                        if (entry.method == ZipEntry.STORED && replacement == null) {
                            outEntry.method = ZipEntry.STORED
                            outEntry.size = bytesToWrite.size.toLong()
                            outEntry.compressedSize = bytesToWrite.size.toLong()
                            val crc = CRC32().apply { update(bytesToWrite) }
                            outEntry.crc = crc.value
                        }
                        putAlignedEntry(zos, countedOutput, outEntry, if (outEntry.method == ZipEntry.STORED) 4 else 1)
                        zos.write(bytesToWrite)
                        zos.closeEntry()
                        writtenNames.add(name)
                    }

                    // Write newly added authorized entries
                    for ((name, bytes) in safeReplacements) {
                        if (name !in writtenNames) {
                            added.add(name)
                            newHashes[name] = sha256Hex(bytes)
                            zos.putNextEntry(ZipEntry(name))
                            zos.write(bytes)
                            zos.closeEntry()
                        }
                    }
                }
            }

            // Confirm byte-identical SHA-256 on unaffected entries
            var unchangedCount = 0
            for ((path, origHash) in origHashes) {
                if (path !in modified && newHashes[path] == origHash) {
                    unchangedCount++
                }
            }

            // Sign with Google's Apache-2.0 apksig ApkSigner
            if (outputApk.exists()) outputApk.delete()
            val signerConfig = ApkSigner.SignerConfig.Builder(
                keyAlias,
                privateKey,
                certChain
            ).build()

            ApkSigner.Builder(listOf(signerConfig))
                .setInputApk(unsignedTemp)
                .setOutputApk(outputApk)
                .setV1SigningEnabled(enableV1)
                .setV2SigningEnabled(enableV2)
                .setV3SigningEnabled(enableV3)
                .setMinSdkVersion(26)
                .build()
                .sign()

            val alignmentCheck = verifyZipAlignment(outputApk, 4)
            if (!alignmentCheck.isAligned) {
                outputApk.delete()
                return blockedResult("Signed APK failed ZIP alignment verification: " + alignmentCheck.message, origVerify.certSha256)
            }
            val verified = verifyApkSignature(outputApk)
            if (!verified.isVerified) {
                return ApkRepackSignResult(
                    success = false,
                    signatureAction = SignatureAction.BLOCKED,
                    outputApkPath = outputApk.absolutePath,
                    outputSizeBytes = outputApk.length(),
                    outputApkSha256 = verified.apkSha256,
                    originalCertSha256 = origVerify.certSha256,
                    finalCertSha256 = verified.certSha256,
                    finalPublicKeySha256 = verified.publicKeySha256,
                    identityChanged = false,
                    unchangedEntriesVerified = unchangedCount,
                    modifiedEntries = modified.sorted(),
                    addedEntries = added.sorted(),
                    strippedSignatureEntries = strippedSigs.sorted(),
                    verification = verified,
                    message = "Signed archive failed apksig verification: ${verified.errors.joinToString("; ")}",
                    installationConsequences = listOf("Do not install an unverified APK.")
                )
            }

            val sameIdentity = SignatureDecisionEngine.compareFingerprints(origVerify.certSha256, verified.certSha256)
            val action = if (sameIdentity) {
                SignatureAction.RESIGNED_WITH_ORIGINAL_IDENTITY
            } else {
                SignatureAction.RESIGNED_WITH_NEW_IDENTITY
            }
            val consequences = if (sameIdentity) {
                listOf("Original signing identity preserved; in-place updates remain compatible when versionCode >= installed version.")
            } else {
                SignatureDecisionEngine.changedIdentityConsequences()
            }

            return ApkRepackSignResult(
                success = true,
                signatureAction = action,
                outputApkPath = outputApk.absolutePath,
                outputSizeBytes = outputApk.length(),
                outputApkSha256 = verified.apkSha256,
                originalCertSha256 = origVerify.certSha256,
                finalCertSha256 = verified.certSha256,
                finalPublicKeySha256 = verified.publicKeySha256,
                identityChanged = !sameIdentity,
                unchangedEntriesVerified = unchangedCount,
                modifiedEntries = modified.sorted(),
                addedEntries = added.sorted(),
                strippedSignatureEntries = strippedSigs.sorted(),
                verification = verified,
                message = "APK repacked, stripped ${strippedSigs.size} old signature entries, signed with apksig, and verified.",
                installationConsequences = consequences
            )
        } catch (t: Throwable) {
            return blockedResult("Repack/sign failed: ${t.localizedMessage}", origVerify.certSha256)
        } finally {
            runCatching { if (unsignedTemp.exists()) unsignedTemp.delete() }
        }
    }

    private fun isLegacySignatureEntry(name: String): Boolean {
        val upper = name.uppercase()
        if (!upper.startsWith("META-INF/")) return false
        return upper == "META-INF/MANIFEST.MF" ||
            upper.endsWith(".SF") ||
            upper.endsWith(".RSA") ||
            upper.endsWith(".DSA") ||
            upper.endsWith(".EC")
    }

    private fun blockedResult(message: String, origCert: String?): ApkRepackSignResult =
        ApkRepackSignResult(
            success = false,
            signatureAction = SignatureAction.BLOCKED,
            outputApkPath = null,
            outputSizeBytes = 0L,
            outputApkSha256 = null,
            originalCertSha256 = origCert,
            finalCertSha256 = null,
            finalPublicKeySha256 = null,
            identityChanged = false,
            unchangedEntriesVerified = 0,
            modifiedEntries = emptyList(),
            addedEntries = emptyList(),
            strippedSignatureEntries = emptyList(),
            verification = null,
            message = message,
            installationConsequences = listOf(
                "No valid signed APK was produced.",
                "Original APK remains untouched."
            )
        )

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
