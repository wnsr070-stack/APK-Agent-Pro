package com.example.engine

import com.example.domain.model.MemoryValueType

enum class MemoryTargetCapability { READ, WRITE }

data class MemoryTargetDescriptor(
    val packageName: String,
    val processName: String,
    val targetId: String,
    val regionId: String,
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
    val expectedProcessName: String,
    val expectedRegionId: String,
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
            descriptor.processName.isBlank() || descriptor.processName != scope.expectedProcessName -> "Target process identity mismatch"
            scope.expectedRegionId.isBlank() || descriptor.regionId != scope.expectedRegionId -> "Target region identity mismatch"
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
    processName: String = packageName,
    regionId: String = "sample-state-v1",
    debuggable: Boolean = true
) : MemoryTargetEndpoint {
    private val lock = Any()
    private var hp = 100
    private var coins = 2500
    private var speed = 12.5f
    private var debugFlag = 0

    private val targetDescriptor = MemoryTargetDescriptor(
        packageName, processName, targetId, regionId, AuthorizedMemoryTargetAdapter.PROTOCOL_VERSION,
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
