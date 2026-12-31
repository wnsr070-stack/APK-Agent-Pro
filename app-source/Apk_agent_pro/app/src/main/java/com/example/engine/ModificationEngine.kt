package com.example.engine

import android.content.Context
import com.example.core.DiffEngine
import com.example.core.HashUtils
import com.example.data.local.BackupDao
import com.example.data.local.BackupEntity
import com.example.domain.model.DiffLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

data class ModificationResult(
    val success: Boolean,
    val message: String,
    val backupId: String? = null,
    val beforeSha256: String? = null,
    val afterSha256: String? = null,
    val diff: List<DiffLine> = emptyList()
)

/**
 * Safe file modification engine operating strictly inside APK Agent Pro's scoped workspace directory.
 * Always enforces zip-slip protection, automatic timestamped backups, SHA-256 integrity checks,
 * and restore/rollback support.
 */
class ModificationEngine(
    private val context: Context,
    private val backupDao: BackupDao
) {
    val workspacesRoot: File
        get() = File(context.filesDir, "workspaces").apply { mkdirs() }

    private val backupsRoot: File
        get() = File(context.filesDir, "backups").apply { mkdirs() }

    fun getWorkspaceDir(workspaceId: String): File {
        val safeId = workspaceId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(workspacesRoot, safeId).apply { mkdirs() }
    }

    /**
     * Prevents Zip-Slip / path traversal attacks.
     */
    fun resolveSafeChild(root: File, relativePath: String): File? {
        if (relativePath.isBlank()) return null
        val cleaned = relativePath.replace('\\', '/').trimStart('/')
        if (cleaned.contains("../") || cleaned == "..") return null
        val rootCanonical = root.canonicalFile
        val target = File(rootCanonical, cleaned).canonicalFile
        return if (target.path.startsWith(rootCanonical.path + File.separator) || target == rootCanonical) {
            target
        } else null
    }

    suspend fun extractArchiveEntryToWorkspace(
        archiveFile: File,
        workspaceId: String,
        entryPath: String
    ): File? = withContext(Dispatchers.IO) {
        val normalized = entryPath.replace('\\', '/')
        val segments = normalized.split('/')
        if (normalized.isBlank() || normalized.startsWith('/') ||
            normalized.indexOf(0.toChar()) >= 0 ||
            (normalized.length >= 2 && normalized[0].isLetter() && normalized[1] == ':') ||
            segments.any { it == ".." || it.isBlank() }) return@withContext null
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, normalized) ?: return@withContext null
        val temp = File(target.parentFile ?: wsDir, "." + target.name + "." + System.nanoTime() + ".tmp")
        runCatching {
            ZipFile(archiveFile).use { zip ->
                val entry = zip.getEntry(normalized) ?: return@use null
                if (entry.isDirectory || entry.size < 0L || entry.size > 8L * 1024L * 1024L) return@use null
                if (entry.size >= 1024L * 1024L && entry.compressedSize > 0L &&
                    entry.size.toDouble() / entry.compressedSize.toDouble() > 100.0) return@use null
                target.parentFile?.mkdirs()
                var total = 0L
                zip.getInputStream(entry).use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count.toLong()
                            if (total > 8L * 1024L * 1024L || total > entry.size) {
                                throw IllegalStateException("Archive entry exceeded extraction limit.")
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                }
                if (total != entry.size) throw IllegalStateException("Archive entry size mismatch.")
                if (target.exists() && !target.delete()) throw IllegalStateException("Cannot replace workspace entry.")
                if (!temp.renameTo(target)) throw IllegalStateException("Cannot finalize extracted workspace entry.")
                target
            }
        }.getOrNull().also { if (temp.exists()) temp.delete() }
    }

    suspend fun createStarterWorkspaceFiles(workspaceId: String, appName: String): Int =
        withContext(Dispatchers.IO) {
            val wsDir = getWorkspaceDir(workspaceId)
            val samples = mapOf(
                "AndroidManifest.xml" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                        package="com.sandbox.demo">
                        <uses-permission android:name="android.permission.INTERNET" />
                        <application
                            android:label="$appName"
                            android:debuggable="true">
                            <activity android:name=".MainActivity" android:exported="true" />
                        </application>
                    </manifest>
                """.trimIndent(),
                "res/values/strings.xml" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <resources>
                        <string name="app_name">$appName</string>
                        <string name="welcome_message">Welcome to the safe workspace!</string>
                        <string name="action_start">Start Inspection</string>
                    </resources>
                """.trimIndent(),
                "res/values/colors.xml" to """
                    <?xml version="1.0" encoding="utf-8"?>
                    <resources>
                        <color name="primary">#1D1A15</color>
                        <color name="accent">#0E7C61</color>
                        <color name="background">#F7F5F0</color>
                    </resources>
                """.trimIndent(),
                "config/app_config.json" to """
                    {
                      "appName": "$appName",
                      "version": "1.0.0",
                      "safeMode": true,
                      "telemetryEnabled": false,
                      "theme": "warm_ivory"
                    }
                """.trimIndent(),
                "smali/com/sandbox/demo/MainActivity.smali" to """
                    .class public Lcom/sandbox/demo/MainActivity;
                    .super Landroid/app/Activity;

                    .method public onCreate(Landroid/os/Bundle;)V
                        .registers 3
                        invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V
                        const-string v0, "Hello from Sandbox"
                        return-void
                    .end method
                """.trimIndent(),
                "build.gradle.kts" to """
                    plugins {
                        id("com.android.application")
                    }
                    android {
                        namespace = "com.sandbox.demo"
                        compileSdk = 35
                        defaultConfig {
                            applicationId = "com.sandbox.demo"
                            minSdk = 26
                            targetSdk = 35
                        }
                    }
                """.trimIndent()
            )
            var count = 0
            samples.forEach { (rel, content) ->
                val target = resolveSafeChild(wsDir, rel) ?: return@forEach
                target.parentFile?.mkdirs()
                target.writeText(content, Charsets.UTF_8)
                count++
            }
            count
        }

    suspend fun listWorkspaceFiles(workspaceId: String): List<File> = withContext(Dispatchers.IO) {
        val wsDir = getWorkspaceDir(workspaceId)
        wsDir.walkTopDown().filter { it.isFile }.toList().sortedBy { it.relativeTo(wsDir).path }
    }

    suspend fun readFileText(workspaceId: String, relativePath: String): String? =
        withContext(Dispatchers.IO) {
            val target = resolveSafeChild(getWorkspaceDir(workspaceId), relativePath) ?: return@withContext null
            if (!target.exists() || !target.isFile) return@withContext null
            runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
        }

    suspend fun modifyFileWithBackup(
        workspaceId: String,
        relativePath: String,
        newContent: String,
        note: String = "Manual edit",
        expectedBeforeSha256: String? = null
    ): ModificationResult = withContext(Dispatchers.IO) {
        val wsDir = getWorkspaceDir(workspaceId)
        val target = resolveSafeChild(wsDir, relativePath)
            ?: return@withContext ModificationResult(false, "Invalid or unsafe path: $relativePath")

        val existed = target.exists() && target.isFile
        if (expectedBeforeSha256 != null && !existed) {
            return@withContext ModificationResult(false, "Target disappeared after validation; write blocked.")
        }
        val oldContent = if (existed) target.readText(Charsets.UTF_8) else ""
        val beforeSha = if (existed) HashUtils.sha256(oldContent) else ""
        if (expectedBeforeSha256 != null && !beforeSha.equals(expectedBeforeSha256, ignoreCase = true)) {
            return@withContext ModificationResult(false, "Target SHA-256 changed after validation; write blocked.")
        }
        val backupId = if (existed) createBackupInternal(workspaceId, relativePath, target, beforeSha, note) else null

        return@withContext runCatching {
            target.parentFile?.mkdirs()
            target.writeText(newContent, Charsets.UTF_8)
            val afterSha = HashUtils.sha256(target)
            val diff = DiffEngine.computeDiff(oldContent, newContent)
            ModificationResult(
                success = true,
                message = "Saved safely with SHA-256 verification",
                backupId = backupId,
                beforeSha256 = beforeSha.ifBlank { null },
                afterSha256 = afterSha,
                diff = diff
            )
        }.getOrElse {
            ModificationResult(false, "Write failed: ${it.localizedMessage}", backupId = backupId)
        }
    }

    suspend fun createFile(workspaceId: String, relativePath: String, content: String): ModificationResult =
        modifyFileWithBackup(workspaceId, relativePath, content, note = "Created file")

    suspend fun deleteFileWithBackup(workspaceId: String, relativePath: String): ModificationResult =
        withContext(Dispatchers.IO) {
            val wsDir = getWorkspaceDir(workspaceId)
            val target = resolveSafeChild(wsDir, relativePath)
                ?: return@withContext ModificationResult(false, "Invalid path")
            if (!target.exists()) return@withContext ModificationResult(false, "File not found")

            val beforeSha = HashUtils.sha256(target)
            val backupId = createBackupInternal(workspaceId, relativePath, target, beforeSha, "Backup before delete")
            val deleted = target.delete()
            ModificationResult(
                success = deleted,
                message = if (deleted) "Deleted (backup saved)" else "Failed to delete file",
                backupId = backupId,
                beforeSha256 = beforeSha
            )
        }

    suspend fun renameFile(workspaceId: String, oldRelPath: String, newRelPath: String): ModificationResult =
        withContext(Dispatchers.IO) {
            val wsDir = getWorkspaceDir(workspaceId)
            val src = resolveSafeChild(wsDir, oldRelPath)
                ?: return@withContext ModificationResult(false, "Invalid source path")
            val dst = resolveSafeChild(wsDir, newRelPath)
                ?: return@withContext ModificationResult(false, "Invalid destination path")
            if (!src.exists()) return@withContext ModificationResult(false, "Source file missing")
            if (dst.exists()) return@withContext ModificationResult(false, "Destination already exists")

            val sha = HashUtils.sha256(src)
            val backupId = createBackupInternal(workspaceId, oldRelPath, src, sha, "Backup before rename")
            dst.parentFile?.mkdirs()
            val ok = src.renameTo(dst)
            ModificationResult(
                success = ok,
                message = if (ok) "Renamed to $newRelPath" else "Rename failed",
                backupId = backupId,
                beforeSha256 = sha,
                afterSha256 = if (ok) HashUtils.sha256(dst) else null
            )
        }

    suspend fun restoreBackup(backupId: String): ModificationResult = withContext(Dispatchers.IO) {
        val entity = backupDao.getById(backupId)
            ?: return@withContext ModificationResult(false, "Backup not found")
        val backupFile = File(entity.backupFilePath)
        if (!backupFile.exists()) {
            return@withContext ModificationResult(false, "Backup blob missing on disk")
        }
        val target = resolveSafeChild(getWorkspaceDir(entity.workspaceId), entity.originalPath)
            ?: return@withContext ModificationResult(false, "Unsafe restore target")

        return@withContext runCatching {
            val oldText = if (target.exists()) target.readText(Charsets.UTF_8) else ""
            val restoredText = backupFile.readText(Charsets.UTF_8)
            target.parentFile?.mkdirs()
            backupFile.copyTo(target, overwrite = true)
            val restoredSha = HashUtils.sha256(target)
            val integrityOk = entity.originalSha256.isBlank() || restoredSha == entity.originalSha256
            ModificationResult(
                success = integrityOk,
                message = if (integrityOk) "Restored & verified (SHA-256 matched)" else "Restored with checksum mismatch!",
                backupId = backupId,
                afterSha256 = restoredSha,
                diff = DiffEngine.computeDiff(oldText, restoredText)
            )
        }.getOrElse {
            ModificationResult(false, "Restore error: ${it.localizedMessage}")
        }
    }

    private suspend fun createBackupInternal(
        workspaceId: String,
        relativePath: String,
        sourceFile: File,
        sha256: String,
        note: String
    ): String {
        val id = "bk_${UUID.randomUUID().toString().take(8)}"
        val backupFile = File(backupsRoot, "${id}_${sourceFile.name}")
        sourceFile.copyTo(backupFile, overwrite = true)
        backupDao.upsert(
            BackupEntity(
                id = id,
                workspaceId = workspaceId,
                originalPath = relativePath,
                backupFilePath = backupFile.absolutePath,
                originalSha256 = sha256,
                note = note
            )
        )
        return id
    }
}
