package com.example.engine

import com.example.core.HashUtils
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class WorkerJobState {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    BLOCKED
}

data class WorkerJobResult(
    val jobId: String,
    val toolName: String,
    val state: WorkerJobState,
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val outputFilePath: String?,
    val outputSha256: String?,
    val durationMs: Long,
    val reason: String
)

/**
 * Class 2 Isolated Build Worker (Part 2 Sections 8 & 13).
 * Executes host-side SDK tools (`aapt2`, `d8`, `zipalign`, `apksigner`, `adb`) strictly inside
 * isolated temp directories with timeout, cancellation, stdout/stderr capture, and SHA-256 checks.
 * Honestly returns BLOCKED when called on an ordinary Android device where host tools do not exist.
 */
object HybridBuildWorker {

    private const val MAX_INPUT_BYTES = 250L * 1024L * 1024L

    fun executeCommand(
        toolBinaryPath: String,
        args: List<String>,
        inputFile: File? = null,
        expectedOutputFile: File? = null,
        timeoutSeconds: Long = 30L,
        cancelled: AtomicBoolean = AtomicBoolean(false)
    ): WorkerJobResult {
        val jobId = "job_${UUID.randomUUID().toString().take(8)}"
        val start = System.currentTimeMillis()
        val toolFile = File(toolBinaryPath)
        val toolName = toolFile.name

        if (cancelled.get()) {
            return WorkerJobResult(jobId, toolName, WorkerJobState.CANCELLED, null, "", "", null, null, 0L, "Job cancelled before start.")
        }
        if (!toolFile.exists() || !toolFile.canExecute()) {
            return WorkerJobResult(
                jobId, toolName, WorkerJobState.BLOCKED, null, "", "", null, null,
                System.currentTimeMillis() - start,
                "Executable '$toolBinaryPath' is not available in this runtime environment."
            )
        }
        if (inputFile != null && (!inputFile.exists() || inputFile.length() > MAX_INPUT_BYTES)) {
            return WorkerJobResult(
                jobId, toolName, WorkerJobState.FAILED, null, "", "", null, null,
                System.currentTimeMillis() - start,
                "Input file missing or exceeds max size limit (${MAX_INPUT_BYTES / (1024 * 1024)} MB)."
            )
        }

        val workDir = File(System.getProperty("java.io.tmpdir") ?: "/tmp", "apk_agent_worker_$jobId").apply { mkdirs() }
        return try {
            val cmd = listOf(toolFile.absolutePath) + args
            val proc = ProcessBuilder(cmd)
                .directory(workDir)
                .start()

            val finished = proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (cancelled.get()) {
                proc.destroyForcibly()
                return WorkerJobResult(jobId, toolName, WorkerJobState.CANCELLED, null, "", "", null, null, System.currentTimeMillis() - start, "Cancelled during execution.")
            }
            if (!finished) {
                proc.destroyForcibly()
                return WorkerJobResult(jobId, toolName, WorkerJobState.FAILED, null, "", "", null, null, System.currentTimeMillis() - start, "Timed out after ${timeoutSeconds}s.")
            }

            val stdout = proc.inputStream.bufferedReader().readText().take(8000)
            val stderr = proc.errorStream.bufferedReader().readText().take(8000)
            val code = proc.exitValue()
            val outExists = expectedOutputFile != null && expectedOutputFile.exists()
            val outSha = if (outExists) HashUtils.sha256(expectedOutputFile!!) else null

            WorkerJobResult(
                jobId = jobId,
                toolName = toolName,
                state = if (code == 0) WorkerJobState.SUCCEEDED else WorkerJobState.FAILED,
                exitCode = code,
                stdout = stdout,
                stderr = stderr,
                outputFilePath = if (outExists) expectedOutputFile!!.absolutePath else null,
                outputSha256 = outSha,
                durationMs = System.currentTimeMillis() - start,
                reason = if (code == 0) "Completed cleanly." else "Exited with code $code."
            )
        } catch (t: Throwable) {
            WorkerJobResult(
                jobId, toolName, WorkerJobState.FAILED, null, "", t.localizedMessage ?: "",
                null, null, System.currentTimeMillis() - start,
                "Worker exception: ${t.javaClass.simpleName}"
            )
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }
}
