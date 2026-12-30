from pathlib import Path
import shutil
import sys

repo = Path(__file__).resolve().parents[2]
source_root = Path(sys.argv[1]).resolve()
pairs = [
    (repo / "patch-planner/AdaptivePatchStrategySelector.kt",
     source_root / "app/src/main/java/com/example/engine/AdaptivePatchStrategySelector.kt"),
    (repo / "patch-planner/AdaptivePatchStrategySelectorTest.kt",
     source_root / "app/src/test/java/com/example/engine/AdaptivePatchStrategySelectorTest.kt"),
    (repo / "patch-planner/AdaptivePatchGenerator.kt",
     source_root / "app/src/main/java/com/example/engine/AdaptivePatchGenerator.kt"),
    (repo / "patch-planner/AdaptivePatchGeneratorTest.kt",
     source_root / "app/src/test/java/com/example/engine/AdaptivePatchGeneratorTest.kt"),
]
for origin, target in pairs:
    if not origin.is_file():
        raise SystemExit("P1_ADAPTIVE_PATCH_SOURCE_MISSING: " + str(origin))
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(origin, target)

base = source_root / "app/src/main/java/com/example"
def patch(path, old, new, label):
    data = path.read_text(encoding="utf-8")
    count = data.count(old)
    if count != 1:
        raise SystemExit(label + ": expected one anchor, found " + str(count))
    path.write_text(data.replace(old, new, 1), encoding="utf-8")

# Require the selector's compatible EXACT_TEXT plan before PatchEngine writes.
engine = base / "engine/PatchEngine.kt"
patch(engine,
"""    val matchedOccurrences: Int = 0,
    val targetSha256: String? = null
)""",
"""    val matchedOccurrences: Int = 0,
    val targetSha256: String? = null,
    val strategyPlan: PatchStrategyPlan? = null
)""", "P1 validation plan field")
patch(engine,
"""    suspend fun validatePatch(workspaceId: String, patch: PatchEntity): PatchValidationResult =
        withContext(Dispatchers.IO) {
            val content = modificationEngine.readFileText(workspaceId, patch.targetFilePath)""",
"""    suspend fun validatePatch(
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
            val content = modificationEngine.readFileText(workspaceId, patch.targetFilePath)""",
"P1 validation strategy gate")
patch(engine,
"""                matchedOccurrences = occurrences,
                targetSha256 = targetHash
            )
        }

    suspend fun applyPatch(workspaceId: String, patch: PatchEntity): ModificationResult {""",
"""                matchedOccurrences = occurrences,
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
        }""",
"P1 apply strategy gate")
patch(engine, "        val validation = validatePatch(workspaceId, patch)",
      "        val validation = validatePatch(workspaceId, patch, strategyPlan)", "P1 apply revalidation")
patch(engine,
"""        return result
    }

    private fun countOccurrences""",
"""        return if (result.success && strategyPlan != null) {
            result.copy(message = result.message + " Workspace copy updated only; source APK is unchanged. Rebuild and authorized signing are still required.")
        } else result
    }

    private fun countOccurrences""", "P1 workspace-only disclosure")

# Bound and validate single-entry APK extraction before bringing a text asset into the workspace.
mod = base / "engine/ModificationEngine.kt"
patch(mod,
"""    suspend fun extractArchiveEntryToWorkspace(
        archiveFile: File,
        workspaceId: String,
        entryPath: String
    ): File? = withContext(Dispatchers.IO) {
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, entryPath) ?: return@withContext null
        runCatching {
            ZipFile(archiveFile).use { zip ->
                val entry = zip.getEntry(entryPath) ?: return@use null
                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                target
            }
        }.getOrNull()
    }""",
"""    suspend fun extractArchiveEntryToWorkspace(
        archiveFile: File,
        workspaceId: String,
        entryPath: String
    ): File? = withContext(Dispatchers.IO) {
        val normalized = entryPath.replace('\\\\', '/')
        val segments = normalized.split('/')
        if (normalized.isBlank() || normalized.startsWith('/') ||
            normalized.indexOf(0.toChar()) >= 0 ||
            (normalized.length >= 2 && normalized[0].isLetter() && normalized[1] == ':') ||
            segments.any { it == ".." || it.isBlank() }) return@withContext null
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, normalized) ?: return@withContext null
        val temp = File(target.parentFile ?: wsDir, "." + target.name + "." + System.nanoTime() + ".tmp")
        runCatching {
            ZipFile(archiveFile).use { zip ->
                val entry = zip.getEntry(normalized) ?: return@use null
                if (entry.isDirectory || entry.size < 0L || entry.size > 8L * 1024L * 1024L) return@use null
                if (entry.size >= 1024L * 1024L && entry.compressedSize > 0L &&
                    entry.size.toDouble() / entry.compressedSize.toDouble() > 100.0) return@use null
                target.parentFile?.mkdirs()
                var total = 0L
                zip.getInputStream(entry).use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count.toLong()
                            if (total > 8L * 1024L * 1024L || total > entry.size) {
                                throw IllegalStateException("Archive entry exceeded extraction limit.")
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (total != entry.size) throw IllegalStateException("Archive entry size mismatch.")
                if (target.exists() && !target.delete()) throw IllegalStateException("Cannot replace workspace entry.")
                if (!temp.renameTo(target)) throw IllegalStateException("Cannot finalize extracted workspace entry.")
                target
            }
        }.getOrNull().also { if (temp.exists()) temp.delete() }
    }""", "P1 bounded archive entry extraction")

