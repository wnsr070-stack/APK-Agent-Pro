package com.example.engine

import com.example.core.DiffEngine
import com.example.core.HashUtils
import com.example.data.local.PatchEntity
import com.example.domain.model.DiffLine
import java.io.File
import java.util.zip.ZipFile

data class PatchComparisonResult(
    val leftTitle: String,
    val rightTitle: String,
    val sameTargetFile: Boolean,
    val sameChecksum: Boolean,
    val findDiff: List<DiffLine>,
    val replaceDiff: List<DiffLine>,
    val summary: String
)

data class DisassembleAndSaveResult(
    val success: Boolean,
    val classDescriptor: String,
    val workspaceRelativePath: String?,
    val smaliPreview: String,
    val error: String? = null
)

data class SmaliRebuildDexResult(
    val success: Boolean,
    val smaliFileCount: Int,
    val outputDexPath: String?,
    val outputSizeBytes: Long,
    val outputSha256: String?,
    val verifiedClasses: Int,
    val verifiedMethods: Int,
    val error: String? = null
)

/**
 * Patch Lab Engine: bridges real Baksmali disassembly, Smali assembly,
 * dexlib2 validation, patch comparison, and safe APK repack + apksig signing.
 * Original APKs are never overwritten.
 */
object PatchLabEngine {

