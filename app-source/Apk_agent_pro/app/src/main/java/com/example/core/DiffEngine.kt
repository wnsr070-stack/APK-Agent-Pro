package com.example.core

import com.example.domain.model.DiffLine
import com.example.domain.model.DiffType

/**
 * Deterministic line-based LCS diff calculator bounded safely for mid-range devices.
 */
object DiffEngine {

    fun computeDiff(original: String, modified: String, maxLines: Int = 400): List<DiffLine> {
        val oldLines = original.lines().take(maxLines)
        val newLines = modified.lines().take(maxLines)
        val m = oldLines.size
        val n = newLines.size

        // Fast path for identical content
        if (oldLines == newLines) {
            return oldLines.mapIndexed { idx, line ->
                DiffLine(DiffType.UNCHANGED, idx + 1, idx + 1, line)
            }
        }

        // Standard DP table for LCS
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val result = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    result.add(DiffLine(DiffType.UNCHANGED, i + 1, j + 1, oldLines[i]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    result.add(DiffLine(DiffType.REMOVED, i + 1, null, oldLines[i]))
                    i++
                }
                else -> {
                    result.add(DiffLine(DiffType.ADDED, null, j + 1, newLines[j]))
                    j++
                }
            }
        }
        while (i < m) {
            result.add(DiffLine(DiffType.REMOVED, i + 1, null, oldLines[i]))
            i++
        }
        while (j < n) {
            result.add(DiffLine(DiffType.ADDED, null, j + 1, newLines[j]))
            j++
        }
        return result
    }

    fun formatUnifiedDiff(fileName: String, diff: List<DiffLine>): String {
        val sb = StringBuilder()
        sb.appendLine("--- a/$fileName")
        sb.appendLine("+++ b/$fileName")
        diff.forEach { line ->
            when (line.type) {
                DiffType.UNCHANGED -> sb.appendLine(" ${line.content}")
                DiffType.ADDED -> sb.appendLine("+${line.content}")
                DiffType.REMOVED -> sb.appendLine("-${line.content}")
            }
        }
        return sb.toString().trimEnd()
    }

    fun summarize(diff: List<DiffLine>): Pair<Int, Int> {
        val added = diff.count { it.type == DiffType.ADDED }
        val removed = diff.count { it.type == DiffType.REMOVED }
        return added to removed
    }
}
