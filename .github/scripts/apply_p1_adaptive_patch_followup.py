from pathlib import Path
import shutil
import sys

repo = Path(__file__).resolve().parents[2]
source_root = Path(sys.argv[1]).resolve()
if not source_root.is_dir():
    raise SystemExit("P1_ADAPTIVE_FOLLOWUP_SOURCE_ROOT_MISSING")

# Always synchronize the reviewed planner sources, even when the older P0
# marker gate skips the original source-override batch.
pairs = [
    (repo / "patch-planner/AdaptivePatchStrategySelector.kt", source_root / "app/src/main/java/com/example/engine/AdaptivePatchStrategySelector.kt"),
    (repo / "patch-planner/AdaptivePatchGenerator.kt", source_root / "app/src/main/java/com/example/engine/AdaptivePatchGenerator.kt"),
    (repo / "patch-planner/AdaptivePatchStrategySelectorTest.kt", source_root / "app/src/test/java/com/example/engine/AdaptivePatchStrategySelectorTest.kt"),
    (repo / "patch-planner/AdaptivePatchGeneratorTest.kt", source_root / "app/src/test/java/com/example/engine/AdaptivePatchGeneratorTest.kt"),
]
for origin, target in pairs:
    if not origin.is_file():
        raise SystemExit("P1_ADAPTIVE_FOLLOWUP_SOURCE_MISSING: " + str(origin))
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(origin, target)

base = source_root / "app/src/main/java/com/example"
vm = base / "ui/MainViewModel.kt"
vm_text = vm.read_text(encoding="utf-8")
old_imports = """import com.example.engine.PatchIntent
import com.example.engine.PatchStrategy
import com.example.engine.PatchStrategyPlan
import com.example.engine.PatchTargetFacts
import com.example.engine.AdaptivePatchStrategySelector
"""
new_imports = """import com.example.engine.PatchIntent
import com.example.engine.PatchStrategy
import com.example.engine.PatchStrategyPlan
import com.example.engine.AdaptivePatchGenerator
import com.example.engine.PatchGenerationRequest
import com.example.engine.PatchProposalStatus
"""
if old_imports in vm_text:
    vm_text = vm_text.replace(old_imports, new_imports, 1)
elif new_imports not in vm_text:
    raise SystemExit("P1_ADAPTIVE_FOLLOWUP_IMPORT_ANCHOR_MISSING")

start = vm_text.find("    private suspend fun prepareAdaptivePatch(")
end = vm_text.find("    fun rollbackPatch(", start)
if start < 0 or end <= start:
    raise SystemExit("P1_ADAPTIVE_FOLLOWUP_MAINVIEWMODEL_REGION_MISSING")
