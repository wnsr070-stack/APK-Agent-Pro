package com.example.engine

import com.example.core.HashUtils
import com.example.domain.model.CompareMode
import com.example.domain.model.MemoryCellResult
import com.example.domain.model.MemoryRegion
import com.example.domain.model.MemoryValueType
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Authorized In-App Memory Sandbox Engine.
 * Operates exclusively on a real 4KB ByteBuffer arena owned by APK Agent Pro itself,
 * respecting the Android Sandbox. Never accesses or modifies third-party process memory.
 */
class MemorySandboxEngine {

    private val arenaSize = 4096
    private val baseAddress = 0x000A1000
    private val buffer: ByteBuffer = ByteBuffer.allocate(arenaSize).order(ByteOrder.LITTLE_ENDIAN)
    private val previousSnapshot = ByteArray(arenaSize)
    private val watchedOffsets = mutableSetOf<Int>()
    private val namedLabels = mutableMapOf<Int, String>()

    val regions: List<MemoryRegion> = listOf(
        MemoryRegion("sandbox.player", 0x000, 256, "rw-", "Demo app state variables (HP, Coins, Score, Level)"),
        MemoryRegion("sandbox.physics", 0x100, 256, "rw-", "Float/Double test telemetry (Speed, Gravity, X, Y)"),
        MemoryRegion("sandbox.flags", 0x200, 256, "rw-", "Feature toggles & byte array pattern signatures"),
        MemoryRegion("sandbox.scratch", 0x300, 3328, "rw-", "General scratch memory for controlled value testing")
    )

    init {
        resetArena()
    }

    fun resetArena() {
        for (i in 0 until arenaSize) buffer.put(i, 0)
        watchedOffsets.clear()
        namedLabels.clear()

        // Seed realistic authorized test variables
        writeIntInternal(0x000, 100, "player_hp")
        writeIntInternal(0x004, 100, "player_max_hp")
        writeIntInternal(0x008, 2500, "player_coins")
        writeIntInternal(0x00C, 42, "player_level")
        writeIntInternal(0x010, 9850, "session_score")
        writeIntInternal(0x014, 3, "lives_remaining")
        writeIntInternal(0x018, 2500, "bonus_cache_copy")

        writeFloatInternal(0x100, 9.81f, "gravity_mps2")
        writeFloatInternal(0x104, 12.5f, "move_speed")
        writeFloatInternal(0x108, 128.75f, "pos_x")
        writeFloatInternal(0x10C, 64.25f, "pos_y")
        writeDoubleInternal(0x110, 3.1415926535, "pi_constant")
        writeDoubleInternal(0x118, 99.95, "accuracy_ratio")

        // Byte array signature pattern in flags region
        val sig = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte(), 0x01, 0x02, 0x03, 0x04)
        for (i in sig.indices) buffer.put(0x200 + i, sig[i])
        namedLabels[0x200] = "test_signature_bytes"
        namedLabels[0x210] = "debug_flag_byte"
        buffer.put(0x210, 1)