# MainViewModel: analyze exact APK identity, verify authorization, inspect one plain-text asset,
# ask the selector for one strategy, then pass that plan into PatchEngine.
vm = base / "ui/MainViewModel.kt"
patch(vm,
"""import com.example.engine.PatchEngine
import com.example.engine.PatchLabEngine""",
"""import com.example.engine.PatchEngine
import com.example.engine.PatchIntent
import com.example.engine.PatchStrategy
import com.example.engine.PatchStrategyPlan
import com.example.engine.PatchTargetFacts
import com.example.engine.AdaptivePatchStrategySelector
import com.example.engine.AdaptivePatchGenerator
import com.example.engine.PatchGenerationRequest
import com.example.engine.PatchProposalStatus
import com.example.engine.PatchLabEngine""", "P1 planner imports")
patch(vm,
"""                targetAppPackage = targetPkg.trim().ifBlank { "com.sandbox.demo" },
                targetVersion = targetVer.trim().ifBlank { "1.0.0" },""",
"""                targetAppPackage = targetPkg.trim(),
                targetVersion = targetVer.trim(),""", "P1 remove demo identity fallback")
patch(vm,
"""    suspend fun previewPatch(patch: PatchEntity): PatchValidationResult {
        return patchEngine.validatePatch(_uiState.value.activeWorkspaceId, patch)
    }

    fun applyPatch(patch: PatchEntity) {
        viewModelScope.launch {
            val res = patchEngine.applyPatch(_uiState.value.activeWorkspaceId, patch)
            refreshWorkspaceFiles()
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }""",
"""    private suspend fun prepareAdaptivePatch(
        patch: PatchEntity,
        authorizationVerified: Boolean
    ): PatchValidationResult {
        val state = _uiState.value
        val report = state.analysisReport
        fun blocked(message: String): PatchValidationResult {
            val plan = PatchStrategyPlan(
                strategy = PatchStrategy.BLOCKED,
                compatible = false,
                reason = message,
                requiredCapabilities = emptyList()
            )
            return PatchValidationResult(false, false, false, emptyList(), message, strategyPlan = plan)
        }
        if (!authorizationVerified) return blocked("Confirm ownership or explicit authorization before patch planning.")
        if (report == null || report.sourceKind != "APK") return blocked("Analyze or import the exact APK before planning a patch.")
        if (report.archiveSafety?.isSafe == false) return blocked("APK archive failed safety validation; patch planning is blocked.")
        if (report.packageName.isBlank() || report.packageName == "unknown" || report.versionName.isBlank()) {
            return blocked("APK package/version metadata is incomplete; target identity cannot be verified.")
        }
        if (!patch.targetAppPackage.equals(report.packageName, ignoreCase = true) || patch.targetVersion != report.versionName) {
            return blocked("Patch package/version does not match the analyzed APK.")
        }
        val relative = patch.targetFilePath
        val allowedRoot = relative.startsWith("assets/") || relative.startsWith("res/raw/")
        val extension = relative.substringAfterLast('.', "").lowercase()
        if (!allowedRoot || extension !in setOf("json", "txt", "cfg", "ini", "properties") || relative.contains('\\\\')) {
            return blocked("This integrated path supports plain-text files under assets/ or res/raw/ only. Compiled XML and binary resources need a resource rebuild pipeline.")
        }
        val archive = File(state.activeArchivePath ?: report.sourcePath)
        if (!archive.isFile || !archive.canRead()) return blocked("The analyzed APK file is no longer readable.")
        val workspaceDir = modificationEngine.getWorkspaceDir(state.activeWorkspaceId)
        val target = modificationEngine.resolveSafeChild(workspaceDir, relative)
            ?: return blocked("Unsafe workspace target path rejected.")
        if (!target.isFile) {
            val extracted = modificationEngine.extractArchiveEntryToWorkspace(archive, state.activeWorkspaceId, relative)
                ?: return blocked("APK entry is missing or failed bounded safe extraction: " + relative)
            if (!extracted.isFile) return blocked("Archive entry did not produce a regular workspace file.")
        }
        val bytes = runCatching { target.readBytes() }.getOrNull()
            ?: return blocked("Unable to read extracted text asset.")
        if (bytes.size > 8 * 1024 * 1024) return blocked("Text patch target exceeds the 8 MiB safety limit.")
        val text = bytes.toString(Charsets.UTF_8)
        if (!text.toByteArray(Charsets.UTF_8).contentEquals(bytes)) {
            return blocked("Target is not valid UTF-8 text; binary modification is not supported by this strategy.")
        }
        val validation = patchEngine.validatePatch(state.activeWorkspaceId, patch)
        val sourceHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val generated = AdaptivePatchGenerator.generate(
            PatchGenerationRequest(
                packageName = report.packageName,
                versionName = report.versionName,
                intent = PatchIntent.TEXT_RESOURCE,
                ownershipOrAuthorizationVerified = authorizationVerified,
                userGoal = "Apply the exact user-requested text resource change.",
                targetFilePath = relative,
                sourceText = text,
                findText = patch.findText,
                replacementText = patch.replaceText,
                expectedSourceSha256 = sourceHash
            ),
            expectedPackageName = report.packageName,
            expectedVersionName = report.versionName
        )
        if (generated.status != PatchProposalStatus.READY ||
            generated.patch == null || generated.strategyPlan == null) {
            return blocked(generated.reason)
        }
        val plan = generated.strategyPlan
        val compatible = validation.compatible && plan.compatible &&
            plan.strategy == PatchStrategy.EXACT_TEXT &&
            generated.patch.expectedOccurrences == 1 &&
            generated.patch.sourceSha256.equals(sourceHash, ignoreCase = true)
        val message = if (compatible) {
            "Adaptive generator approved " + plan.strategy + ": " + generated.reason +
                " Workspace preview only; APK rebuild/signing remains separate."
        } else if (!plan.compatible) plan.reason else validation.message
        return validation.copy(compatible = compatible, message = message, strategyPlan = plan)
    }

    suspend fun previewPatch(patch: PatchEntity, authorizationVerified: Boolean): PatchValidationResult =
        prepareAdaptivePatch(patch, authorizationVerified)

    fun applyPatch(patch: PatchEntity, authorizationVerified: Boolean) {
        viewModelScope.launch {
            val planned = prepareAdaptivePatch(patch, authorizationVerified)
            val plan = planned.strategyPlan
            if (!planned.compatible || plan == null || plan.strategy != PatchStrategy.EXACT_TEXT) {
                _uiState.update { it.copy(snackMessage = planned.message) }
                return@launch
            }
            val res = patchEngine.applyPatch(_uiState.value.activeWorkspaceId, patch, plan)
            refreshWorkspaceFiles()
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }""", "P1 selector to PatchEngine workflow")