    /**
     * Disassembles a single real class from an APK's DEX entry using Google baksmali 3.0.9
     * and writes it safely into the user's scoped workspace directory.
     */
    fun disassembleApkClassToWorkspace(
        apkFile: File,
        dexEntryName: String = "classes.dex",
        classDescriptor: String,
        workspaceDir: File,
        apiLevel: Int = 34
    ): DisassembleAndSaveResult {
        if (!apkFile.exists() || !apkFile.canRead()) {
            return DisassembleAndSaveResult(false, classDescriptor, null, "", "APK file missing or unreadable.")
        }
        val tempDex = File.createTempFile("patchlab_dex_", ".dex")
        return try {
            val found = ZipFile(apkFile).use { zip ->
                val entry = zip.getEntry(dexEntryName) ?: return DisassembleAndSaveResult(
                    false, classDescriptor, null, "", "Entry '$dexEntryName' not found in ${apkFile.name}."
                )
                zip.getInputStream(entry).use { input ->
                    tempDex.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }
            if (!found) {
                return DisassembleAndSaveResult(false, classDescriptor, null, "", "Failed to read $dexEntryName.")
            }
            val disasm = DexSmaliEngine.disassembleClassToSmali(tempDex, classDescriptor, apiLevel)
            if (!disasm.success) {
                return DisassembleAndSaveResult(false, classDescriptor, null, "", disasm.error)
            }
            val relPath = "smali/" + classDescriptor
                .removePrefix("L")
                .removeSuffix(";")
                .replace("..", "_")
                .trimStart('/') + ".smali"
            val target = File(workspaceDir.canonicalFile, relPath).canonicalFile
            if (!target.path.startsWith(workspaceDir.canonicalFile.path + File.separator)) {
                return DisassembleAndSaveResult(false, classDescriptor, null, "", "Unsafe target path rejected.")
            }
            target.parentFile?.mkdirs()
            target.writeText(disasm.smaliCode, Charsets.UTF_8)
            DisassembleAndSaveResult(
                success = true,
                classDescriptor = classDescriptor,
                workspaceRelativePath = relPath,
                smaliPreview = disasm.smaliCode.take(4000)
            )
        } catch (t: Throwable) {
            DisassembleAndSaveResult(false, classDescriptor, null, "", t.localizedMessage ?: t.javaClass.simpleName)
        } finally {
            runCatching { if (tempDex.exists()) tempDex.delete() }
        }
    }

    /**
     * Collects all `.smali` files in a workspace and assembles them via Google Smali 3.0.9,
     * then immediately re-parses the resulting DEX via dexlib2 to guarantee structural validity.
     */
    fun assembleWorkspaceSmali(
        workspaceDir: File,
        outputDexFile: File,
        apiLevel: Int = 26
    ): SmaliRebuildDexResult {
        val smaliFiles = workspaceDir.walkTopDown()
            .filter { it.isFile && it.extension.equals("smali", ignoreCase = true) }
            .sortedBy { it.path }
            .toList()
        if (smaliFiles.isEmpty()) {
            return SmaliRebuildDexResult(false, 0, null, 0L, null, 0, 0, "No .smali files found in workspace.")
        }
        val asm = DexSmaliEngine.assembleSmaliToDex(smaliFiles, outputDexFile, apiLevel)
        return SmaliRebuildDexResult(
            success = asm.success,
            smaliFileCount = smaliFiles.size,
            outputDexPath = asm.outputDexPath,
            outputSizeBytes = asm.outputSizeBytes,
            outputSha256 = asm.outputSha256,
            verifiedClasses = asm.verifiedClassCount,
            verifiedMethods = asm.verifiedMethodCount,
            error = asm.error
        )
    }

    /**
     * Compares two PatchEntity definitions side-by-side (target, checksum, find/replace diff).
     */
    fun comparePatches(left: PatchEntity, right: PatchEntity): PatchComparisonResult {
        val leftSha = left.expectedSha256.ifBlank {
            HashUtils.sha256("${left.targetFilePath}\n${left.findText}\n${left.replaceText}")
        }
        val rightSha = right.expectedSha256.ifBlank {
            HashUtils.sha256("${right.targetFilePath}\n${right.findText}\n${right.replaceText}")
        }
        val sameTarget = left.targetFilePath == right.targetFilePath
        val sameChecksum = leftSha.equals(rightSha, ignoreCase = true)
        val findDiff = DiffEngine.computeDiff(left.findText, right.findText)
        val replaceDiff = DiffEngine.computeDiff(left.replaceText, right.replaceText)
        val summary = buildString {
            appendLine("Left: ${left.title} (applied=${left.isApplied}, trusted=${left.isTrusted})")
            appendLine("Right: ${right.title} (applied=${right.isApplied}, trusted=${right.isTrusted})")
            appendLine("Target file match: $sameTarget | Checksum match: $sameChecksum")
            appendLine("Left SHA-256: ${leftSha.take(20)}…")
            appendLine("Right SHA-256: ${rightSha.take(20)}…")
        }
        return PatchComparisonResult(
            leftTitle = left.title,
            rightTitle = right.title,
            sameTargetFile = sameTarget,
            sameChecksum = sameChecksum,
            findDiff = findDiff,
            replaceDiff = replaceDiff,
            summary = summary
        )
    }

    /**
     * Real repack + align + strip old signatures + apksig sign + verify on a copy of [sourceApk].
     * Replaces/adds authorized workspace entries (e.g., rebuilt DEX or asset/config files).
     * Never overwrites [sourceApk].
     */
    fun rebuildAndSignApkCopy(
        sourceApk: File,
        outputApk: File,
        replacements: Map<String, ByteArray>,
        keystoreFile: File?,
        storePassword: CharArray?,
        keyAlias: String?,
        keyPassword: CharArray?
    ): ApkRepackSignResult {
        if (!sourceApk.exists() || !sourceApk.canRead()) {
            return ApkSigningEngine.repackAndSignApk(
                sourceApk, outputApk, emptyMap(), null, null, null, null
            )
        }
        if (sourceApk.canonicalPath == outputApk.canonicalPath) {
            throw IllegalArgumentException("Refusing to overwrite source APK directly; output must be a separate copy.")
        }
        val dexReplacements = replacements.filterKeys { it.matches(Regex("classes(\\d*)\\.dex")) }
        val mergedDexEntries = if (dexReplacements.isEmpty()) emptyMap() else
            DexMergeEngine.mergeDexEntries(sourceApk, dexReplacements)
        val safeReplacements = replacements.filterKeys { !it.matches(Regex("classes(\\d*)\\.dex")) } + mergedDexEntries
        return ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outputApk,
            entryReplacements = safeReplacements,
            keystoreFile = keystoreFile,
            storePassword = storePassword,
            keyAlias = keyAlias,
            keyPassword = keyPassword,
            enableV1 = true,
            enableV2 = true,
            enableV3 = true
        )
    }
}
