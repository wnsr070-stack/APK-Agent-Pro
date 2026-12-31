package com.example.engine

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.HashUtils
import java.io.File

data class SplitApkMember(
    val fileName: String, val sizeBytes: Long, val sha256: String,
    val packageName: String, val versionCode: Long, val splitName: String?,
    val signerSha256: Set<String>, val minSdk: Int, val targetSdk: Int
)
data class SplitApkSetInspection(
    val packageName: String?, val versionCode: Long?, val baseApkFileName: String?,
    val members: List<SplitApkMember>, val errors: List<String>, val warnings: List<String>,
    val structurallyValid: Boolean, val completeness: String
)
fun interface SplitApkMetadataReader { fun read(file: File): SplitApkMember? }

/**
 * Validates a selected APK set without installing or modifying it.
 * Structural consistency never proves that every device-specific split is present.
 */
class SplitApkSetInspector(private val reader: SplitApkMetadataReader) {
    fun inspect(files: List<File>): SplitApkSetInspection {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (files.isEmpty()) return SplitApkSetInspection(
            null, null, null, emptyList(), listOf("No APK files were selected."),
            emptyList(), false, "INVALID"
        )
        val members = mutableListOf<SplitApkMember>()
        files.forEach { file ->
            if (!file.isFile || !file.canRead() || !file.name.endsWith(".apk", true)) {
                errors += "Unreadable or non-APK input: " + file.name
            } else {
                val parsed = runCatching { reader.read(file) }.getOrNull()
                if (parsed == null) errors += "APK metadata could not be parsed: " + file.name
                else members += parsed
            }
        }
        val bases = members.filter { it.splitName.isNullOrBlank() }
        if (bases.size != 1) errors += "Expected exactly one base APK; found " + bases.size + "."
        val splitNames = members.mapNotNull { it.splitName?.takeIf(String::isNotBlank) }
        splitNames.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach {
            errors += "Duplicate split name: " + it
        }
        val packages = members.map { it.packageName }.filter(String::isNotBlank).toSet()
        if (packages.size > 1) errors += "Selected APKs belong to different package names."
        val versions = members.map { it.versionCode }.toSet()
        if (versions.size > 1) errors += "Selected APKs have different version codes."
        val signerSets = members.map { it.signerSha256 }.filter { it.isNotEmpty() }.toSet()
        if (signerSets.size > 1) errors += "Selected APKs have different signing certificates."
        if (members.any { it.signerSha256.isEmpty() }) {
            warnings += "Signing certificate metadata is unavailable for one or more members."
        }
        if (members.isNotEmpty() && bases.size == 1 && errors.isEmpty()) {
            warnings += "Device-specific split completeness is not provable from selected archive metadata; installation compatibility remains unverified."
        }
        val valid = errors.isEmpty() && members.size == files.size && bases.size == 1
        return SplitApkSetInspection(
            packages.singleOrNull(), versions.singleOrNull(), bases.singleOrNull()?.fileName,
            members.sortedWith(compareBy<SplitApkMember> { it.splitName != null }
                .thenBy { it.splitName ?: "" }.thenBy { it.fileName }),
            errors.distinct(), warnings.distinct(), valid,
            if (valid) "STRUCTURALLY_VALID_COMPLETENESS_UNVERIFIED" else "INVALID"
        )
    }
}

/** Reads package/version/split/signing metadata from each APK via PackageManager. */
class AndroidSplitApkMetadataReader(private val context: Context) : SplitApkMetadataReader {
    @Suppress("DEPRECATION")
    override fun read(file: File): SplitApkMember? {
        if (!file.isFile || !file.canRead()) return null
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong())
            )
        } else context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        val parsed = info ?: return null
        val app = parsed.applicationInfo ?: return null
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            parsed.signingInfo?.apkContentsSigners else parsed.signatures
        val digests = signatures.orEmpty().map {
            java.security.MessageDigest.getInstance("SHA-256").digest(it.toByteArray())
                .joinToString("") { b -> "%02x".format(b) }
        }.toSet()
        val version = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            parsed.longVersionCode else parsed.versionCode.toLong()
        return SplitApkMember(
            file.name, file.length(), HashUtils.sha256(file), parsed.packageName.orEmpty(),
            version, parsed.splitNames?.singleOrNull()?.takeIf { it.isNotBlank() }, digests,
            app.minSdkVersion, app.targetSdkVersion
        )
    }
}
