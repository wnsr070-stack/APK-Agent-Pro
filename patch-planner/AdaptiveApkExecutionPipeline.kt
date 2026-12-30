package com.example.engine

import com.example.data.local.PatchEntity
import java.io.File
import java.security.MessageDigest

data class AdaptiveExecutionCapabilities(
    val smaliAvailable: Boolean,
    val signingAvailable: Boolean,
    val resourceCompilerAvailable: Boolean,
    val resourceDecoderAvailable: Boolean,
    val d8Available: Boolean,
    val zipalignAvailable: Boolean
) {
    fun summary(): String = "Smali=$smaliAvailable | apksig=$signingAvailable | AAPT2=$resourceCompilerAvailable | resourceDecoder=$resourceDecoderAvailable | D8=$d8Available | zipalign=$zipalignAvailable"
}

data class AdaptiveExecutionResult(
    val success: Boolean,
    val stage: String,
    val message: String,
    val outputPath: String? = null,
    val sha256: String? = null,
    val backupId: String? = null
)

/**
 * One execution boundary for the four APK modification stages:
 * exact text patch -> DEX/Smali assembly -> resource/DEX entry validation ->
 * archive repack, signing and cryptographic verification.
 *
 * Transformations are supplied by the planner/editor or compiler; this class
 * never fabricates bytecode/resource edits and never reports a ZIP as an APK.
 */
class AdaptiveApkExecutionPipeline(
    private val modificationEngine: ModificationEngine
) {
    suspend fun applyTextPatch(
        workspaceId: String,
        patch: PatchEntity,
        patchEngine: PatchEngine,
        strategyPlan: PatchStrategyPlan
    ): AdaptiveExecutionResult {
        if (!strategyPlan.compatible || strategyPlan.strategy != PatchStrategy.EXACT_TEXT) {
            return AdaptiveExecutionResult(false, "TEXT_PATCH", strategyPlan.reason)
        }
        val validation = patchEngine.validatePatch(workspaceId, patch, strategyPlan)
        if (!validation.compatible || validation.targetSha256.isNullOrBlank()) {
            return AdaptiveExecutionResult(false, "TEXT_PATCH", validation.message)
        }
        val applied = patchEngine.applyPatch(workspaceId, patch, strategyPlan)
        return AdaptiveExecutionResult(
            success = applied.success,
            stage = "TEXT_PATCH",
            message = applied.message,
            sha256 = applied.afterSha256,
            backupId = applied.backupId
        )
    }

    fun assembleSmali(
        workspaceDir: File,
        outputDex: File,
        apiLevel: Int = 26
    ): SmaliRebuildDexResult = PatchLabEngine.assembleWorkspaceSmali(workspaceDir, outputDex, apiLevel)

    fun validateDexReplacement(entryPath: String, bytes: ByteArray): String? {
        if (!isSafeArchiveEntryPath(entryPath)) return "Unsafe APK entry path."
        if (!Regex("classes(\\d*)\\.dex").matches(entryPath.substringAfterLast('/'))) {
            return "DEX output must target classes.dex or a multidex classesN.dex entry."
        }
        if (bytes.size < 8 || bytes[0] != 0x64.toByte() || bytes[1] != 0x65.toByte() ||
            bytes[2] != 0x78.toByte() || bytes[3] != 0x0a.toByte()) {
            return "Compiled DEX output has an invalid dex\\n header."
        }
        return null
    }

    fun validateResourceReplacement(entryPath: String, bytes: ByteArray): String? {
        if (!isSafeArchiveEntryPath(entryPath)) return "Unsafe APK entry path."
        if (entryPath.endsWith(".dex", ignoreCase = true)) return "Resource replacement cannot target DEX entries."
        if (!(entryPath.startsWith("res/") || entryPath.startsWith("assets/"))) {
            return "Binary resource output must target res/ or assets/."
        }
        if (bytes.isEmpty()) return "Resource compiler output is empty."
        return null
    }

    fun rebuildAndSign(
        sourceApk: File,
        outputApk: File,
        replacements: Map<String, ByteArray>,
        keystoreFile: File?,
        storePassword: CharArray?,
        keyAlias: String?,
        keyPassword: CharArray?
    ): AdaptiveExecutionResult {
        if (!sourceApk.isFile || !sourceApk.canRead()) {
            return AdaptiveExecutionResult(false, "REBUILD", "Source APK is missing or unreadable.")
        }
        if (sourceApk.canonicalFile == outputApk.canonicalFile) {
            return AdaptiveExecutionResult(false, "REBUILD", "Output must be a separate APK; the source is never overwritten.")
        }
        if (replacements.isEmpty()) {
            return AdaptiveExecutionResult(false, "REBUILD", "No transformed DEX/resource/text entries were supplied.")
        }
        val invalid = replacements.keys.firstOrNull { !isSafeArchiveEntryPath(it) }
        if (invalid != null) return AdaptiveExecutionResult(false, "REBUILD", "Unsafe replacement path: $invalid")
        val result = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outputApk,
            entryReplacements = replacements,
            keystoreFile = keystoreFile,
            storePassword = storePassword,
            keyAlias = keyAlias,
            keyPassword = keyPassword
        )
        if (!result.success || result.verification?.isVerified != true) {
            return AdaptiveExecutionResult(false, "SIGN_VERIFY", result.message, result.outputApkPath, result.outputApkSha256)
        }
        return AdaptiveExecutionResult(
            true, "SIGN_VERIFY", result.message,
            result.outputApkPath, result.outputApkSha256
        )
    }

    fun verifyApk(apk: File): ApkVerificationResult = ApkSigningEngine.verifyApkSignature(apk)

    fun capabilities(): AdaptiveExecutionCapabilities = detectCapabilities()

    companion object {
        fun detectCapabilities(): AdaptiveExecutionCapabilities = AdaptiveExecutionCapabilities(
            smaliAvailable = DexSmaliEngine.isAvailable(),
            signingAvailable = ApkSigningEngine.isApksigAvailable(),
            resourceCompilerAvailable = ApkSigningEngine.hasHostTool("aapt2"),
            resourceDecoderAvailable = false,
            d8Available = ApkSigningEngine.hasHostTool("d8"),
            zipalignAvailable = ApkSigningEngine.hasHostTool("zipalign")
        )

        fun isSafeArchiveEntryPath(path: String): Boolean {
            if (path.isBlank() || path.startsWith("/") || path.contains('\\') || path.contains(':') ||
                path.indexOf(0.toChar()) >= 0) return false
            val parts = path.split('/')
            return parts.none { it.isBlank() || it == "." || it == ".." }
        }

        fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
