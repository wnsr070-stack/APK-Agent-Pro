from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
base = root / "app/src/main/java/com/example"
patch_file = base / "engine/PatchEngine.kt"
mod_file = base / "engine/ModificationEngine.kt"
test_file = root / "app/src/test/java/com/example/ApkAgentRobolectricTest.kt"

def replace_once_or_already(file, old, new, marker, label):
    source = file.read_text(encoding="utf-8")
    if marker in source:
        print(f"APK_REPAIR_ALREADY_APPLIED={label}")
        return
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected exactly one source anchor, found {count}")
    file.write_text(source.replace(old, new, 1), encoding="utf-8")
    print(f"APK_REPAIR_PATCHED={label}")

replace_once_or_already(
    patch_file,
    """    val previewDiff: List<DiffLine>,
    val message: String
)""",
    """    val previewDiff: List<DiffLine>,
    val message: String,
    val matchedOccurrences: Int = 0,
    val targetSha256: String? = null
)""",
    "val matchedOccurrences: Int = 0",
    "validation-model"
)

old_validate = """            val computedChecksum = computePatchChecksum(patch)
            val shaOk = patch.expectedSha256.isBlank() || patch.expectedSha256.equals(computedChecksum, ignoreCase = true)
            val hasPattern = patch.findText.isNotEmpty() && content.contains(patch.findText)
            val updated = if (hasPattern) content.replace(patch.findText, patch.replaceText) else content
            val diff = DiffEngine.computeDiff(content, updated)

            val msg = when {
                !shaOk -> "SHA-256 integrity mismatch! Patch blocked until verified."
                !hasPattern -> "Pattern not found in ${patch.targetFilePath}. Incompatible version or already applied."
                else -> "Compatible. Preview ready with backup enforced."
            }
            PatchValidationResult(
                compatible = shaOk && hasPattern,
                sha256Matched = shaOk,
                targetFound = hasPattern,
                previewDiff = diff,
                message = msg
            )"""
new_validate = """            val computedChecksum = computePatchChecksum(patch)
            val shaOk = patch.expectedSha256.isBlank() || patch.expectedSha256.equals(computedChecksum, ignoreCase = true)
            val occurrences = countOccurrences(content, patch.findText)
            val uniqueMatch = patch.findText.isNotBlank() && occurrences == 1
            val updated = if (uniqueMatch) content.replaceFirst(patch.findText, patch.replaceText) else content
            val diff = DiffEngine.computeDiff(content, updated)
            val targetHash = HashUtils.sha256(content)

            val msg = when {
                !shaOk -> "Patch definition SHA-256 mismatch. Patch blocked."
                patch.findText.isBlank() -> "Empty search pattern is not allowed."
                occurrences == 0 -> "Pattern not found in ${patch.targetFilePath}."
                occurrences > 1 -> "Ambiguous patch blocked: pattern occurs ${occurrences} times; exactly one match is required."
                else -> "Compatible: one exact match. Preview ready; backup and source-hash recheck enforced."
            }
            PatchValidationResult(
                compatible = shaOk && uniqueMatch,
                sha256Matched = shaOk,
                targetFound = occurrences > 0,
                previewDiff = diff,
                message = msg,
                matchedOccurrences = occurrences,
                targetSha256 = targetHash
            )"""
replace_once_or_already(patch_file, old_validate, new_validate,
    "val occurrences = countOccurrences(content, patch.findText)", "unique-match-validation")

old_apply = """        val original = modificationEngine.readFileText(workspaceId, patch.targetFilePath)
            ?: return ModificationResult(false, "Target file unreadable")
        val modified = original.replace(patch.findText, patch.replaceText)
        val result = modificationEngine.modifyFileWithBackup(
            workspaceId = workspaceId,
            relativePath = patch.targetFilePath,
            newContent = modified,
            note = "Patch applied: ${patch.title}"
        )"""
new_apply = """        val original = modificationEngine.readFileText(workspaceId, patch.targetFilePath)
            ?: return ModificationResult(false, "Target file unreadable")
        if (validation.targetSha256 == null || HashUtils.sha256(original) != validation.targetSha256) {
            return ModificationResult(false, "Target changed after validation. Revalidate before applying.")
        }
        val occurrences = countOccurrences(original, patch.findText)
        if (patch.findText.isBlank() || occurrences != 1) {
            return ModificationResult(false, "Patch requires exactly one non-empty match; found ${occurrences}.")
        }
        val modified = original.replaceFirst(patch.findText, patch.replaceText)
        val result = modificationEngine.modifyFileWithBackup(
            workspaceId = workspaceId,
            relativePath = patch.targetFilePath,
            newContent = modified,
            note = "Patch applied: ${patch.title}",
            expectedBeforeSha256 = validation.targetSha256
        )"""
