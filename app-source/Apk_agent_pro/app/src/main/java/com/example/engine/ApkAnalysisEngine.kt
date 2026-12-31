package com.example.engine

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.HashUtils
import com.example.domain.model.ApkAnalysisReport
import com.example.domain.model.DexInfo
import com.example.domain.model.ElfInfo
import com.example.domain.model.FileCategory
import com.example.domain.model.PermissionAnalysis
import com.example.domain.model.WorkspaceFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Real static APK & Project ZIP analyzer.
 * Parses ZIP structure, DEX headers, ELF headers, PackageManager archive metadata,
 * permissions, framework fingerprints, and SHA-256 checksums without modifying targets.
 */
class ApkAnalysisEngine(private val context: Context) {

    fun categorizeFile(path: String, isDir: Boolean): FileCategory {
        if (isDir) return FileCategory.DIRECTORY
        val lower = path.lowercase()
        return when {
            lower == "androidmanifest.xml" || lower.endsWith("/androidmanifest.xml") -> FileCategory.MANIFEST
            lower.endsWith(".dex") -> FileCategory.DEX
            lower.endsWith(".smali") -> FileCategory.SMALI
            lower.endsWith(".kt") || lower.endsWith(".kts") -> FileCategory.KOTLIN
            lower.endsWith(".java") -> FileCategory.JAVA
            lower.endsWith(".xml") -> FileCategory.XML
            lower.endsWith(".json") -> FileCategory.JSON
            lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".pro") ||
                lower.endsWith(".properties") || lower.endsWith(".gradle") -> FileCategory.TEXT
            lower.endsWith(".so") -> FileCategory.NATIVE_LIB
            lower.endsWith(".elf") -> FileCategory.ELF
            lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                lower.endsWith(".webp") || lower.endsWith(".svg") -> FileCategory.IMAGE
            lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".ogg") -> FileCategory.AUDIO
            lower.endsWith(".mp4") || lower.endsWith(".webm") -> FileCategory.VIDEO
            lower.startsWith("assets/") -> FileCategory.ASSET
            lower.startsWith("res/") || lower == "resources.arsc" -> FileCategory.RESOURCE
            lower.endsWith(".bin") || lower.endsWith(".arsc") || lower.endsWith(".prof") -> FileCategory.BINARY
            else -> FileCategory.OTHER
        }
    }

    fun isEditableCategory(cat: FileCategory): Boolean {
        return cat in setOf(
            FileCategory.SMALI,
            FileCategory.KOTLIN,
            FileCategory.JAVA,
            FileCategory.XML,
            FileCategory.JSON,
            FileCategory.TEXT,
            FileCategory.MANIFEST
        )
    }

    suspend fun listArchiveEntries(file: File): List<WorkspaceFile> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.canRead()) return@withContext emptyList()
        val entries = mutableListOf<WorkspaceFile>()
        runCatching {
            ZipFile(file).use { zip ->
                val enum = zip.entries()
                while (enum.hasMoreElements()) {
                    val e = enum.nextElement()
                    val cat = categorizeFile(e.name, e.isDirectory)
                    entries.add(
                        WorkspaceFile(
                            path = e.name,
                            name = e.name.trimEnd('/').substringAfterLast('/'),
                            category = cat,
                            sizeBytes = e.size.coerceAtLeast(0L),
                            compressedSizeBytes = e.compressedSize.coerceAtLeast(-1L),
                            isDirectory = e.isDirectory,
                            isEditable = !e.isDirectory && isEditableCategory(cat)
                        )
                    )
                }
            }
        }
        entries.sortedWith(compareBy<WorkspaceFile> { !it.isDirectory }.thenBy { it.path.lowercase() })
    }

    suspend fun readEntryBytes(file: File, entryPath: String, maxBytes: Int = 512 * 1024): ByteArray =
        withContext(Dispatchers.IO) {
            runCatching {
                ZipFile(file).use { zip ->
                    val entry = zip.getEntry(entryPath) ?: return@use ByteArray(0)
                    zip.getInputStream(entry).use { it.readLimited(maxBytes) }
                }
            }.getOrDefault(ByteArray(0))
        }

    suspend fun analyzeArchive(
        file: File,
        displayName: String = file.name,
        sourceKind: String = if (file.name.endsWith(".apk", true)) "APK" else "PROJECT_ZIP",
        installedPackageName: String? = null
    ): ApkAnalysisReport = withContext(Dispatchers.IO) {
        val inspected = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val issues = mutableListOf<String>()
        val frameworks = linkedSetOf<String>()

        val sha256 = if (file.exists() && file.canRead()) {
            inspected.add("SHA-256 Archive Checksum")
            HashUtils.sha256(file)
        } else {
            skipped.add("SHA-256 Checksum (file unreadable)")
            ""
        }

        val dexFiles = mutableListOf<DexInfo>()
        val nativeLibs = mutableListOf<ElfInfo>()
        var entryCount = 0
        var manifestCount = 0
        var resourceCount = 0
        var assetCount = 0
        var smaliCount = 0
        var sourceCodeCount = 0
        var hasGradleBuild = false
        var hasObfuscatedHint = false
        val seenArchiveNames = mutableSetOf<String>()
        val duplicateArchiveNames = linkedSetOf<String>()
        val unsafeArchivePaths = linkedSetOf<String>()
        val oversizedArchiveEntries = linkedSetOf<String>()
        val extremeCompressionEntries = linkedSetOf<String>()
        var totalUncompressedBytes = 0L
        var archiveSafetyEntryCount = 0

        runCatching {
            ZipFile(file).use { zip ->
                val enum = zip.entries()
                while (enum.hasMoreElements()) {
                    val e = enum.nextElement()
                    archiveSafetyEntryCount++
                    val normalizedName = e.name.replace(92.toChar(), '/')
                    if (!seenArchiveNames.add(normalizedName)) duplicateArchiveNames.add(normalizedName)
                    val pathParts = normalizedName.split('/')
                    val hasWindowsDrivePrefix = normalizedName.length >= 2 &&
                        normalizedName[0].isLetter() && normalizedName[1] == ':'
                    if (normalizedName.startsWith("/") || hasWindowsDrivePrefix ||
                        pathParts.any { part -> part == ".." } || normalizedName.indexOf(0.toChar()) >= 0) {
                        unsafeArchivePaths.add(e.name)
                    }
                    val declaredSize = e.size.coerceAtLeast(0L)
                    totalUncompressedBytes = if (Long.MAX_VALUE - totalUncompressedBytes < declaredSize) Long.MAX_VALUE
                        else totalUncompressedBytes + declaredSize
                    if (declaredSize > 256L * 1024L * 1024L) oversizedArchiveEntries.add(e.name)
                    if (declaredSize >= 1024L * 1024L && e.compressedSize > 0L &&
                        declaredSize.toDouble() / e.compressedSize.toDouble() > 200.0) {
                        extremeCompressionEntries.add(e.name)
                    }
                    if (e.isDirectory) continue
                    entryCount++
                    val lower = e.name.lowercase()
                    when {
                        lower == "androidmanifest.xml" || lower.endsWith("/androidmanifest.xml") -> manifestCount++
                        lower.endsWith("build.gradle.kts") || lower.endsWith("build.gradle") -> hasGradleBuild = true
                        lower.endsWith(".dex") -> {
                            val header = zip.getInputStream(e).use { it.readLimited(112) }
                            dexFiles.add(parseDexHeader(e.name, header, e.size))
                        }
                        lower.endsWith(".so") -> {
                            val header = zip.getInputStream(e).use { it.readLimited(64) }
                            nativeLibs.add(parseElfHeader(e.name, e.size.coerceAtLeast(0L), header))
                            if (lower.contains("libflutter.so")) frameworks.add("Flutter")
                            if (lower.contains("libreactnative") || lower.contains("libhermes")) frameworks.add("React Native")
                            if (lower.contains("libunity.so")) frameworks.add("Unity")
                            if (lower.contains("libil2cpp.so")) frameworks.add("Unity IL2CPP")
                            if (lower.contains("libgodot")) frameworks.add("Godot")
                        }
                        lower.startsWith("assets/") -> {
                            assetCount++
                            if (lower.contains("flutter_assets")) frameworks.add("Flutter")
                            if (lower.contains("index.android.bundle")) frameworks.add("React Native")
                            if (lower.contains("www/index.html") || lower.contains("cordova.js")) frameworks.add("Cordova / Capacitor")
                            if (lower.endsWith(".html")) frameworks.add("WebView Assets")
                        }
                        lower.endsWith(".smali") -> smaliCount++
                        lower.endsWith(".kt") || lower.endsWith(".java") -> sourceCodeCount++
                        lower.startsWith("res/") || lower == "resources.arsc" -> resourceCount++
                        lower.contains("proguard") || lower.contains("mapping.txt") -> hasObfuscatedHint = true
                    }
                }
                inspected.add("ZIP Structure ($entryCount files)")
                if (dexFiles.isNotEmpty()) inspected.add("DEX Headers (${dexFiles.size} dex)")
                if (nativeLibs.isNotEmpty()) inspected.add("ELF Native Libraries (${nativeLibs.size} .so)")
                if (resourceCount > 0) inspected.add("Resources ($resourceCount items)")
                if (assetCount > 0) inspected.add("Assets ($assetCount items)")
            }
        }.onFailure {
            issues.add("Archive parsing error: ${it.localizedMessage}")
            skipped.add("ZIP entry scan failed")
        }

        // Extract PackageManager metadata if APK or installed app
        var pkgName = "unknown"
        var verName = "—"
        var verCode = 0L
        var minSdk = 0
        var targetSdk = 0
        var isDebuggable = false
        var sigSha256: String? = null
        val permissions = mutableListOf<PermissionAnalysis>()
        var manifestComponents = emptyList<com.example.domain.model.ManifestComponentAnalysis>()

        val pm = context.packageManager
        val pkgInfo = runCatching {
            val flags = PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    @Suppress("DEPRECATION")
                    PackageManager.GET_SIGNATURES
                }
            if (installedPackageName != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(installedPackageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(installedPackageName, flags)
                }
            } else if (sourceKind == "APK" || file.name.endsWith(".apk", true)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageArchiveInfo(file.absolutePath, flags)
                }
            } else null
        }.getOrNull()

        if (pkgInfo != null) {
            inspected.add("Android Package & Manifest Metadata")
            pkgName = pkgInfo.packageName ?: "unknown"
            verName = pkgInfo.versionName ?: "—"
            verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            pkgInfo.applicationInfo?.let { ai ->
                minSdk = ai.minSdkVersion
                targetSdk = ai.targetSdkVersion
                isDebuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            }
            val requestedPerms = pkgInfo.requestedPermissions ?: emptyArray()
            requestedPerms.forEach { perm ->
                permissions.add(classifyPermission(perm))
            }
            manifestComponents = extractManifestComponents(pkgInfo)
            if (manifestComponents.isNotEmpty()) {
                val counts = manifestComponents.groupingBy { it.componentType }.eachCount().entries
                    .sortedBy { it.key }.joinToString { it.key + "=" + it.value }
                inspected.add("Manifest Components (" + manifestComponents.size + ": " + counts + ")")
            }
            if (permissions.isNotEmpty()) inspected.add("Permissions Analyzer (${permissions.size} perms)")

            sigSha256 = extractSignatureSha256(pkgInfo)
            if (sigSha256 != null) inspected.add("Signing Certificate SHA-256")
            else skipped.add("Signing Certificate (unavailable)")
        } else {
            skipped.add("PackageManager archive parse (source ZIP or restricted)")
        }

        if (frameworks.isEmpty()) {
            when {
                hasGradleBuild -> frameworks.add("Android Native (Gradle Project)")
                dexFiles.isNotEmpty() -> frameworks.add("Android Native (DEX)")
                else -> frameworks.add("Generic Archive")
            }
        }
        if (hasObfuscatedHint) {
            issues.add("ProGuard / R8 mapping hints detected.")
        }
        if (isDebuggable) {
            issues.add("android:debuggable is enabled (review before release).")
        }
        val archiveSafety = com.example.domain.model.ArchiveSafetyReport(
            duplicateEntries = duplicateArchiveNames.toList(),
            unsafePaths = unsafeArchivePaths.toList(),
            oversizedEntries = oversizedArchiveEntries.toList(),
            extremeCompressionEntries = extremeCompressionEntries.toList(),
            totalUncompressedBytes = totalUncompressedBytes,
            entryCount = archiveSafetyEntryCount,
            isSafe = duplicateArchiveNames.isEmpty() && unsafeArchivePaths.isEmpty() &&
                oversizedArchiveEntries.isEmpty() && extremeCompressionEntries.isEmpty() &&
                archiveSafetyEntryCount <= 100_000 && totalUncompressedBytes <= 1024L * 1024L * 1024L
        )
        if (duplicateArchiveNames.isNotEmpty()) issues.add("Archive contains duplicate entry names.")
        if (unsafeArchivePaths.isNotEmpty()) issues.add("Archive contains absolute or traversal-style paths.")
        if (oversizedArchiveEntries.isNotEmpty()) issues.add("Archive contains entries larger than 256 MiB.")
        if (extremeCompressionEntries.isNotEmpty()) issues.add("Archive contains entries with compression ratio above 200:1.")
        if (archiveSafetyEntryCount > 100_000) issues.add("Archive entry count exceeds the 100,000-entry safety limit.")
        if (totalUncompressedBytes > 1024L * 1024L * 1024L) issues.add("Archive declared uncompressed size exceeds 1 GiB.")
        val exportedCount = manifestComponents.count { it.exported }
        if (exportedCount > 0) {
            issues.add("Manifest exposes " + exportedCount + " exported component(s); review intent filters and access controls.")
        }
        if (permissions.any { it.isSensitive }) {
            issues.add("Sensitive permissions detected: ${permissions.count { it.isSensitive }}.")
        }
        if (dexFiles.any { !it.isValid }) {
            issues.add("One or more DEX headers failed magic/version validation.")
        }
        if (nativeLibs.any { !it.isValid }) {
            issues.add("One or more .so files failed ELF magic check.")
        }
        if (sourceKind == "APK") {
            skipped.add("Full Java/Kotlin decompilation (requires external JADX/baksmali toolchain)")
            skipped.add("Binary AXML full XML reconstruction (metadata read via PackageManager)")
        }

        ApkAnalysisReport(
            sourceName = displayName,
            sourcePath = file.absolutePath,
            sourceKind = if (hasGradleBuild && sourceKind != "APK") "PROJECT_ZIP" else sourceKind,
            packageName = pkgName,
            versionName = verName,
            versionCode = verCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            fileSizeBytes = file.length(),
            sha256 = sha256,
            entryCount = entryCount,
            manifestEntries = manifestCount,
            dexFiles = dexFiles,
            nativeLibs = nativeLibs,
            permissions = permissions,
            detectedFrameworks = frameworks.toList(),
            resourceCount = resourceCount,
            assetCount = assetCount,
            smaliCount = smaliCount,
            sourceCodeCount = sourceCodeCount,
            signatureSha256 = sigSha256,
            isDebuggable = isDebuggable,
            issues = issues,
            inspectedItems = inspected,
            skippedItems = skipped,
            manifestComponents = manifestComponents,
            archiveSafety = archiveSafety
        )
    }

    internal fun extractManifestComponents(
        pkgInfo: android.content.pm.PackageInfo
    ): List<com.example.domain.model.ManifestComponentAnalysis> {
        val result = mutableListOf<com.example.domain.model.ManifestComponentAnalysis>()
        fun add(type: String, component: android.content.pm.ComponentInfo?, permission: String?) {
            if (component == null) return
            result.add(com.example.domain.model.ManifestComponentAnalysis(
                componentType = type,
                className = component.name.orEmpty(),
                exported = component.exported,
                enabled = component.enabled,
                permission = permission,
                processName = component.processName
            ))
        }
        pkgInfo.activities.orEmpty().forEach { add("ACTIVITY", it, it.permission) }
        pkgInfo.services.orEmpty().forEach { add("SERVICE", it, it.permission) }
        pkgInfo.receivers.orEmpty().forEach { add("RECEIVER", it, it.permission) }
        pkgInfo.providers.orEmpty().forEach { add("PROVIDER", it, it.readPermission ?: it.writePermission) }
        return result.sortedWith(compareBy<com.example.domain.model.ManifestComponentAnalysis> { it.componentType }
            .thenBy { it.className })
    }

    internal fun parseDexHeader(
        fileName: String,
        header: ByteArray,
        actualSizeBytes: Long = -1L
    ): DexInfo {
        if (header.size < 112) {
            return DexInfo(fileName, "truncated", 0, 0, 0, 0, 0, 0, 0, 0, false, "unknown",
                actualSizeBytes = actualSizeBytes, integrityStatus = "TRUNCATED_HEADER")
        }
        val magic = String(header.copyOfRange(0, 8), Charsets.US_ASCII)
        val magicValid = magic.startsWith("dex\n") && header[7] == 0.toByte()
        val version = magic.removePrefix("dex\n").trim('\u0000')
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val fileSize = bb.getInt(32)
        val headerSize = bb.getInt(36)
        val endian = bb.getInt(40)
        val endianTag = if (endian == 0x12345678) "LITTLE_ENDIAN" else "0x%08X".format(endian)
        val stringIds = bb.getInt(56)
        val stringOff = Integer.toUnsignedLong(bb.getInt(60))
        val typeIds = bb.getInt(64)
        val typeOff = Integer.toUnsignedLong(bb.getInt(68))
        val protoIds = bb.getInt(72)
        val protoOff = Integer.toUnsignedLong(bb.getInt(76))
        val fieldIds = bb.getInt(80)
        val fieldOff = Integer.toUnsignedLong(bb.getInt(84))
        val methodIds = bb.getInt(88)
        val methodOff = Integer.toUnsignedLong(bb.getInt(92))
        val classDefs = bb.getInt(96)
        val classOff = Integer.toUnsignedLong(bb.getInt(100))
        val dataSize = Integer.toUnsignedLong(bb.getInt(104))
        val dataOff = Integer.toUnsignedLong(bb.getInt(108))
        val declaredSize = Integer.toUnsignedLong(fileSize)
        fun tableValid(count: Int, offset: Long, itemWidth: Long): Boolean {
            if (count < 0) return false
            if (count == 0) return offset == 0L || offset <= declaredSize
            return offset >= 112L && offset + count.toLong() * itemWidth <= declaredSize
        }
        val tableOffsetsValid =
            tableValid(stringIds, stringOff, 4L) &&
            tableValid(typeIds, typeOff, 4L) &&
            tableValid(protoIds, protoOff, 12L) &&
            tableValid(fieldIds, fieldOff, 8L) &&
            tableValid(methodIds, methodOff, 8L) &&
            tableValid(classDefs, classOff, 32L)
        val dataSectionValid = dataSize == 0L ||
            (dataOff >= 112L && dataOff + dataSize <= declaredSize)
        val declaredSizeMatchesEntry = actualSizeBytes < 0L || declaredSize == actualSizeBytes
        val valid = magicValid && headerSize == 112 && endian == 0x12345678 &&
            declaredSize >= 112L && tableOffsetsValid && dataSectionValid && declaredSizeMatchesEntry
        val status = when {
            !magicValid -> "INVALID_MAGIC"
            headerSize != 112 -> "INVALID_HEADER_SIZE"
            endian != 0x12345678 -> "INVALID_ENDIAN_TAG"
            !declaredSizeMatchesEntry -> "ENTRY_SIZE_MISMATCH"
            !tableOffsetsValid -> "TABLE_BOUNDS_INVALID"
            !dataSectionValid -> "DATA_SECTION_INVALID"
            declaredSize < 112L -> "DECLARED_SIZE_INVALID"
            else -> "STRUCTURE_VALID"
        }
        return DexInfo(
            fileName = fileName,
            magicVersion = version.ifBlank { "invalid" },
            fileSize = fileSize,
            headerSize = headerSize,
            stringIdsSize = stringIds,
            typeIdsSize = typeIds,
            protoIdsSize = protoIds,
            fieldIdsSize = fieldIds,
            methodIdsSize = methodIds,
            classDefsSize = classDefs,
            isValid = valid,
            endianTag = endianTag,
            actualSizeBytes = actualSizeBytes,
            declaredSizeMatchesEntry = declaredSizeMatchesEntry,
            tableOffsetsValid = tableOffsetsValid,
            dataSectionValid = dataSectionValid,
            integrityStatus = status
        )
    }

    internal fun parseElfHeader(path: String, sizeBytes: Long, header: ByteArray): ElfInfo {
        val abi = path.split('/').let { parts ->
            val idx = parts.indexOf("lib")
            if (idx >= 0 && idx + 1 < parts.size) parts[idx + 1] else "unknown"
        }
        if (header.size < 20) {
            return ElfInfo(path.substringAfterLast('/'), abi, "unknown", "unknown", "unknown", sizeBytes, false)
        }
        val isValid = header[0] == 0x7F.toByte() && header[1] == 'E'.code.toByte() &&
            header[2] == 'L'.code.toByte() && header[3] == 'F'.code.toByte()
        val elfClass = when (header[4].toInt()) {
            1 -> "ELF32"
            2 -> "ELF64"
            else -> "Unknown"
        }
        val isLittle = header[5].toInt() == 1
        val endianness = if (isLittle) "LE" else "BE"
        val order = if (isLittle) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN
        val machine = ByteBuffer.wrap(header).order(order).getShort(18).toInt() and 0xFFFF
        val arch = when (machine) {
            0xB7 -> "ARM64 (AArch64)"
            0x28 -> "ARM32"
            0x3E -> "x86_64"
            0x03 -> "x86"
            0xF3 -> "RISC-V"
            else -> "Machine 0x%X".format(machine)
        }
        return ElfInfo(path.substringAfterLast('/'), abi, elfClass, endianness, arch, sizeBytes, isValid)
    }

    private fun classifyPermission(name: String): PermissionAnalysis {
        val shortName = name.substringAfterLast('.')
        val sensitiveSet = setOf(
            "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "READ_CONTACTS", "READ_CALL_LOG",
            "RECORD_AUDIO", "CAMERA", "ACCESS_FINE_LOCATION", "SYSTEM_ALERT_WINDOW",
            "REQUEST_INSTALL_PACKAGES", "QUERY_ALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE",
            "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE", "BIND_ACCESSIBILITY_SERVICE"
        )
        val isSensitive = shortName in sensitiveSet
        val level = when {
            isSensitive -> "Sensitive / Dangerous"
            shortName in setOf("INTERNET", "ACCESS_NETWORK_STATE", "VIBRATE", "WAKE_LOCK") -> "Normal"
            else -> "Standard / Custom"
        }
        return PermissionAnalysis(name, shortName, level, isSensitive)
    }

    private fun extractSignatureSha256(pkgInfo: android.content.pm.PackageInfo): String? {
        return runCatching {
            val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            }
            bytes?.let { HashUtils.sha256(it) }
        }.getOrNull()
    }

    private fun InputStream.readLimited(maxBytes: Int): ByteArray {
        val buffer = ByteArray(4096)
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buffer.size, maxBytes - total)
            val n = read(buffer, 0, toRead)
            if (n <= 0) break
            out.write(buffer, 0, n)
            total += n
        }
        return out.toByteArray()
    }
}