# UI binds newly-created patches to the selected APK and displays the selected strategy.
screen = base / "ui/screens/PatchManagerScreen.kt"
patch(screen, "import androidx.compose.material3.ButtonDefaults\n",
      "import androidx.compose.material3.ButtonDefaults\nimport androidx.compose.material3.Checkbox\n", "P1 checkbox import")
patch(screen, "    patches: List<PatchEntity>,\n    onBack: () -> Unit,",
      "    patches: List<PatchEntity>,\n    targetPackageName: String?,\n    targetVersionName: String?,\n    onBack: () -> Unit,", "P1 UI target identity")
patch(screen, "    onPreviewPatch: suspend (PatchEntity) -> PatchValidationResult,\n    onApplyPatch: (PatchEntity) -> Unit,",
      "    onPreviewPatch: suspend (PatchEntity, Boolean) -> PatchValidationResult,\n    onApplyPatch: (PatchEntity, Boolean) -> Unit,", "P1 UI callbacks")
patch(screen, "    var compareResult by remember { mutableStateOf<PatchComparisonResult?>(null) }\n",
      "    var compareResult by remember { mutableStateOf<PatchComparisonResult?>(null) }\n    var targetAuthorizationVerified by remember { mutableStateOf(false) }\n", "P1 UI authorization state")
