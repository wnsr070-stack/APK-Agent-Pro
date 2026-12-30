from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
src = root / "app/src/main/java/com/example"

def splice(path, start, end, replacement, label):
    data = path.read_text(encoding="utf-8")
    if data.count(start) != 1 or data.count(end) != 1:
        raise SystemExit(label + ": source anchor mismatch")
    a = data.index(start)
    b = data.index(end, a)
    if b <= a:
        raise SystemExit(label + ": invalid anchor order")
    path.write_text(data[:a] + replacement + data[b:], encoding="utf-8")

models = src / "domain/model/Models.kt"
data = models.read_text(encoding="utf-8")
old = """enum class CompareMode {
    EXACT,
    CHANGED,
    UNCHANGED,
    INCREASED,
    DECREASED
}"""
new = """enum class CompareMode {
    EXACT,
    FUZZY,
    CHANGED,
    UNCHANGED,
    INCREASED,
    DECREASED
}"""
if old in data:
    models.write_text(data.replace(old, new, 1), encoding="utf-8")
elif new not in data:
    raise SystemExit("CompareMode anchor mismatch")

engine = src / "engine/MemorySandboxEngine.kt"
search = r'''    fun search(
        query: String,
        valueType: MemoryValueType,
        compareMode: CompareMode,
        regionFilter: String? = null,
        refineFrom: List<MemoryCellResult>? = null,
        fuzzyTolerance: Double? = null
    ): List<MemoryCellResult> {
        val offsets = (refineFrom?.map { it.offset } ?: buildCandidateOffsets(valueType, regionFilter))
            .distinct().filter { validOffset(it, valueType, regionFilter) }
        val targetInt = if (valueType == MemoryValueType.INT32 && compareMode in setOf(CompareMode.EXACT, CompareMode.FUZZY)) query.trim().toIntOrNull() else null
        val targetFloat = if (valueType == MemoryValueType.FLOAT32 && compareMode in setOf(CompareMode.EXACT, CompareMode.FUZZY)) query.trim().toFloatOrNull() else null
        val targetDouble = if (valueType == MemoryValueType.DOUBLE64 && compareMode in setOf(CompareMode.EXACT, CompareMode.FUZZY)) query.trim().toDoubleOrNull() else null
        val targetBytes = if (valueType == MemoryValueType.BYTES && compareMode == CompareMode.EXACT) parseHexBytes(query) else null
        if (compareMode == CompareMode.EXACT || compareMode == CompareMode.FUZZY) {
            when (valueType) {
                MemoryValueType.INT32 -> if (targetInt == null) return emptyList()
                MemoryValueType.FLOAT32 -> if (targetFloat == null || !targetFloat.isFinite()) return emptyList()
                MemoryValueType.DOUBLE64 -> if (targetDouble == null || !targetDouble.isFinite()) return emptyList()
                MemoryValueType.BYTES -> if (targetBytes == null || targetBytes.isEmpty()) return emptyList()
            }
        }
        if (compareMode == CompareMode.FUZZY && valueType == MemoryValueType.BYTES) return emptyList()
        val tolerance = fuzzyTolerance?.takeIf { it.isFinite() && it >= 0.0 } ?: when (valueType) {
            MemoryValueType.INT32 -> 1.0
            MemoryValueType.FLOAT32 -> 0.05
            MemoryValueType.DOUBLE64 -> 0.0005
            MemoryValueType.BYTES -> 0.0
        }
        val results = mutableListOf<MemoryCellResult>()
        for (offset in offsets) {
            val matches = when (compareMode) {
                CompareMode.EXACT -> when (valueType) {
                    MemoryValueType.INT32 -> buffer.getInt(offset) == targetInt
                    MemoryValueType.FLOAT32 -> kotlin.math.abs(buffer.getFloat(offset) - targetFloat!!) < 0.000001f
                    MemoryValueType.DOUBLE64 -> kotlin.math.abs(buffer.getDouble(offset) - targetDouble!!) < 0.000000001
                    MemoryValueType.BYTES -> targetBytes != null && byteSpanValid(offset, targetBytes.size) && matchesBytesAt(offset, targetBytes)
                }
                CompareMode.FUZZY -> when (valueType) {
                    MemoryValueType.INT32 -> kotlin.math.abs(buffer.getInt(offset).toDouble() - targetInt!!.toDouble()) <= tolerance
                    MemoryValueType.FLOAT32 -> kotlin.math.abs(buffer.getFloat(offset).toDouble() - targetFloat!!.toDouble()) <= tolerance
                    MemoryValueType.DOUBLE64 -> kotlin.math.abs(buffer.getDouble(offset) - targetDouble!!) <= tolerance
                    MemoryValueType.BYTES -> false
                }
                CompareMode.CHANGED -> !sameValue(offset, valueType, previousSnapshot)
                CompareMode.UNCHANGED -> sameValue(offset, valueType, previousSnapshot)
                CompareMode.INCREASED -> compareToSnapshot(offset, valueType) > 0
                CompareMode.DECREASED -> compareToSnapshot(offset, valueType) < 0
            }
            if (matches) {
                results.add(cellAt(offset, valueType))
                if (results.size >= 120) break
            }
        }
        return results
    }

    fun writeValue(offset: Int, valueType: MemoryValueType, newValue: String): Boolean {
        val region = regionAt(offset) ?: return false
        val clean = newValue.trim()
        val bytes = if (valueType == MemoryValueType.BYTES) parseHexBytes(clean) else null
        if (valueType == MemoryValueType.BYTES) {
            if (bytes == null || bytes.isEmpty() || !byteSpanValid(offset, bytes.size)) return false
        } else {
            if (!validOffset(offset, valueType, region.name)) return false
            when (valueType) {
                MemoryValueType.INT32 -> if (clean.toIntOrNull() == null) return false
                MemoryValueType.FLOAT32 -> if (clean.toFloatOrNull()?.isFinite() != true) return false
                MemoryValueType.DOUBLE64 -> if (clean.toDoubleOrNull()?.isFinite() != true) return false
                MemoryValueType.BYTES -> Unit
            }
        }
        captureSnapshot()
        return runCatching {
            when (valueType) {
                MemoryValueType.INT32 -> buffer.putInt(offset, clean.toInt())
                MemoryValueType.FLOAT32 -> buffer.putFloat(offset, clean.toFloat())
                MemoryValueType.DOUBLE64 -> buffer.putDouble(offset, clean.toDouble())
                MemoryValueType.BYTES -> bytes!!.forEachIndexed { index, byte -> buffer.put(offset + index, byte) }
            }
            true
        }.getOrDefault(false)
    }

    fun readValue(offset: Int, valueType: MemoryValueType): String? {
        if (!validOffset(offset, valueType, null)) return null
        return runCatching { readRawValue(offset, valueType, buffer.array()) }.getOrNull()
    }

'''
splice(engine, "    fun search(\n", "    fun toggleWatch(offset: Int) {", search, "Memory search/write")