new_region = r'''    private suspend fun prepareAdaptivePatch(patch: PatchEntity): PatchValidationResult {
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
        if (report == null || report.sourceKind != "APK") return blocked("Analyze or import the exact APK before planning a patch.")
        if (report.archiveSafety?.isSafe == false) return blocked("APK archive failed safety validation; patch planning is blocked.")
        if (report.packageName.isBlank() || report.packageName == "unknown" || report.versionName.isBlank() || report.versionName == "—") {
            return blocked("APK package/version metadata is incomplete; target identity cannot be verified.")
        }
        if (!patch.targetAppPackage.equals(report.packageName, ignoreCase = true) || patch.targetVersion != report.versionName) {
            return blocked("Patch package/version does not match the analyzed APK.")
        }
        val relative = patch.targetFilePath
        val segments = relative.split('/')
        if (relative.isBlank() || relative.startsWith('/') || relative.contains('\\') || relative.contains(':') ||
            relative.indexOf(0.toChar()) >= 0 || segments.any { it.isBlank() || it == "." || it == ".." }) {
            return blocked("Unsafe target path rejected by workspace integrity validation.")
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
            ?: return blocked("Unable to read the selected APK entry.")
        if (bytes.isEmpty()) return blocked("The selected APK entry is empty.")
        if (bytes.size > 8 * 1024 * 1024) return blocked("Selected text target exceeds the 8 MiB safety limit.")
        val text = bytes.toString(Charsets.UTF_8)
        if (!text.toByteArray(Charsets.UTF_8).contentEquals(bytes)) {
            return blocked("Selected entry is not UTF-8 text. The adaptive binary/DEX execution path is not connected yet.")
        }
        val validation = patchEngine.validatePatch(state.activeWorkspaceId, patch)
        val sourceHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val generated = AdaptivePatchGenerator.generate(
            PatchGenerationRequest(
                packageName = report.packageName,
                versionName = report.versionName,
                intent = PatchIntent.TEXT_RESOURCE,
                userGoal = patch.description.ifBlank { patch.title },
                targetFilePath = relative,
                sourceText = text,
                findText = patch.findText,
                replacementText = patch.replaceText,
                expectedSourceSha256 = sourceHash
            ),
            expectedPackageName = report.packageName,
            expectedVersionName = report.versionName
        )
        if (generated.status != PatchProposalStatus.READY || generated.patch == null || generated.strategyPlan == null) {
            return blocked(generated.reason)
        }
        val plan = generated.strategyPlan
        val compatible = validation.compatible && plan.compatible &&
            plan.strategy == PatchStrategy.EXACT_TEXT && generated.patch.expectedOccurrences == 1 &&
            generated.patch.sourceSha256.equals(sourceHash, ignoreCase = true)
        val message = if (compatible) {
            "Adaptive generator approved " + plan.strategy + ": " + generated.reason +
                " Workspace preview only; APK rebuild/signing remains separate."
        } else if (!plan.compatible) plan.reason else validation.message
        return validation.copy(compatible = compatible, message = message, strategyPlan = plan)
    }

    suspend fun previewPatch(patch: PatchEntity): PatchValidationResult = prepareAdaptivePatch(patch)

    fun applyPatch(patch: PatchEntity) {
        viewModelScope.launch {
            val planned = prepareAdaptivePatch(patch)
            val plan = planned.strategyPlan
            if (!planned.compatible || plan == null || plan.strategy != PatchStrategy.EXACT_TEXT) {
                _uiState.update { it.copy(snackMessage = planned.message) }
                return@launch
            }
            val res = patchEngine.applyPatch(_uiState.value.activeWorkspaceId, patch, plan)
            refreshWorkspaceFiles()
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }

'''
vm_text = vm_text[:start] + new_region + vm_text[end:]
vm.write_text(vm_text, encoding="utf-8")

screen = base / "ui/screens/PatchManagerScreen.kt"
screen_text = screen.read_text(encoding="utf-8")
screen_text = screen_text.replace("onPreviewPatch: suspend (PatchEntity, Boolean) -> PatchValidationResult", "onPreviewPatch: suspend (PatchEntity) -> PatchValidationResult")
screen_text = screen_text.replace("onApplyPatch: (PatchEntity, Boolean) -> Unit", "onApplyPatch: (PatchEntity) -> Unit")
screen_text = screen_text.replace("    var ownershipQuestionFor by remember { mutableStateOf<PatchEntity?>(null) }\n", "")
screen_text = screen_text.replace("    var pendingOwnershipAction by remember { mutableStateOf(\"apply\") }\n", "")
screen_text = screen_text.replace("    var ownershipConfirmedPackage by remember { mutableStateOf<String?>(null) }\n", "")
preview_old = '''                                        if (ownershipConfirmedPackage == patch.targetAppPackage) {
                                            scope.launch { previewResult = patch to onPreviewPatch(patch, true) }
                                        } else {
                                            pendingOwnershipAction = "preview"
                                            ownershipQuestionFor = patch
                                        }
'''
screen_text = screen_text.replace(preview_old, '''                                        scope.launch { previewResult = patch to onPreviewPatch(patch) }
''')
apply_old = '''                                        onClick = {
                                            if (ownershipConfirmedPackage == patch.targetAppPackage) onApplyPatch(patch, true)
                                            else {
                                                pendingOwnershipAction = "apply"
                                                ownershipQuestionFor = patch
                                            }
                                        },
'''
screen_text = screen_text.replace(apply_old, '''                                        onClick = { onApplyPatch(patch) },
''')
start = screen_text.find("    ownershipQuestionFor?.let { patch ->")
end = screen_text.find("    if (showAddDialog) {", start)
if start >= 0 and end > start:
    screen_text = screen_text[:start] + screen_text[end:]