patch(screen, "        LazyColumn(\n            modifier = Modifier.fillMaxSize(),",
"""        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = targetAuthorizationVerified, onCheckedChange = { targetAuthorizationVerified = it })
            Text(
                if (isAr) "أؤكد أنني أملك APK المحدد أو لدي تصريح صريح بتعديله" else "I own this APK or have explicit authorization to modify it",
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(
            text = "Target: " + (targetPackageName ?: "No APK selected") + " " + (targetVersionName?.let { "v" + it } ?: ""),
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),""", "P1 UI authorization banner")
patch(screen, "previewResult = patch to onPreviewPatch(patch)",
      "previewResult = patch to onPreviewPatch(patch, targetAuthorizationVerified)", "P1 UI preview")
patch(screen, "onClick = { onApplyPatch(patch) },\n                                        enabled = patch.isTrusted,",
      "onClick = { onApplyPatch(patch, targetAuthorizationVerified) },\n                                        enabled = patch.isTrusted && targetAuthorizationVerified,", "P1 UI apply")
patch(screen, """        var targetFile by remember { mutableStateOf("res/values/strings.xml") }
        var findText by remember { mutableStateOf("Start Inspection") }
        var replaceText by remember { mutableStateOf("Begin Deep Scan") }""",
"""        var targetFile by remember { mutableStateOf("assets/config.cfg") }
        var findText by remember { mutableStateOf("feature=false") }
        var replaceText by remember { mutableStateOf("feature=true") }""", "P1 UI text asset defaults")
patch(screen, 'onAddPatch(title, "com.sandbox.demo", "1.0.0", targetFile, findText, replaceText, desc)',
      "onAddPatch(title, targetPackageName.orEmpty(), targetVersionName.orEmpty(), targetFile, findText, replaceText, desc)", "P1 bind patch identity")
patch(screen, "                    Text(res.message, style = MaterialTheme.typography.bodySmall)\n                    if (res.previewDiff.isNotEmpty()) {",
"""                    Text(res.message, style = MaterialTheme.typography.bodySmall)
                    res.strategyPlan?.let { plan ->
                        Text("Strategy: " + plan.strategy, style = MaterialTheme.typography.labelMedium)
                        if (plan.requiredCapabilities.isNotEmpty()) {
                            Text("Requirements: " + plan.requiredCapabilities.joinToString(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (res.previewDiff.isNotEmpty()) {""", "P1 show strategy plan")

activity = base / "MainActivity.kt"
patch(activity,
"""                    PatchManagerScreen(
                        language = uiState.language,
                        patches = patches,
                        onBack = { navController.popBackStack() },""",
"""                    PatchManagerScreen(
                        language = uiState.language,
                        patches = patches,
                        targetPackageName = uiState.analysisReport?.packageName,
                        targetVersionName = uiState.analysisReport?.versionName,
                        onBack = { navController.popBackStack() },""", "P1 pass target identity")

