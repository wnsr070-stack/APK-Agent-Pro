package com.example.engine

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/** Separate, durable audit stream for task approvals and self-update approvals. */
enum class ApprovalStream { TASK_OPERATION, SELF_UPDATE }

data class ApprovalAuditEvent(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val stream: ApprovalStream,
    val sessionId: String,
    val approvalId: String,
    val operation: String,
    val target: String,
    val decision: String,
    val executionMode: String,
    val proposalSha256: String? = null
) {
    fun json(): String = JSONObject()
        .put("id", id).put("timestamp", timestamp).put("stream", stream.name)
        .put("sessionId", sessionId).put("approvalId", approvalId)
        .put("operation", operation).put("target", target)
        .put("decision", decision).put("executionMode", executionMode)
        .put("proposalSha256", proposalSha256)
        .toString()
}

class ApprovalAuditStore(private val file: File, private val maxEvents: Int = 2000) {
    private val lock = Any()
    init { require(maxEvents in 1..20000) }

    fun append(event: ApprovalAuditEvent) = synchronized(lock) {
        file.parentFile?.mkdirs()
        FileOutputStream(file, true).use { stream ->
            stream.write((event.json() + "\n").toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        val rows = file.readLines().filter { line -> line.isNotBlank() && runCatching { JSONObject(line) }.isSuccess }
        if (rows.size > maxEvents) {
            val temporary = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(temporary, false).use { stream ->
                stream.write(rows.takeLast(maxEvents).joinToString("\n", postfix = "\n").toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (!temporary.renameTo(file)) throw IllegalStateException("Unable to atomically rotate approval audit log")
        }
    }

    fun read(stream: ApprovalStream? = null, sessionId: String? = null): List<ApprovalAuditEvent> = synchronized(lock) {
        if (!file.isFile) return@synchronized emptyList()
        file.readLines().mapNotNull { line -> runCatching {
            val json = JSONObject(line)
            ApprovalAuditEvent(
                id = json.getString("id"), timestamp = json.getLong("timestamp"),
                stream = ApprovalStream.valueOf(json.getString("stream")),
                sessionId = json.getString("sessionId"), approvalId = json.getString("approvalId"),
                operation = json.getString("operation"), target = json.getString("target"),
                decision = json.getString("decision"), executionMode = json.getString("executionMode"),
                proposalSha256 = json.optString("proposalSha256").takeIf { it.isNotBlank() }
            )
        }.getOrNull() }.filter { (stream == null || it.stream == stream) && (sessionId == null || it.sessionId == sessionId) }
    }
}

data class SelfUpdateItem(
    val name: String,
    val currentVersion: String,
    val proposedVersion: String,
    val source: String,
    val reason: String,
    val compatibility: String,
    val downloadSize: String,
    val permissionsAndRisks: String
)

data class SelfUpdateProposal(
    val id: String = UUID.randomUUID().toString(),
    val createdAt: Long = System.currentTimeMillis(),
    val items: List<SelfUpdateItem>,
    val expectedChanges: String
) {
    init {
        require(items.isNotEmpty()) { "A self-update proposal must list at least one item" }
        require(items.all { listOf(it.name, it.source, it.reason, it.compatibility).all { value -> value.isNotBlank() } })
        require(expectedChanges.isNotBlank())
    }
    fun digest(): String {
        val canonical = buildString {
            append(expectedChanges).append('\n')
            items.forEach { append(it.name).append('|').append(it.currentVersion).append('|')
                .append(it.proposedVersion).append('|').append(it.source).append('|')
                .append(it.reason).append('|').append(it.compatibility).append('|')
                .append(it.downloadSize).append('|').append(it.permissionsAndRisks).append('\n') }
        }
        return MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

/**
 * Conversation approval gate for newly acquired code. It never downloads, installs, or executes.
 * A positive decision is bound to the exact proposal digest and can be consumed once only.
 */
class SelfUpdateApprovalGate(
    private val stateFile: File,
    private val audit: ApprovalAuditStore
) {
    private val lock = Any()
    private var pending: SelfUpdateProposal? = null
    private var approvedDigest: String? = null

    init { restore() }

    fun request(proposal: SelfUpdateProposal): SelfUpdateProposal = synchronized(lock) {
        pending = proposal
        approvedDigest = null
        persist()
        audit.append(ApprovalAuditEvent(
            stream = ApprovalStream.SELF_UPDATE, sessionId = "global-self-update",
            approvalId = proposal.id, operation = "PROPOSAL_CREATED", target = proposal.items.joinToString { it.name },
            decision = "PENDING_USER_CONVERSATION", executionMode = "ALWAYS_EXPLICIT_APPROVAL",
            proposalSha256 = proposal.digest()
        ))
        proposal
    }

    fun pendingProposal(): SelfUpdateProposal? = synchronized(lock) { pending }

    fun decide(proposalId: String, approved: Boolean, userConfirmationText: String): Boolean = synchronized(lock) {
        val proposal = pending ?: return@synchronized false
        if (proposal.id != proposalId || userConfirmationText.isBlank()) return@synchronized false
        val normalized = userConfirmationText.trim().lowercase()
        val positive = Regex("^(yes|approve|approved|أوافق|موافق|موافقة|نفّذ التحديث|نفذ التحديث)$").matches(normalized)
        val negative = Regex("^(no|رفض|ارفض|لا|مش موافق)$").matches(normalized)
        if ((approved && !positive) || (!approved && !negative)) return@synchronized false
        val digest = proposal.digest()
        approvedDigest = if (approved) digest else null
        audit.append(ApprovalAuditEvent(
            stream = ApprovalStream.SELF_UPDATE, sessionId = "global-self-update", approvalId = proposal.id,
            operation = "USER_DECISION", target = proposal.items.joinToString { it.name },
            decision = if (approved) "APPROVED_PENDING_CONSUMPTION" else "REJECTED",
            executionMode = "ALWAYS_EXPLICIT_APPROVAL", proposalSha256 = digest
        ))
        if (!approved) pending = null
        persist()
        true // P0_DECISION_ACCEPTED_RESULT: decision accepted; approval remains represented by approvedDigest
    }

    /** Returns the exact approved proposal once; callers must still run integrity/quarantine/smoke gates. */
    fun consumeApprovedProposal(): SelfUpdateProposal? = synchronized(lock) {
        val proposal = pending ?: return@synchronized null
        if (approvedDigest != proposal.digest()) return@synchronized null
        audit.append(ApprovalAuditEvent(
            stream = ApprovalStream.SELF_UPDATE, sessionId = "global-self-update", approvalId = proposal.id,
            operation = "APPROVAL_CONSUMED", target = proposal.items.joinToString { it.name },
            decision = "AUTHORIZED_FOR_STAGED_VERIFICATION_ONLY",
            executionMode = "ALWAYS_EXPLICIT_APPROVAL", proposalSha256 = proposal.digest()
        ))
        pending = null
        approvedDigest = null
        persist()
        proposal
    }

    private fun persist() {
        stateFile.parentFile?.mkdirs()
        val proposal = pending
        val json = if (proposal == null) JSONObject().put("pending", JSONObject.NULL)
        else JSONObject().put("pending", JSONObject()
            .put("id", proposal.id).put("createdAt", proposal.createdAt)
            .put("expectedChanges", proposal.expectedChanges)
            .put("items", org.json.JSONArray().apply { proposal.items.forEach { item ->
                put(JSONObject().put("name", item.name).put("currentVersion", item.currentVersion)
                    .put("proposedVersion", item.proposedVersion).put("source", item.source)
                    .put("reason", item.reason).put("compatibility", item.compatibility)
                    .put("downloadSize", item.downloadSize).put("permissionsAndRisks", item.permissionsAndRisks))
            } })
            .put("digest", proposal.digest()).put("approvedDigest", approvedDigest))
        val temporary = File(stateFile.parentFile, stateFile.name + ".tmp")
        FileOutputStream(temporary, false).use { stream ->
            stream.write(json.toString().toByteArray(Charsets.UTF_8)); stream.fd.sync()
        }
        if (!temporary.renameTo(stateFile)) throw IllegalStateException("Unable to persist self-update approval state")
    }

    private fun restore() = synchronized(lock) {
        if (!stateFile.isFile) return@synchronized
        runCatching {
            val root = JSONObject(stateFile.readText())
            val row = root.optJSONObject("pending") ?: return@runCatching
            val items = row.getJSONArray("items")
            val restored = (0 until items.length()).map { index ->
                val item = items.getJSONObject(index)
                SelfUpdateItem(item.getString("name"), item.optString("currentVersion"), item.optString("proposedVersion"),
                    item.getString("source"), item.getString("reason"), item.getString("compatibility"),
                    item.optString("downloadSize"), item.optString("permissionsAndRisks"))
            }
            val proposal = SelfUpdateProposal(row.getString("id"), row.getLong("createdAt"), restored, row.getString("expectedChanges"))
            if (proposal.digest() == row.getString("digest")) {
                pending = proposal
                approvedDigest = row.optString("approvedDigest").takeIf { it.isNotBlank() }
            }
        }
    }
}
