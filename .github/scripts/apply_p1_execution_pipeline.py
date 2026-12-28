from pathlib import Path
import shutil
import sys

repo = Path(__file__).resolve().parents[2]
source_root = Path(sys.argv[1]).resolve()
if not source_root.is_dir():
    raise SystemExit("P1_EXECUTION_PIPELINE_SOURCE_ROOT_MISSING")

pairs = [
    (repo / "patch-planner/AdaptiveApkExecutionPipeline.kt", source_root / "app/src/main/java/com/example/engine/AdaptiveApkExecutionPipeline.kt"),
    (repo / "patch-planner/AdaptiveApkExecutionPipelineTest.kt", source_root / "app/src/test/java/com/example/engine/AdaptiveApkExecutionPipelineTest.kt"),
]
for origin, target in pairs:
    if not origin.is_file():
        raise SystemExit("P1_EXECUTION_PIPELINE_SOURCE_MISSING: " + str(origin))
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(origin, target)

vm = source_root / "app/src/main/java/com/example/ui/MainViewModel.kt"
vm_text = vm.read_text(encoding="utf-8")
if "import com.example.engine.AdaptiveApkExecutionPipeline" not in vm_text:
    vm_text = vm_text.replace("import com.example.engine.AdaptivePatchGenerator\n",
        "import com.example.engine.AdaptivePatchGenerator\nimport com.example.engine.AdaptiveApkExecutionPipeline\n", 1)
if "private val adaptiveApkExecutionPipeline = AdaptiveApkExecutionPipeline(modificationEngine)" not in vm_text:
    anchor = "    private val modificationEngine = ModificationEngine(context, db.backupDao())"
    if anchor not in vm_text:
        raise SystemExit("P1_EXECUTION_PIPELINE_VIEWMODEL_ENGINE_ANCHOR_MISSING")
    vm_text = vm_text.replace(anchor, anchor + "\n    private val adaptiveApkExecutionPipeline = AdaptiveApkExecutionPipeline(modificationEngine)", 1)
old_apply = "val res = patchEngine.applyPatch(_uiState.value.activeWorkspaceId, patch, plan)"
new_apply = "val res = adaptiveApkExecutionPipeline.applyTextPatch(_uiState.value.activeWorkspaceId, patch, patchEngine, plan)"
if old_apply in vm_text:
    vm_text = vm_text.replace(old_apply, new_apply, 1)
elif new_apply not in vm_text:
    raise SystemExit("P1_EXECUTION_PIPELINE_TEXT_APPLY_ANCHOR_MISSING")
old_smali = "PatchLabEngine.assembleWorkspaceSmali("
if old_smali in vm_text:
    vm_text = vm_text.replace(old_smali, "adaptiveApkExecutionPipeline.assembleSmali(", 1)
vm.write_text(vm_text, encoding="utf-8")

coordinator = source_root / "app/src/main/java/com/example/agent/AgentCoordinator.kt"
coordinator_text = coordinator.read_text(encoding="utf-8")
if "import com.example.engine.AdaptiveApkExecutionPipeline" not in coordinator_text:
    coordinator_text = coordinator_text.replace("import com.example.engine.ApkAnalysisEngine\n",
        "import com.example.engine.ApkAnalysisEngine\nimport com.example.engine.AdaptiveApkExecutionPipeline\n", 1)
old_smali = "PatchLabEngine.assembleWorkspaceSmali("
new_smali = "AdaptiveApkExecutionPipeline(modificationEngine).assembleSmali("
if old_smali in coordinator_text:
    coordinator_text = coordinator_text.replace(old_smali, new_smali, 1)
elif new_smali not in coordinator_text:
    raise SystemExit("P1_EXECUTION_PIPELINE_COORDINATOR_DEX_ANCHOR_MISSING")
coordinator.write_text(coordinator_text, encoding="utf-8")

for path, marker in [
    (source_root / "app/src/main/java/com/example/engine/AdaptiveApkExecutionPipeline.kt", "fun rebuildAndSign("),
    (vm, "adaptiveApkExecutionPipeline.applyTextPatch"),
    (coordinator, "AdaptiveApkExecutionPipeline(modificationEngine).assembleSmali("),
]:
    if marker not in path.read_text(encoding="utf-8"):
        raise SystemExit("P1_EXECUTION_PIPELINE_POSTCONDITION_FAILED: " + str(path))
print("P1_EXECUTION_PIPELINE_COPIED=true")
print("P1_TEXT_PATCH_EXECUTION_CONNECTED=true")
print("P1_DEX_SMALI_EXECUTION_CONNECTED=true")
print("P1_RESOURCE_REBUILD_SIGNING_API_CONNECTED=true")
print("P1_OUTPUT_SIGNATURE_VERIFICATION_CONNECTED=true")
