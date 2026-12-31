package com.example.engine

import android.content.Context
import android.os.Build
import com.example.core.HashUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class ToolActionResult(
    val toolId: String,
    val success: Boolean,
    val newStatus: ToolInstallStatus,
    val actualSha256: String? = null,
    val localPath: String? = null,
    val message: String
)

/**
 * Manages the full open-source tool lifecycle inside APK Agent Pro's private filesDir:
 * DISCOVERED -> DOWNLOADED -> VERIFIED (SHA-256 + License) -> COMPATIBLE -> INTEGRATED -> TESTED -> ENABLED.
 * Downloaded artifacts are NEVER marked INSTALLED or ENABLED until SHA-256, license, and self-test pass.
 */
class ToolRepositoryManager(private val context: Context) {

    private val toolsRoot: File
        get() = File(context.filesDir, "tool_artifacts").apply { mkdirs() }

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val approvedLicenses = setOf("Apache-2.0", "MIT", "BSD-3-Clause", "BSD-2-Clause")
    private val maxDownloadBytes = 80L * 1024L * 1024L

    private fun artifactFileFor(toolId: String, fileName: String): File {
        val safeDir = File(toolsRoot, toolId.replace(Regex("[^a-zA-Z0-9._-]"), "_")).apply { mkdirs() }
        return File(safeDir, fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
    }

    /**
     * Step 1: Real HTTPS download from an approved official source URL.
     * Moves state only to DOWNLOADED (never INSTALLED/ENABLED yet!).
     */
    suspend fun downloadToolArtifact(
        toolId: String,
        downloadUrl: String,
        fileName: String,
        license: String
    ): ToolActionResult = withContext(Dispatchers.IO) {
        if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext ToolActionResult(toolId, false, ToolInstallStatus.BLOCKED, message = "Only HTTPS URLs from official sources are allowed.")
        }
        if (license !in approvedLicenses) {
            return@withContext ToolActionResult(toolId, false, ToolInstallStatus.BLOCKED, message = "License '$license' is not on the approved open-source allowlist.")
        }
        val target = artifactFileFor(toolId, fileName)
        runCatching {
            val req = Request.Builder().url(downloadUrl).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext ToolActionResult(toolId, false, ToolInstallStatus.FAILED, message = "HTTP ${resp.code}: ${resp.message}")
                }
                val body = resp.body ?: return@withContext ToolActionResult(toolId, false, ToolInstallStatus.FAILED, message = "Empty response body.")
                val contentLength = body.contentLength()
                if (contentLength > maxDownloadBytes) {
                    return@withContext ToolActionResult(toolId, false, ToolInstallStatus.BLOCKED, message = "Artifact exceeds ${maxDownloadBytes / (1024 * 1024)} MB safety limit.")
                }
                var total = 0L
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > maxDownloadBytes) {
                                target.delete()
                                return@withContext ToolActionResult(toolId, false, ToolInstallStatus.BLOCKED, message = "Download aborted: exceeded size limit.")
                            }
                            output.write(buf, 0, n)
                        }
                    }
                }
            }
            val sha = HashUtils.sha256(target)
            ToolActionResult(
                toolId = toolId,
                success = true,
                newStatus = ToolInstallStatus.DOWNLOADED,
                actualSha256 = sha,
                localPath = target.absolutePath,
                message = "Downloaded ${target.length()} B. Status=DOWNLOADED (NOT installed until SHA-256 & integration pass)."
            )
        }.getOrElse {
            runCatching { if (target.exists()) target.delete() }
            ToolActionResult(toolId, false, ToolInstallStatus.FAILED, message = "Download error: ${it.localizedMessage}")
        }
    }

    /**
     * Step 2: Verifies SHA-256 checksum, license, and device SDK compatibility.
     */
    fun verifyDownloadedArtifact(
        toolId: String,
        localFile: File,
        expectedSha256: String,
        license: String,
        minSdk: Int
    ): ToolActionResult {
        if (!localFile.exists() || !localFile.canRead()) {
            return ToolActionResult(toolId, false, ToolInstallStatus.FAILED, message = "Artifact file missing.")
        }
        if (license !in approvedLicenses) {
            return ToolActionResult(toolId, false, ToolInstallStatus.BLOCKED, message = "Rejected license: $license")
        }
        if (Build.VERSION.SDK_INT < minSdk) {
            return ToolActionResult(toolId, false, ToolInstallStatus.BLOCKED, message = "Incompatible SDK: requires API $minSdk+, device is API ${Build.VERSION.SDK_INT}.")
        }
        val actual = HashUtils.sha256(localFile)
        if (expectedSha256.isBlank() || expectedSha256.equals("UNAVAILABLE", true)) {
            return ToolActionResult(
                toolId, false, ToolInstallStatus.DOWNLOADED, actual, localFile.absolutePath,
                "SHA-256 reference missing; cannot promote beyond DOWNLOADED."
            )
        }
        return if (actual.equals(expectedSha256, ignoreCase = true)) {
            ToolActionResult(
                toolId, true, ToolInstallStatus.VERIFIED, actual, localFile.absolutePath,
                "SHA-256 verified, license approved ($license), SDK compatible."
            )
        } else {
            runCatching { localFile.delete() }
            ToolActionResult(
                toolId, false, ToolInstallStatus.FAILED, actual, null,
                "SHA-256 MISMATCH! Expected ${expectedSha256.take(16)}…, got ${actual.take(16)}…. Artifact quarantined/deleted."
            )
        }
    }

    /**
     * Step 3: Real runtime self-test for integrated engines before reporting ENABLED.
     */
    fun runIntegrationSelfTest(toolId: String): ToolActionResult {
        return when (toolId) {
            "resource_doctor" -> {
                val fixture = ByteArray(12).also {
                    it[0] = ResourceTableInspector.RES_TABLE_TYPE.toByte()
                    it[2] = 12
                    it[4] = 12
                }
                val result = ResourceTableInspector().inspect(fixture)
                val ok = result.valid && result.declaredPackageCount == 0L
                ToolActionResult(toolId, ok, if (ok) ToolInstallStatus.ENABLED else ToolInstallStatus.FAILED,
                    message = if (ok) "Resource Doctor parser loaded; root table and package-count validation passed. Detailed decoder tests run in CI." else "Resource Doctor parser self-test failed: ${result.errors.joinToString()}.")
            }
            "apksig" -> {
                val ok = ApkSigningEngine.isApksigAvailable()
                ToolActionResult(toolId, ok, if (ok) ToolInstallStatus.ENABLED else ToolInstallStatus.BLOCKED,
                    message = if (ok) "apksig classes loaded & ready (v1/v2/v3)." else "apksig unavailable.")
            }
            "smali_dexlib2", "smali_baksmali", "smali_assembler", "smali_util" -> {
                val ok = DexSmaliEngine.isAvailable()
                ToolActionResult(toolId, ok, if (ok) ToolInstallStatus.ENABLED else ToolInstallStatus.BLOCKED,
                    message = if (ok) "Google Smali/Baksmali/Dexlib2 3.0.9 classes verified." else "Smali runtime missing.")
            }
            "aapt2", "d8", "zipalign" -> {
                val ok = ApkSigningEngine.hasHostTool(toolId)
                ToolActionResult(toolId, ok, if (ok) ToolInstallStatus.HOST_ONLY else ToolInstallStatus.NOT_AVAILABLE,
                    message = if (ok) "Host SDK tool executable found (host worker only)." else "Not available on this device/runtime.")
            }
            "bundletool" -> {
                val f = EngineRegistry.findCachedBundletool()
                ToolActionResult(toolId, f != null, if (f != null) ToolInstallStatus.DOWNLOADED else ToolInstallStatus.DISCOVERED,
                    actualSha256 = f?.let { HashUtils.sha256(it) },
                    localPath = f?.absolutePath,
                    message = if (f != null) "Cached on host Gradle repo (NOT bundled in phone APK)." else "Not cached.")
            }
            else -> {
                ToolActionResult(toolId, false, ToolInstallStatus.NOT_AVAILABLE,
                    message = "No self-test registered or external requirement missing for '$toolId'.")
            }
        }
    }

    fun listDownloadedArtifacts(): List<File> {
        return toolsRoot.walkTopDown().filter { it.isFile }.toList()
    }

    fun uninstallToolArtifacts(toolId: String): Boolean {
        val safeDir = File(toolsRoot, toolId.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
        return if (safeDir.exists()) safeDir.deleteRecursively() else false
    }
}
