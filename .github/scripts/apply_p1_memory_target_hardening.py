from pathlib import Path
import sys

project = Path(sys.argv[1]).resolve()

def replace_once(path, old, new, label):
    value = path.read_text(encoding="utf-8")
    if new in value:
        print("P1_MEMORY_TARGET_HARDENING_ALREADY_APPLIED=" + label)
        return
    count = value.count(old)
    if count != 1:
        raise SystemExit(label + ": expected one anchor, found " + str(count))
    path.write_text(value.replace(old, new, 1), encoding="utf-8")
    print("P1_MEMORY_TARGET_HARDENING_APPLIED=" + label)

# Add explicit process and named-region identity to the synthetic target contract.
service = project / "memorytesttarget/src/main/java/com/aistudio/apkagentpro/memorytarget/MemoryTestService.java"
replace_once(
    service,
    '                            response.putString("targetId", "apk-agent-pro-memory-target-v1");',
    '                            response.putString("targetId", "apk-agent-pro-memory-target-v1");\n'
    '                            String processName = getApplicationInfo().processName;\n'
    '                            response.putString("processName", processName == null || processName.isEmpty() ? getPackageName() : processName);\n'
    '                            response.putString("regionId", "synthetic-state-v1");',
    "target process and region descriptor"
)

ipc = project / "app/src/main/java/com/example/engine/AndroidMemoryTargetIpcClient.kt"
replace_once(
    ipc,
    '    val packageName: String,\n    val targetId: String,\n    val protocolVersion: Int,',
    '    val packageName: String,\n    val processName: String,\n    val targetId: String,\n    val regionId: String,\n    val protocolVersion: Int,',
    "IPC descriptor fields"
)
replace_once(
    ipc,
    '        const val TARGET_ID = "apk-agent-pro-memory-target-v1"\n        const val ACTION',
    '        const val TARGET_ID = "apk-agent-pro-memory-target-v1"\n'
    '        const val TARGET_PROCESS_NAME = TARGET_PACKAGE\n'
    '        const val TARGET_REGION_ID = "synthetic-state-v1"\n'
    '        const val ACTION',
    "expected process and region constants"
)
replace_once(
    ipc,
    'class AndroidMemoryTargetIpcClient(private val context: Context) {',
    'class AndroidMemoryTargetIpcClient(\n'
    '    private val context: Context,\n'
    '    private val expectedPackageName: String = TARGET_PACKAGE,\n'
    '    private val expectedProcessName: String = TARGET_PROCESS_NAME,\n'
    '    private val expectedTargetId: String = TARGET_ID,\n'
    '    private val expectedRegionId: String = TARGET_REGION_ID\n'
    ') {',
    "injectable expected target identity"
)
replace_once(
    ipc,
    '            result.getString("package").orEmpty(), result.getString("targetId").orEmpty(),\n'
    '            result.getInt("protocol"), result.getBoolean("debuggable"),',
    '            result.getString("package").orEmpty(), result.getString("processName").orEmpty(),\n'
    '            result.getString("targetId").orEmpty(), result.getString("regionId").orEmpty(),\n'
    '            result.getInt("protocol"), result.getBoolean("debuggable"),',
    "parse process and region identity"
)
replace_once(
    ipc,
    '        if (descriptor.packageName != TARGET_PACKAGE || descriptor.targetId != TARGET_ID ||\n'
    '            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead || !descriptor.canWrite) {',
    '        if (descriptor.packageName != expectedPackageName || descriptor.processName != expectedProcessName ||\n'
    '            descriptor.targetId != expectedTargetId || descriptor.regionId != expectedRegionId ||\n'
    '            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead || !descriptor.canWrite) {',
    "strict process and region validation"
)

