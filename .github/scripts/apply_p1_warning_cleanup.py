#!/usr/bin/env python3
"""Fix confirmed Kotlin/Compose warnings and update workflow action runtimes."""
from pathlib import Path
import re
import sys

project = Path(sys.argv[1]).resolve()
repo = Path(sys.argv[2]).resolve()
if not (project / "settings.gradle.kts").is_file() or not (repo / ".github/workflows").is_dir():
    raise SystemExit("P1_WARNING_CLEANUP_ROOT_INVALID")

def edit(relative, old, new):
    path = project / relative
    data = path.read_text(encoding="utf-8")
    count = data.count(old)
    if count != 1:
        raise SystemExit(f"P1_WARNING_EXPECTED_MATCH:{relative}:1:{count}")
    path.write_text(data.replace(old, new), encoding="utf-8")

edit("app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt",
     "    // java.lang.Object exposes JVM monitor wait/notifyAll used by this Binder connection gate.\n    private val lock = java.lang.Object()\n    private var remote: Messenger? = null\n",
     "    private val lock = Any()\n    private val connected = CountDownLatch(1)\n    private var remote: Messenger? = null\n")
edit("app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt",
     "            synchronized(lock) { remote = Messenger(service); lock.notifyAll() }\n",
     "            synchronized(lock) { remote = Messenger(service) }\n            connected.countDown()\n")
edit("app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt",
     "            synchronized(lock) { remote = null; lock.notifyAll() }\n",
     "            synchronized(lock) { remote = null }\n")
edit("app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt",
     "        synchronized(lock) {\n            bound = true\n            val deadline = System.currentTimeMillis() + timeoutMs\n            while (remote == null && System.currentTimeMillis() < deadline) {\n                val remaining = deadline - System.currentTimeMillis()\n                if (remaining > 0) lock.wait(remaining)\n            }\n        }\n",
     "        synchronized(lock) { bound = true }\n        if (!connected.await(timeoutMs, TimeUnit.MILLISECONDS)) {\n            disconnect()\n            return null\n        }\n")
edit("app/src/main/java/com/example/engine/ApkAnalysisEngine.kt", 'pkgName = pkgInfo.packageName ?: "unknown"', "pkgName = pkgInfo.packageName")
edit("app/src/main/java/com/example/engine/SplitApkSetInspector.kt", "parsed.splitNames?.singleOrNull()", "parsed.splitNames.singleOrNull()")
edit("app/src/main/java/com/example/engine/ApkSigningEngine.kt",
     "import com.android.apksig.ApkVerifier\n",
     "import com.android.apksig.ApkVerifier\nimport com.android.apksig.KeyConfig\n")
edit("app/src/main/java/com/example/engine/ApkSigningEngine.kt",
     "            val signerConfig = ApkSigner.SignerConfig.Builder(\n                keyAlias,\n                privateKey,\n                certChain\n            ).build()\n",
     "            val signerConfig = ApkSigner.SignerConfig.Builder(\n                keyAlias,\n                KeyConfig.Jca(privateKey),\n                certChain\n            ).build()\n")
edit("app/src/main/java/com/example/engine/HybridBuildWorker.kt",
     "            val outExists = expectedOutputFile != null && expectedOutputFile.exists()\n            val outSha = if (outExists) HashUtils.sha256(expectedOutputFile!!) else null\n",
     "            val outputFile = expectedOutputFile?.takeIf { it.exists() }\n            val outSha = outputFile?.let { HashUtils.sha256(it) }\n")
edit("app/src/main/java/com/example/engine/HybridBuildWorker.kt",
     "outputFilePath = if (outExists) expectedOutputFile!!.absolutePath else null,",
     "outputFilePath = outputFile?.absolutePath,")