helpers = r'''    private fun regionAt(offset: Int): MemoryRegion? =
        regions.firstOrNull { offset >= it.startOffset && offset < it.startOffset + it.sizeBytes }

    private fun validOffset(offset: Int, type: MemoryValueType, regionFilter: String?): Boolean {
        if (offset < 0 || offset.toLong() + type.byteSize.toLong() > arenaSize.toLong()) return false
        if (type != MemoryValueType.BYTES && offset % type.byteSize != 0) return false
        val region = regionAt(offset) ?: return false
        if (regionFilter != null && region.name != regionFilter) return false
        return offset.toLong() + type.byteSize.toLong() <= (region.startOffset + region.sizeBytes).toLong()
    }

    private fun byteSpanValid(offset: Int, length: Int): Boolean {
        if (length <= 0 || offset < 0 || offset.toLong() + length.toLong() > arenaSize.toLong()) return false
        val region = regionAt(offset) ?: return false
        return offset.toLong() + length.toLong() <= (region.startOffset + region.sizeBytes).toLong()
    }

    private fun buildCandidateOffsets(type: MemoryValueType, regionFilter: String?): List<Int> {
        val step = if (type == MemoryValueType.BYTES) 1 else type.byteSize
        val result = mutableListOf<Int>()
        regions.filter { regionFilter == null || it.name == regionFilter }.forEach { region ->
            var offset = region.startOffset
            while (offset.toLong() + type.byteSize.toLong() <= (region.startOffset + region.sizeBytes).toLong()) {
                result.add(offset)
                offset += step
            }
        }
        return result
    }

    private fun cellAt(offset: Int, type: MemoryValueType): MemoryCellResult {
        return MemoryCellResult(
            addressHex = "0x%08X".format(java.util.Locale.US, baseAddress + offset),
            offset = offset,
            regionName = regionAt(offset)?.name ?: "unknown",
            valueType = type,
            currentValue = readRawValue(offset, type, buffer.array()),
            previousValue = readRawValue(offset, type, previousSnapshot),
            label = namedLabels[offset],
            isWatched = offset in watchedOffsets
        )
    }

    private fun readRawValue(offset: Int, type: MemoryValueType, bytes: ByteArray): String {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return when (type) {
            MemoryValueType.INT32 -> bb.getInt(offset).toString()
            MemoryValueType.FLOAT32 -> "%.6f".format(java.util.Locale.US, bb.getFloat(offset))
            MemoryValueType.DOUBLE64 -> "%.9f".format(java.util.Locale.US, bb.getDouble(offset))
            MemoryValueType.BYTES -> {
                val end = regionAt(offset)?.let { it.startOffset + it.sizeBytes } ?: offset
                val length = minOf(8, bytes.size - offset, end - offset)
                (0 until length).joinToString(" ") { "%02X".format(java.util.Locale.US, bytes[offset + it].toInt() and 0xFF) }
            }
        }
    }

    private fun sameValue(offset: Int, type: MemoryValueType, before: ByteArray): Boolean {
        val old = ByteBuffer.wrap(before).order(ByteOrder.LITTLE_ENDIAN)
        return when (type) {
            MemoryValueType.INT32 -> buffer.getInt(offset) == old.getInt(offset)
            MemoryValueType.FLOAT32 -> buffer.getFloat(offset).toBits() == old.getFloat(offset).toBits()
            MemoryValueType.DOUBLE64 -> buffer.getDouble(offset).toBits() == old.getDouble(offset).toBits()
            MemoryValueType.BYTES -> buffer.get(offset) == before[offset]
        }
    }

    private fun compareToSnapshot(offset: Int, type: MemoryValueType): Int {
        val old = ByteBuffer.wrap(previousSnapshot).order(ByteOrder.LITTLE_ENDIAN)
        return when (type) {
            MemoryValueType.INT32 -> buffer.getInt(offset).compareTo(old.getInt(offset))
            MemoryValueType.FLOAT32 -> {
                val current = buffer.getFloat(offset); val previous = old.getFloat(offset)
                if (!current.isFinite() || !previous.isFinite()) 0 else current.compareTo(previous)
            }
            MemoryValueType.DOUBLE64 -> {
                val current = buffer.getDouble(offset); val previous = old.getDouble(offset)
                if (!current.isFinite() || !previous.isFinite()) 0 else current.compareTo(previous)
            }
            MemoryValueType.BYTES -> (buffer.get(offset).toInt() and 0xFF).compareTo(old.get(offset).toInt() and 0xFF)
        }
    }

    private fun matchesBytesAt(offset: Int, pattern: ByteArray): Boolean {
        if (!byteSpanValid(offset, pattern.size)) return false
        return pattern.indices.all { buffer.get(offset + it) == pattern[it] }
    }

    private fun parseHexBytes(query: String): ByteArray? {
        val tokens = query.trim().replace("0x", "", true).split(Regex("[\\s,:-]+")).filter { it.isNotBlank() }
        if (tokens.isEmpty() || tokens.any { !it.matches(Regex("[0-9a-fA-F]{1,2}")) }) return null
        return runCatching { tokens.map { it.toInt(16).toByte() }.toByteArray() }.getOrNull()
    }

'''
data = engine.read_text(encoding="utf-8")
if "    private fun regionAt(offset: Int): MemoryRegion? =" in data:
    helper_start = "    private fun regionAt(offset: Int): MemoryRegion? ="
