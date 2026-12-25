from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
src = root / "app/src/main/java/com/example/engine/MemoryTargetAdapter.kt"
test = root / "app/src/test/java/com/example/engine/MemoryTargetAdapterTest.kt"
src.parent.mkdir(parents=True, exist_ok=True)
test.parent.mkdir(parents=True, exist_ok=True)

source = r'''package com.example.engine

import com.example.domain.model.MemoryValueType

enum class MemoryTargetCapability { READ, WRITE }

data class MemoryTargetDescriptor(
    val packageName: String,
    val processName: String,
    val targetId: String,
    val protocolVersion: Int,
    val debuggable: Boolean,
    val capabilities: Set<MemoryTargetCapability>
)

data class MemoryTargetValue(
    val id: String,
    val type: MemoryValueType,
    val value: String,
    val writable: Boolean
)

data class MemoryTargetAuditEvent(
    val timestamp: Long,
    val operation: String,
    val variableId: String,
    val oldValue: String?,
    val newValue: String?,
    val success: Boolean,
    val detail: String
)

/** Target-side contract: named allowlisted values only; no raw process addresses. */
interface MemoryTargetEndpoint {
    fun describe(): MemoryTargetDescriptor
    fun listValues(): List<MemoryTargetValue>
    fun read(variableId: String): MemoryTargetValue?
    fun write(variableId: String, value: String): Boolean
}

/** Scope comes from the operational task; no document upload or proof dialog is involved. */
data class MemoryTargetScope(
    val expectedPackageName: String,
    val expectedTargetId: String,
    val authorizedTestScope: Boolean
)

data class MemoryTargetConnection(
    val descriptor: MemoryTargetDescriptor,
    val connectedAt: Long
)

/**
 * Adapter for a target that deliberately exposes a debug test endpoint.
 * It checks exact package/target identity and never attaches to arbitrary processes
 * or reads /proc/<pid>/mem.
 */
class AuthorizedMemoryTargetAdapter(
    private val endpoint: MemoryTargetEndpoint,
    private val scope: MemoryTargetScope
) {
    companion object { const val PROTOCOL_VERSION = 1 }

    private val lock = Any()
    private var connection: MemoryTargetConnection? = null
    private val audit = mutableListOf<MemoryTargetAuditEvent>()

    fun connect(): MemoryTargetConnection? = synchronized(lock) {
        val descriptor = endpoint.describe()
        val rejection = when {
            !scope.authorizedTestScope -> "No authorized test scope was supplied"
            scope.expectedPackageName.isBlank() || descriptor.packageName != scope.expectedPackageName -> "Target package mismatch"
            scope.expectedTargetId.isBlank() || descriptor.targetId != scope.expectedTargetId -> "Target identity mismatch"
            descriptor.processName.isBlank() -> "Target process identity is missing"
            !descriptor.debuggable -> "Target does not expose a debuggable test endpoint"
            descriptor.protocolVersion != PROTOCOL_VERSION -> "Unsupported target protocol version"
            MemoryTargetCapability.READ !in descriptor.capabilities -> "Target does not expose read capability"
            else -> null
        }
        if (rejection != null) {
            audit.add(MemoryTargetAuditEvent(System.currentTimeMillis(), "CONNECT", "*", null, null, false, rejection))
            connection = null
            return@synchronized null
        }
        MemoryTargetConnection(descriptor, System.currentTimeMillis()).also { connection = it }
    }

    fun disconnect() = synchronized(lock) { connection = null }
    fun currentConnection(): MemoryTargetConnection? = synchronized(lock) { connection }

    fun listValues(): List<MemoryTargetValue> = synchronized(lock) {
        val active = connection ?: return@synchronized emptyList()
        if (MemoryTargetCapability.READ !in active.descriptor.capabilities) return@synchronized emptyList()
        endpoint.listValues().toList()
    }

    fun read(variableId: String): MemoryTargetValue? = synchronized(lock) {
        val active = connection ?: return@synchronized null
        if (MemoryTargetCapability.READ !in active.descriptor.capabilities) return@synchronized null
        endpoint.read(variableId)?.also {
            audit.add(MemoryTargetAuditEvent(System.currentTimeMillis(), "READ", variableId, it.value, null, true, "Named test variable read"))
        }
    }

    fun searchExact(query: String, type: MemoryValueType): List<MemoryTargetValue> {
        val clean = query.trim()
        if (!isValidValue(type, clean)) return emptyList()
        return listValues().filter { it.type == type && it.value == clean }
    }

    fun write(variableId: String, type: MemoryValueType, newValue: String): Boolean = synchronized(lock) {
        val active = connection
        val before = if (active != null) endpoint.read(variableId) else null
        val reason = when {
            active == null -> "No active target connection"
            !scope.authorizedTestScope -> "No authorized test scope"
            MemoryTargetCapability.WRITE !in active.descriptor.capabilities -> "Target does not expose write capability"
            before == null -> "Variable is not in the target allowlist"
            !before.writable -> "Variable is read-only"
            before.type != type -> "Value type mismatch"
            !isValidValue(type, newValue.trim()) -> "Invalid value for ${type.name}"
            else -> null
        }
        if (reason != null) {
            audit.add(MemoryTargetAuditEvent(System.currentTimeMillis(), "WRITE", variableId, before?.value, newValue, false, reason))
            return@synchronized false
        }
        val success = endpoint.write(variableId, newValue.trim())
        val after = if (success) endpoint.read(variableId)?.value else null
        audit.add(MemoryTargetAuditEvent(System.currentTimeMillis(), "WRITE", variableId, before?.value, after, success,
            if (success) "Named test variable updated" else "Target endpoint rejected the write"))
        success
    }

    fun auditLog(): List<MemoryTargetAuditEvent> = synchronized(lock) { audit.toList() }

    private fun isValidValue(type: MemoryValueType, value: String): Boolean = when (type) {
        MemoryValueType.INT32 -> value.toIntOrNull() != null
        MemoryValueType.FLOAT32 -> value.toFloatOrNull()?.isFinite() == true
        MemoryValueType.DOUBLE64 -> value.toDoubleOrNull()?.isFinite() == true
        MemoryValueType.BYTES -> value.isNotBlank() && value.split(Regex("[\\s,:-]+")).all { it.matches(Regex("[0-9a-fA-F]{1,2}")) }
    }
}

/** In-process sample target proving that writes alter live, named application state. */
class InProcessSampleMemoryTarget(
    packageName: String = "com.aistudio.apkagentpro.krmtxz",
    targetId: String = "apk-agent-pro.sample-memory-target",
    debuggable: Boolean = true
) : MemoryTargetEndpoint {
    private val lock = Any()
    private var hp = 100
    private var coins = 2500
    private var speed = 12.5f
    private var debugFlag = 0

    private val targetDescriptor = MemoryTargetDescriptor(
        packageName, packageName, targetId, AuthorizedMemoryTargetAdapter.PROTOCOL_VERSION,
        debuggable, setOf(MemoryTargetCapability.READ, MemoryTargetCapability.WRITE)
    )

    override fun describe(): MemoryTargetDescriptor = targetDescriptor

    override fun listValues(): List<MemoryTargetValue> = synchronized(lock) {
        listOf(
            MemoryTargetValue("player.hp", MemoryValueType.INT32, hp.toString(), true),
            MemoryTargetValue("wallet.coins", MemoryValueType.INT32, coins.toString(), true),
            MemoryTargetValue("movement.speed", MemoryValueType.FLOAT32, "%.6f".format(java.util.Locale.US, speed), true),
            MemoryTargetValue("debug.feature_flag", MemoryValueType.INT32, debugFlag.toString(), true)
        )
    }

    override fun read(variableId: String): MemoryTargetValue? = synchronized(lock) {
        listValues().firstOrNull { it.id == variableId }
    }

    override fun write(variableId: String, value: String): Boolean = synchronized(lock) {
        when (variableId) {
            "player.hp" -> value.toIntOrNull()?.let { hp = it; true } ?: false
            "wallet.coins" -> value.toIntOrNull()?.let { coins = it; true } ?: false
            "movement.speed" -> value.toFloatOrNull()?.takeIf { it.isFinite() }?.let { speed = it; true } ?: false
            "debug.feature_flag" -> value.toIntOrNull()?.takeIf { it in 0..1 }?.let { debugFlag = it; true } ?: false
            else -> false
        }
    }

    fun stateSnapshot(): Map<String, String> = synchronized(lock) {
        mapOf("player.hp" to hp.toString(), "wallet.coins" to coins.toString(),
            "movement.speed" to "%.6f".format(java.util.Locale.US, speed),
            "debug.feature_flag" to debugFlag.toString())
    }
}
'''

