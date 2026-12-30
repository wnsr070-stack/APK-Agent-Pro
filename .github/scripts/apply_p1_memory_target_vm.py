from pathlib import Path
import sys
root = Path(sys.argv[1]).resolve()
src = root / "app/src/main/java/com/example"

def patch(path, old, new, label):
    data = path.read_text(encoding="utf-8")
    if new in data:
        print(label + ": already applied")
        return
    if data.count(old) != 1:
        raise SystemExit(label + ": anchor count " + str(data.count(old)))
    path.write_text(data.replace(old, new, 1), encoding="utf-8")

vm = src / "ui/MainViewModel.kt"
patch(vm, 'import com.example.engine.MemorySandboxEngine\n',
      'import com.example.engine.MemorySandboxEngine\nimport com.example.engine.AndroidMemoryTargetIpcClient\n', "IPC import")
patch(vm, 'import java.util.UUID\n', 'import java.util.UUID\nimport org.json.JSONObject\n', "JSON import")
state_fields = (
    '    val memoryTargetConnected: Boolean = false,',
    '    val memoryTargetBusy: Boolean = false,',
    '    val memoryTargetStatus: String = "لم يتم الاتصال بالهدف التجريبي.",',
    '    val memoryTargetValues: Map<String, String> = emptyMap(),',
    '    val memoryTargetAudit: List<String> = emptyList(),'
)
state_data = vm.read_text(encoding="utf-8")
missing_state_fields = [line for line in state_fields if line not in state_data]
if missing_state_fields:
    anchor = '    val snapshotDiffText: String = "",'
    if state_data.count(anchor) != 1:
        raise SystemExit("target state: missing fields " + repr(missing_state_fields) +
                         "; snapshotDiffText anchor count " + str(state_data.count(anchor)))
    insertion = "\n".join(missing_state_fields) + "\n"
    vm.write_text(state_data.replace(anchor, insertion + anchor, 1), encoding="utf-8")
    print("target state: added " + str(len(missing_state_fields)) + " missing fields")
else:
    print("target state: all target fields already exist")
vm_data = vm.read_text(encoding="utf-8")
if "private var memoryTargetClient:" not in vm_data:
    anchor = '    private val toolRepoManager'
    if vm_data.count(anchor) != 1:
        raise SystemExit("target client: expected one toolRepoManager anchor, found " + str(vm_data.count(anchor)))
    fields = (
        '    private var memoryTargetClient: AndroidMemoryTargetIpcClient? = null\\n'
        '    private val memoryTargetAuditFile = File(context.filesDir, "memory_target_audit.jsonl")\\n'
    )
    vm.write_text(vm_data.replace(anchor, fields + anchor, 1), encoding="utf-8")
    print("target client: client and audit fields added")
else:
    print("target client: existing client field retained")
vm_data = vm.read_text(encoding="utf-8")
if "memoryTargetAuditFile" not in vm_data and "memoryTargetAuditStore" not in vm_data:
    anchor = '    private val toolRepoManager'
    if vm_data.count(anchor) != 1:
        raise SystemExit("audit file: expected one toolRepoManager anchor, found " + str(vm_data.count(anchor)))
    vm.write_text(vm_data.replace(anchor,
        '    private val memoryTargetAuditFile = File(context.filesDir, "memory_target_audit.jsonl")\\n' + anchor, 1),
        encoding="utf-8")
    print("audit file: added")

vm_data = vm.read_text(encoding="utf-8")
if "memoryTargetAudit = loadMemoryTargetAudit()" not in vm_data:
    anchor = '                snapshotDiffText = memorySandbox.compareWithSnapshotReport(),'
    if vm_data.count(anchor) != 1:
        raise SystemExit("restore audit: snapshot report anchor count " + str(vm_data.count(anchor)))
    vm.write_text(vm_data.replace(anchor,
        '                memoryTargetAudit = loadMemoryTargetAudit(),\\n' + anchor, 1), encoding="utf-8")
    print("restore audit: added")
else:
    print("restore audit: already present")

