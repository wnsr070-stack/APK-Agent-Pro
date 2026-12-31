package com.example.engine

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class ApprovalControlPlaneTest {
    private fun proposal() = SelfUpdateProposal(
        items = listOf(SelfUpdateItem(
            name = "DEX analysis tool", currentVersion = "1.0", proposedVersion = "1.1",
            source = "https://trusted.example/tool", reason = "Fix parser compatibility",
            compatibility = "Android 13 / API 33", downloadSize = "2 MB",
            permissionsAndRisks = "No runtime permissions; verify SHA-256 and publisher signature"
        )),
        expectedChanges = "Update parser dependency and run smoke tests"
    )

    @Test fun taskApprovalAuditIsDurableAndSessionScoped() {
        val dir = Files.createTempDirectory("approval-audit").toFile()
        try {
            val file = dir.resolve("task.jsonl")
            val store = ApprovalAuditStore(file)
            store.append(ApprovalAuditEvent(
                stream = ApprovalStream.TASK_OPERATION, sessionId = "workspace-A",
                approvalId = "approval-1", operation = "edit_strings", target = "res/values/strings.xml",
                decision = "REQUESTED", executionMode = "ASK_FIRST"
            ))
            store.append(ApprovalAuditEvent(
                stream = ApprovalStream.TASK_OPERATION, sessionId = "workspace-B",
                approvalId = "approval-2", operation = "edit_manifest", target = "AndroidManifest.xml",
                decision = "REJECTED", executionMode = "ASK_FIRST"
            ))
            val reopened = ApprovalAuditStore(file)
            assertEquals(1, reopened.read(ApprovalStream.TASK_OPERATION, "workspace-A").size)
            assertEquals("approval-1", reopened.read(sessionId = "workspace-A").single().approvalId)
            assertEquals(2, reopened.read().size)
        } finally { dir.deleteRecursively() }
    }

    @Test fun selfUpdateRequiresExactProposalBoundExplicitConfirmationAndIsOneShot() {
        val dir = Files.createTempDirectory("self-update-gate").toFile()
        try {
            val audit = ApprovalAuditStore(dir.resolve("self-update.jsonl"))
            val state = dir.resolve("pending.json")
            val proposal = proposal()
            val gate = SelfUpdateApprovalGate(state, audit)
            gate.request(proposal)
            assertFalse(gate.decide(proposal.id, true, "تمام"))
            assertFalse(gate.decide("wrong-id", true, "أوافق"))
            assertNull(gate.consumeApprovedProposal())

            // Reopening the process preserves the pending proposal, but not an implicit approval.
            val restored = SelfUpdateApprovalGate(state, audit)
            assertEquals(proposal.digest(), restored.pendingProposal()?.digest())
            assertTrue(restored.decide(proposal.id, true, "أوافق"))
            val approvedAfterRestart = SelfUpdateApprovalGate(state, audit)
            assertEquals(proposal.id, approvedAfterRestart.consumeApprovedProposal()?.id)
            assertNull(approvedAfterRestart.consumeApprovedProposal())
            val events = audit.read(ApprovalStream.SELF_UPDATE)
            assertTrue(events.any { it.decision == "PENDING_USER_CONVERSATION" })
            assertTrue(events.any { it.decision == "APPROVED_PENDING_CONSUMPTION" })
            assertTrue(events.any { it.decision == "AUTHORIZED_FOR_STAGED_VERIFICATION_ONLY" })
            assertTrue(events.all { it.sessionId == "global-self-update" })
        } finally { dir.deleteRecursively() }
    }

    @Test fun rejectedSelfUpdateCannotBeConsumed() {
        val dir = Files.createTempDirectory("self-update-reject").toFile()
        try {
            val gate = SelfUpdateApprovalGate(dir.resolve("pending.json"), ApprovalAuditStore(dir.resolve("audit.jsonl")))
            val proposal = proposal()
            gate.request(proposal)
            assertTrue(gate.decide(proposal.id, false, "رفض"))
            assertNull(gate.consumeApprovedProposal())
        } finally { dir.deleteRecursively() }
    }
}
