from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
models = root / "app/src/main/java/com/example/domain/model/Models.kt"
engine = root / "app/src/main/java/com/example/engine/ApkAnalysisEngine.kt"
screen = root / "app/src/main/java/com/example/ui/screens/ApkAnalysisScreen.kt"
tests = root / "app/src/test/java/com/example/ApkAgentRobolectricTest.kt"

def replace_once(path, old, new, marker, label):
    data = path.read_text(encoding="utf-8")
    if marker in data:
        print("DEX_INTEGRITY_ALREADY_APPLIED=" + label)
        return
    count = data.count(old)
    if count != 1:
        raise SystemExit(label + ": expected one anchor, found " + str(count))
    path.write_text(data.replace(old, new, 1), encoding="utf-8")
    print("DEX_INTEGRITY_PATCHED=" + label)

replace_once(models, "    val endianTag: String\n)", """    val endianTag: String,
    val actualSizeBytes: Long = -1L,
    val declaredSizeMatchesEntry: Boolean = true,
    val tableOffsetsValid: Boolean = true,
    val dataSectionValid: Boolean = true,
    val integrityStatus: String = "HEADER_ONLY"
)""", "val actualSizeBytes: Long", "dex-integrity-model")

replace_once(engine, "dexFiles.add(parseDexHeader(e.name, header))",
             "dexFiles.add(parseDexHeader(e.name, header, e.size))",
             "parseDexHeader(e.name, header, e.size)", "dex-entry-size")

old_parser = """    internal fun parseDexHeader(fileName: String, header: ByteArray): DexInfo {
        if (header.size < 112) {
            return DexInfo(fileName, "truncated", 0, 0, 0, 0, 0, 0, 0, 0, false, "unknown")
        }
        val magic = String(header.copyOfRange(0, 8), Charsets.US_ASCII)
        val isValid = magic.startsWith("dex\\n") && header[7] == 0.toByte()
        val version = magic.removePrefix("dex\\n").trim('\\u0000')
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val fileSize = bb.getInt(32)
        val headerSize = bb.getInt(36)
        val endian = bb.getInt(40)
        val endianTag = if (endian == 0x12345678) "LITTLE_ENDIAN" else "0x%08X".format(endian)
        val stringIds = bb.getInt(56)
        val typeIds = bb.getInt(64)
        val protoIds = bb.getInt(72)
        val fieldIds = bb.getInt(80)
        val methodIds = bb.getInt(88)
        val classDefs = bb.getInt(96)
        return DexInfo(
            fileName = fileName,
            magicVersion = version.ifBlank { "invalid" },
            fileSize = fileSize,
            headerSize = headerSize,
            stringIdsSize = stringIds,
            typeIdsSize = typeIds,
            protoIdsSize = protoIds,
            fieldIdsSize = fieldIds,
            methodIdsSize = methodIds,
            classDefsSize = classDefs,
            isValid = isValid && headerSize == 112,
            endianTag = endianTag
        )
    }

"""
new_parser = """    internal fun parseDexHeader(
        fileName: String,
        header: ByteArray,
        actualSizeBytes: Long = -1L
    ): DexInfo {
        if (header.size < 112) {
            return DexInfo(fileName, "truncated", 0, 0, 0, 0, 0, 0, 0, 0, false, "unknown",
                actualSizeBytes = actualSizeBytes, integrityStatus = "TRUNCATED_HEADER")
        }
        val magic = String(header.copyOfRange(0, 8), Charsets.US_ASCII)
        val magicValid = magic.startsWith("dex\\n") && header[7] == 0.toByte()
        val version = magic.removePrefix("dex\\n").trim('\\u0000')
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val fileSize = bb.getInt(32)
        val headerSize = bb.getInt(36)
        val endian = bb.getInt(40)
        val endianTag = if (endian == 0x12345678) "LITTLE_ENDIAN" else "0x%08X".format(endian)
        val stringIds = bb.getInt(56)
        val stringOff = Integer.toUnsignedLong(bb.getInt(60))
        val typeIds = bb.getInt(64)
        val typeOff = Integer.toUnsignedLong(bb.getInt(68))
        val protoIds = bb.getInt(72)
        val protoOff = Integer.toUnsignedLong(bb.getInt(76))
        val fieldIds = bb.getInt(80)
        val fieldOff = Integer.toUnsignedLong(bb.getInt(84))
        val methodIds = bb.getInt(88)
        val methodOff = Integer.toUnsignedLong(bb.getInt(92))
        val classDefs = bb.getInt(96)
        val classOff = Integer.toUnsignedLong(bb.getInt(100))
        val dataSize = Integer.toUnsignedLong(bb.getInt(104))
        val dataOff = Integer.toUnsignedLong(bb.getInt(108))
        val declaredSize = Integer.toUnsignedLong(fileSize)
        fun tableValid(count: Int, offset: Long, itemWidth: Long): Boolean {
            if (count < 0) return false
            if (count == 0) return offset == 0L || offset <= declaredSize
            return offset >= 112L && offset + count.toLong() * itemWidth <= declaredSize
        }
        val tableOffsetsValid =
            tableValid(stringIds, stringOff, 4L) &&
            tableValid(typeIds, typeOff, 4L) &&
            tableValid(protoIds, protoOff, 12L) &&
            tableValid(fieldIds, fieldOff, 8L) &&
            tableValid(methodIds, methodOff, 8L) &&
            tableValid(classDefs, classOff, 32L)
        val dataSectionValid = dataSize == 0L ||
            (dataOff >= 112L && dataOff + dataSize <= declaredSize)
        val declaredSizeMatchesEntry = actualSizeBytes < 0L || declaredSize == actualSizeBytes
        val valid = magicValid && headerSize == 112 && endian == 0x12345678 &&
            declaredSize >= 112L && tableOffsetsValid && dataSectionValid && declaredSizeMatchesEntry
        val status = when {
            !magicValid -> "INVALID_MAGIC"
            headerSize != 112 -> "INVALID_HEADER_SIZE"
            endian != 0x12345678 -> "INVALID_ENDIAN_TAG"
            !declaredSizeMatchesEntry -> "ENTRY_SIZE_MISMATCH"
            !tableOffsetsValid -> "TABLE_BOUNDS_INVALID"
            !dataSectionValid -> "DATA_SECTION_INVALID"
            declaredSize < 112L -> "DECLARED_SIZE_INVALID"
            else -> "STRUCTURE_VALID"
        }
        return DexInfo(
            fileName = fileName,
            magicVersion = version.ifBlank { "invalid" },
            fileSize = fileSize,
            headerSize = headerSize,
            stringIdsSize = stringIds,
            typeIdsSize = typeIds,
            protoIdsSize = protoIds,
            fieldIdsSize = fieldIds,
            methodIdsSize = methodIds,
            classDefsSize = classDefs,
            isValid = valid,
            endianTag = endianTag,
            actualSizeBytes = actualSizeBytes,
            declaredSizeMatchesEntry = declaredSizeMatchesEntry,
            tableOffsetsValid = tableOffsetsValid,
            dataSectionValid = dataSectionValid,
            integrityStatus = status
        )
    }

"""
replace_once(engine, old_parser, new_parser, "integrityStatus = status", "dex-structural-parser")

