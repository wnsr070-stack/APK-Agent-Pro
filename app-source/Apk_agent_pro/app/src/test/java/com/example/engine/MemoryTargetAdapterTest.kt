package com.example.engine

import com.example.domain.model.MemoryValueType
import org.junit.Assert.*
import org.junit.Test

class MemoryTargetAdapterTest {
    private fun adapter(target: InProcessSampleMemoryTarget = InProcessSampleMemoryTarget(), authorized: Boolean = true) =
        AuthorizedMemoryTargetAdapter(
            endpoint = target,
            scope = MemoryTargetScope(
                expectedPackageName = "com.aistudio.apkagentpro.krmtxz",
                expectedTargetId = "apk-agent-pro.sample-memory-target",
                expectedProcessName = "com.aistudio.apkagentpro.krmtxz",
                expectedRegionId = "sample-state-v1",
                authorizedTestScope = authorized
            )
        )

    @Test fun connectsOnlyToExactDebugTargetIdentity() {
        assertNotNull(adapter().connect())
        assertNull(adapter(InProcessSampleMemoryTarget(packageName = "com.other.app")).connect())
        assertNull(adapter(InProcessSampleMemoryTarget(processName = "com.other.app:remote")).connect())
        assertNull(adapter(InProcessSampleMemoryTarget(regionId = "other-region")).connect())
        assertNull(adapter(InProcessSampleMemoryTarget(debuggable = false)).connect())
        assertNull(adapter(authorized = false).connect())
    }

    @Test fun readsLiveNamedValuesAndFindsExactMatches() {
        val bridge = adapter()
        assertNotNull(bridge.connect())
        assertEquals("100", bridge.read("player.hp")?.value)
        assertEquals("2500", bridge.searchExact("2500", MemoryValueType.INT32).single().value)
        assertTrue(bridge.searchExact("NaN", MemoryValueType.FLOAT32).isEmpty())
    }

    @Test fun writesChangeOnlyAllowlistedLiveTargetStateAndAreAudited() {
        val target = InProcessSampleMemoryTarget()
        val bridge = adapter(target)
        assertNotNull(bridge.connect())
        assertTrue(bridge.write("player.hp", MemoryValueType.INT32, "777"))
        assertTrue(bridge.write("movement.speed", MemoryValueType.FLOAT32, "18.25"))
        assertFalse(bridge.write("0x7fff0000", MemoryValueType.INT32, "1"))
        assertEquals("777", target.stateSnapshot()["player.hp"])
        assertEquals("18.250000", target.stateSnapshot()["movement.speed"])
        assertEquals("2500", target.stateSnapshot()["wallet.coins"])
        assertEquals(3, bridge.auditLog().count { it.operation == "WRITE" })
        assertTrue(bridge.auditLog().last().detail.contains("allowlist"))
    }

    @Test fun rejectsInvalidTypesAndOutOfRangeSampleFlags() {
        val target = InProcessSampleMemoryTarget()
        val bridge = adapter(target)
        assertNotNull(bridge.connect())
        assertFalse(bridge.write("player.hp", MemoryValueType.FLOAT32, "1.5"))
        assertFalse(bridge.write("movement.speed", MemoryValueType.FLOAT32, "Infinity"))
        assertFalse(bridge.write("debug.feature_flag", MemoryValueType.INT32, "2"))
        assertEquals("Value type mismatch", bridge.auditLog().takeLast(3).first().detail)
        assertTrue(bridge.searchExact("GG", MemoryValueType.BYTES).isEmpty())
        assertTrue(bridge.searchExact("FF 0A", MemoryValueType.BYTES).isEmpty())
        assertEquals("100", target.stateSnapshot()["player.hp"])
        assertEquals("0", target.stateSnapshot()["debug.feature_flag"])
    }

    @Test fun disconnectStopsReadsAndWrites() {
        val target = InProcessSampleMemoryTarget()
        val bridge = adapter(target)
        assertNotNull(bridge.connect())
        bridge.disconnect()
        assertNull(bridge.read("player.hp"))
        assertFalse(bridge.write("player.hp", MemoryValueType.INT32, "1"))
        assertEquals("100", target.stateSnapshot()["player.hp"])
    }
}
