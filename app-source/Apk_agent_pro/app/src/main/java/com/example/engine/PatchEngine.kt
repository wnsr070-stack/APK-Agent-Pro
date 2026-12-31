package com.example.engine

import com.example.core.DiffEngine
import com.example.core.HashUtils
import com.example.data.local.PatchDao
import com.example.data.local.PatchEntity
import com.example.domain.model.DiffLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

data class PatchValidationResult(
    val compatible: Boolean,
    val sha256Matched: Boolean,
    val targetFound: Boolean,
    val previewDiff: List<DiffLine>,
    val message: String,
    val matchedOccurrences: Int = 0,
    val targetSha256: String? = null,
    val strategyPlan: PatchStrategyPlan? = null
)

/**
 * Manages safe patches with SHA-256 verification, dry-run diff preview,
 * mandatory backup before apply, rollback, and JSON import/export.
 */
class PatchEngine(
    private val patchDao: PatchDao,
    private val modificationEngine: ModificationEngine
) {

    fun computePatchChecksum(patch: PatchEntity): String {
        val payload = "${patch.targetFilePath}\n${patch.findText}\n${patch.replaceText}"
        return HashUtils.sha256(payload)
    }

    suspend fun validatePatch(
        workspaceId: String,
        patch: PatchEntity,
        strategyPlan: PatchStrategyPlan? = null
    ): PatchValidationResult = withContext(Dispatchers.IO) {
            if (strategyPlan != null && (!strategyPlan.compatible || strategyPlan.strategy != PatchStrategy.EXACT_TEXT)) {
                return@withContext PatchValidationResult(
                    compatible = false, sha256Matched = false, targetFound = false,
                    previewDiff = emptyList(), message = strategyPlan.reason,
                    strategyPlan = strategyPlan
                )
            }
            val content = modificationEngine.readFileText(workspaceId, patch.targetFilePath)
                ?: return@withContext PatchValidationResult(
                    compatible = false,
                    sha256Matched = false,
                    targetFound = false,
                    previewDiff = emptyList(),
                    message = "Target file not found in workspace: ${patch.targetFilePath}"
                )

            val computedChecksum = computePatchChecksum(patch)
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
                targetSha256 = targetHash,
                strategyPlan = strategyPlan
            )
        }

    suspend fun applyPatch(
        workspaceId: String,
        patch: PatchEntity,
        strategyPlan: PatchStrategyPlan? = null
    ): ModificationResult {
        if (strategyPlan != null && (!strategyPlan.compatible || strategyPlan.strategy != PatchStrategy.EXACT_TEXT)) {
            return ModificationResult(false, strategyPlan.reason)
        }
        if (!patch.isTrusted) {
            return ModificationResult(false, "Untrusted patch blocked. Mark trusted after reviewing diff.")
        }
        val validation = validatePatch(workspaceId, patch, strategyPlan)
        if (!validation.compatible) {
            return ModificationResult(false, validation.message)
        }
        val original = modificationEngine.readFileText(workspaceId, patch.targetFilePath)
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
        )
        if (result.success) {
            if (strategyPlan != null && !recordAppliedArchiveEntry(workspaceId, patch)) {
                result.backupId?.let { modificationEngine.restoreBackup(it) }
                return ModificationResult(false, "Patch workspace update was rolled back because the APK replacement manifest could not be recorded safely.")
            }
            patchDao.upsert(
                patch.copy(
                    isApplied = true,
                    lastBackupId = result.backupId,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return if (result.success && strategyPlan != null) {
            result.copy(message = result.message + " Workspace copy updated only; source APK is unchanged. Rebuild and authorized signing are still required.")
        } else result
    }

    private fun countOccurrences(content: String, pattern: String): Int {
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

    suspend fun rollbackPatch(workspaceId: String, patch: PatchEntity): ModificationResult {
        val backupId = patch.lastBackupId
            ?: return ModificationResult(false, "No backup recorded for this patch.")
        val result = modificationEngine.restoreBackup(backupId)
        if (result.success) {
            if (!removeAppliedArchiveEntry(workspaceId, patch)) {
                return ModificationResult(false, "Workspace rollback completed, but the APK replacement manifest could not be updated. Rebuild is blocked until the manifest is repaired.")
            }
            patchDao.upsert(patch.copy(isApplied = false, updatedAt = System.currentTimeMillis()))
        }
        return result
    }

    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {
        val backupId = patch.lastBackupId
            ?: return ModificationResult(false, "No backup recorded for this patch.")
        val result = modificationEngine.restoreBackup(backupId)
        if (result.success) {
            patchDao.upsert(patch.copy(isApplied = false, updatedAt = System.currentTimeMillis()))
        }
        return result
    }

    private fun appliedEntriesManifest(workspaceId: String) =
        java.io.File(modificationEngine.getWorkspaceDir(workspaceId), ".apk_agent_pro_applied_entries.json")

    private fun writeAppliedEntriesManifest(file: java.io.File, root: JSONObject): Boolean {
        val temp = java.io.File(file.parentFile, file.name + ".tmp")
        return runCatching {
            temp.writeText(root.toString(2), Charsets.UTF_8)
            if (file.exists() && !file.delete()) throw IllegalStateException("Cannot replace applied-entry manifest")
            if (!temp.renameTo(file)) throw IllegalStateException("Cannot finalize applied-entry manifest")
            true
        }.getOrDefault(false).also { if (temp.exists()) temp.delete() }
    }

    private fun recordAppliedArchiveEntry(workspaceId: String, patch: PatchEntity): Boolean = runCatching {
        val path = patch.targetFilePath
        if (path.isBlank() || path.startsWith("/") || path.contains('\\') || path.contains(':') || path.indexOf(0.toChar()) >= 0 || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return@runCatching false
        val target = modificationEngine.resolveSafeChild(modificationEngine.getWorkspaceDir(workspaceId), path) ?: return@runCatching false
        if (!target.isFile || target.length() > 8L * 1024L * 1024L) return@runCatching false
        val bytes = target.readBytes()
        val manifest = appliedEntriesManifest(workspaceId)
        val root = if (manifest.isFile) JSONObject(manifest.readText(Charsets.UTF_8)) else JSONObject()
        val existingPackage = root.optString("packageName", "")
        val existingVersion = root.optString("versionName", "")
        if ((existingPackage.isNotBlank() && existingPackage != patch.targetAppPackage) ||
            (existingVersion.isNotBlank() && existingVersion != patch.targetVersion)) return@runCatching false
        val old = root.optJSONArray("entries") ?: JSONArray()
        val byPath = linkedMapOf<String, JSONObject>()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            val oldPath = item.optString("path", "")
            if (oldPath.isNotBlank() && oldPath != path) byPath[oldPath] = item
        }
        byPath[path] = JSONObject().put("path", path).put("sha256", HashUtils.sha256(bytes)).put("size", bytes.size)
        val entries = JSONArray()
        byPath.values.forEach { entries.put(it) }
        val updated = JSONObject().put("schema", 1).put("packageName", patch.targetAppPackage)
            .put("versionName", patch.targetVersion).put("entries", entries)
        writeAppliedEntriesManifest(manifest, updated)
    }.getOrDefault(false)

    private fun removeAppliedArchiveEntry(workspaceId: String, patch: PatchEntity): Boolean = runCatching {
        val manifest = appliedEntriesManifest(workspaceId)
        if (!manifest.exists()) return@runCatching true
        val root = JSONObject(manifest.readText(Charsets.UTF_8))
        if (root.optString("packageName") != patch.targetAppPackage || root.optString("versionName") != patch.targetVersion) return@runCatching false
        val old = root.optJSONArray("entries") ?: JSONArray()
        val entries = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("path") != patch.targetFilePath) entries.put(item)
        }
        root.put("entries", entries)
        writeAppliedEntriesManifest(manifest, root)
    }.getOrDefault(false)

    fun readAppliedArchiveEntries(workspaceId: String, expectedPackage: String, expectedVersion: String): Map<String, ByteArray> {
        val manifest = appliedEntriesManifest(workspaceId)
        if (!manifest.exists()) return emptyMap()
        val root = JSONObject(manifest.readText(Charsets.UTF_8))
        require(root.optInt("schema", -1) == 1) { "Unsupported applied-entry manifest schema." }
        require(root.optString("packageName") == expectedPackage && root.optString("versionName") == expectedVersion) {
            "Applied patch manifest does not match the currently analyzed APK package/version."
        }
        val entries = root.optJSONArray("entries") ?: JSONArray()
        val replacements = linkedMapOf<String, ByteArray>()
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: error("Invalid applied-entry manifest record.")
            val path = item.optString("path", "")
            require(path.isNotBlank() && !path.startsWith("/") && !path.contains('\\') && !path.contains(':') &&
                path.indexOf(0.toChar()) < 0 && path.split('/').none { it.isBlank() || it == "." || it == ".." }) { "Unsafe APK replacement path in manifest." }
            val file = modificationEngine.resolveSafeChild(modificationEngine.getWorkspaceDir(workspaceId), path)
                ?: error("Unsafe workspace replacement path.")
            require(file.isFile && file.length() <= 8L * 1024L * 1024L) { "APK replacement file missing or oversized: " + path }
            val bytes = file.readBytes()
            require(bytes.size == item.optInt("size", -1) && HashUtils.sha256(bytes) == item.optString("sha256")) {
                "APK replacement integrity check failed: " + path
            }
            replacements[path] = bytes
        }
        return replacements
    }

    fun exportPatchToJson(patch: PatchEntity): String {
        return JSONObject().apply {
            put("title", patch.title)
            put("targetAppPackage", patch.targetAppPackage)
            put("targetVersion", patch.targetVersion)
            put("targetFilePath", patch.targetFilePath)
            put("findText", patch.findText)
            put("replaceText", patch.replaceText)
            put("description", patch.description)
            put("expectedSha256", computePatchChecksum(patch))
        }.toString(2)
    }

    fun importPatchFromJson(jsonText: String): PatchEntity? {
        return runCatching {
            val obj = JSONObject(jsonText)
            PatchEntity(
                id = "patch_${System.currentTimeMillis()}",
                title = obj.getString("title"),
                targetAppPackage = obj.optString("targetAppPackage", "com.sandbox.demo"),
                targetVersion = obj.optString("targetVersion", "1.0.0"),
                targetFilePath = obj.getString("targetFilePath"),
                findText = obj.getString("findText"),
                replaceText = obj.getString("replaceText"),
                description = obj.optString("description", "Imported patch"),
                expectedSha256 = obj.optString("expectedSha256", ""),
                isTrusted = false // Imported patches ALWAYS start untrusted!
            )
        }.getOrNull()
    }
}