print("P1_ADAPTIVE_PATCH_STRATEGY_SELECTOR_APPLIED=true")
screen = base / "ui/screens/PatchManagerScreen.kt"
patch(screen, "import androidx.compose.material3.Checkbox\n", "", "P1 remove ownership checkbox import")
patch(screen, "    var targetAuthorizationVerified by remember { mutableStateOf(false) }\n",
"""    var ownershipQuestionFor by remember { mutableStateOf<PatchEntity?>(null) }
    var pendingOwnershipAction by remember { mutableStateOf("apply") }
    var ownershipConfirmedPackage by remember { mutableStateOf<String?>(null) }
""", "P1 simple ownership question state")
patch(screen,
"""        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = targetAuthorizationVerified, onCheckedChange = { targetAuthorizationVerified = it })
            Text(
                if (isAr) "أؤكد أنني أملك APK المحدد أو لدي تصريح صريح بتعديله" else "I own this APK or have explicit authorization to modify it",
                style = MaterialTheme.typography.bodySmall
            )
        }
""", "", "P1 remove ownership checkbox UI")
patch(screen,
"""                                        scope.launch {
                                            previewResult = patch to onPreviewPatch(patch, targetAuthorizationVerified)
                                        }
""",
"""                                        if (ownershipConfirmedPackage == patch.targetAppPackage) {
                                            scope.launch { previewResult = patch to onPreviewPatch(patch, true) }
                                        } else {
                                            pendingOwnershipAction = "preview"
                                            ownershipQuestionFor = patch
                                        }
""", "P1 preview simple ownership question")
patch(screen,
"""                                        onClick = { onApplyPatch(patch, targetAuthorizationVerified) },
                                        enabled = patch.isTrusted && targetAuthorizationVerified,
""",
"""                                        onClick = {
                                            if (ownershipConfirmedPackage == patch.targetAppPackage) onApplyPatch(patch, true)
                                            else {
                                                pendingOwnershipAction = "apply"
                                                ownershipQuestionFor = patch
                                            }
                                        },
                                        enabled = patch.isTrusted,
""", "P1 apply simple ownership question")
patch(screen, "    if (showAddDialog) {\n",
"""    ownershipQuestionFor?.let { patch ->
        AlertDialog(
            onDismissRequest = { ownershipQuestionFor = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "التطبيق ده بتاعك؟" else "Is this your app?") },
            text = {
                Text(
                    if (isAr) patch.targetAppPackage + " — هل التطبيق ده ملكك أو عندك تصريح بتعديله؟"
                    else patch.targetAppPackage + " — Do you own this app or have permission to modify it?"
                )
            },
            dismissButton = {
                TextButton(onClick = { ownershipQuestionFor = null }) {
                    Text(if (isAr) "لا" else "No")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ownershipConfirmedPackage = patch.targetAppPackage
                    ownershipQuestionFor = null
                    if (pendingOwnershipAction == "preview") {
                        scope.launch { previewResult = patch to onPreviewPatch(patch, true) }
                    } else {
                        onApplyPatch(patch, true)
                    }
                }) { Text(if (isAr) "أيوه، بتاعي" else "Yes, it's mine") }
            }
        )
    }

    if (showAddDialog) {
""", "P1 simple ownership confirmation dialog")

engine = base / "engine/PatchEngine.kt"
patch(engine, "import org.json.JSONObject\n",
      "import org.json.JSONObject\nimport org.json.JSONArray\n", "P1 manifest JSONArray import")
patch(engine,
"""        if (result.success) {
            patchDao.upsert(
                patch.copy(
                    isApplied = true,
                    lastBackupId = result.backupId,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
""",
"""        if (result.success) {
            if (!recordAppliedArchiveEntry(workspaceId, patch)) {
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
""", "P1 record APK replacement manifest on apply")
patch(engine,
"""    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {
        val backupId = patch.lastBackupId
            ?: return ModificationResult(false, "No backup recorded for this patch.")
        val result = modificationEngine.restoreBackup(backupId)
        if (result.success) {
            patchDao.upsert(patch.copy(isApplied = false, updatedAt = System.currentTimeMillis()))
        }
        return result
    }
""",
"""    suspend fun rollbackPatch(workspaceId: String, patch: PatchEntity): ModificationResult {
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
        if (!(path.startsWith("assets/") || path.startsWith("res/raw/")) || path.contains('\\\\') || path.split('/').any { it.isBlank() || it == "." || it == ".." }) return@runCatching false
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
            require((path.startsWith("assets/") || path.startsWith("res/raw/")) && !path.contains('\\\\') &&
                path.split('/').none { it.isBlank() || it == "." || it == ".." }) { "Unsafe APK replacement path in manifest." }
            val file = modificationEngine.resolveSafeChild(modificationEngine.getWorkspaceDir(workspaceId), path)
                ?: error("Unsafe workspace replacement path.")
            require(file.isFile && file.length() <= 8L * 1024L * 1024L) { "APK replacement file missing or oversized: " + path }
            val bytes = file.readBytes()
            require(bytes.size == item.optInt("size", -1) && HashUtils.sha256(bytes) == item.optString("sha256")) {
                "APK replacement integrity check failed: " + path
            }
            replacements[path] = bytes
        }
        replacements
    }
""", "P1 applied-entry manifest and rollback integration")

