package com.example.engine

import com.example.core.HashUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

data class ApkCompareResult(
    val leftName: String,
    val rightName: String,
    val leftSha256: String,
    val rightSha256: String,
    val leftSizeBytes: Long,
    val rightSizeBytes: Long,
    val addedEntries: List<String>,
    val removedEntries: List<String>,
    val modifiedEntries: List<String>,
    val unchangedCount: Int,
    val identicalArchives: Boolean
) {
    fun toSummaryText(): String = buildString {
        appendLine("APK Comparison: $leftName vs $rightName")
        appendLine("Identical Archives: $identicalArchives")
        appendLine("Size Delta: ${rightSizeBytes - leftSizeBytes} bytes")
        appendLine("Added: ${addedEntries.size} | Removed: ${removedEntries.size} | Modified: ${modifiedEntries.size} | Unchanged: $unchangedCount")
        if (addedEntries.isNotEmpty()) appendLine("\n[Added]\n" + addedEntries.take(25).joinToString("\n") { "+ $it" })
        if (removedEntries.isNotEmpty()) appendLine("\n[Removed]\n" + removedEntries.take(25).joinToString("\n") { "- $it" })
        if (modifiedEntries.isNotEmpty()) appendLine("\n[Modified]\n" + modifiedEntries.take(25).joinToString("\n") { "~ $it" })
    }
}

/**
 * Phase 6 / Mode B: Real archive comparison engine computing exact added, removed,
 * modified (CRC32/size), and unchanged entries between two APKs or ZIPs.
 * Never resigns or alters either archive (PRESERVED_ORIGINAL).
 */
object ApkCompareEngine {

    suspend fun compare(leftFile: File, rightFile: File): ApkCompareResult = withContext(Dispatchers.IO) {
        val leftSha = HashUtils.sha256(leftFile)
        val rightSha = HashUtils.sha256(rightFile)

        val leftMap = readEntryFingerprints(leftFile)
        val rightMap = readEntryFingerprints(rightFile)

        val added = mutableListOf<String>()
        val removed = mutableListOf<String>()
        val modified = mutableListOf<String>()
        var unchanged = 0

        for ((path, sig) in rightMap) {
            val prev = leftMap[path]
            when {
                prev == null -> added.add(path)
                prev != sig -> modified.add(path)
                else -> unchanged++
            }
        }
        for (path in leftMap.keys) {
            if (path !in rightMap) removed.add(path)
        }

        ApkCompareResult(
            leftName = leftFile.name,
            rightName = rightFile.name,
            leftSha256 = leftSha,
            rightSha256 = rightSha,
            leftSizeBytes = leftFile.length(),
            rightSizeBytes = rightFile.length(),
            addedEntries = added.sorted(),
            removedEntries = removed.sorted(),
            modifiedEntries = modified.sorted(),
            unchangedCount = unchanged,
            identicalArchives = leftSha.isNotEmpty() && leftSha == rightSha
        )
    }

    private fun readEntryFingerprints(file: File): Map<String, String> {
        val map = linkedMapOf<String, String>()
        runCatching {
            ZipFile(file).use { zip ->
                val en = zip.entries()
                while (en.hasMoreElements()) {
                    val e = en.nextElement()
                    if (e.isDirectory) continue
                    map[e.name] = "${e.size}:${e.crc}"
                }
            }
        }
        return map
    }
}
