from pathlib import Path
import gzip
import subprocess
import sys
import tempfile

project = Path(sys.argv[1]).resolve()
repo_root = Path(__file__).resolve().parents[2]
patch_gz = repo_root / ".github/patches/p0-robolectric-test-fix.patch.gz"
target = project / "app/src/test/java/com/example/engine/ApprovalControlPlaneTest.kt"
marker = "@RunWith(RobolectricTestRunner::class)"
content = target.read_text(encoding="utf-8") if target.is_file() else ""
if marker in content:
    print("P0_ROBOLECTRIC_TEST_FIX_ALREADY_APPLIED=true")
    raise SystemExit(0)
if "class ApprovalControlPlaneTest" not in content:
    raise SystemExit("P0_ROBOLECTRIC_TEST_FIX_TARGET_MISSING_OR_UNEXPECTED")
if "org.robolectric.RobolectricTestRunner" in content:
    raise SystemExit("P0_ROBOLECTRIC_TEST_FIX_PARTIAL_IMPORT_STATE")
if not patch_gz.is_file():
    raise SystemExit("P0_ROBOLECTRIC_TEST_FIX_PATCH_MISSING=" + str(patch_gz))
with tempfile.NamedTemporaryFile(prefix="p0-robolectric-", suffix=".patch", delete=False) as handle:
    handle.write(gzip.decompress(patch_gz.read_bytes()))
    patch_file = Path(handle.name)
try:
    result = subprocess.run(
        ["patch", "--batch", "--forward", "-p1", "-i", str(patch_file)],
        cwd=project, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT
    )
    print(result.stdout)
    if result.returncode:
        raise SystemExit("P0_ROBOLECTRIC_TEST_FIX_PATCH_FAILED=" + str(result.returncode))
finally:
    patch_file.unlink(missing_ok=True)
if marker not in target.read_text(encoding="utf-8"):
    raise SystemExit("P0_ROBOLECTRIC_TEST_FIX_POSTCHECK_FAILED")
print("P0_ROBOLECTRIC_TEST_FIX_APPLIED=true")