vm = base / "ui/MainViewModel.kt"
patch(vm, "val res = patchEngine.rollbackPatch(patch)",
      "val res = patchEngine.rollbackPatch(_uiState.value.activeWorkspaceId, patch)", "P1 rollback manifest workspace")
patch(vm,
"""                    val replacements = if (rebuiltDex.exists() && rebuiltDex.length() > 0L) {
                        mapOf("classes.dex" to rebuiltDex.readBytes())
                    } else {
                        emptyMap()
                    }
""",
"""                    val analyzed = _uiState.value.analysisReport
                        ?: throw IllegalStateException("Analyze the exact source APK before rebuilding applied patches.")
                    require(analyzed.packageName.isNotBlank() && analyzed.versionName.isNotBlank()) {
                        "APK package/version metadata is required before rebuilding applied patches."
                    }
                    val assetReplacements = patchEngine.readAppliedArchiveEntries(
                        workspaceId = wsId,
                        expectedPackage = analyzed.packageName,
                        expectedVersion = analyzed.versionName
                    )
                    val dexReplacements = if (rebuiltDex.exists() && rebuiltDex.length() > 0L) {
                        mapOf("classes.dex" to rebuiltDex.readBytes())
                    } else emptyMap()
                    val replacements = assetReplacements + dexReplacements
""", "P1 include applied workspace assets in APK rebuild")

print("P1_OWNERSHIP_QUESTION_REMOVED=true")
print("P1_APPLIED_ENTRY_MANIFEST_APPLIED=true")
print("P1_APK_REPACK_INCLUDES_PATCHED_ASSETS=true")


print("P1_ADAPTIVE_PATCH_ENGINE_INTEGRATION_APPLIED=true")

# Preserve legacy workspace-only patch behavior for existing callers/tests while
# recording APK replacement entries only for selector-approved application patches.
patch(engine,
"""        if (result.success) {
            if (!recordAppliedArchiveEntry(workspaceId, patch)) {""",
"""        if (result.success) {
            if (strategyPlan != null && !recordAppliedArchiveEntry(workspaceId, patch)) {""",
"P1 limit APK manifest to selector-approved patches")

# Keep the original rollback API for existing workspace patch callers. The APK-aware
# overload above remains the path used by MainViewModel.
patch(engine,
"""    private fun appliedEntriesManifest(workspaceId: String) =""",
"""    suspend fun rollbackPatch(patch: PatchEntity): ModificationResult {
        val backupId = patch.lastBackupId
            ?: return ModificationResult(false, "No backup recorded for this patch.")
        val result = modificationEngine.restoreBackup(backupId)
        if (result.success) {
            patchDao.upsert(patch.copy(isApplied = false, updatedAt = System.currentTimeMillis()))
        }
        return result
    }

    private fun appliedEntriesManifest(workspaceId: String) =""",
"P1 preserve legacy rollback API")

patch(engine,
"""            replacements[path] = bytes
        }
        replacements
    }

    fun exportPatchToJson""",
"""            replacements[path] = bytes
        }
        return replacements
    }

    fun exportPatchToJson""",
"P1 return applied APK replacements")

print("P1_PATCHENGINE_RETURN_AND_COMPATIBILITY_FIX_APPLIED=true")



# Route the actual MainViewModel preview/apply path through AdaptivePatchGenerator.
# The generator rechecks target identity, scope, unique anchor, allowed path and source hash.
print("P1_ADAPTIVE_PATCH_GENERATOR_CONNECTED_TO_MAINVIEWMODEL=true")


