package com.example.engine

import java.security.MessageDigest

enum class PatchProposalStatus { READY, REJECTED }

data class PatchGenerationRequest(
    val packageName: String,
    val versionName: String,
    val intent: PatchIntent,
    val userGoal: String,
    val targetFilePath: String,
    val sourceText: String,
    val findText: String,
    val replacementText: String,
    val expectedSourceSha256: String,
    /** Zero-based occurrence, supplied only after context analysis resolves duplicates. */
    val occurrenceIndex: Int? = null
)

data class GeneratedPatchSpec(
    val packageName: String,
    val versionName: String,
    val targetFilePath: String,
    val findText: String,
    val replacementText: String,
    val expectedOccurrences: Int,
    val selectedOccurrence: Int,
    val sourceSha256: String,
    val preview: String
)

data class PatchGenerationResult(
    val status: PatchProposalStatus,
    val strategyPlan: PatchStrategyPlan?,
    val patch: GeneratedPatchSpec?,
    val reason: String
)

/**
 * Evidence-bound text patch proposal tool. It is one execution tool in the
 * larger adaptive workflow, not a claim that DEX/binary tools are implemented.
 */
object AdaptivePatchGenerator {
    fun generate(
        request: PatchGenerationRequest,
        expectedPackageName: String,
        expectedVersionName: String
    ): PatchGenerationResult {
        fun reject(reason: String, plan: PatchStrategyPlan? = null) =
            PatchGenerationResult(PatchProposalStatus.REJECTED, plan, null, reason)

        if (request.userGoal.isBlank()) return reject("A clear requested outcome is required.")
        if (request.findText.isEmpty()) return reject("The source expression to change cannot be empty.")
        if (request.replacementText.isEmpty()) return reject("The replacement cannot be empty.")
        if (request.findText == request.replacementText) return reject("The proposed change is a no-op.")

        val path = request.targetFilePath.replace('\\', '/')
        val segments = path.split('/')
        if (path.isBlank() || path.startsWith('/') || path.contains(':') ||
            path.indexOf(0.toChar()) >= 0 || segments.any { it.isBlank() || it == "." || it == ".." }) {
            return reject("Unsafe target path rejected.")
        }

        val plan = AdaptivePatchStrategySelector.select(
            PatchTargetFacts(
                packageName = request.packageName,
                versionName = request.versionName,
                intent = request.intent,
                exactTextTargetAvailable = request.sourceText.isNotEmpty()
            ),
            expectedPackageName,
            expectedVersionName
        )
        if (!plan.compatible || plan.strategy != PatchStrategy.EXACT_TEXT) return reject(plan.reason, plan)

        val actualHash = sha256(request.sourceText)
        if (!request.expectedSourceSha256.matches(Regex("(?i)[0-9a-f]{64}")) ||
            !actualHash.equals(request.expectedSourceSha256, ignoreCase = true)) {
            return reject("Source hash is missing or stale; re-read the exact target before applying.", plan)
        }

        val locations = occurrences(request.sourceText, request.findText)
        if (locations.isEmpty()) return reject("The requested source expression was not found in the inspected file.", plan)
        val selected = request.occurrenceIndex
        if (locations.size > 1 && selected == null) {
            val contexts = locations.take(8).mapIndexed { index, offset ->
                val start = (offset - 70).coerceAtLeast(0)
                val end = (offset + request.findText.length + 70).coerceAtMost(request.sourceText.length)
                "match#$index: " + request.sourceText.substring(start, end).replace("\n", " ")
            }
            return reject("The expression occurs ${locations.size} times. Inspect the surrounding code and resolve the intended occurrence before changing anything. " + contexts.joinToString(" | "), plan)
        }
        val occurrence = selected ?: 0
        if (occurrence !in locations.indices) return reject("Selected occurrence is outside the available match range.", plan)

        val offset = locations[occurrence]
        val preview = request.sourceText.substring(0, offset) + request.replacementText +
            request.sourceText.substring(offset + request.findText.length)
        val patch = GeneratedPatchSpec(
            packageName = request.packageName,
            versionName = request.versionName,
            targetFilePath = path,
            findText = request.findText,
            replacementText = request.replacementText,
            expectedOccurrences = locations.size,
            selectedOccurrence = occurrence,
            sourceSha256 = actualHash,
            preview = preview
        )
        return PatchGenerationResult(
            PatchProposalStatus.READY,
            plan,
            patch,
            "A context-checked text patch proposal is ready. Preview generated; no files were changed."
        )
    }

    private fun occurrences(source: String, needle: String): List<Int> {
        val result = mutableListOf<Int>()
        var from = 0
        while (true) {
            val index = source.indexOf(needle, from)
            if (index < 0) return result
            result += index
            from = index + needle.length
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