# Introduce durable structured audit storage with bounded retention and redaction.
store = project / "app/src/main/java/com/example/engine/MemoryTargetAuditStore.kt"
store.parent.mkdir(parents=True, exist_ok=True)
if not store.exists():
    store.write_text('''package com.example.engine

import org.json.JSONObject
import java.io.File

data class MemoryTargetAuditRecord(
    val timestamp: Long,
    val packageName: String,
    val processName: String,
    val targetId: String,
    val regionId: String,
    val operation: String,
    val variableId: String,
    val valueType: String,
    val oldValue: String?,
    val newValue: String?,
    val success: Boolean,
    val detail: String,
    val sensitive: Boolean = false
) {
    fun toJsonLine(): String = JSONObject()
        .put("timestamp", timestamp)
        .put("package", packageName)
        .put("process", processName)
        .put("targetId", targetId)
        .put("regionId", regionId)
        .put("operation", operation)
        .put("variableId", variableId)
        .put("valueType", valueType)
        .put("oldValue", if (sensitive) "[REDACTED]" else oldValue)
        .put("newValue", if (sensitive) "[REDACTED]" else newValue)
        .put("success", success)
        .put("detail", detail)
        .put("sensitive", sensitive)
        .toString()
}

/** Durable, bounded JSONL audit log for the explicitly scoped synthetic test target. */
class MemoryTargetAuditStore(
    private val file: File,
    private val maxEvents: Int = 500
) {
    private val lock = Any()

    init {
        require(maxEvents in 1..10000) { "maxEvents must be between 1 and 10000" }
    }

    fun append(record: MemoryTargetAuditRecord) = synchronized(lock) {
        file.parentFile?.mkdirs()
        file.appendText(record.toJsonLine() + "\\n")
        val rows = file.readLines().filter { line -> line.isNotBlank() && runCatching { JSONObject(line) }.isSuccess }
        if (rows.size > maxEvents) {
            file.writeText(rows.takeLast(maxEvents).joinToString("\\n", postfix = "\\n"))
        }
    }

    fun readLast(limit: Int = 100): List<String> = synchronized(lock) {
        if (limit <= 0 || !file.isFile) return@synchronized emptyList()
        file.readLines()
            .filter { line -> line.isNotBlank() && runCatching { JSONObject(line) }.isSuccess }
            .takeLast(limit)
    }
}
''', encoding="utf-8")
else:
    print("P1_MEMORY_TARGET_HARDENING_ALREADY_APPLIED=audit store file")