else:
    helper_start = "    private fun buildCandidateOffsets(type: MemoryValueType, regionFilter: String?): List<Int> {"
splice(engine, helper_start, "    private fun writeIntInternal(offset: Int, value: Int, label: String) {", helpers, "Memory typed helpers")

data = engine.read_text(encoding="utf-8")
for signature in (
    "    private fun regionAt(offset: Int): MemoryRegion? =",
    "    private fun validOffset(offset: Int, type: MemoryValueType, regionFilter: String?): Boolean {",
    "    private fun byteSpanValid(offset: Int, length: Int): Boolean {",
    "    private fun buildCandidateOffsets(type: MemoryValueType, regionFilter: String?): List<Int> {"
):
    if data.count(signature) != 1:
        raise SystemExit("Memory typed helper uniqueness failure: " + signature + " count=" + str(data.count(signature)))
engine.write_text(data, encoding="utf-8")

data = engine.read_text(encoding="utf-8")
old = """    fun captureSnapshot() {
        buffer.position(0)
        buffer.get(previousSnapshot, 0, arenaSize)
        buffer.position(0)
    }"""
new = """    fun captureSnapshot() {
        System.arraycopy(buffer.array(), 0, previousSnapshot, 0, arenaSize)
    }"""
if old in data:
    engine.write_text(data.replace(old, new, 1), encoding="utf-8")