replace_once_or_already(patch_file, old_apply, new_apply,
    "expectedBeforeSha256 = validation.targetSha256", "apply-time-revalidation")

helper = """    private fun countOccurrences(content: String, pattern: String): Int {
        if (pattern.isEmpty()) return 0
        var count = 0
        var offset = 0
        while (true) {
            val found = content.indexOf(pattern, offset)
            if (found < 0) return count
            count++
            offset = found + pattern.length
        }
    }

"""
replace_once_or_already(patch_file,
    "    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {",
    helper + "    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {",
    "private fun countOccurrences", "occurrence-counter")

old_mod = """        newContent: String,
        note: String = "Manual edit"
    ): ModificationResult = withContext(Dispatchers.IO) {
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, relativePath)
            ?: return@withContext ModificationResult(false, "Invalid or unsafe path: $relativePath")

        val existed = target.exists()
        val oldContent = if (existed) target.readText(Charsets.UTF_8) else ""
        val beforeSha = if (existed) HashUtils.sha256(oldContent) else ""
        val backupId = if (existed) createBackupInternal(workspaceId, relativePath, target, beforeSha, note) else null"""
new_mod = """        newContent: String,
        note: String = "Manual edit",
        expectedBeforeSha256: String? = null
    ): ModificationResult = withContext(Dispatchers.IO) {
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, relativePath)
            ?: return@withContext ModificationResult(false, "Invalid or unsafe path: $relativePath")

        val existed = target.exists() && target.isFile
        if (expectedBeforeSha256 != null && !existed) {
            return@withContext ModificationResult(false, "Target disappeared after validation; write blocked.")
        }
        val oldContent = if (existed) target.readText(Charsets.UTF_8) else ""
        val beforeSha = if (existed) HashUtils.sha256(oldContent) else ""
        if (expectedBeforeSha256 != null && !beforeSha.equals(expectedBeforeSha256, ignoreCase = true)) {
            return@withContext ModificationResult(false, "Target SHA-256 changed after validation; write blocked.")
        }
        val backupId = if (existed) createBackupInternal(workspaceId, relativePath, target, beforeSha, note) else null"""
replace_once_or_already(mod_file, old_mod, new_mod,
    "expectedBeforeSha256: String? = null", "modification-source-hash-guard")

tests = """    @Test
    fun patchEngineRejectsDuplicateMatches() = runBlocking {
        val wsId = "patch_duplicate_ws"
        val original = "mode=safe; fallback=safe"
        modEngine.createFile(wsId, "config/duplicate.txt", original)
        val patch = PatchEntity(id="duplicate", title="Ambiguous", targetAppPackage="com.sandbox.demo",
            targetVersion="1.0.0", targetFilePath="config/duplicate.txt", findText="safe",
            replaceText="audit", description="duplicate guard", expectedSha256="", isTrusted=true)
        val validation = patchEngine.validatePatch(wsId, patch)
        assertFalse(validation.compatible)
        assertEquals(2, validation.matchedOccurrences)
        assertTrue(validation.message.contains("Ambiguous"))
        assertFalse(patchEngine.applyPatch(wsId, patch).success)
        assertEquals(original, modEngine.readFileText(wsId, "config/duplicate.txt"))
    }

    @Test
    fun patchEngineRejectsBlankPattern() = runBlocking {
        val wsId = "patch_blank_ws"
        val original = "mode=safe"
        modEngine.createFile(wsId, "config/blank.txt", original)
        val patch = PatchEntity(id="blank", title="Blank", targetAppPackage="com.sandbox.demo",
            targetVersion="1.0.0", targetFilePath="config/blank.txt", findText="",
            replaceText="changed", description="blank guard", expectedSha256="", isTrusted=true)
        val validation = patchEngine.validatePatch(wsId, patch)
        assertFalse(validation.compatible)
        assertEquals(0, validation.matchedOccurrences)
        assertFalse(patchEngine.applyPatch(wsId, patch).success)
        assertEquals(original, modEngine.readFileText(wsId, "config/blank.txt"))
    }

"""
anchor = "    @Test\n    fun " + chr(96) + "apk analysis parses valid dex and elf64 arm64 headers" + chr(96) + "() {"
replace_once_or_already(test_file, anchor, tests + anchor,
    "fun patchEngineRejectsDuplicateMatches()", "duplicate-and-blank-regression-tests")

print("APK_REPAIR_OVERRIDE_APPLIED=true")


# P0 closeout: align stored ZIP payloads before signing, verify the signed archive,
# and exercise a complete multidex -> repack -> sign -> reopen round trip.
signing_file = base / "engine/ApkSigningEngine.kt"
signing = signing_file.read_text(encoding="utf-8")