replace_once(screen,
"""                                        text = "${d.fileName} • DEX v${d.magicVersion} (${if (d.isValid) "VALID" else "INVALID"})\\nStrings: ${d.stringIdsSize} | Classes: ${d.classDefsSize} | Methods: ${d.methodIdsSize}", """,
"""                                        text = "${d.fileName} • DEX v${d.magicVersion} (${if (d.isValid) "VALID" else d.integrityStatus})\\nStrings: ${d.stringIdsSize} | Classes: ${d.classDefsSize} | Methods: ${d.methodIdsSize}\\nSize match: ${d.declaredSizeMatchesEntry} | Tables: ${d.tableOffsetsValid} | Data: ${d.dataSectionValid}", """,
"d.integrityStatus", "dex-integrity-ui")

replace_once(tests,
"""        dbb.putInt(56, 120)
        dbb.putInt(96, 15)""",
"""        dbb.putInt(56, 120)
        dbb.putInt(60, 112)
        dbb.putInt(96, 15)
        dbb.putInt(100, 592)""",
"dbb.putInt(100, 592)", "valid-dex-table-offset-fixture")

replace_once(tests,
"""    @Test
    fun `secure key storage masks saved api keys`() {""",
"""    @Test
    fun dexHeaderRejectsEntrySizeMismatchAndOutOfBoundsTables() {
        val header = ByteArray(112)
        "dex\\n039\\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 0)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(32, 2048)
        bb.putInt(36, 112)
        bb.putInt(40, 0x12345678)
        bb.putInt(56, 2)
        bb.putInt(60, 2000)
        val mismatch = apkEngine.parseDexHeader("classes.dex", header, 1024L)
        assertFalse(mismatch.isValid)
        assertFalse(mismatch.declaredSizeMatchesEntry)
        assertEquals("ENTRY_SIZE_MISMATCH", mismatch.integrityStatus)
        val badTable = apkEngine.parseDexHeader("classes.dex", header, 2048L)
        assertFalse(badTable.isValid)
        assertFalse(badTable.tableOffsetsValid)
        assertEquals("TABLE_BOUNDS_INVALID", badTable.integrityStatus)
    }

    @Test
    fun `secure key storage masks saved api keys`() {""",
"fun dexHeaderRejectsEntrySizeMismatchAndOutOfBoundsTables", "dex-integrity-regression-test")

print("APK_DEX_STRUCTURAL_INTEGRITY_APPLIED=true")