        watchedOffsets.addAll(listOf(0x000, 0x008, 0x104))
        captureSnapshot()
    }

    fun captureSnapshot() {
        System.arraycopy(buffer.array(), 0, previousSnapshot, 0, arenaSize)
    }

    fun simulateTickMutation() {
        captureSnapshot()
        val hp = buffer.getInt(0x000)
        buffer.putInt(0x000, if (hp > 15) hp - 5 else 100)
        val coins = buffer.getInt(0x008)
        buffer.putInt(0x008, coins + 25)
        val score = buffer.getInt(0x010)
        buffer.putInt(0x010, score + 120)
        val speed = buffer.getFloat(0x104)
        buffer.putFloat(0x104, speed + 0.5f)
    }

    fun search(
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

    fun toggleWatch(offset: Int) {
        val type = when {
            offset in 0x110..0x11F -> MemoryValueType.DOUBLE64
            offset in 0x100..0x10F -> MemoryValueType.FLOAT32
            offset == 0x200 -> MemoryValueType.BYTES
            else -> MemoryValueType.INT32
        }
        if (!validOffset(offset, type, null)) return
        if (!watchedOffsets.add(offset)) watchedOffsets.remove(offset)
    }

    fun getWatchedCells(): List<MemoryCellResult> {
        return watchedOffsets.sorted().map { offset ->
            val type = when {
                offset in 0x110..0x11F -> MemoryValueType.DOUBLE64
                offset in 0x100..0x10F -> MemoryValueType.FLOAT32
                offset == 0x200 -> MemoryValueType.BYTES
                else -> MemoryValueType.INT32
            }
            cellAt(offset, type)
        }
    }

    fun hexDumpRegion(region: MemoryRegion, maxBytes: Int = 192): String {
        val len = minOf(region.sizeBytes, maxBytes, arenaSize - region.startOffset)
        val slice = ByteArray(len)
        for (i in 0 until len) slice[i] = buffer.get(region.startOffset + i)
        return HashUtils.formatHexDump(slice, maxBytes = len, baseOffset = baseAddress + region.startOffset)
    }

    private fun regionAt(offset: Int): MemoryRegion? =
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

    private fun writeIntInternal(offset: Int, value: Int, label: String) {
        buffer.putInt(offset, value)
        namedLabels[offset] = label
    }

    private fun writeFloatInternal(offset: Int, value: Float, label: String) {
        buffer.putFloat(offset, value)
        namedLabels[offset] = label
    }

    private fun writeDoubleInternal(offset: Int, value: Double, label: String) {
        buffer.putDouble(offset, value)
        namedLabels[offset] = label
    }

    /**
     * Section 14 (HOST_ANDROID_PROCESS): Reads APK Agent Pro's OWN `/proc/self/maps`
     * strictly within its own UID sandbox. Never accesses third-party process memory.
     */
    fun readOwnProcessMaps(maxLines: Int = 80): List<String> = runCatching {
        val mapsFile = java.io.File("/proc/self/maps")
        if (!mapsFile.exists() || !mapsFile.canRead()) {
            listOf("Permission restricted: /proc/self/maps unreadable in this runtime.")
        } else {
            mapsFile.useLines { seq -> seq.take(maxLines).toList() }
        }
    }.getOrElse {
        listOf("Unable to read /proc/self/maps: ${it.localizedMessage}")
    }

    /**
     * Parses real `/proc/self/maps` lines into structured entries with optional permission/path filter.
     */
    fun readParsedOwnProcessMaps(
        permFilter: String? = null,
        nameFilter: String? = null,
        maxEntries: Int = 120
    ): List<ProcessMapEntry> {
        val raw = readOwnProcessMaps(maxLines = 400)
        val regex = Regex("""^([0-9a-fA-F]+)-([0-9a-fA-F]+)\s+([rwxps-]+)\s+([0-9a-fA-F]+)\s+(\S+)\s+(\d+)\s*(.*)$""")
        return raw.mapNotNull { line ->
            val m = regex.matchEntire(line.trim()) ?: return@mapNotNull null
            val entry = ProcessMapEntry(
                startAddr = "0x${m.groupValues[1]}",
                endAddr = "0x${m.groupValues[2]}",
                permissions = m.groupValues[3],
                offset = "0x${m.groupValues[4]}",
                device = m.groupValues[5],
                inode = m.groupValues[6],
                pathname = m.groupValues[7].trim().ifBlank { "[anonymous]" }
            )
            val permOk = permFilter.isNullOrBlank() || entry.permissions.contains(permFilter, ignoreCase = true)
            val nameOk = nameFilter.isNullOrBlank() || entry.pathname.contains(nameFilter, ignoreCase = true)
            if (permOk && nameOk) entry else null
        }.take(maxEntries)
    }

    /**
     * Reads real own-process telemetry from `/proc/self/status` and JVM Runtime heap.
     */
    fun readOwnProcessTelemetry(): OwnProcessTelemetry {
        val map = mutableMapOf<String, String>()
        runCatching {
            val statusFile = java.io.File("/proc/self/status")
            if (statusFile.exists() && statusFile.canRead()) {
                statusFile.useLines { lines ->
                    lines.forEach { line ->
                        val idx = line.indexOf(':')
                        if (idx > 0) {
                            map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                        }
                    }
                }
            }
        }
        val rt = Runtime.getRuntime()
        val totalMb = rt.totalMemory() / (1024L * 1024L)
        val freeMb = rt.freeMemory() / (1024L * 1024L)
        val maxMb = rt.maxMemory() / (1024L * 1024L)
        return OwnProcessTelemetry(
            pid = map["Pid"] ?: "unknown",
            uid = map["Uid"]?.substringBefore('\t')?.substringBefore(' ') ?: "unknown",
            tracerPid = map["TracerPid"] ?: "unknown",
            threads = map["Threads"] ?: "unknown",
            vmRss = map["VmRSS"] ?: "unavailable",
            vmSize = map["VmSize"] ?: "unavailable",
            heapUsedMb = (totalMb - freeMb).coerceAtLeast(0L),
            heapTotalMb = totalMb,
            heapMaxMb = maxMb
        )
    }

    // ---- Named Snapshots ----
    private val namedSnapshots = linkedMapOf<String, MemorySnapshot>()

    fun captureNamedSnapshot(label: String): MemorySnapshot {
        val clean = label.trim().ifBlank { "snap_${namedSnapshots.size + 1}" }
        val copy = ByteArray(arenaSize)
        buffer.position(0)
        buffer.get(copy, 0, arenaSize)
        buffer.position(0)
        val snap = MemorySnapshot(
            id = "snap_${System.currentTimeMillis()}_${namedSnapshots.size + 1}",
            label = clean,
            timestamp = System.currentTimeMillis(),
            sizeBytes = arenaSize,
            sha256 = HashUtils.sha256(copy),
            bytes = copy
        )
        namedSnapshots[snap.id] = snap
        // Also update active comparison snapshot
        System.arraycopy(copy, 0, previousSnapshot, 0, arenaSize)
        return snap
    }

    fun listSnapshots(): List<MemorySnapshot> = namedSnapshots.values.toList().reversed()

    fun deleteSnapshot(snapshotId: String): Boolean = namedSnapshots.remove(snapshotId) != null

    fun compareCurrentAgainstSnapshot(snapshotId: String): List<MemoryDiffEntry> {
        val snap = namedSnapshots[snapshotId] ?: return emptyList()
        return diffBuffers(snap.bytes, buffer.array())
    }

    fun compareSnapshots(baseSnapshotId: String, targetSnapshotId: String): List<MemoryDiffEntry> {
        val a = namedSnapshots[baseSnapshotId] ?: return emptyList()
        val b = namedSnapshots[targetSnapshotId] ?: return emptyList()
        return diffBuffers(a.bytes, b.bytes)
    }

    private fun diffBuffers(beforeBytes: ByteArray, afterBytes: ByteArray): List<MemoryDiffEntry> {
        val beforeBb = ByteBuffer.wrap(beforeBytes).order(ByteOrder.LITTLE_ENDIAN)
        val afterBb = ByteBuffer.wrap(afterBytes).order(ByteOrder.LITTLE_ENDIAN)
        val diffs = mutableListOf<MemoryDiffEntry>()
        var off = 0
        while (off + 4 <= arenaSize) {
            val prev = beforeBb.getInt(off)
            val cur = afterBb.getInt(off)
            if (cur != prev) {
                diffs.add(
                    MemoryDiffEntry(
                        addressHex = "0x%08X".format(baseAddress + off),
                        offset = off,
                        label = namedLabels[off],
                        beforeInt32 = prev,
                        afterInt32 = cur,
                        afterUint32 = cur.toLong() and 0xFFFF_FFFFL,
                        delta = cur.toLong() - prev.toLong()
                    )
                )
            }
            off += 4
        }
        return diffs
    }

    /**
     * Explicit gate for authorized guest-process access.
     * NEVER simulates reading another Android process.
     */
    fun checkGuestProcessAccess(): GuestOperationResult {
        return VirtualLabController.backend.verifyGuestRoot()
    }

    /**
     * Value-range scanning (inclusive min..max) on the INTERNAL_TEST_BUFFER arena.
     */
    fun searchRange(
        minValue: Double,
        maxValue: Double,
        valueType: MemoryValueType,
        regionFilter: String? = null,
        refineFrom: List<MemoryCellResult>? = null
    ): List<MemoryCellResult> {
        if (valueType == MemoryValueType.BYTES) return emptyList()
        val low = minOf(minValue, maxValue)
        val high = maxOf(minValue, maxValue)
        val offsets = (refineFrom?.map { it.offset } ?: buildCandidateOffsets(valueType, regionFilter))
            .distinct().filter { validOffset(it, valueType, regionFilter) }
        val results = mutableListOf<MemoryCellResult>()
        for (offset in offsets) {
            val numeric = when (valueType) {
                MemoryValueType.INT32 -> buffer.getInt(offset).toDouble()
                MemoryValueType.FLOAT32 -> buffer.getFloat(offset).toDouble()
                MemoryValueType.DOUBLE64 -> buffer.getDouble(offset)
                MemoryValueType.BYTES -> 0.0
            }
            if (numeric in low..high) {
                results.add(cellAt(offset, valueType))
                if (results.size >= 120) break
            }
        }
        return results
    }

    /**
     * Unsigned 32-bit interpretation helper for Int32 offsets inside INTERNAL_TEST_BUFFER.
     */
    fun readUnsignedInt32(offset: Int): Long? {
        if (offset < 0 || offset + 4 > arenaSize) return null
        return buffer.getInt(offset).toLong() and 0xFFFF_FFFFL
    }

    /**
     * Generates a before-and-after snapshot diff report across the 4KB INTERNAL_TEST_BUFFER.
     */
    fun compareWithSnapshotReport(): String {
        val diffs = diffBuffers(previousSnapshot, buffer.array())
        return if (diffs.isEmpty()) {
            "[INTERNAL_TEST_BUFFER] Snapshot diff: 0 changed 32-bit words."
        } else {
            "[INTERNAL_TEST_BUFFER] Snapshot diff (${diffs.size} changed words):\n" +
                diffs.take(40).joinToString("\n") { d ->
                    val lbl = d.label?.let { " ($it)" } ?: ""
                    "${d.addressHex}$lbl: prev=${d.beforeInt32} -> cur=${d.afterInt32} (Δ=${if (d.delta >= 0) "+" else ""}${d.delta}, uint32=${d.afterUint32})"
                }
        }
    }
}

data class ProcessMapEntry(
    val startAddr: String,
    val endAddr: String,
    val permissions: String,
    val offset: String,
    val device: String,
    val inode: String,
    val pathname: String
)

data class OwnProcessTelemetry(
    val pid: String,
    val uid: String,
    val tracerPid: String,
    val threads: String,
    val vmRss: String,
    val vmSize: String,
    val heapUsedMb: Long,
    val heapTotalMb: Long,
    val heapMaxMb: Long
)

data class MemorySnapshot(
    val id: String,
    val label: String,
    val timestamp: Long,
    val sizeBytes: Int,
    val sha256: String,
    val bytes: ByteArray
)

data class MemoryDiffEntry(
    val addressHex: String,
    val offset: Int,
    val label: String?,
    val beforeInt32: Int,
    val afterInt32: Int,
    val afterUint32: Long,
    val delta: Long
)

