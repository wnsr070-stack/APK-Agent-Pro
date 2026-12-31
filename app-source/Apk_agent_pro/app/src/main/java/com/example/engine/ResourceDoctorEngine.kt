package com.example.engine

import java.io.File
import java.util.zip.ZipFile

data class ResourceDoctorReport(
    val apkName: String,
    val tableFound: Boolean,
    val table: ResourceTableInspection?,
    val resourceFileCount: Int,
    val resourceDirectories: Map<String, Int>,
    val errors: List<String>,
    val warnings: List<String>
)

/** Read-only APK resource audit. No archive entry is extracted to disk or modified. */
class ResourceDoctorEngine(
    private val inspector: ResourceTableInspector = ResourceTableInspector()
) {
    fun inspectApk(apkFile: File): ResourceDoctorReport {
        require(apkFile.isFile && apkFile.canRead()) { "APK file is not readable." }
        require(apkFile.extension.equals("apk", ignoreCase = true)) { "Selected file is not an APK." }
        ZipFile(apkFile).use { zip ->
            val resourceEntries = mutableListOf<java.util.zip.ZipEntry>()
            val tableEntries = mutableListOf<java.util.zip.ZipEntry>()
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory && entry.name.startsWith("res/")) resourceEntries += entry
                if (!entry.isDirectory && entry.name == "resources.arsc") tableEntries += entry
            }
            val directories = resourceEntries.mapNotNull { it.name.substringBeforeLast('/', "").takeIf(String::isNotBlank) }
                .groupingBy { it }.eachCount().toSortedMap()
            if (tableEntries.size > 1) {
                return ResourceDoctorReport(
                    apkName = apkFile.name, tableFound = true, table = null,
                    resourceFileCount = resourceEntries.size, resourceDirectories = directories,
                    errors = listOf("APK contains ${tableEntries.size} duplicate resources.arsc entries."), warnings = emptyList()
                )
            }
            val tableEntry = tableEntries.singleOrNull()
            if (tableEntry == null) {
                return ResourceDoctorReport(
                    apkName = apkFile.name, tableFound = false, table = null,
                    resourceFileCount = resourceEntries.size, resourceDirectories = directories,
                    errors = listOf("resources.arsc was not found in the APK."), warnings = emptyList()
                )
            }
            if (tableEntry.size > ResourceTableInspector.MAX_TABLE_BYTES) {
                return ResourceDoctorReport(
                    apkName = apkFile.name, tableFound = true, table = null,
                    resourceFileCount = resourceEntries.size, resourceDirectories = directories,
                    errors = listOf("resources.arsc exceeds the 64 MiB inspection limit."), warnings = emptyList()
                )
            }
            val bytes = zip.getInputStream(tableEntry).use { input ->
                val output = java.io.ByteArrayOutputStream(minOf(tableEntry.size.coerceAtLeast(0L), 1024L * 1024L).toInt())
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= ResourceTableInspector.MAX_TABLE_BYTES) { "resources.arsc expanded beyond the inspection limit." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            val table = inspector.inspect(bytes)
            return ResourceDoctorReport(
                apkName = apkFile.name, tableFound = true, table = table,
                resourceFileCount = resourceEntries.size, resourceDirectories = directories,
                errors = table.errors, warnings = table.warnings
            )
        }
    }

}
