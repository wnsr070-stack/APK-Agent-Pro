package com.example.engine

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
