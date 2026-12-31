package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recent_items")
data class RecentItemEntity(
    @PrimaryKey val id: String,
    val title: String,
    val packageName: String,
    val sourceKind: String, // "APK", "INSTALLED_APP", "PROJECT_ZIP"
    val sourcePath: String,
    val badgeColorHex: Long,
    val openedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "skills")
data class SkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val whenToUse: String,
    val instructions: String,
    val linkedAction: String, // maps to a real app capability key
    val assignedAgentId: String,
    val permissionsNote: String,
    val compatibility: String,
    val version: String,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = true,
    val isTrusted: Boolean = true,
    val executionCount: Int = 0,
    val lastExecutedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "patches")
data class PatchEntity(
    @PrimaryKey val id: String,
    val title: String,
    val targetAppPackage: String,
    val targetVersion: String,
    val targetFilePath: String,
    val findText: String,
    val replaceText: String,
    val description: String,
    val expectedSha256: String,
    val isTrusted: Boolean = false,
    val isApplied: Boolean = false,
    val lastBackupId: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "backups")
data class BackupEntity(
    @PrimaryKey val id: String,
    val workspaceId: String,
    val originalPath: String,
    val backupFilePath: String,
    val originalSha256: String,
    val note: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "execution_reports")
data class ExecutionReportEntity(
    @PrimaryKey val id: String,
    val operationName: String,
    val agentName: String,
    val durationMs: Long,
    val inspectedFiles: String, // newline separated
    val modifiedFiles: String,  // newline separated
    val testResults: String,
    val errors: String,
    val warnings: String,
    val skippedOperations: String,
    val buildStatus: String,
    val outputPath: String,
    val isSuccess: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "task_history")
data class TaskHistoryEntity(
    @PrimaryKey val id: String,
    val userPrompt: String,
    val executionMode: String,
    val status: String,
    val stepsCompleted: Int,
    val totalSteps: Int,
    val summary: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_scans")
data class MemoryScanEntity(
    @PrimaryKey val id: String,
    val valueType: String,
    val queryText: String,
    val compareMode: String,
    val hitsCount: Int,
    val targetRegion: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "build_records")
data class BuildRecordEntity(
    @PrimaryKey val id: String,
    val projectName: String,
    val buildType: String, // "VALIDATE", "REPACKAGE_ZIP", "EXPORT_ARCHIVE"
    val status: String,
    val outputPath: String,
    val outputSizeBytes: Long,
    val sha256: String,
    val logs: String,
    val createdAt: Long = System.currentTimeMillis()
)
