package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.core.HashUtils
import com.example.data.local.BuildRecordDao
import com.example.data.local.BuildRecordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BuildActionResult(
    val success: Boolean,
    val status: String,
    val outputPath: String,
    val sizeBytes: Long,
    val sha256: String,
    val logs: List<String>,
    val warnings: List<String>,
    val errors: List<String>
)

/**
 * Honest validation, packaging, and export engine.
 * - Validates real Android project structure (build.gradle.kts, AndroidManifest.xml, sources).
 * - Packages modified workspace files into a real verified ZIP archive (NEVER mislabels a ZIP as an APK).
 * - Exports archives/APKs to the user's Downloads folder using MediaStore (API 29+) or app external Downloads.
 * - Clearly documents that compiling Kotlin/Gradle into an executable APK requires a full SDK/Gradle toolchain.
 */
class RebuildEngine(
    private val context: Context,
    private val modificationEngine: ModificationEngine,
    private val buildRecordDao: BuildRecordDao
) {

    suspend fun validateWorkspaceProject(workspaceId: String, projectName: String): BuildActionResult =
        withContext(Dispatchers.IO) {
            val logs = mutableListOf<String>()
            val warnings = mutableListOf<String>()
            val errors = mutableListOf<String>()

            val files = modificationEngine.listWorkspaceFiles(workspaceId)
            val wsDir = modificationEngine.getWorkspaceDir(workspaceId)
            val relPaths = files.map { it.relativeTo(wsDir).path.replace('\\', '/') }

            logs.add("[CHECK] Workspace files found: ${files.size}")
            val hasManifest = relPaths.any { it.endsWith("AndroidManifest.xml") }
            val hasGradle = relPaths.any { it.endsWith("build.gradle.kts") || it.endsWith("build.gradle") }
            val xmlFiles = files.filter { it.extension.equals("xml", ignoreCase = true) }

            if (hasManifest) logs.add("[OK] AndroidManifest.xml present")
            else errors.add("Missing AndroidManifest.xml in workspace")

            if (hasGradle) logs.add("[OK] Gradle build script detected")
            else warnings.add("No build.gradle.kts found — cannot compile directly as Gradle project")

            var invalidXmlCount = 0
            xmlFiles.forEach { f ->
                val text = f.readText(Charsets.UTF_8)
                val openCount = text.count { it == '<' }
                val closeCount = text.count { it == '>' }
                if (openCount == 0 || openCount != closeCount) {
                    invalidXmlCount++
                    errors.add("Malformed XML angle brackets in ${f.name}")
                }
            }
            if (xmlFiles.isNotEmpty() && invalidXmlCount == 0) {
                logs.add("[OK] Basic XML syntax check passed (${xmlFiles.size} files)")
            }

            warnings.add("On-device Gradle/AAPT2/D8 compilation is unavailable without a local JDK + Android SDK host toolchain.")
            val status = if (errors.isEmpty()) "VALIDATED (SOURCE READY)" else "VALIDATION FAILED"

            val record = BuildRecordEntity(
                id = "bld_${UUID.randomUUID().toString().take(8)}",
                projectName = projectName,
                buildType = "VALIDATE",
                status = status,
                outputPath = wsDir.absolutePath,
                outputSizeBytes = files.sumOf { it.length() },
                sha256 = "",
                logs = (logs + warnings.map { "[WARN] $it" } + errors.map { "[ERR] $it" }).joinToString("\n")
            )
            buildRecordDao.insert(record)

            BuildActionResult(
                success = errors.isEmpty(),
                status = status,
                outputPath = wsDir.absolutePath,
                sizeBytes = record.outputSizeBytes,
                sha256 = "",
                logs = logs,
                warnings = warnings,
                errors = errors
            )
        }

    suspend fun packageAndExportWorkspaceZip(workspaceId: String, projectName: String): BuildActionResult =
        withContext(Dispatchers.IO) {
            val logs = mutableListOf<String>()
            val warnings = mutableListOf<String>()
            val errors = mutableListOf<String>()

            val safeName = projectName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "workspace" }
            val exportName = "${safeName}_modified_${System.currentTimeMillis()}.zip"
            val wsDir = modificationEngine.getWorkspaceDir(workspaceId)
            val files = modificationEngine.listWorkspaceFiles(workspaceId)

            if (files.isEmpty()) {
                errors.add("Workspace has no files to package.")
                return@withContext BuildActionResult(false, "EMPTY", "", 0L, "", logs, warnings, errors)
            }

            val tempZip = File(context.cacheDir, exportName)
            runCatching {
                ZipOutputStream(FileOutputStream(tempZip)).use { zos ->
                    files.forEach { file ->
                        val entryName = file.relativeTo(wsDir).path.replace('\\', '/')
                        zos.putNextEntry(ZipEntry(entryName))
                        file.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                        logs.add("[PACK] $entryName (${file.length()} B)")
                    }
                }
            }.onFailure {
                errors.add("ZIP packaging failed: ${it.localizedMessage}")
                return@withContext BuildActionResult(false, "FAILED", "", 0L, "", logs, warnings, errors)
            }

            val sha256 = HashUtils.sha256(tempZip)
            val savedPath = saveToDownloads(tempZip, exportName, "application/zip")
            warnings.add("Exported as verified source/project ZIP (not a compiled executable APK).")

            val record = BuildRecordEntity(
                id = "bld_${UUID.randomUUID().toString().take(8)}",
                projectName = projectName,
                buildType = "EXPORT_ZIP",
                status = "EXPORTED_ZIP",
                outputPath = savedPath,
                outputSizeBytes = tempZip.length(),
                sha256 = sha256,
                logs = (logs + warnings.map { "[WARN] $it" }).joinToString("\n")
            )
            buildRecordDao.insert(record)

            BuildActionResult(
                success = true,
                status = "EXPORTED_ZIP",
                outputPath = savedPath,
                sizeBytes = tempZip.length(),
                sha256 = sha256,
                logs = logs,
                warnings = warnings,
                errors = errors
            )
        }

    suspend fun exportExistingApkToDownloads(apkFile: File, displayName: String): BuildActionResult =
        withContext(Dispatchers.IO) {
            if (!apkFile.exists() || !apkFile.canRead()) {
                return@withContext BuildActionResult(
                    false, "UNREADABLE", "", 0L, "", emptyList(), emptyList(),
                    listOf("Source APK is missing or restricted by Android Sandbox.")
                )
            }
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val fileName = if (safeName.endsWith(".apk", true)) safeName else "$safeName.apk"
            val sha256 = HashUtils.sha256(apkFile)
            val savedPath = saveToDownloads(apkFile, fileName, "application/vnd.android.package-archive")
            val logs = listOf(
                "[OK] Verified readable APK: ${apkFile.name}",
                "[OK] Size: ${HashUtils.formatFileSize(apkFile.length())}",
                "[OK] SHA-256: $sha256",
                "[EXPORT] Saved to $savedPath"
            )
            buildRecordDao.insert(
                BuildRecordEntity(
                    id = "bld_${UUID.randomUUID().toString().take(8)}",
                    projectName = displayName,
                    buildType = "EXPORT_APK",
                    status = "EXPORTED_APK",
                    outputPath = savedPath,
                    outputSizeBytes = apkFile.length(),
                    sha256 = sha256,
                    logs = logs.joinToString("\n")
                )
            )
            BuildActionResult(true, "EXPORTED_APK", savedPath, apkFile.length(), sha256, logs, emptyList(), emptyList())
        }

    suspend fun exportReportTextFile(reportName: String, reportBody: String): String =
        withContext(Dispatchers.IO) {
            val safeName = reportName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "report" }
            val fileName = "${safeName}_${System.currentTimeMillis()}.txt"
            val tempFile = File(context.cacheDir, fileName)
            tempFile.writeText(reportBody, Charsets.UTF_8)
            saveToDownloads(tempFile, fileName, "text/plain")
        }

    private fun saveToDownloads(source: File, fileName: String, mimeType: String): String {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ApkAgentPro")
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        source.inputStream().use { input -> input.copyTo(out) }
                    }
                    "Downloads/ApkAgentPro/$fileName"
                } else {
                    copyToAppExternalDownloads(source, fileName)
                }
            } else {
                copyToAppExternalDownloads(source, fileName)
            }
        }.getOrElse {
            copyToAppExternalDownloads(source, fileName)
        }
    }

    private fun copyToAppExternalDownloads(source: File, fileName: String): String {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val out = File(dir, fileName)
        source.copyTo(out, overwrite = true)
        return out.absolutePath
    }
}