vm = project / "app/src/main/java/com/example/ui/MainViewModel.kt"
replace_once(
    vm,
    'import com.example.engine.AndroidMemoryTargetIpcClient',
    'import com.example.engine.AndroidMemoryTargetIpcClient\nimport com.example.engine.MemoryTargetAuditRecord\nimport com.example.engine.MemoryTargetAuditStore',
    "audit store imports"
)
replace_once(
    vm,
    '    private val memoryTargetAuditFile = File(context.filesDir, "memory_target_audit.jsonl")',
    '    private val memoryTargetAuditStore = MemoryTargetAuditStore(File(context.filesDir, "memory_target_audit.jsonl"))',
    "audit store field"
)
replace_once(
    vm,
    '''    private fun loadMemoryTargetAudit(): List<String> = runCatching {
        if (!memoryTargetAuditFile.exists()) emptyList() else memoryTargetAuditFile.readLines().takeLast(100)
    }.getOrDefault(emptyList())

    private fun recordMemoryTargetAudit(op: String, id: String, old: String?, new: String?, ok: Boolean, detail: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val line = JSONObject().put("timestamp", System.currentTimeMillis())
                .put("package", AndroidMemoryTargetIpcClient.TARGET_PACKAGE)
                .put("targetId", AndroidMemoryTargetIpcClient.TARGET_ID).put("operation", op)
                .put("variableId", id).put("oldValue", old).put("newValue", new)
                .put("success", ok).put("detail", detail).toString()
            runCatching {
                memoryTargetAuditFile.parentFile?.mkdirs()
                memoryTargetAuditFile.appendText(line + "\\n")
                val rows = memoryTargetAuditFile.readLines()
                if (rows.size > 500) memoryTargetAuditFile.writeText(rows.takeLast(500).joinToString("\\n", postfix = "\\n"))
            }
            val rows = loadMemoryTargetAudit()
            withContext(Dispatchers.Main) { _uiState.update { it.copy(memoryTargetAudit = rows) } }
        }
    }''',
    '''    private fun loadMemoryTargetAudit(): List<String> = runCatching {
        memoryTargetAuditStore.readLast(100)
    }.getOrDefault(emptyList())

    private fun memoryTargetValueType(id: String): String = when (id) {
        "player.hp", "wallet.coins", "debug.feature_flag" -> "INT32"
        "movement.speed" -> "FLOAT32"
        else -> "UNKNOWN"
    }

    private fun recordMemoryTargetAudit(op: String, id: String, old: String?, new: String?, ok: Boolean, detail: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                memoryTargetAuditStore.append(
                    MemoryTargetAuditRecord(
                        timestamp = System.currentTimeMillis(),
                        packageName = AndroidMemoryTargetIpcClient.TARGET_PACKAGE,
                        processName = AndroidMemoryTargetIpcClient.TARGET_PROCESS_NAME,
                        targetId = AndroidMemoryTargetIpcClient.TARGET_ID,
                        regionId = AndroidMemoryTargetIpcClient.TARGET_REGION_ID,
                        operation = op,
                        variableId = id,
                        valueType = memoryTargetValueType(id),
                        oldValue = old,
                        newValue = new,
                        success = ok,
                        detail = detail
                    )
                )
            }
            val rows = loadMemoryTargetAudit()
            withContext(Dispatchers.Main) { _uiState.update { it.copy(memoryTargetAudit = rows) } }
        }
    }''',
    "durable typed target audit integration"
)
replace_once(
    vm,
    '                    check(d.packageName == AndroidMemoryTargetIpcClient.TARGET_PACKAGE)\n'
    '                    check(d.targetId == AndroidMemoryTargetIpcClient.TARGET_ID)\n'
    '                    check(d.protocolVersion == 1 && d.debuggable && d.canRead && d.canWrite)',
    '                    check(d.packageName == AndroidMemoryTargetIpcClient.TARGET_PACKAGE)\n'
    '                    check(d.processName == AndroidMemoryTargetIpcClient.TARGET_PROCESS_NAME)\n'
    '                    check(d.targetId == AndroidMemoryTargetIpcClient.TARGET_ID)\n'
    '                    check(d.regionId == AndroidMemoryTargetIpcClient.TARGET_REGION_ID)\n'
    '                    check(d.protocolVersion == 1 && d.debuggable && d.canRead && d.canWrite)',
    "MainViewModel process and region identity checks"
)

# Extend the existing cross-app test to assert the complete descriptor and reject wrong identities.
test = project / "app/src/androidTest/java/com/example/MemoryTargetIpcInstrumentedTest.kt"
replace_once(
    test,
    '            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PACKAGE, descriptor!!.packageName)\n'
    '            assertEquals(AndroidMemoryTargetIpcClient.TARGET_ID, descriptor.targetId)',
    '            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PACKAGE, descriptor!!.packageName)\n'
    '            assertEquals(AndroidMemoryTargetIpcClient.TARGET_PROCESS_NAME, descriptor.processName)\n'
    '            assertEquals(AndroidMemoryTargetIpcClient.TARGET_ID, descriptor.targetId)\n'
    '            assertEquals(AndroidMemoryTargetIpcClient.TARGET_REGION_ID, descriptor.regionId)',
    "IPC process and region assertions"
)
replace_once(
    test,
    '''    @Test fun readsWritesAndAuditsNamedValuesAcrossSeparateAppProcess() {''',
    '''    @Test fun rejectsMismatchedTargetAndRegionIdentity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wrongTarget = AndroidMemoryTargetIpcClient(context, expectedTargetId = "wrong-target")
        try { assertNull("Wrong target identity must be rejected", wrongTarget.connect()) }
        finally { wrongTarget.disconnect() }

        val wrongRegion = AndroidMemoryTargetIpcClient(context, expectedRegionId = "wrong-region")
        try { assertNull("Wrong region identity must be rejected", wrongRegion.connect()) }
        finally { wrongRegion.disconnect() }
    }

    @Test fun readsWritesAndAuditsNamedValuesAcrossSeparateAppProcess() {''',
    "negative target and region identity test"
)