if "class CountingZipOutputStream" not in signing:
    imports = "import java.io.FileOutputStream\n"
    if imports not in signing:
        raise SystemExit("APK signing import anchor missing")
    signing = signing.replace(imports, imports + "import java.io.FilterOutputStream\nimport java.io.OutputStream\nimport java.io.RandomAccessFile\n", 1)

    helper = r'''private class CountingZipOutputStream(output: OutputStream) : FilterOutputStream(output) {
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

'''
    signing = signing.replace("object ApkSigningEngine {", helper + "object ApkSigningEngine {", 1)

if "fun verifyZipAlignment(" not in signing:
    alignment_api = r'''    fun verifyZipAlignment(apkFile: File, alignment: Int = 4): ZipAlignmentVerificationResult {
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

'''
    signing = signing.replace("    fun verifyApkSignature(apkFile: File): ApkVerificationResult {", alignment_api + "    fun verifyApkSignature(apkFile: File): ApkVerificationResult {", 1)

old = "                ZipOutputStream(FileOutputStream(unsignedTemp)).use { zos ->"
new = "                val countedOutput = CountingZipOutputStream(FileOutputStream(unsignedTemp))\n                ZipOutputStream(countedOutput).use { zos ->"
if old in signing:
    signing = signing.replace(old, new, 1)
elif "ZipOutputStream(countedOutput).use { zos ->" not in signing:
    raise SystemExit("ZIP writer anchor mismatch")

old = "                        zos.putNextEntry(outEntry)\n                        zos.write(bytesToWrite)"
new = "                        putAlignedEntry(zos, countedOutput, outEntry, if (outEntry.method == ZipEntry.STORED) 4 else 1)\n                        zos.write(bytesToWrite)"
if old in signing:
    signing = signing.replace(old, new, 1)
elif "putAlignedEntry(zos, countedOutput, outEntry" not in signing:
    raise SystemExit("Stored-entry write anchor mismatch")

old = '''            val verified = verifyApkSignature(outputApk)
            if (!verified.isVerified) {'''
new = '''            val alignmentCheck = verifyZipAlignment(outputApk, 4)
            if (!alignmentCheck.isAligned) {
                outputApk.delete()
                return blockedResult("Signed APK failed ZIP alignment verification: " + alignmentCheck.message, origVerify.certSha256)
            }
            val verified = verifyApkSignature(outputApk)
            if (!verified.isVerified) {'''
if old in signing:
    signing = signing.replace(old, new, 1)
elif "val alignmentCheck = verifyZipAlignment(outputApk, 4)" not in signing:
    raise SystemExit("Post-sign verification anchor mismatch")

signing_file.write_text(signing, encoding="utf-8")
print("APK_SIGNING_ZIPALIGN_IMPLEMENTED=true")

