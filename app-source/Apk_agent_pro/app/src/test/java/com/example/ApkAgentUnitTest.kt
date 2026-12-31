package com.example

import com.example.agent.AiProviderClient
import com.example.core.DiffEngine
import com.example.core.HashUtils
import com.example.domain.model.CompareMode
import com.example.domain.model.DiffType
import com.example.domain.model.MemoryValueType
import com.example.engine.MemorySandboxEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkAgentUnitTest {

    @Test
    fun `hash utils computes deterministic sha256 and hex dump`() {
        val h1 = HashUtils.sha256("apk-agent-pro")
        val h2 = HashUtils.sha256("apk-agent-pro")
        assertEquals(64, h1.length)
        assertEquals(h1, h2)
        assertEquals("1.0 KB", HashUtils.formatFileSize(1024))
        val dump = HashUtils.formatHexDump(byteArrayOf(0x41, 0x42, 0x43))
        assertTrue(dump.contains("41 42 43"))
        assertTrue(dump.contains("ABC"))
    }

    @Test
    fun `diff engine detects added and removed lines`() {
        val original = "line1\noldLine\nline3"
        val modified = "line1\nnewLine\nline3\nline4"
        val diff = DiffEngine.computeDiff(original, modified)
        val (added, removed) = DiffEngine.summarize(diff)
        assertEquals(2, added)
        assertEquals(1, removed)
        assertTrue(diff.any { it.type == DiffType.REMOVED && it.content == "oldLine" })
        assertTrue(diff.any { it.type == DiffType.ADDED && it.content == "newLine" })
        val unified = DiffEngine.formatUnifiedDiff("test.xml", diff)
        assertTrue(unified.contains("--- a/test.xml"))
        assertTrue(unified.contains("+newLine"))
    }

    @Test
    fun `memory sandbox searches refines and edits int float double and bytes`() {
        val sandbox = MemorySandboxEngine()
        val hits100 = sandbox.search("100", MemoryValueType.INT32, CompareMode.EXACT, "sandbox.player")
        assertEquals(2, hits100.size)

        sandbox.simulateTickMutation()
        val decreased = sandbox.search("", MemoryValueType.INT32, CompareMode.DECREASED, "sandbox.player", hits100)
        assertEquals(1, decreased.size)
        assertEquals("player_hp", decreased.first().label)

        val hpOffset = decreased.first().offset
        assertTrue(sandbox.writeValue(hpOffset, MemoryValueType.INT32, "777"))
        val verify = sandbox.search("777", MemoryValueType.INT32, CompareMode.EXACT, "sandbox.player")
        assertEquals(1, verify.size)

        val byteHits = sandbox.search("DE AD BE EF", MemoryValueType.BYTES, CompareMode.EXACT, "sandbox.flags")
        assertEquals(1, byteHits.size)

        val floatHits = sandbox.search("13.0", MemoryValueType.FLOAT32, CompareMode.EXACT, "sandbox.physics")
        assertTrue(floatHits.isNotEmpty())

        val doubleHits = sandbox.search("99.95", MemoryValueType.DOUBLE64, CompareMode.EXACT, "sandbox.physics")
        assertEquals(1, doubleHits.size)
    }

    @Test
    fun memorySandboxFuzzyAndTypedComparisonsUseRawValues() {
        val sandbox = MemorySandboxEngine()
        assertTrue(sandbox.search("9.82", MemoryValueType.FLOAT32, CompareMode.FUZZY, "sandbox.physics").any { it.label == "gravity_mps2" })
        assertTrue(sandbox.search("9.81", MemoryValueType.FLOAT32, CompareMode.EXACT, "sandbox.physics").any { it.label == "gravity_mps2" })
        sandbox.captureSnapshot()
        assertTrue(sandbox.writeValue(0x104, MemoryValueType.FLOAT32, "12.5001"))
        val changed = sandbox.search("", MemoryValueType.FLOAT32, CompareMode.CHANGED, "sandbox.physics")
        assertTrue(changed.any { it.label == "move_speed" })
        assertFalse(sandbox.search("", MemoryValueType.FLOAT32, CompareMode.UNCHANGED, "sandbox.physics").any { it.label == "move_speed" })
        assertTrue(sandbox.search("", MemoryValueType.FLOAT32, CompareMode.INCREASED, "sandbox.physics").any { it.label == "move_speed" })
        assertEquals("12.500100", sandbox.readValue(0x104, MemoryValueType.FLOAT32))
    }

    @Test
    fun memorySandboxRejectsUnsafeWritesWithoutChangingSnapshot() {
        val sandbox = MemorySandboxEngine()
        sandbox.captureSnapshot()
        assertFalse(sandbox.writeValue(0x101, MemoryValueType.INT32, "7"))
        assertFalse(sandbox.writeValue(0x0FC, MemoryValueType.DOUBLE64, "7.0"))
        assertFalse(sandbox.writeValue(0x2FE, MemoryValueType.BYTES, "AA BB CC"))
        assertFalse(sandbox.writeValue(0x104, MemoryValueType.FLOAT32, "NaN"))
        assertFalse(sandbox.writeValue(0x104, MemoryValueType.FLOAT32, "Infinity"))
        assertFalse(sandbox.writeValue(Int.MAX_VALUE, MemoryValueType.INT32, "1"))
        assertEquals("12.500000", sandbox.readValue(0x104, MemoryValueType.FLOAT32))
        assertTrue(sandbox.search("", MemoryValueType.FLOAT32, CompareMode.UNCHANGED, "sandbox.physics").any { it.label == "move_speed" })
    }

    @Test
    fun memorySandboxByteWritesStayInsideTheirRegion() {
        val sandbox = MemorySandboxEngine()
        assertTrue(sandbox.writeValue(0x210, MemoryValueType.BYTES, "AA BB CC"))
        assertEquals("AA BB CC", sandbox.readValue(0x210, MemoryValueType.BYTES)?.split(" ")?.take(3)?.joinToString(" "))
        assertFalse(sandbox.writeValue(0x2FE, MemoryValueType.BYTES, "AA BB CC"))
        assertEquals("00", sandbox.readValue(0x2FF, MemoryValueType.BYTES))
    }

    @Test
    fun `ai provider rejects cleartext http endpoints`() {
        val client = AiProviderClient()
        assertFalse(client.isValidHttpsUrl("http://insecure.example.com/v1"))
        assertTrue(client.isValidHttpsUrl("https://api.openai.com/v1"))
    }
}
