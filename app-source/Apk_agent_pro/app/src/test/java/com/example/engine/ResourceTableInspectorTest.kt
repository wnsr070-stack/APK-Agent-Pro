package com.example.engine

import org.junit.Assert.*
import org.junit.Test

class ResourceTableInspectorTest {
    private fun u16(b: ByteArray, o: Int, v: Int) {
        b[o] = v.toByte(); b[o + 1] = (v ushr 8).toByte()
    }
    private fun u32(b: ByteArray, o: Int, v: Long) {
        repeat(4) { b[o + it] = (v ushr (it * 8)).toByte() }
    }
    private fun stringPool(strings: List<String>): ByteArray {
        val encoded = strings.map { value ->
            val bytes = value.toByteArray(Charsets.UTF_8)
            require(value.length < 0x80 && bytes.size < 0x80)
            byteArrayOf(value.length.toByte(), bytes.size.toByte()) + bytes + byteArrayOf(0)
        }
        val headerSize = 28
        val offsetsSize = strings.size * 4
        val stringsStart = headerSize + offsetsSize
        val body = encoded.fold(ByteArray(0)) { acc, next -> acc + next }
        val unaligned = stringsStart + body.size
        val size = (unaligned + 3) and -4
        val out = ByteArray(size)
        u16(out, 0, ResourceTableInspector.RES_STRING_POOL_TYPE)
        u16(out, 2, headerSize)
        u32(out, 4, size.toLong())
        u32(out, 8, strings.size.toLong())
        u32(out, 12, 0)
        u32(out, 16, 0x100)
        u32(out, 20, stringsStart.toLong())
        u32(out, 24, 0)
        var cursor = 0
        encoded.forEachIndexed { index, item ->
            u32(out, headerSize + index * 4, cursor.toLong())
            item.copyInto(out, stringsStart + cursor)
            cursor += item.size
        }
        return out
    }

    private fun validTable(valueType: Int = 0x03, valueData: Long = 0L, typeFlags: Int = 0): ByteArray {
        val globalPool = stringPool(listOf("Hello Resource Doctor"))
        val typePool = stringPool(listOf("string"))
        val keyPool = stringPool(listOf("app_name"))
        val typeSpec = ByteArray(20).also {
            u16(it, 0, ResourceTableInspector.RES_TABLE_TYPE_SPEC_TYPE)
            u16(it, 2, 16); u32(it, 4, 20); it[8] = 1
            u32(it, 12, 1); u32(it, 16, 0)
        }
        val typeChunk = ByteArray(44).also {
            u16(it, 0, ResourceTableInspector.RES_TABLE_TYPE_TYPE)
            u16(it, 2, 24); u32(it, 4, 44); it[8] = 1; it[9] = typeFlags.toByte()
            u32(it, 12, 1); u32(it, 16, 28); u32(it, 20, 4)
            u32(it, 24, 0)
            u16(it, 28, 8); u16(it, 30, 0); u32(it, 32, 0)
            u16(it, 36, 8); it[38] = 0; it[39] = valueType.toByte(); u32(it, 40, valueData)
        }
        val packageHeader = ByteArray(288)
        u16(packageHeader, 0, ResourceTableInspector.RES_TABLE_PACKAGE_TYPE)
        u16(packageHeader, 2, 288)
        val packageSize = 288 + typePool.size + keyPool.size + typeSpec.size + typeChunk.size
        u32(packageHeader, 4, packageSize.toLong())
        u32(packageHeader, 8, 0x7f)
        "com.sample.app".forEachIndexed { index, char -> u16(packageHeader, 12 + index * 2, char.code) }
        val typeOffset = 288
        val keyOffset = typeOffset + typePool.size
        u32(packageHeader, 268, typeOffset.toLong())
        u32(packageHeader, 276, keyOffset.toLong())
        val packageBytes = packageHeader + typePool + keyPool + typeSpec + typeChunk
        val total = 12 + globalPool.size + packageBytes.size
        val out = ByteArray(total)
        u16(out, 0, ResourceTableInspector.RES_TABLE_TYPE)
        u16(out, 2, 12); u32(out, 4, total.toLong()); u32(out, 8, 1)
        globalPool.copyInto(out, 12)
        packageBytes.copyInto(out, 12 + globalPool.size)
        return out
    }

    private val inspector = ResourceTableInspector()

    @Test fun decodesPackageAndStringResourceValue() {
        val result = inspector.inspect(validTable())
        assertTrue(result.errors.joinToString(), result.valid)
        assertEquals("com.sample.app", result.packages.single().name)
        assertEquals(1, result.typeSpecCount)
        assertEquals(1, result.typeCount)
        assertEquals(1, result.uniqueResourceCount)
        assertEquals("app_name", result.resources.single().entryName)
        assertEquals("string", result.resources.single().typeName)
        assertEquals("\"Hello Resource Doctor\"", result.resources.single().value)
    }

    @Test fun decodesReferenceValuesAndBuildsReferenceGraph() {
        val result = inspector.inspect(validTable(valueType = 0x01, valueData = 0x7f010000))
        assertTrue(result.errors.joinToString(), result.valid)
        assertEquals(1, result.references.size)
        assertEquals(0x7f010000L, result.references.single().toResourceId)
    }

    @Test fun decodesSparseAndOffset16EntryTables() {
        val sparse = inspector.inspect(validTable(typeFlags = 0x01))
        assertTrue(sparse.errors.joinToString(), sparse.valid)
        assertEquals("app_name", sparse.resources.single().entryName)
        val offset16 = inspector.inspect(validTable(typeFlags = 0x02))
        assertTrue(offset16.errors.joinToString(), offset16.valid)
        assertEquals("app_name", offset16.resources.single().entryName)
    }

    @Test fun rejectsWrongRootTypeAndMismatchedPackageCount() {
        assertFalse(inspector.inspect(validTable().also { u16(it, 0, 3) }).valid)
        val malformed = validTable().also { u32(it, 8, 2) }
        val result = inspector.inspect(malformed)
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("package count") })
    }

    @Test fun rejectsTruncatedAndOutOfParentChunks() {
        assertFalse(inspector.inspect(byteArrayOf(2, 0, 12)).valid)
        val result = inspector.inspect(validTable().also { u32(it, 16, 4096) })
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("beyond its parent") })
    }

    @Test fun rejectsDuplicatePackageIds() {
        val first = validTable()
        val secondPackageOffset = 12 + stringPool(listOf("Hello Resource Doctor")).size
        val packageBytes = first.copyOfRange(secondPackageOffset, first.size)
        val combined = ByteArray(12 + stringPool(listOf("Hello Resource Doctor")).size + packageBytes.size * 2)
        u16(combined, 0, ResourceTableInspector.RES_TABLE_TYPE)
        u16(combined, 2, 12)
        u32(combined, 4, combined.size.toLong())
        u32(combined, 8, 2)
        stringPool(listOf("Hello Resource Doctor")).copyInto(combined, 12)
        packageBytes.copyInto(combined, secondPackageOffset)
        packageBytes.copyInto(combined, secondPackageOffset + packageBytes.size)
        val result = inspector.inspect(combined)
        assertFalse(result.valid)
        assertTrue(result.errors.any { it.contains("Duplicate resource package ID") })
    }
}