tests = r'''package com.example.engine

import com.example.domain.model.MemoryValueType
import org.junit.Assert.*
import org.junit.Test

class MemoryTargetAdapterTest {
    private fun adapter(target: InProcessSampleMemoryTarget = InProcessSampleMemoryTarget(), authorized: Boolean = true) =
        AuthorizedMemoryTargetAdapter(
            endpoint = target,
            scope = MemoryTargetScope(
                expectedPackageName = "com.aistudio.apkagentpro.krmtxz",
                expectedTargetId = "apk-agent-pro.sample-memory-target",
                authorizedTestScope = authorized
            )
        )

    @Test fun connectsOnlyToExactDebugTargetIdentity() {
        assertNotNull(adapter().connect())
        assertNull(adapter(InProcessSampleMemoryTarget(packageName = "com.other.app")).connect())
        assertNull(adapter(InProcessSampleMemoryTarget(debuggable = false)).connect())
        assertNull(adapter(authorized = false).connect())
    }

    @Test fun readsLiveNamedValuesAndFindsExactMatches() {
        val bridge = adapter()
        assertNotNull(bridge.connect())
        assertEquals("100", bridge.read("player.hp")?.value)
        assertEquals("2500", bridge.searchExact("2500", MemoryValueType.INT32).single().value)
        assertTrue(bridge.searchExact("NaN", MemoryValueType.FLOAT32).isEmpty())
    }

    @Test fun writesChangeOnlyAllowlistedLiveTargetStateAndAreAudited() {
        val target = InProcessSampleMemoryTarget()
        val bridge = adapter(target)
        assertNotNull(bridge.connect())
        assertTrue(bridge.write("player.hp", MemoryValueType.INT32, "777"))
        assertTrue(bridge.write("movement.speed", MemoryValueType.FLOAT32, "18.25"))
        assertFalse(bridge.write("0x7fff0000", MemoryValueType.INT32, "1"))
        assertEquals("777", target.stateSnapshot()["player.hp"])
        assertEquals("18.250000", target.stateSnapshot()["movement.speed"])
        assertEquals("2500", target.stateSnapshot()["wallet.coins"])
        assertEquals(3, bridge.auditLog().count { it.operation == "WRITE" })
        assertTrue(bridge.auditLog().last().detail.contains("allowlist"))
    }

    @Test fun rejectsInvalidTypesAndOutOfRangeSampleFlags() {
        val target = InProcessSampleMemoryTarget()
        val bridge = adapter(target)
        assertNotNull(bridge.connect())
        assertFalse(bridge.write("player.hp", MemoryValueType.FLOAT32, "1.5"))
        assertFalse(bridge.write("movement.speed", MemoryValueType.FLOAT32, "Infinity"))
        assertFalse(bridge.write("debug.feature_flag", MemoryValueType.INT32, "2"))
        assertEquals("Value type mismatch", bridge.auditLog().takeLast(3).first().detail)
        assertTrue(bridge.searchExact("GG", MemoryValueType.BYTES).isEmpty())
        assertTrue(bridge.searchExact("FF 0A", MemoryValueType.BYTES).isEmpty())
        assertEquals("100", target.stateSnapshot()["player.hp"])
        assertEquals("0", target.stateSnapshot()["debug.feature_flag"])
    }

    @Test fun disconnectStopsReadsAndWrites() {
        val target = InProcessSampleMemoryTarget()
        val bridge = adapter(target)
        assertNotNull(bridge.connect())
        bridge.disconnect()
        assertNull(bridge.read("player.hp"))
        assertFalse(bridge.write("player.hp", MemoryValueType.INT32, "1"))
        assertEquals("100", target.stateSnapshot()["player.hp"])
    }
}
'''

for path, content in ((src, source), (test, tests)):
    if path.exists():
        existing = path.read_text(encoding="utf-8")
        marker = "class AuthorizedMemoryTargetAdapter" if path == src else "class MemoryTargetAdapterTest"
        if marker not in existing:
            raise SystemExit(f"Unexpected existing file: {path}")
    else:
        path.write_text(content, encoding="utf-8")

print("MEMORY_TARGET_ADAPTER_APPLIED=true")
print("SCOPE=EXACT_PACKAGE_AND_TARGET_ID,DEBUG_ENDPOINT,NAMED_ALLOWLISTED_VALUES,AUDIT_LOG")
print("RAW_EXTERNAL_PROCESS_MEMORY_ACCESS=NOT_IMPLEMENTED")
