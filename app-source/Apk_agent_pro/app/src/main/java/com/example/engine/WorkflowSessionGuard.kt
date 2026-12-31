package com.example.engine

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