for rel in ("app/src/main/java/com/example/ui/screens/CodeInspectorScreen.kt",
            "app/src/main/java/com/example/ui/screens/MemorySandboxScreen.kt",
            "app/src/main/java/com/example/ui/screens/WorkspaceScreen.kt"):
    path = project / rel
    data = path.read_text(encoding="utf-8")
    if data.count("import androidx.compose.material3.TabRow\n") != 1:
        raise SystemExit("P1_WARNING_TABROW_IMPORT_MISMATCH=" + rel)
    secondary = rel.endswith("CodeInspectorScreen.kt")
    imports = "import androidx.compose.material3.PrimaryTabRow\n" + (
        "import androidx.compose.material3.SecondaryTabRow\n" if secondary else "")
    data = data.replace("import androidx.compose.material3.TabRow\n", imports)
    if secondary:
        pairs = (
            ("TabRow(selectedTabIndex = viewMode)", "PrimaryTabRow(selectedTabIndex = viewMode)"),
            ("TabRow(selectedTabIndex = listTab, containerColor = MaterialTheme.colorScheme.background)",
             "SecondaryTabRow(selectedTabIndex = listTab, containerColor = MaterialTheme.colorScheme.background)"))
        for old, new in pairs:
            if data.count(old) != 1:
                raise SystemExit("P1_WARNING_TABROW_CALL_MISMATCH=" + rel)
            data = data.replace(old, new)
    else:
        if data.count("TabRow(") != 1:
            raise SystemExit("P1_WARNING_TABROW_CALL_MISMATCH=" + rel)
        data = data.replace("TabRow(", "PrimaryTabRow(")
    path.write_text(data, encoding="utf-8")

edit("app/src/main/java/com/example/ui/screens/ToolsHubScreen.kt",
     "import androidx.compose.material.icons.filled.CompareArrows",
     "import androidx.compose.material.icons.automirrored.filled.CompareArrows")
edit("app/src/main/java/com/example/ui/screens/ToolsHubScreen.kt",
     "Icons.Filled.CompareArrows", "Icons.AutoMirrored.Filled.CompareArrows")
edit("app/src/main/java/com/example/ui/screens/ResourceDoctorScreen.kt",
     "import androidx.compose.material.icons.filled.ArrowBack",
     "import androidx.compose.material.icons.automirrored.filled.ArrowBack")
edit("app/src/main/java/com/example/ui/screens/ResourceDoctorScreen.kt",
     "Icons.Filled.ArrowBack", "Icons.AutoMirrored.Filled.ArrowBack")
edit("app/src/test/java/com/example/ApkAgentRobolectricTest.kt",
     "            assertTrue(safeReport.archiveSafety!!.unsafePaths.isEmpty())",
     "            assertTrue(safeReport.archiveSafety.unsafePaths.isEmpty())")
edit("app/src/test/java/com/example/ApkAgentRobolectricTest.kt",
     '            assertEquals(listOf("../outside.txt"), unsafeReport.archiveSafety!!.unsafePaths)',
     '            assertEquals(listOf("../outside.txt"), unsafeReport.archiveSafety.unsafePaths)')
print("P1_KOTLIN_WARNING_CLEANUP_APPLIED=true")

workflow_dir = repo / ".github/workflows"
versions = {
    "actions/checkout@v4": "actions/checkout@v7",
    "actions/setup-java@v4": "actions/setup-java@v6",
    "actions/upload-artifact@v4": "actions/upload-artifact@v7",
    "actions/cache@v4": "actions/cache@v5",
    "reactivecircus/android-emulator-runner@v2": "reactivecircus/android-emulator-runner@v2.38.0",
}
counts = {old: 0 for old in versions}
for path in sorted(workflow_dir.glob("*.yml")):
    data = path.read_text(encoding="utf-8")
    updated = data
    for old, new in versions.items():
        updated, count = re.subn(re.escape(old) + r"(?![.\w-])", new, updated)
        counts[old] += count
    if updated != data:
        path.write_text(updated, encoding="utf-8")
for old, count in counts.items():
    print(f"P1_ACTION_VERSION_UPDATED:{old}:{count}")
    if count == 0:
        raise SystemExit("P1_ACTION_REFERENCE_NOT_FOUND=" + old)
for path in workflow_dir.glob("*.yml"):
    data = path.read_text(encoding="utf-8")
    for old in versions:
        if re.search(re.escape(old) + r"(?![.\w-])", data):
            raise SystemExit("P1_OLD_ACTION_REFERENCE_REMAINS=" + path.name + ":" + old)
print("P1_GITHUB_ACTION_RUNTIME_UPGRADE_PASS=true")