methods = r'''    // ---- Authorized synthetic Memory Target IPC ----
    private fun loadMemoryTargetAudit(): List<String> = runCatching {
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
                memoryTargetAuditFile.appendText(line + "\n")
                val rows = memoryTargetAuditFile.readLines()
                if (rows.size > 500) memoryTargetAuditFile.writeText(rows.takeLast(500).joinToString("\n", postfix = "\n"))
            }
            val rows = loadMemoryTargetAudit()
            withContext(Dispatchers.Main) { _uiState.update { it.copy(memoryTargetAudit = rows) } }
        }
    }

    fun connectMemoryTarget() {
        if (_uiState.value.memoryTargetBusy || _uiState.value.memoryTargetConnected) return
        _uiState.update { it.copy(memoryTargetBusy = true, memoryTargetStatus = "جارٍ التحقق من هوية الهدف وصلاحية التوقيع...") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val client = AndroidMemoryTargetIpcClient(context)
                val attempt = runCatching {
                    val d = client.connect() ?: error("TARGET_IDENTITY_OR_CAPABILITY_REJECTED")
                    check(d.packageName == AndroidMemoryTargetIpcClient.TARGET_PACKAGE)
                    check(d.targetId == AndroidMemoryTargetIpcClient.TARGET_ID)
                    check(d.protocolVersion == 1 && d.debuggable && d.canRead && d.canWrite)
                    val ids = client.listValues()
                    check(ids.containsAll(setOf("player.hp", "wallet.coins", "movement.speed", "debug.feature_flag")))
                    ids.associateWith { id -> client.read(id) ?: "<unavailable>" }
                }
                attempt.onFailure { client.disconnect() }
                attempt.map { client to it }
            }
            result.onSuccess { pair ->
                memoryTargetClient?.disconnect()
                memoryTargetClient = pair.first
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetConnected = true,
                    memoryTargetStatus = "متصل بهدف الاختبار: " + AndroidMemoryTargetIpcClient.TARGET_ID,
                    memoryTargetValues = pair.second) }
                recordMemoryTargetAudit("CONNECT", "*", null, null, true, "Verified package, target ID, protocol, debug and capabilities")
                pair.second.forEach { (id, value) -> recordMemoryTargetAudit("READ", id, null, value, value != "<unavailable>", "Initial allowlisted read") }
            }.onFailure { e ->
                memoryTargetClient?.disconnect()
                memoryTargetClient = null
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetConnected = false,
                    memoryTargetStatus = "تعذر الاتصال: " + (e.message ?: e.javaClass.simpleName), memoryTargetValues = emptyMap()) }
                recordMemoryTargetAudit("CONNECT", "*", null, null, false, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun refreshMemoryTarget() {
        val client = memoryTargetClient ?: return
        if (_uiState.value.memoryTargetBusy) return
        _uiState.update { it.copy(memoryTargetBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { client.listValues().associateWith { id -> client.read(id) ?: "<unavailable>" } } }
            result.onSuccess { values ->
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetValues = values, memoryTargetStatus = "تم تحديث القيم من الهدف.") }
                values.forEach { (id, value) -> recordMemoryTargetAudit("READ", id, null, value, value != "<unavailable>", "Refreshed allowlisted read") }
            }.onFailure { e -> _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetStatus = "فشل التحديث: " + (e.message ?: "unknown")) } }
        }
    }

    fun writeMemoryTargetValue(id: String, value: String) {
        val client = memoryTargetClient ?: return
        if (_uiState.value.memoryTargetBusy || id !in _uiState.value.memoryTargetValues) return
        _uiState.update { it.copy(memoryTargetBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val before = client.read(id)
                    val accepted = client.write(id, value)
                    val after = if (accepted) client.read(id) else null
                    Triple(before, accepted, after)
                }
            }
            result.onSuccess { r ->
                val verified = r.second && r.third == value
                _uiState.update { it.copy(memoryTargetBusy = false,
                    memoryTargetValues = if (verified) it.memoryTargetValues + (id to r.third!!) else it.memoryTargetValues,
                    memoryTargetStatus = if (verified) "تمت الكتابة والتحقق بالقراءة اللاحقة." else "رفض الهدف الكتابة أو فشل التحقق.") }
                recordMemoryTargetAudit("WRITE", id, r.first, r.third ?: value, verified,
                    if (verified) "Write and read-back verified" else "Write rejected or read-back mismatch")
            }.onFailure { e ->
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetStatus = "فشلت الكتابة: " + (e.message ?: "unknown")) }
                recordMemoryTargetAudit("WRITE", id, null, value, false, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun disconnectMemoryTarget() {
        val client = memoryTargetClient
        memoryTargetClient = null
        viewModelScope.launch(Dispatchers.IO) { runCatching { client?.disconnect() } }
        _uiState.update { it.copy(memoryTargetConnected = false, memoryTargetBusy = false,
            memoryTargetValues = emptyMap(), memoryTargetStatus = "تم فصل هدف الاختبار.") }
        recordMemoryTargetAudit("DISCONNECT", "*", null, null, true, "Client disconnected")
    }

'''
vm_data = vm.read_text(encoding="utf-8")
if "fun connectMemoryTarget()" not in vm_data:
    anchor = '    // ---- Memory Sandbox ----\\n    fun selectMemoryRegion(regionName: String) {'
    if vm_data.count(anchor) != 1:
        raise SystemExit("target actions: Memory Sandbox insertion anchor count " + str(vm_data.count(anchor)))
    vm.write_text(vm_data.replace(anchor, methods + anchor, 1), encoding="utf-8")
    print("target actions: added")