# Durable audit tests cover restart/reopen, type attribution, bounded retention, and sensitive-value redaction.
audit_test = project / "app/src/test/java/com/example/engine/MemoryTargetAuditStoreTest.kt"
audit_test.parent.mkdir(parents=True, exist_ok=True)
audit_test.write_text('''package com.example.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class MemoryTargetAuditStoreTest {
    private fun record(index: Int, sensitive: Boolean = false) = MemoryTargetAuditRecord(
        timestamp = index.toLong(),
        packageName = "com.aistudio.apkagentpro.memorytarget",
        processName = "com.aistudio.apkagentpro.memorytarget",
        targetId = "apk-agent-pro-memory-target-v1",
        regionId = "synthetic-state-v1",
        operation = "WRITE",
        variableId = "player.hp",
        valueType = "INT32",
        oldValue = "100",
        newValue = "777",
        success = true,
        detail = "write and read-back verified",
        sensitive = sensitive
    )

    @Test fun auditSurvivesStoreRecreationAndIncludesTargetTypeAndRegion() {
        val dir = Files.createTempDirectory("memory-audit").toFile()
        try {
            val file = dir.resolve("memory_target_audit.jsonl")
            MemoryTargetAuditStore(file).append(record(10))
            val reopened = MemoryTargetAuditStore(file).readLast().single()
            val json = JSONObject(reopened)
            assertEquals("com.aistudio.apkagentpro.memorytarget", json.getString("package"))
            assertEquals("com.aistudio.apkagentpro.memorytarget", json.getString("process"))
            assertEquals("apk-agent-pro-memory-target-v1", json.getString("targetId"))
            assertEquals("synthetic-state-v1", json.getString("regionId"))
            assertEquals("player.hp", json.getString("variableId"))
            assertEquals("INT32", json.getString("valueType"))
            assertEquals("100", json.getString("oldValue"))
            assertEquals("777", json.getString("newValue"))
            assertTrue(json.getBoolean("success"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun auditRetentionIsBoundedAndSensitiveValuesAreRedacted() {
        val dir = Files.createTempDirectory("memory-audit-bounded").toFile()
        try {
            val file = dir.resolve("audit.jsonl")
            val store = MemoryTargetAuditStore(file, maxEvents = 2)
            store.append(record(1))
            store.append(record(2, sensitive = true))
            store.append(record(3))
            val rows = MemoryTargetAuditStore(file, maxEvents = 2).readLast(10)
            assertEquals(2, rows.size)
            assertEquals(2L, JSONObject(rows.first()).getLong("timestamp"))
            assertEquals("[REDACTED]", JSONObject(rows.first()).getString("oldValue"))
            assertEquals("[REDACTED]", JSONObject(rows.first()).getString("newValue"))
            assertEquals(3L, JSONObject(rows.last()).getLong("timestamp"))
        } finally { dir.deleteRecursively() }
    }
}
''', encoding="utf-8")

print("P1_MEMORY_TARGET_HARDENING_COMPLETE=true")
print("CHANGES=PROCESS_IDENTITY,REGION_IDENTITY,TYPED_DURABLE_AUDIT,REDACTION,BOUNDED_RETENTION,NEGATIVE_IDENTITY_TESTS")
