package com.example.engine

/**
 * Deterministic, capability-driven planner. It selects exactly one primary
 * strategy and never executes a fallback automatically.
 *
 * This planner is for authorized modifications to app-owned/test APKs.
 * Payment, licensing, DRM and anti-cheat control surfaces are routed to
 * dedicated sandbox validation instead of patch generation.
 */
enum class PatchIntent {
    TEXT_RESOURCE,
    CODE_METHOD,
    BINARY_RESOURCE,
    MIXED,
    PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL
}

enum class PatchStrategy {
    EXACT_TEXT,
    SMALI_DEX,
    RESOURCE_REBUILD,
    HYBRID_BUILD,
    BLOCKED
}

data class PatchTargetFacts(
    val packageName: String,
    val versionName: String,
    val intent: PatchIntent,
    val ownershipOrAuthorizationVerified: Boolean,
    val exactTextTargetAvailable: Boolean = false,
    val textAnchorIsUnique: Boolean = false,
    val dexEntryAvailable: Boolean = false,
    val smaliToolAvailable: Boolean = false,
    val resourceCompilerAvailable: Boolean = false,
    val resourceDecoderAvailable: Boolean = false,
    val hostBuildAvailable: Boolean = false,
    val signingAvailable: Boolean = false
)

data class PatchStrategyPlan(
    val strategy: PatchStrategy,
    val fallbackStrategy: PatchStrategy? = null,
    val compatible: Boolean,
    val reason: String,
    val requiredCapabilities: List<String>
)

object AdaptivePatchStrategySelector {
    fun select(
        facts: PatchTargetFacts,
        expectedPackageName: String,
        expectedVersionName: String
    ): PatchStrategyPlan {
        fun blocked(reason: String, required: List<String> = emptyList()) =
            PatchStrategyPlan(PatchStrategy.BLOCKED, compatible = false, reason = reason, requiredCapabilities = required)

        if (!facts.ownershipOrAuthorizationVerified) {
            return blocked("Ownership or authorization must be verified before planning a modification.")
        }
        if (expectedPackageName.isBlank() || expectedVersionName.isBlank()) {
            return blocked("Expected package name and exact version are required.")
        }
        if (!facts.packageName.equals(expectedPackageName, ignoreCase = true)) {
            return blocked("Package identity mismatch: the inspected APK is not the requested target.")
        }
        if (facts.versionName != expectedVersionName) {
            return blocked("Version mismatch: re-analyze the exact installed or imported APK version.")
        }
        if (facts.intent == PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL) {
            return blocked("Protected purchase, licensing, DRM or anti-cheat controls are not patch targets; use a dedicated sandbox test flow.")
        }

        val selected = when (facts.intent) {
            PatchIntent.TEXT_RESOURCE -> {
                if (facts.exactTextTargetAvailable && facts.textAnchorIsUnique) {
                    PatchStrategy.EXACT_TEXT to listOf("exact target file", "one unique text anchor", "backup and hash revalidation")
                } else {
                    return blocked("Exact text patch requires an existing target file and exactly one matching anchor.",
                        listOf("exact target file", "unique text anchor"))
                }
            }
            PatchIntent.CODE_METHOD -> {
                val missing = buildList {
                    if (!facts.dexEntryAvailable) add("DEX entry")
                    if (!facts.smaliToolAvailable) add("Smali/Baksmali toolchain")
                    if (!facts.hostBuildAvailable) add("host DEX build worker")
                    if (!facts.signingAvailable) add("authorized APK signing")
                }
                if (missing.isNotEmpty()) return blocked("Code patch is not buildable with the detected capabilities.", missing)
                PatchStrategy.SMALI_DEX to listOf("DEX entry", "Smali/Baksmali", "host DEX build worker", "authorized APK signing")
            }
            PatchIntent.BINARY_RESOURCE -> {
                val missing = buildList {
                    if (!facts.resourceDecoderAvailable) add("resource decoder")
                    if (!facts.resourceCompilerAvailable) add("AAPT2 resource compiler")
                    if (!facts.hostBuildAvailable) add("host build worker")
                    if (!facts.signingAvailable) add("authorized APK signing")
                }
                if (missing.isNotEmpty()) return blocked("Resource patch is not buildable with the detected capabilities.", missing)
                PatchStrategy.RESOURCE_REBUILD to listOf("resource decoder", "AAPT2", "host build worker", "authorized APK signing")
            }
            PatchIntent.MIXED -> {
                val missing = buildList {
                    if (!facts.dexEntryAvailable) add("DEX entry")
                    if (!facts.smaliToolAvailable) add("Smali/Baksmali toolchain")
                    if (!facts.resourceDecoderAvailable) add("resource decoder")
                    if (!facts.resourceCompilerAvailable) add("AAPT2 resource compiler")
                    if (!facts.hostBuildAvailable) add("host build worker")
                    if (!facts.signingAvailable) add("authorized APK signing")
                }
                if (missing.isNotEmpty()) return blocked("Mixed patch is not buildable; no partial strategy will be selected.", missing)
                PatchStrategy.HYBRID_BUILD to listOf("DEX + Smali/Baksmali", "resource decoder + AAPT2", "host build worker", "authorized APK signing")
            }
            PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL -> return blocked("Protected control surface.")
        }
        return PatchStrategyPlan(
            strategy = selected.first,
            fallbackStrategy = null,
            compatible = true,
            reason = "One primary strategy selected for the exact package and version. No other strategy will run unless a new plan is explicitly requested.",
            requiredCapabilities = selected.second
        )
    }
}
