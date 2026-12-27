package com.example.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePatchStrategySelectorTest {
    private fun facts(intent: PatchIntent = PatchIntent.TEXT_RESOURCE) = PatchTargetFacts(
        packageName = "com.example.owned",
        versionName = "2.4.1",
        intent = intent,
        ownershipOrAuthorizationVerified = true,
        exactTextTargetAvailable = true,
        textAnchorIsUnique = true,
        dexEntryAvailable = true,
        smaliToolAvailable = true,
        resourceCompilerAvailable = true,
        resourceDecoderAvailable = true,
        hostBuildAvailable = true,
        signingAvailable = true
    )

    @Test fun selectsOnlyExactTextForUniqueTextTarget() {
        val plan = AdaptivePatchStrategySelector.select(facts(), "com.example.owned", "2.4.1")
        assertTrue(plan.compatible)
        assertEquals(PatchStrategy.EXACT_TEXT, plan.strategy)
        assertNull(plan.fallbackStrategy)
    }

    @Test fun rejectsAmbiguousTextAnchor() {
        val plan = AdaptivePatchStrategySelector.select(
            facts().copy(textAnchorIsUnique = false), "com.example.owned", "2.4.1"
        )
        assertFalse(plan.compatible)
        assertEquals(PatchStrategy.BLOCKED, plan.strategy)
    }

    @Test fun selectsSmaliOnlyWhenFullCodeToolchainExists() {
        val plan = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.CODE_METHOD), "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.SMALI_DEX, plan.strategy)
        val blocked = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.CODE_METHOD).copy(signingAvailable = false), "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.BLOCKED, blocked.strategy)
        assertTrue(blocked.requiredCapabilities.contains("authorized APK signing"))
    }

    @Test fun selectsResourceRebuildOnlyWithDecoderCompilerWorkerAndSigner() {
        val plan = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.BINARY_RESOURCE), "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.RESOURCE_REBUILD, plan.strategy)
        val blocked = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.BINARY_RESOURCE).copy(resourceCompilerAvailable = false),
            "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.BLOCKED, blocked.strategy)
    }

    @Test fun mixedIntentChoosesOneHybridStrategyNotSeveralConcurrentStrategies() {
        val plan = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.MIXED), "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.HYBRID_BUILD, plan.strategy)
        assertNull(plan.fallbackStrategy)
    }

    @Test fun rejectsPackageAndVersionMismatch() {
        assertEquals(PatchStrategy.BLOCKED, AdaptivePatchStrategySelector.select(
            facts(), "com.example.other", "2.4.1"
        ).strategy)
        assertEquals(PatchStrategy.BLOCKED, AdaptivePatchStrategySelector.select(
            facts(), "com.example.owned", "2.4.0"
        ).strategy)
    }

    @Test fun requiresVerifiedOwnershipOrAuthorization() {
        val plan = AdaptivePatchStrategySelector.select(
            facts().copy(ownershipOrAuthorizationVerified = false), "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.BLOCKED, plan.strategy)
    }

    @Test fun routesProtectedPurchaseLicenseAndAntiCheatControlsToSandboxTesting() {
        val plan = AdaptivePatchStrategySelector.select(
            facts(PatchIntent.PAYMENT_LICENSE_OR_ANTI_CHEAT_CONTROL),
            "com.example.owned", "2.4.1"
        )
        assertEquals(PatchStrategy.BLOCKED, plan.strategy)
        assertTrue(plan.reason.contains("sandbox"))
    }
}
