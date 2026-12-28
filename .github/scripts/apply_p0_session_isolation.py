from pathlib import Path
import sys

project = Path(sys.argv[1]).resolve()

def replace_once(path: Path, old: str, new: str, label: str):
    content = path.read_text(encoding="utf-8")
    if new in content:
        print("P0_SESSION_ISOLATION_ALREADY_APPLIED=" + label)
        return
    count = content.count(old)
    if count != 1:
        raise SystemExit(label + ": expected exactly one anchor, found " + str(count))
    path.write_text(content.replace(old, new, 1), encoding="utf-8")
    print("P0_SESSION_ISOLATION_APPLIED=" + label)

guard = project / "app/src/main/java/com/example/engine/WorkflowSessionGuard.kt"
guard.parent.mkdir(parents=True, exist_ok=True)
if not guard.exists():
    guard.write_text("""package com.example.engine

import java.util.concurrent.atomic.AtomicReference

/** Exclusive owner for coordinator workflow state and approval signals. */
class WorkflowSessionGuard {
    private val activeSession = AtomicReference<String?>(null)

    fun tryAcquire(sessionId: String): Boolean {
        require(sessionId.isNotBlank()) { "Workflow session ID must not be blank" }
        return activeSession.compareAndSet(null, sessionId)
    }

    fun release(sessionId: String): Boolean = activeSession.compareAndSet(sessionId, null)

    fun activeSessionId(): String? = activeSession.get()
}
""", encoding="utf-8")
else:
    print("P0_SESSION_ISOLATION_ALREADY_APPLIED=guard source")

coordinator = project / "app/src/main/java/com/example/agent/AgentCoordinator.kt"
replace_once(coordinator,
    "import com.example.engine.VirtualLabController\n",
    "import com.example.engine.VirtualLabController\nimport com.example.engine.WorkflowSessionGuard\n",
    "coordinator guard import")
replace_once(coordinator,
    "    private val approvalAudit = ApprovalAuditStore(keyStorage.auditFile(\"task_approval_audit.jsonl\"))\n",
    "    private val workflowSessionGuard = WorkflowSessionGuard()\n    private val approvalAudit = ApprovalAuditStore(keyStorage.auditFile(\"task_approval_audit.jsonl\"))\n",
    "coordinator guard field")
replace_once(coordinator,
    """        paused = false
        cancelled = false
        activeSessionId = workspaceId
        activeExecutionMode = _state.value.executionMode
        approvalSignal = null
        val startMs = System.currentTimeMillis()
""",
    """        val startMs = System.currentTimeMillis()
""",
    "defer operational state mutation until session acquisition")
replace_once(coordinator,
    """            return
        }

        try {
            // STEP 1: Coordinator triage using active trusted skills
""",
    """            return
        }

        if (!workflowSessionGuard.tryAcquire(workspaceId)) {
            appendMessage(
                AgentMessage(
                    UUID.randomUUID().toString(),
                    AgentRole.COORDINATOR,
                    if (isAr) "فيه مهمة تنفيذ تانية شغالة بالفعل. استني لحد ما تخلص قبل بدء مهمة جديدة."
                    else "Another operational workflow is already active. Wait for it to finish before starting a new task.",
                    statusBadge = if (isAr) "مشغول" else "BUSY"
                )
            )
            log(AgentRole.COORDINATOR,
                if (isAr) "تم رفض تشغيل متزامن لحماية عزل الجلسات والموافقات."
                else "Concurrent workflow rejected to preserve session and approval isolation.",
                isWarning = true
            )
            return
        }

        paused = false
        cancelled = false
        activeSessionId = workspaceId
        activeExecutionMode = _state.value.executionMode
        approvalSignal = null

        try {
            // STEP 1: Coordinator triage using active trusted skills
""",
    "exclusive workflow acquisition before coordinator state mutation")
replace_once(coordinator,
    """        } catch (e: Exception) {
            errors.add(e.localizedMessage ?: "Unknown error")
            _state.update { it.copy(runState = TaskRunState.FAILED, activeAgent = null) }
            log(AgentRole.COORDINATOR, "Error: \${e.localizedMessage}", isError = true)
        }
    }

    private fun appendMessage(msg: AgentMessage) {
""",
    """        } catch (e: Exception) {
            errors.add(e.localizedMessage ?: "Unknown error")
            _state.update { it.copy(runState = TaskRunState.FAILED, activeAgent = null) }
            log(AgentRole.COORDINATOR, "Error: \${e.localizedMessage}", isError = true)
        } finally {
            approvalSignal?.complete("" to false)
            approvalSignal = null
            if (activeSessionId == workspaceId) activeSessionId = null
            check(workflowSessionGuard.release(workspaceId)) {
                "Workflow session ownership was lost before cleanup"
            }
        }
    }

    private fun appendMessage(msg: AgentMessage) {
""",
    "session owner cleanup on every exit path")

test = project / "app/src/test/java/com/example/engine/WorkflowSessionGuardTest.kt"
test.parent.mkdir(parents=True, exist_ok=True)
test.write_text("""package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowSessionGuardTest {
    @Test
    fun concurrentSessionCannotReplaceCurrentApprovalOwner() {
        val guard = WorkflowSessionGuard()
        assertTrue(guard.tryAcquire("workspace-A"))
        assertFalse(guard.tryAcquire("workspace-B"))
        assertFalse(guard.release("workspace-B"))
        assertEquals("workspace-A", guard.activeSessionId())
        assertTrue(guard.release("workspace-A"))
        assertNull(guard.activeSessionId())
        assertTrue(guard.tryAcquire("workspace-B"))
        assertTrue(guard.release("workspace-B"))
    }

    @Test
    fun sameSessionCannotAcquireTwiceAndReleaseIsOwnerBound() {
        val guard = WorkflowSessionGuard()
        assertTrue(guard.tryAcquire("workspace-A"))
        assertFalse(guard.tryAcquire("workspace-A"))
        assertFalse(guard.release("workspace-B"))
        assertEquals("workspace-A", guard.activeSessionId())
        assertTrue(guard.release("workspace-A"))
        assertNull(guard.activeSessionId())
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankSessionIdIsRejected() {
        WorkflowSessionGuard().tryAcquire(" ")
    }
}
""", encoding="utf-8")

for path, needles in [
    (guard, ["class WorkflowSessionGuard", "activeSession.compareAndSet(null, sessionId)"]),
    (coordinator, ["workflowSessionGuard.tryAcquire(workspaceId)", "Concurrent workflow rejected", "workflowSessionGuard.release(workspaceId)"]),
    (test, ["concurrentSessionCannotReplaceCurrentApprovalOwner", "sameSessionCannotAcquireTwiceAndReleaseIsOwnerBound"])
]:
    value = path.read_text(encoding="utf-8")
    missing = [needle for needle in needles if needle not in value]
    if missing:
        raise SystemExit("P0_SESSION_ISOLATION_POSTCHECK_FAILED=" + str(path.relative_to(project)) + ":" + repr(missing))
print("P0_SESSION_ISOLATION_COMPLETE=true")
