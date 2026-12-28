package com.example.engine

import org.junit.Assert.*
import org.junit.Test

class AdaptivePatchStrategySelectorTest {
    private fun facts(intent: PatchIntent = PatchIntent.TEXT_RESOURCE) = PatchTargetFacts(
        packageName = "com.example.target",
        versionName = "2.4.1",
        intent = intent,
        exactTextTargetAvailable = true,
        dexEntryAvailable = true,
        smaliToolAvailable = true,
        resourceCompilerAvailable = true,
        resourceDecoderAvailable = true,
        hostBuildAvailable = true,
        signingAvailable = true
    )

    @Test fun selectsTextWithoutAnOwnershipAttestation() {
        val plan = AdaptivePatchStrategySelector.select(facts(), "com.example.target", "2.4.1")
        assertTrue(plan.compatible)
        assertEquals(PatchStrategy.EXACT_TEXT, plan.strategy)
    }

    @Test fun selectsCodeStrategyOnlyWhenToolchainExists() {
        assertEquals(PatchStrategy.SMALI_DEX, AdaptivePatchStrategySelector.select(
            facts(PatchIntent.CODE_METHOD), "com.example.target", "2.4.1"
        ).strategy)
        val missing = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.CODE_METHOD).copy(smaliToolAvailable = false),
            "com.example.target", "2.4.1"
        )
        assertEquals(PatchStrategy.BLOCKED, missing.strategy)
        assertTrue(missing.requiredCapabilities.contains("Smali/Baksmali toolchain"))
    }

    @Test fun selectsResourceStrategyOnlyWhenDecoderCompilerAndWorkerExist() {
        assertEquals(PatchStrategy.RESOURCE_REBUILD, AdaptivePatchStrategySelector.select(
            facts(PatchIntent.BINARY_RESOURCE), "com.example.target", "2.4.1"
        ).strategy)
        assertEquals(PatchStrategy.BLOCKED, AdaptivePatchStrategySelector.select(
            facts(PatchIntent.BINARY_RESOURCE).copy(resourceCompilerAvailable = false),
            "com.example.target", "2.4.1"
        ).strategy)
    }

    @Test fun mixedPlanRequiresBothToolchains() {
        assertEquals(PatchStrategy.HYBRID_BUILD, AdaptivePatchStrategySelector.select(
            facts(PatchIntent.MIXED), "com.example.target", "2.4.1"
        ).strategy)
    }

    @Test fun packageAndVersionAreIntegrityChecks() {
        assertEquals(PatchStrategy.BLOCKED, AdaptivePatchStrategySelector.select(
            facts(), "com.example.other", "2.4.1"
        ).strategy)
        assertEquals(PatchStrategy.BLOCKED, AdaptivePatchStrategySelector.select(
            facts(), "com.example.target", "2.4.0"
        ).strategy)
    }

    @Test fun protectedControlSurfaceIsNotSelectedAsAnOrdinaryPatch() {
        assertEquals(PatchStrategy.BLOCKED, AdaptivePatchStrategySelector.select(
            facts(PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL),
            "com.example.target", "2.4.1"
        ).strategy)
    }
}