elif new not in data:
    raise SystemExit("Snapshot anchor mismatch")

data = engine.read_text(encoding="utf-8")
old = """        val offsets = refineFrom?.map { it.offset } ?: buildCandidateOffsets(valueType, regionFilter)
        val results = mutableListOf<MemoryCellResult>()
        for (offset in offsets) {
            if (offset < 0 || offset + valueType.byteSize > arenaSize) continue"""
new = """        val offsets = (refineFrom?.map { it.offset } ?: buildCandidateOffsets(valueType, regionFilter))
            .distinct().filter { validOffset(it, valueType, regionFilter) }
        val results = mutableListOf<MemoryCellResult>()
        for (offset in offsets) {"""
if old in data:
    engine.write_text(data.replace(old, new, 1), encoding="utf-8")
elif "distinct().filter { validOffset(it, valueType, regionFilter) }" not in data:
    raise SystemExit("Range scan anchor mismatch")

data = engine.read_text(encoding="utf-8")
old = """    fun toggleWatch(offset: Int) {
        if (!watchedOffsets.add(offset)) watchedOffsets.remove(offset)
    }"""
new = """    fun toggleWatch(offset: Int) {
        val type = when {
            offset in 0x110..0x11F -> MemoryValueType.DOUBLE64
            offset in 0x100..0x10F -> MemoryValueType.FLOAT32
            offset == 0x200 -> MemoryValueType.BYTES
            else -> MemoryValueType.INT32
        }
        if (!validOffset(offset, type, null)) return
        if (!watchedOffsets.add(offset)) watchedOffsets.remove(offset)
    }"""
if old in data:
    engine.write_text(data.replace(old, new, 1), encoding="utf-8")
elif new not in data:
    raise SystemExit("Watch guard anchor mismatch")

tests = root / "app/src/test/java/com/example/ApkAgentUnitTest.kt"
data = tests.read_text(encoding="utf-8")
anchor = "    @Test\n    fun " + chr(96) + "ai provider rejects cleartext http endpoints" + chr(96) + "() {"
addition = r'''    @Test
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

'''
if "memorySandboxFuzzyAndTypedComparisonsUseRawValues" in data:
    print("Memory typed regression tests already present")
elif anchor in data:
    tests.write_text(data.replace(anchor, addition + anchor, 1), encoding="utf-8")
else:
    raise SystemExit("Memory test anchor mismatch")

print("MEMORY_LAB_OVERRIDE_APPLIED=true")