if any(token in screen_text for token in ("ownershipQuestionFor", "ownershipConfirmedPackage", "pendingOwnershipAction")):
    raise SystemExit("P1_ADAPTIVE_FOLLOWUP_OWNERSHIP_UI_REMAINS")
if "onPreviewPatch: suspend (PatchEntity, Boolean)" in screen_text or "onApplyPatch: (PatchEntity, Boolean)" in screen_text:
    raise SystemExit("P1_ADAPTIVE_FOLLOWUP_CALLBACK_SIGNATURE_MISMATCH")
screen.write_text(screen_text, encoding="utf-8")

# Keep archive-entry paths canonical and traversal-safe without restricting
# text patching to only assets/ and res/raw/; binary data is rejected upstream.
engine = base / "engine/PatchEngine.kt"
engine_text = engine.read_text(encoding="utf-8")
lines = engine_text.splitlines()
first_hits = [i for i, line in enumerate(lines) if "if (!(path.startsWith(\"assets/\")" in line and "res/raw/" in line]
second_hits = [i for i, line in enumerate(lines) if "require((path.startsWith(\"assets/\")" in line and "res/raw/" in line]
if len(first_hits) != 1 or len(second_hits) != 1:
    if "path.startsWith(\"assets/\")" in engine_text or "path.startsWith(\"res/raw/\")" in engine_text:
        raise SystemExit("P1_ADAPTIVE_FOLLOWUP_ARCHIVE_PATH_ANCHOR_MISMATCH")
else:
    lines[first_hits[0]] = "        if (path.isBlank() || path.startsWith(\"/\") || path.contains('\\\\') || path.contains(':') || path.indexOf(0.toChar()) >= 0 || path.split('/').any { it.isBlank() || it == \".\" || it == \"..\" }) return@runCatching false"
    lines[second_hits[0]] = "            require(path.isNotBlank() && !path.startsWith(\"/\") && !path.contains('\\\\') && !path.contains(':') &&"
    lines[second_hits[0] + 1] = "                path.indexOf(0.toChar()) < 0 && path.split('/').none { it.isBlank() || it == \".\" || it == \"..\" }) { \"Unsafe APK replacement path in manifest.\" }"
    engine_text = "\n".join(lines) + "\n"
engine.write_text(engine_text, encoding="utf-8")

# Postconditions: the source actually used by Gradle must have the new planner,
# no ownership gate, and the generator connected to preview/apply.
checks = {
    "P1_ADAPTIVE_GENERATOR_COPIED": (base / "engine/AdaptivePatchGenerator.kt").read_text(encoding="utf-8"),
    "P1_ADAPTIVE_GENERATOR_CONNECTED": vm.read_text(encoding="utf-8"),
    "P1_OWNERSHIP_PROMPT_REMOVED": screen.read_text(encoding="utf-8"),
    "P1_ARCHIVE_PATH_SCOPE_EXPANDED": engine.read_text(encoding="utf-8"),
}
assert "occurrenceIndex" in checks["P1_ADAPTIVE_GENERATOR_COPIED"]
assert "AdaptivePatchGenerator.generate" in checks["P1_ADAPTIVE_GENERATOR_CONNECTED"]
assert "authorizationVerified" not in checks["P1_ADAPTIVE_GENERATOR_CONNECTED"]
assert "ownershipQuestionFor" not in checks["P1_OWNERSHIP_PROMPT_REMOVED"]
assert "res/raw/" not in checks["P1_ARCHIVE_PATH_SCOPE_EXPANDED"]
for marker in checks:
    print(marker + "=true")


# Run the natural-language request router after the adaptive patch follow-up.
router_script = repo / ".github/scripts/apply_p1_conversational_router.py"
if not router_script.is_file():
    raise SystemExit("P1_CONVERSATIONAL_ROUTER_SCRIPT_MISSING")
exec(compile(router_script.read_text(encoding="utf-8"), str(router_script), "exec"),
     {"__file__": str(router_script), "__name__": "__main__"})

# Keep the workflow path filter active for the conversational request router validation.
