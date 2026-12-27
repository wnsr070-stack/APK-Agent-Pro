from pathlib import Path
import gzip
import subprocess
import sys
import tempfile

project = Path(sys.argv[1]).resolve()
repo_root = Path(__file__).resolve().parents[1]
patch_gz = repo_root / ".github/patches/p0-approval-isolation.patch.gz"
markers = {
    project / "app/src/main/java/com/example/engine/ApprovalControlPlane.kt": ["class ApprovalAuditStore", "class SelfUpdateApprovalGate"],
    project / "app/src/main/java/com/example/agent/AgentCoordinator.kt": ["submitApproval(approvalId: String, approved: Boolean)", "requestSelfUpdateProposal"],
    project / "app/src/main/java/com/example/domain/model/Models.kt": ['val sessionId: String = ""'],
    project / "app/src/main/java/com/example/storage/SecureKeyStorage.kt": ["getTaskExecutionMode"],
    project / "app/src/main/java/com/example/engine/MemoryTargetAdapter.kt": ["expectedRegionId"],
    project / "app/src/test/java/com/example/engine/ApprovalControlPlaneTest.kt": ["class ApprovalControlPlaneTest"],
}
present = 0
for path, needles in markers.items():
    content = path.read_text(encoding="utf-8") if path.is_file() else ""
    if all(needle in content for needle in needles):
        present += 1
    elif any(needle in content for needle in needles):
        raise SystemExit("P0_APPROVAL_ISOLATION_PARTIAL_MARKER_STATE=" + str(path.relative_to(project)))
if present == len(markers):
    print("P0_APPROVAL_ISOLATION_ALREADY_APPLIED=true")
    raise SystemExit(0)
if present:
    raise SystemExit(f"P0_APPROVAL_ISOLATION_PARTIAL_SET={present}/{len(markers)}")
if not patch_gz.is_file():
    raise SystemExit("P0_APPROVAL_ISOLATION_PATCH_MISSING=" + str(patch_gz))
patch_bytes = gzip.decompress(patch_gz.read_bytes())
with tempfile.NamedTemporaryFile(prefix="p0-approval-isolation-", suffix=".patch", delete=False) as handle:
    handle.write(patch_bytes)
    patch_path = Path(handle.name)
try:
    result = subprocess.run(["patch", "--batch", "--forward", "-p1", "-i", str(patch_path)], cwd=project, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    print(result.stdout)
    if result.returncode:
        raise SystemExit("P0_APPROVAL_ISOLATION_PATCH_FAILED=" + str(result.returncode))
finally:
    patch_path.unlink(missing_ok=True)
for path, needles in markers.items():
    content = path.read_text(encoding="utf-8") if path.is_file() else ""
    missing = [needle for needle in needles if needle not in content]
    if missing:
        raise SystemExit("P0_APPROVAL_ISOLATION_POSTCHECK_FAILED=" + str(path.relative_to(project)) + ":" + repr(missing))
print("P0_APPROVAL_ISOLATION_APPLIED=true")
print("P0_APPROVAL_ISOLATION_MARKER_GROUPS=" + str(len(markers)))
