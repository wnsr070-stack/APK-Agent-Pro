package com.example.engine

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
