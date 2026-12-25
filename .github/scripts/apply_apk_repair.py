from pathlib import Path
import sys
r=Path(sys.argv[1]).resolve()
b=r/"app/src/main/java/com/example"
p=b/"engine/PatchEngine.kt"; m=b/"engine/ModificationEngine.kt"
t=r/"app/src/test/java/com/example/ApkAgentRobolectricTest.kt"
def rep(f,a,z,n):
 s=f.read_text(encoding="utf-8"); c=s.count(a)
 if c!=1: raise SystemExit(n+": expected 1 anchor, got "+str(c))
 f.write_text(s.replace(a,z,1),encoding="utf-8")
rep(p,"""data class PatchValidationResult(
    val compatible: Boolean,
    val sha256Matched: Boolean,
    val targetFound: Boolean,
    val previewDiff: List<DiffLine>,
    val message: String
)""","""data class PatchValidationResult(
    val compatible: Boolean,
    val sha256Matched: Boolean,
    val targetFound: Boolean,
    val previewDiff: List<DiffLine>,
    val message: String,
    val matchedOccurrences: Int = 0,
    val targetSha256: String? = null
)""","validation model")
rep(p,"""                    previewDiff = emptyList(),
                    message = "Target file not found in workspace: \${patch.targetFilePath}"
                )""","""                    previewDiff = emptyList(),
                    message = "Target file not found in workspace: \${patch.targetFilePath}",
                    matchedOccurrences = 0,
                    targetSha256 = null
                )""","missing target")
rep(p,"""            val computedChecksum = computePatchChecksum(patch)
            val shaOk = patch.expectedSha256.isBlank() || patch.expectedSha256.equals(computedChecksum, ignoreCase = true)
            val hasPattern = patch.findText.isNotEmpty() && content.contains(patch.findText)
            val updated = if (hasPattern) content.replace(patch.findText, patch.replaceText) else content
            val diff = DiffEngine.computeDiff(content, updated)

            val msg = when {
                !shaOk -> "SHA-256 integrity mismatch! Patch blocked until verified."
                !hasPattern -> "Pattern not found in \${patch.targetFilePath}. Incompatible version or already applied."
                else -> "Compatible. Preview ready with backup enforced."
            }
            PatchValidationResult(
                compatible = shaOk && hasPattern,
                sha256Matched = shaOk,
                targetFound = hasPattern,
                previewDiff = diff,
                message = msg
            )""","""            val computedChecksum = computePatchChecksum(patch)
            val shaOk = patch.expectedSha256.isBlank() || patch.expectedSha256.equals(computedChecksum, ignoreCase = true)
            val occurrences = countOccurrences(content, patch.findText)
            val uniqueMatch = patch.findText.isNotBlank() && occurrences == 1
            val updated = if (uniqueMatch) content.replaceFirst(patch.findText, patch.replaceText) else content
            val diff = DiffEngine.computeDiff(content, updated)
            val targetHash = HashUtils.sha256(content)
            val msg = when {
                !shaOk -> "Patch definition SHA-256 mismatch. Patch blocked."
                patch.findText.isBlank() -> "Empty search pattern is not allowed."
                occurrences == 0 -> "Pattern not found in \${patch.targetFilePath}."
                occurrences > 1 -> "Ambiguous patch blocked: pattern occurs $occurrences times; exactly one match is required."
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
            )""","unique match")
rep(p,"""        val original = modificationEngine.readFileText(workspaceId, patch.targetFilePath)
            ?: return ModificationResult(false, "Target file unreadable")
        val modified = original.replace(patch.findText, patch.replaceText)
        val result = modificationEngine.modifyFileWithBackup(
            workspaceId = workspaceId,
            relativePath = patch.targetFilePath,
            newContent = modified,
            note = "Patch applied: \${patch.title}"
        )""","""        val original = modificationEngine.readFileText(workspaceId, patch.targetFilePath)
            ?: return ModificationResult(false, "Target file unreadable")
        if (validation.targetSha256 == null || HashUtils.sha256(original) != validation.targetSha256) {
            return ModificationResult(false, "Target changed after validation. Revalidate before applying.")
        }
        val occurrences = countOccurrences(original, patch.findText)
        if (patch.findText.isBlank() || occurrences != 1) {
            return ModificationResult(false, "Patch requires exactly one non-empty match; found $occurrences.")
        }
        val modified = original.replaceFirst(patch.findText, patch.replaceText)
        val result = modificationEngine.modifyFileWithBackup(
            workspaceId = workspaceId,
            relativePath = patch.targetFilePath,
            newContent = modified,
            note = "Patch applied: \${patch.title}",
            expectedBeforeSha256 = validation.targetSha256
        )""","apply-time hash")
helper="""    private fun countOccurrences(content: String, pattern: String): Int {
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
rep(p,"    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {",helper+"    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {","occurrence helper")
rep(m,"""        newContent: String,
        note: String = "Manual edit"
    ): ModificationResult = withContext(Dispatchers.IO) {
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, relativePath)
            ?: return@withContext ModificationResult(false, "Invalid or unsafe path: $relativePath")

        val existed = target.exists()
        val oldContent = if (existed) target.readText(Charsets.UTF_8) else ""
        val beforeSha = if (existed) HashUtils.sha256(oldContent) else ""
        val backupId = if (existed) createBackupInternal(workspaceId, relativePath, target, beforeSha, note) else null""","""        newContent: String,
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
        val backupId = if (existed) createBackupInternal(workspaceId, relativePath, target, beforeSha, note) else null""","source hash guard")
addition="""    @Test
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
anchor="    @Test\n    fun "+chr(96)+"apk analysis parses valid dex and elf64 arm64 headers"+chr(96)+"() {"
rep(t,anchor,addition+anchor,"regression tests")
print("APK_REPAIR_OVERRIDE_APPLIED=true")