e2e_file = root / "app/src/test/java/com/example/EndToEndApkAndEcosystemTest.kt"
e2e = e2e_file.read_text(encoding="utf-8")
if "fun multidexMergeRepackSignRoundTrip_preservesClassesAndVerifiesAlignment()" not in e2e:
    test = r'''    @Test
    fun multidexMergeRepackSignRoundTrip_preservesClassesAndVerifiesAlignment() {
        val dir = tempFolder.newFolder("multidex_round_trip")
        fun assembleDex(folderName: String, definitions: Map<String, String>): File {
            val folder = File(dir, folderName).apply { mkdirs() }
            val smaliFiles = definitions.map { (descriptor, methodName) ->
                File(folder, descriptor.removePrefix("L").removeSuffix(";") + ".smali").apply {
                    parentFile?.mkdirs()
                    writeText(
                        ".class public " + descriptor + "\n" +
                            ".super Ljava/lang/Object;\n" +
                            ".method public static " + methodName + "()V\n" +
                            "    .registers 0\n    return-void\n.end method\n"
                    )
                }
            }
            val dex = File(dir, folderName + ".dex")
            val result = com.example.engine.DexSmaliEngine.assembleSmaliToDex(smaliFiles, dex, 34)
            assertTrue("DEX assembly failed: " + result.error, result.success)
            return dex
        }

        val primary = assembleDex("primary", mapOf("Lsample/A;" to "originalA", "Lsample/B;" to "keepB"))
        val secondary = assembleDex("secondary", mapOf("Lsample/C;" to "keepC", "Lsample/D;" to "keepD"))
        val replacement = assembleDex("replacement", mapOf("Lsample/A;" to "patchedA"))
        val sourceApk = File(dir, "multidex_source.apk")
        val realDebugApk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        assertTrue("A real built debug APK is required as the fixture base: \${realDebugApk.absolutePath}", realDebugApk.isFile)
        ZipFile(realDebugApk).use { input ->
            java.util.zip.ZipOutputStream(sourceApk.outputStream()).use { output ->
                val entries = input.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    val isDex = Regex("classes(\\d*)?\\.dex").matches(name)
                    val upperName = name.uppercase()
                    val isLegacySignature = name.startsWith("META-INF/") &&
                        (upperName.endsWith(".SF") || upperName.endsWith(".RSA") ||
                            upperName.endsWith(".DSA") || upperName.endsWith(".EC") ||
                            upperName == "META-INF/MANIFEST.MF")
                    if (isDex || isLegacySignature) continue

                    val copied = java.util.zip.ZipEntry(name)
                    if (entry.method == java.util.zip.ZipEntry.STORED && !entry.isDirectory) {
                        copied.method = java.util.zip.ZipEntry.STORED
                        copied.size = entry.size
                        copied.compressedSize = entry.size
                        copied.crc = entry.crc
                    }
                    output.putNextEntry(copied)
                    if (!entry.isDirectory) {
                        input.getInputStream(entry).use { stream -> stream.copyTo(output) }
                    }
                    output.closeEntry()
                }
                listOf("classes.dex" to primary, "classes2.dex" to secondary).forEach { (name, file) ->
                    output.putNextEntry(java.util.zip.ZipEntry(name))
                    output.write(file.readBytes())
                    output.closeEntry()
                }
            }
        }
        assertTrue("Fixture must retain AndroidManifest.xml", ZipFile(sourceApk).use { it.getEntry("AndroidManifest.xml") != null })
        assertTrue("Fixture must contain both synthetic DEX files", ZipFile(sourceApk).use {
            it.getEntry("classes.dex") != null && it.getEntry("classes2.dex") != null
        })

        val merged = com.example.engine.DexMergeEngine.mergeDexEntries(
            sourceApk, mapOf("classes.dex" to replacement.readBytes()), 34
        )
        assertEquals(setOf("classes.dex"), merged.keys)
        val outputApk = File(dir, "multidex_signed.apk")
        val signing = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outputApk,
            entryReplacements = merged,
            keystoreFile = resolveProjectFile("debug.keystore"),
            storePassword = "android".toCharArray(),
            keyAlias = "androiddebugkey",
            keyPassword = "android".toCharArray()
        )
        assertTrue("Multidex APK repack/sign failed: " + signing.message, signing.success)
        assertTrue(ApkSigningEngine.verifyApkSignature(outputApk).isVerified)
        val alignment = ApkSigningEngine.verifyZipAlignment(outputApk, 4)
        assertTrue(alignment.message, alignment.isAligned)
        assertTrue("Stored payload must be checked", alignment.checkedStoredEntries >= 1)

        ZipFile(outputApk).use { zip ->
            val primaryOut = File(dir, "primary_out.dex")
            zip.getInputStream(zip.getEntry("classes.dex")).use { input ->
                primaryOut.outputStream().use { output -> input.copyTo(output) }
            }
            val primaryReport = com.example.engine.DexSmaliEngine.inspectDexFile(primaryOut, 20, 34)
            assertTrue(primaryReport.error.orEmpty(), primaryReport.success)
            assertEquals(setOf("Lsample/A;", "Lsample/B;"), primaryReport.classes.map { it.descriptor }.toSet())
            val patchedClass = com.example.engine.DexSmaliEngine.disassembleClassToSmali(primaryOut, "Lsample/A;", 34)
            assertTrue(patchedClass.success)
            assertTrue(patchedClass.smaliCode.contains("patchedA"))
            assertFalse(patchedClass.smaliCode.contains("originalA"))

            val secondaryBytes = zip.getInputStream(zip.getEntry("classes2.dex")).use { it.readBytes() }
            org.junit.Assert.assertArrayEquals("Untouched secondary DEX must remain byte-identical", secondary.readBytes(), secondaryBytes)
            val secondaryOut = File(dir, "secondary_out.dex").apply { writeBytes(secondaryBytes) }
            val secondaryReport = com.example.engine.DexSmaliEngine.inspectDexFile(secondaryOut, 20, 34)
            assertTrue(secondaryReport.success)
            assertEquals(setOf("Lsample/C;", "Lsample/D;"), secondaryReport.classes.map { it.descriptor }.toSet())
        }
    }

'''
    anchor = "    @Test\n    fun apksig_isAvailableAndReportsDistinctCertAndPublicKeyFingerprints()"
    if e2e.count(anchor) != 1:
        raise SystemExit("E2E test insertion anchor mismatch")
    e2e = e2e.replace(anchor, test + anchor, 1)
    e2e_file.write_text(e2e, encoding="utf-8")
    print("MULTIDEX_SIGNED_APK_E2E_TEST_ADDED=true")
else:
    print("MULTIDEX_SIGNED_APK_E2E_TEST_ALREADY_PRESENT=true")

print("P0_APK_DEX_ALIGNMENT_CLOSEOUT_APPLIED=true")
