package com.example.engine

import java.security.MessageDigest

enum class PatchProposalStatus { READY, REJECTED }

data class PatchGenerationRequest(
    val packageName: String,
    val versionName: String,
    val intent: PatchIntent,
    val ownershipOrAuthorizationVerified: Boolean,
    val userGoal: String,
    val targetFilePath: String,
    val sourceText: String,
    val findText: String,
    val replacementText: String,
    val expectedSourceSha256: String
)

data class GeneratedPatchSpec(
    val packageName: String,
    val versionName: String,
    val targetFilePath: String,
    val findText: String,
    val replacementText: String,
    val expectedOccurrences: Int,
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
 * Evidence-first generator for reversible, plain-text resource/config patches.
 * It proposes a patch only; applying, rebuilding, signing and runtime verification
 * remain separate explicit operations.
 */
object AdaptivePatchGenerator {
    private val allowedExtensions = setOf("json", "txt", "cfg", "ini", "properties")

    fun generate(
        request: PatchGenerationRequest,
        expectedPackageName: String,
        expectedVersionName: String
    ): PatchGenerationResult {
        fun reject(reason: String, plan: PatchStrategyPlan? = null) =
            PatchGenerationResult(PatchProposalStatus.REJECTED, plan, null, reason)

        if (request.userGoal.isBlank()) return reject("A clear requested change is required.")
        if (request.findText.isEmpty()) return reject("The exact source anchor cannot be empty.")
        if (request.replacementText.isEmpty()) return reject("The replacement text cannot be empty.")
        if (request.findText == request.replacementText) return reject("The proposed change is a no-op.")
        if (!request.ownershipOrAuthorizationVerified) return reject("Owned or authorized test scope is required.")

        val plan = AdaptivePatchStrategySelector.select(
            PatchTargetFacts(
                packageName = request.packageName,
                versionName = request.versionName,
                intent = request.intent,
                ownershipOrAuthorizationVerified = request.ownershipOrAuthorizationVerified,
                exactTextTargetAvailable = request.sourceText.isNotEmpty(),
                textAnchorIsUnique = request.sourceText.split(request.findText).size - 1 == 1
            ),
            expectedPackageName,
            expectedVersionName
        )
        if (!plan.compatible || plan.strategy != PatchStrategy.EXACT_TEXT) {
            return reject(plan.reason, plan)
        }

        val path = request.targetFilePath.replace('\\', '/')
        val segments = path.split('/')
        val extension = path.substringAfterLast('.', "").lowercase()
        val allowedLocation = path.startsWith("assets/") || path.startsWith("res/raw/")
        if (path.isBlank() || path.startsWith("/") || path.contains(':') ||
            path.indexOf(0.toChar()) >= 0 || segments.any { it.isBlank() || it == "." || it == ".." } ||
            !allowedLocation || extension !in allowedExtensions) {
            return reject("Target must be a safe plain-text file under assets/ or res/raw/ with a supported extension.", plan)
        }

        val actualHash = sha256(request.sourceText)
        if (!request.expectedSourceSha256.matches(Regex("(?i)[0-9a-f]{64}")) ||
            !actualHash.equals(request.expectedSourceSha256, ignoreCase = true)) {
            return reject("Source hash is missing or stale; re-read the exact target before generating a patch.", plan)
        }

        val occurrences = countOccurrences(request.sourceText, request.findText)
        if (occurrences != 1) {
            return reject("The exact anchor must occur once; found $occurrences occurrences.", plan)
        }

        val preview = request.sourceText.replaceFirst(request.findText, request.replacementText)
        val patch = GeneratedPatchSpec(
            packageName = request.packageName,
            versionName = request.versionName,
            targetFilePath = path,
            findText = request.findText,
            replacementText = request.replacementText,
            expectedOccurrences = 1,
            sourceSha256 = actualHash,
            preview = preview
        )
        return PatchGenerationResult(
            PatchProposalStatus.READY,
            plan,
            patch,
            "Target-specific patch proposal generated. Review the preview; no files were changed."
        )
    }

    private fun countOccurrences(source: String, needle: String): Int {
        var count = 0
        var from = 0
        while (true) {
            val index = source.indexOf(needle, from)
            if (index < 0) return count
            count++
            from = index + needle.length
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
