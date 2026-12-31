package com.example.engine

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
        file.appendText(record.toJsonLine() + "\n")
        val rows = file.readLines().filter { line -> line.isNotBlank() && runCatching { JSONObject(line) }.isSuccess }
        if (rows.size > maxEvents) {
            file.writeText(rows.takeLast(maxEvents).joinToString("\n", postfix = "\n"))
        }
    }

    fun readLast(limit: Int = 100): List<String> = synchronized(lock) {
        if (limit <= 0 || !file.isFile) return@synchronized emptyList()
        file.readLines()
            .filter { line -> line.isNotBlank() && runCatching { JSONObject(line) }.isSuccess }
            .takeLast(limit)
    }
}
