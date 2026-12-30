package com.example.engine

/**
 * Capability-driven strategy selection. Package/version and source hashes are
 * technical integrity checks; no ownership attestation is part of planning.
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
    val exactTextTargetAvailable: Boolean = false,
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

        if (expectedPackageName.isBlank() || expectedVersionName.isBlank()) {
            return blocked("The inspected APK package and version are required for integrity matching.")
        }
        if (!facts.packageName.equals(expectedPackageName, ignoreCase = true)) {
            return blocked("Package identity mismatch: the inspected APK is not the selected target.")
        }
        if (facts.versionName != expectedVersionName) {
            return blocked("Version mismatch: re-analyze the exact imported APK.")
        }
        if (facts.intent == PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL) {
            return blocked("This request targets a protected purchase, licensing, DRM or anti-cheat control surface.")
        }

        val selected = when (facts.intent) {
            PatchIntent.TEXT_RESOURCE -> {
                if (!facts.exactTextTargetAvailable) {
                    return blocked("The selected text target is not available.", listOf("readable target file"))
                }
                PatchStrategy.EXACT_TEXT to listOf("readable text target", "source hash revalidation", "backup and rollback")
            }
            PatchIntent.CODE_METHOD -> {
                val missing = buildList {
                    if (!facts.dexEntryAvailable) add("DEX entry discovery")
                    if (!facts.smaliToolAvailable) add("Smali/Baksmali toolchain")
                    if (!facts.hostBuildAvailable) add("DEX build worker")
                    if (!facts.signingAvailable) add("APK signing tool")
                }
                if (missing.isNotEmpty()) return blocked("Code modification cannot run until the required detected capabilities are available.", missing)
                PatchStrategy.SMALI_DEX to listOf("DEX discovery", "Smali/Baksmali", "DEX build worker", "APK signing")
            }
            PatchIntent.BINARY_RESOURCE -> {
                val missing = buildList {
                    if (!facts.resourceDecoderAvailable) add("resource decoder")
                    if (!facts.resourceCompilerAvailable) add("AAPT2 resource compiler")
                    if (!facts.hostBuildAvailable) add("resource build worker")
                    if (!facts.signingAvailable) add("APK signing tool")
                }
                if (missing.isNotEmpty()) return blocked("Binary resource modification cannot run with the currently detected toolchain.", missing)
                PatchStrategy.RESOURCE_REBUILD to listOf("resource decoder", "AAPT2", "resource build worker", "APK signing")
            }
            PatchIntent.MIXED -> {
                val missing = buildList {
                    if (!facts.dexEntryAvailable) add("DEX entry discovery")
                    if (!facts.smaliToolAvailable) add("Smali/Baksmali toolchain")
                    if (!facts.resourceDecoderAvailable) add("resource decoder")
                    if (!facts.resourceCompilerAvailable) add("AAPT2 resource compiler")
                    if (!facts.hostBuildAvailable) add("hybrid build worker")
                    if (!facts.signingAvailable) add("APK signing tool")
                }
                if (missing.isNotEmpty()) return blocked("The mixed change needs compatible DEX and resource build capabilities.", missing)
                PatchStrategy.HYBRID_BUILD to listOf("DEX + Smali/Baksmali", "resource decoder + AAPT2", "hybrid build worker", "APK signing")
            }
            PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL -> return blocked("Protected control surface.")
        }
        return PatchStrategyPlan(
            strategy = selected.first,
            compatible = true,
            reason = "Selected one compatible primary strategy from the target type and available capabilities.",
            requiredCapabilities = selected.second
        )
    }
}
