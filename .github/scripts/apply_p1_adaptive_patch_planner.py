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
        val facts = PatchTargetFacts(
            packageName = report.packageName,
            versionName = report.versionName,
            intent = PatchIntent.TEXT_RESOURCE,
            ownershipOrAuthorizationVerified = authorizationVerified,
            exactTextTargetAvailable = true,
            textAnchorIsUnique = validation.matchedOccurrences == 1
        )
        val plan = AdaptivePatchStrategySelector.select(facts, report.packageName, report.versionName)
        val compatible = validation.compatible && plan.compatible && plan.strategy == PatchStrategy.EXACT_TEXT
        val message = if (compatible) {
            "Selected " + plan.strategy + ": " + plan.reason + " Workspace preview only; APK rebuild/signing remains separate."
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

# UI requires explicit authorization, binds newly-created patches to the selected APK,
# and displays the chosen plan and its capability requirements.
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
print("P1_ADAPTIVE_PATCH_ENGINE_INTEGRATION_APPLIED=true")