else:
    print("target actions: existing methods retained")
data = vm.read_text(encoding="utf-8")
if "override fun onCleared()" in data:
    print("onCleared: existing lifecycle cleanup retained")
else:
    i = data.rfind("}")
    if i < 0:
        raise SystemExit("ViewModel class ending missing")
    data = data[:i] + '''    override fun onCleared() {
        runCatching { memoryTargetClient?.disconnect() }
        memoryTargetClient = null
        super.onCleared()
    }
}
'''
    vm.write_text(data, encoding="utf-8")
    print("onCleared: lifecycle cleanup added")

activity = root / "app/src/main/java/com/example/MainActivity.kt"
activity_data = activity.read_text(encoding="utf-8")
if "targetConnected = uiState.memoryTargetConnected" not in activity_data:
    patch(activity,
'''                        guestAccessStatus = uiState.guestAccessStatus,
                        onRefreshDiagnostics = viewModel::refreshMemoryDiagnostics,''',
'''                        guestAccessStatus = uiState.guestAccessStatus,
                        targetConnected = uiState.memoryTargetConnected,
                        targetBusy = uiState.memoryTargetBusy,
                        targetStatus = uiState.memoryTargetStatus,
                        targetValues = uiState.memoryTargetValues,
                        targetAudit = uiState.memoryTargetAudit,
                        onConnectTarget = viewModel::connectMemoryTarget,
                        onDisconnectTarget = viewModel::disconnectMemoryTarget,
                        onRefreshTarget = viewModel::refreshMemoryTarget,
                        onWriteTargetValue = viewModel::writeMemoryTargetValue,
                        onRefreshDiagnostics = viewModel::refreshMemoryDiagnostics,''', "activity wiring")
else:
    print("activity wiring: already present")

client = src / "engine/AndroidMemoryTargetIpcClient.kt"
patch(client,
'''            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead) {''',
'''            descriptor.protocolVersion != 1 || !descriptor.debuggable || !descriptor.canRead || !descriptor.canWrite) {''', "capability check")
patch(client,
'''            bound = false
            remote = null
        }
    }

    private fun request''',
'''            bound = false
            remote = null
        }
        callbackThread.quitSafely()
    }

    private fun request''', "thread cleanup")

test = root / "app/src/androidTest/java/com/example/MemoryTargetIpcInstrumentedTest.kt"
patch(test,
'''            assertFalse(client.write("arbitrary.address", "1"))
            assertFalse(client.write("debug.feature_flag", "2"))
            assertEquals("777", client.read("player.hp"))''',
'''            assertFalse(client.write("arbitrary.address", "1"))
            assertFalse(client.write("debug.feature_flag", "2"))
            assertFalse(client.write("player.hp", "NaN"))
            assertFalse(client.write("movement.speed", "Infinity"))
            assertEquals("777", client.read("player.hp"))
            assertEquals("12.500000", client.read("movement.speed"))''', "negative IPC tests")

print("P1_MEMORY_TARGET_VIEWMODEL_IPC_AUDIT_TESTS_APPLIED=true")