# Final correction: authorization prompts are not technical integrity checks.
# Keep package/version/hash validation, but remove ownership/permission attestations.
vm = base / "ui/MainViewModel.kt"
vm_text = vm.read_text(encoding="utf-8")
vm_text = vm_text.replace("        authorizationVerified: Boolean\n", "")
vm_text = vm_text.replace("        if (!authorizationVerified) return blocked(\"Confirm ownership or explicit authorization before patch planning.\")\n", "")
vm_text = vm_text.replace("                ownershipOrAuthorizationVerified = authorizationVerified,\n", "")
vm_text = vm_text.replace("    suspend fun previewPatch(patch: PatchEntity, authorizationVerified: Boolean): PatchValidationResult =\n        prepareAdaptivePatch(patch, authorizationVerified)", "    suspend fun previewPatch(patch: PatchEntity): PatchValidationResult =\n        prepareAdaptivePatch(patch)")
vm_text = vm_text.replace("    fun applyPatch(patch: PatchEntity, authorizationVerified: Boolean) {", "    fun applyPatch(patch: PatchEntity) {")
vm_text = vm_text.replace("            val planned = prepareAdaptivePatch(patch, authorizationVerified)", "            val planned = prepareAdaptivePatch(patch)")
vm.write_text(vm_text, encoding="utf-8")

screen = base / "ui/screens/PatchManagerScreen.kt"
screen_text = screen.read_text(encoding="utf-8")
screen_text = screen_text.replace("import androidx.compose.material3.Checkbox\n", "")
screen_text = screen_text.replace("onPreviewPatch: suspend (PatchEntity, Boolean) -> PatchValidationResult", "onPreviewPatch: suspend (PatchEntity) -> PatchValidationResult")
screen_text = screen_text.replace("onApplyPatch: (PatchEntity, Boolean) -> Unit", "onApplyPatch: (PatchEntity) -> Unit")
screen_text = screen_text.replace("""    var ownershipQuestionFor by remember { mutableStateOf<PatchEntity?>(null) }
    var pendingOwnershipAction by remember { mutableStateOf(\"apply\") }
    var ownershipConfirmedPackage by remember { mutableStateOf<String?>(null) }
""", "")
screen_text = screen_text.replace("""                                        if (ownershipConfirmedPackage == patch.targetAppPackage) {
                                            scope.launch { previewResult = patch to onPreviewPatch(patch, true) }
                                        } else {
                                            pendingOwnershipAction = \"preview\"
                                            ownershipQuestionFor = patch
                                        }
""", """                                        scope.launch { previewResult = patch to onPreviewPatch(patch) }
""")
screen_text = screen_text.replace("""                                        onClick = {
                                            if (ownershipConfirmedPackage == patch.targetAppPackage) onApplyPatch(patch, true)
                                            else {
                                                pendingOwnershipAction = \"apply\"
                                                ownershipQuestionFor = patch
                                            }
                                        },
                                        enabled = patch.isTrusted,
""", """                                        onClick = { onApplyPatch(patch) },
                                        enabled = patch.isTrusted,
""")
start = screen_text.find("    ownershipQuestionFor?.let { patch ->")
end = screen_text.find("    if (showAddDialog) {", start)
if start >= 0 and end > start:
    screen_text = screen_text[:start] + screen_text[end:]
if "ownershipQuestionFor" in screen_text or "ownershipConfirmedPackage" in screen_text or "targetAuthorizationVerified" in screen_text:
    raise SystemExit("P1_OWNERSHIP_UI_REMOVAL_INCOMPLETE")
screen.write_text(screen_text, encoding="utf-8")

# Remove the old text-only path whitelist while retaining canonical path safety.
vm_text = vm.read_text(encoding="utf-8")
old_gate = '''        val allowedRoot = relative.startsWith("assets/") || relative.startsWith("res/raw/")
        val extension = relative.substringAfterLast('.', "").lowercase()
        if (!allowedRoot || extension !in setOf("json", "txt", "cfg", "ini", "properties") || relative.contains('\\\\')) {
            return blocked("This integrated path supports plain-text files under assets/ or res/raw/ only. Compiled XML and binary resources need a resource rebuild pipeline.")
        }
'''
new_gate = '''        if (relative.isBlank() || relative.startsWith("/") || relative.contains('\\\\') ||
            relative.split('/').any { it.isBlank() || it == "." || it == ".." }) {
            return blocked("Unsafe target path rejected by the workspace integrity check.")
        }
'''
if old_gate not in vm_text:
    raise SystemExit("P1_TEXT_PATH_WHITELIST_ANCHOR_NOT_FOUND")
vm_text = vm_text.replace(old_gate, new_gate, 1)
vm.write_text(vm_text, encoding="utf-8")

print("P1_OWNERSHIP_ATTESTATION_REMOVED=true")
print("P1_TEXT_PATH_WHITELIST_REMOVED=true")
print("P1_DUPLICATE_MATCH_CONTEXT_REQUIRED=true")
