package com.example.engine

/** Package metadata decoded from a binary Android resource table. */
data class ResourcePackageInfo(val packageId: Long, val name: String)

data class ResourceChunkInfo(val type: Int, val offset: Int, val headerSize: Int, val size: Int)

data class ResourceEntryInfo(
    val resourceId: Long,
    val packageId: Long,
    val typeId: Int,
    val entryIndex: Long,
    val packageName: String,
    val typeName: String,
    val entryName: String,
    val configuration: String,
    val dataType: Int,
    val value: String,
    val isComplex: Boolean = false
)

data class ResourceReferenceInfo(
    val fromResourceId: Long,
    val toResourceId: Long,
    val kind: String
)

data class ResourceTableInspection(
    val valid: Boolean,
    val declaredPackageCount: Long?,
    val packages: List<ResourcePackageInfo>,
    val chunks: List<ResourceChunkInfo>,
    val errors: List<String>,
    val warnings: List<String>,
    val resources: List<ResourceEntryInfo> = emptyList(),
    val references: List<ResourceReferenceInfo> = emptyList(),
    val stringCount: Int = 0,
    val typeSpecCount: Int = 0,
    val typeCount: Int = 0
) {
    val uniqueResourceCount: Int get() = resources.map { it.resourceId }.distinct().size
}

/**
 * Bounded decoder for Android's compiled resources.arsc table. It validates chunk boundaries,
 * decodes global/type/key string pools, type specifications, configurations, simple values,
 * complex map values and resource references. It never modifies the APK.
 */
class ResourceTableInspector {
    companion object {
        const val RES_TABLE_TYPE = 0x0002
        const val RES_STRING_POOL_TYPE = 0x0001
        const val RES_TABLE_PACKAGE_TYPE = 0x0200
        const val RES_TABLE_TYPE_TYPE = 0x0201
        const val RES_TABLE_TYPE_SPEC_TYPE = 0x0202
        const val RES_TABLE_LIBRARY_TYPE = 0x0203
        const val RES_TABLE_OVERLAYABLE_TYPE = 0x0204
        const val RES_TABLE_OVERLAYABLE_POLICY_TYPE = 0x0205
        const val RES_TABLE_STAGED_ALIAS_TYPE = 0x0206
        const val MAX_TABLE_BYTES = 64 * 1024 * 1024
        private const val NO_ENTRY = 0xffffffffL
        private const val ENTRY_FLAG_COMPLEX = 0x0001
        private const val TYPE_NULL = 0x00
        private const val TYPE_REFERENCE = 0x01
        private const val TYPE_ATTRIBUTE = 0x02
        private const val TYPE_STRING = 0x03
        private const val TYPE_DYNAMIC_REFERENCE = 0x07
        private const val TYPE_DYNAMIC_ATTRIBUTE = 0x08
        private const val TYPE_FLAG_SPARSE = 0x01
        private const val TYPE_FLAG_OFFSET16 = 0x02
        private const val TYPE_FLOAT = 0x04
        private const val TYPE_DIMENSION = 0x05
        private const val TYPE_FRACTION = 0x06
        private const val TYPE_INT_DEC = 0x10
        private const val TYPE_INT_HEX = 0x11
        private const val TYPE_INT_BOOLEAN = 0x12
        private const val TYPE_FIRST_COLOR_INT = 0x1c
        private const val TYPE_LAST_COLOR_INT = 0x1f
    }

    private data class ChunkHeader(val type: Int, val headerSize: Int, val size: Int)
    private data class StringPool(val strings: List<String>)
    private data class TypeSpec(val typeId: Int, val entryCount: Long)
    private data class ValueResult(val text: String, val reference: Long?, val kind: String?)

    fun inspect(bytes: ByteArray): ResourceTableInspection {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val chunks = mutableListOf<ResourceChunkInfo>()
        val packages = mutableListOf<ResourcePackageInfo>()
        val resources = mutableListOf<ResourceEntryInfo>()
        val references = mutableListOf<ResourceReferenceInfo>()
        if (bytes.size < 12) return result(null, packages, chunks, errors = listOf("Resource table is shorter than its 12-byte header."), warnings = warnings)
        if (bytes.size > MAX_TABLE_BYTES) return result(null, packages, chunks, errors = listOf("Resource table exceeds the 64 MiB inspection limit."), warnings = warnings)

        val root = readHeader(bytes, 0, bytes.size, errors)
            ?: return result(null, packages, chunks, errors, warnings)
        if (root.type != RES_TABLE_TYPE) errors += "Root chunk is not RES_TABLE_TYPE."
        if (root.headerSize < 12) errors += "Resource table header is smaller than 12 bytes."
        if (root.size != bytes.size) errors += "Declared resource table size does not match input length."
        if (errors.isNotEmpty()) return result(null, packages, chunks, errors, warnings)

        val declaredPackages = u32(bytes, 8)
        var globalStrings = emptyList<String>()
        val packageChunks = mutableListOf<Pair<Int, ChunkHeader>>()
        var cursor = root.headerSize
        while (cursor < root.size) {
            val child = readHeader(bytes, cursor, root.size, errors) ?: break
            chunks += ResourceChunkInfo(child.type, cursor, child.headerSize, child.size)
            when (child.type) {
                RES_STRING_POOL_TYPE -> {
                    val pool = parseStringPool(bytes, cursor, child, errors)
                    if (pool != null) globalStrings = pool.strings
                }
                RES_TABLE_PACKAGE_TYPE -> packageChunks += cursor to child
                else -> if (child.type !in setOf(0x0180, 0x0181)) warnings += "Unknown top-level resource chunk 0x${child.type.toString(16)} at offset $cursor."
            }
            cursor += child.size
        }
        if (cursor != root.size) errors += "Top-level chunks do not end exactly at the resource table boundary."

        if (chunks.count { it.type == RES_STRING_POOL_TYPE } > 1) errors += "Multiple global string-pool chunks were found."
        val seenPackageIds = mutableSetOf<Long>()
        packageChunks.forEach { (packageOffset, packageHeader) ->
            if (packageHeader.headerSize < 288) {
                errors += "Package chunk at $packageOffset has an undersized header."
                return@forEach
            }
            val packageId = u32(bytes, packageOffset + 8)
            val packageName = decodePackageName(bytes, packageOffset + 12)
            packages += ResourcePackageInfo(packageId, packageName)
            if (packageId !in 1L..255L) errors += "Package $packageName has an invalid resource package ID $packageId."
            if (packageName.isBlank()) errors += "Package at offset $packageOffset has an empty package name."
            if (!seenPackageIds.add(packageId)) errors += "Duplicate resource package ID 0x${packageId.toString(16)} detected."
            parsePackage(bytes, packageOffset, packageHeader, packageId, packageName, globalStrings, chunks, resources, references, errors, warnings)
        }

        if (declaredPackages != packages.size.toLong()) {
            errors += "Declared package count $declaredPackages does not match parsed package chunks ${packages.size}."
        }
        if (packages.isEmpty()) warnings += "No package chunks were found; this table may be incomplete."
        if (globalStrings.isEmpty()) warnings += "The global value string pool is missing or empty."

        val knownIds = resources.mapTo(mutableSetOf()) { it.resourceId }
        val unresolved = references.filter { it.toResourceId !in knownIds && (it.toResourceId ushr 24) in packages.map { p -> p.packageId } }
        if (unresolved.isNotEmpty()) warnings += "${unresolved.size} references point to resource IDs not decoded from this table."

        return ResourceTableInspection(
            valid = errors.isEmpty(), declaredPackageCount = declaredPackages,
            packages = packages.toList(), chunks = chunks.toList(), errors = errors.toList(), warnings = warnings.toList(),
            resources = resources.toList(), references = references.toList(), stringCount = globalStrings.size,
            typeSpecCount = chunks.count { it.type == RES_TABLE_TYPE_SPEC_TYPE },
            typeCount = chunks.count { it.type == RES_TABLE_TYPE_TYPE }
        )
    }

    private fun parsePackage(
        data: ByteArray, packageOffset: Int, pkg: ChunkHeader, packageId: Long, packageName: String,
        globalStrings: List<String>, chunks: MutableList<ResourceChunkInfo>, resources: MutableList<ResourceEntryInfo>,
        references: MutableList<ResourceReferenceInfo>, errors: MutableList<String>, warnings: MutableList<String>
    ) {
        val typeStringsOffset = u32(data, packageOffset + 268)
        val keyStringsOffset = u32(data, packageOffset + 276)
        val typeIdOffset = if (pkg.headerSize >= 288) u32(data, packageOffset + 284).toInt() else 0
        if (typeStringsOffset == 0L || typeStringsOffset >= pkg.size.toLong()) errors += "Package $packageName has an invalid type-string pool offset."
        if (keyStringsOffset == 0L || keyStringsOffset >= pkg.size.toLong()) errors += "Package $packageName has an invalid key-string pool offset."
        if (typeStringsOffset == keyStringsOffset) errors += "Package $packageName reuses the same offset for type and key string pools."
        val packageEnd = packageOffset + pkg.size
        var typePool: List<String> = emptyList()
        var keyPool: List<String> = emptyList()
        val typeSpecs = mutableMapOf<Int, TypeSpec>()
        val typeChunks = mutableListOf<Pair<Int, ChunkHeader>>()
        var cursor = packageOffset + pkg.headerSize
        while (cursor < packageEnd) {
            val child = readHeader(data, cursor, packageEnd, errors) ?: return
            chunks += ResourceChunkInfo(child.type, cursor, child.headerSize, child.size)
            when (child.type) {
                RES_STRING_POOL_TYPE -> {
                    val pool = parseStringPool(data, cursor, child, errors)
                    if (pool != null) {
                        when ((cursor - packageOffset).toLong()) {
                            typeStringsOffset -> {
                                if (typePool.isNotEmpty()) errors += "Package $packageName contains duplicate type-string pools."
                                typePool = pool.strings
                            }
                            keyStringsOffset -> {
                                if (keyPool.isNotEmpty()) errors += "Package $packageName contains duplicate key-string pools."
                                keyPool = pool.strings
                            }
                            else -> errors += "Package $packageName contains an unreferenced string-pool chunk at offset $cursor."
                        }
                    }
                }
                RES_TABLE_TYPE_SPEC_TYPE -> {
                    val spec = parseTypeSpec(data, cursor, child, errors)
                    if (spec != null) {
                        if (typeSpecs.put(spec.typeId, spec) != null) errors += "Duplicate type specification ID ${spec.typeId} in package $packageName."
                    }
                }
                RES_TABLE_TYPE_TYPE -> typeChunks += cursor to child
                RES_TABLE_LIBRARY_TYPE, RES_TABLE_OVERLAYABLE_TYPE, RES_TABLE_OVERLAYABLE_POLICY_TYPE, RES_TABLE_STAGED_ALIAS_TYPE -> Unit
                else -> warnings += "Unknown package chunk 0x${child.type.toString(16)} in $packageName at offset $cursor."
            }
            cursor += child.size
        }
        if (cursor != packageEnd) errors += "Package subchunks do not end at the package boundary."
        if (typePool.isEmpty() && typeStringsOffset != 0L) errors += "Package $packageName type string pool is missing."
        if (keyPool.isEmpty() && keyStringsOffset != 0L) errors += "Package $packageName key string pool is missing."

        typeChunks.forEach { (typeOffset, typeChunk) ->
            parseTypeChunk(data, typeOffset, typeChunk, packageId, packageName, typeIdOffset, typePool, keyPool,
                globalStrings, typeSpecs, resources, references, errors)
        }
        typeSpecs.forEach { (id, spec) ->
            val chunksForType = typeChunks.count { (offset, _) -> u8(data, offset + 8) == id }
            if (chunksForType == 0) warnings += "Type specification $id (${typePool.getOrNull(id - 1) ?: "unknown"}) has no type configuration chunks."
            if (spec.entryCount > 1_000_000L) errors += "Type specification $id declares an unreasonable entry count."
        }
    }

    private fun parseTypeSpec(data: ByteArray, offset: Int, chunk: ChunkHeader, errors: MutableList<String>): TypeSpec? {
        if (chunk.headerSize < 16) { errors += "Type-spec chunk at $offset has an undersized header."; return null }
        val typeId = u8(data, offset + 8)
        val entryCount = u32(data, offset + 12)
        if (typeId == 0) errors += "Type-spec chunk at $offset uses reserved type ID zero."
        if (entryCount > 1_000_000L || entryCount * 4L > chunk.size - chunk.headerSize.toLong()) {
            errors += "Type-spec flags exceed the chunk boundary at $offset."
            return null
        }
        return TypeSpec(typeId, entryCount)
    }

    private fun parseTypeChunk(
        data: ByteArray, offset: Int, chunk: ChunkHeader, packageId: Long, packageName: String, typeIdOffset: Int,
        typePool: List<String>, keyPool: List<String>, globalStrings: List<String>, typeSpecs: Map<Int, TypeSpec>,
        resources: MutableList<ResourceEntryInfo>, references: MutableList<ResourceReferenceInfo>, errors: MutableList<String>
    ) {
        if (chunk.headerSize < 24) { errors += "Type chunk at $offset has an undersized header/configuration."; return }
        val typeId = u8(data, offset + 8)
        val typeFlags = u8(data, offset + 9)
        val entryCount = u32(data, offset + 12)
        val entriesStart = u32(data, offset + 16)
        if (typeId == 0 || entryCount > 1_000_000L) { errors += "Invalid type ID or entry count in type chunk at $offset."; return }
        val sparse = typeFlags and TYPE_FLAG_SPARSE != 0
        val offset16 = typeFlags and TYPE_FLAG_OFFSET16 != 0
        if (sparse && offset16) { errors += "Type chunk at $offset combines incompatible sparse and offset16 flags."; return }
        val offsetsBytes = entryCount * if (offset16) 2L else 4L
        if (offsetsBytes > chunk.size - chunk.headerSize.toLong() || entriesStart < chunk.headerSize.toLong() + offsetsBytes || entriesStart > chunk.size.toLong()) {
            errors += "Type entry-offset table or entriesStart is outside chunk at $offset."
            return
        }
        val spec = typeSpecs[typeId]
        if (spec == null) errors += "Type chunk $typeId at $offset has no matching type specification."
        else if (entryCount > spec.entryCount) errors += "Type chunk $typeId has more entries than its type specification."
        val actualTypeId = typeId + typeIdOffset
        if (actualTypeId !in 1..255) errors += "Remapped type ID $actualTypeId is outside the Android resource ID range."
        val typeNameIndex = typeId - 1
        val typeName = typePool.getOrNull(typeNameIndex) ?: "type_$actualTypeId"
        val config = decodeConfiguration(data, offset + 20, chunk.headerSize - 20)
        val entryOffsets = mutableListOf<Pair<Int, Long>>()
        for (tableIndex in 0 until entryCount.toInt()) {
            val tableOffset = offset + chunk.headerSize + if (offset16) tableIndex * 2 else tableIndex * 4
            if (sparse) {
                val sparseIndex = u16(data, tableOffset)
                val sparseOffset = u16(data, tableOffset + 2).toLong() * 4L
                entryOffsets += sparseIndex to sparseOffset
            } else {
                val rawOffset = if (offset16) u16(data, tableOffset).toLong() else u32(data, tableOffset)
                val noEntry = if (offset16) 0xffffL else NO_ENTRY
                if (rawOffset != noEntry) entryOffsets += tableIndex to if (offset16) rawOffset * 4L else rawOffset
            }
        }
        entryOffsets.forEach { (entryIndex, entryOffsetValue) ->
            if (entryIndex < 0 || entryIndex > 0xffff) {
                errors += "Entry index $entryIndex in $typeName is outside the resource ID range."
                return@forEach
            }
            if (entryOffsetValue > Int.MAX_VALUE.toLong() || entriesStart + entryOffsetValue + 8L > chunk.size.toLong()) {
                errors += "Entry $entryIndex in $typeName has an offset outside its type chunk."
                return@forEach
            }
            val entryOffset = offset + entriesStart.toInt() + entryOffsetValue.toInt()
            val entrySize = u16(data, entryOffset)
            val flags = u16(data, entryOffset + 2)
            val keyIndex = u32(data, entryOffset + 4)
            if (entrySize < 8 || entryOffset.toLong() + entrySize > (offset + chunk.size).toLong()) {
                errors += "Entry $entryIndex in $typeName has an invalid entry header size."
                return@forEach
            }
            val entryName = keyPool.getOrNull(keyIndex.toInt())
            if (entryName == null) {
                errors += "Entry $entryIndex in $typeName references missing key string index $keyIndex."
                return@forEach
            }
            val resourceId = (packageId shl 24) or (actualTypeId.toLong() shl 16) or entryIndex.toLong()
            val isComplex = flags and ENTRY_FLAG_COMPLEX != 0
            if (isComplex) {
                val mapHeader = entryOffset + entrySize
                if (mapHeader.toLong() + 8L > (offset + chunk.size).toLong()) {
                    errors += "Complex entry $entryName has a truncated map header."
                    return@forEach
                }
                val mapCount = u32(data, mapHeader + 4)
                val mapStart = mapHeader + 8
                if (mapCount > 100_000L || mapCount * 12L > (offset + chunk.size - mapStart).toLong()) {
                    errors += "Complex entry $entryName map values exceed the type chunk boundary."
                    return@forEach
                }
                if (mapCount == 0L) resources += ResourceEntryInfo(resourceId, packageId, actualTypeId, entryIndex.toLong(), packageName, typeName, entryName, config, TYPE_NULL, "complex map (empty)", true)
                for (mapIndex in 0 until mapCount.toInt()) {
                    val mapOffset = mapStart + mapIndex * 12
                    val mapName = u32(data, mapOffset)
                    val valueOffset = mapOffset + 4
                    val value = decodeValue(data, valueOffset, globalStrings)
                    resources += ResourceEntryInfo(resourceId, packageId, actualTypeId, entryIndex.toLong(), packageName, typeName, entryName, config,
                        u8(data, valueOffset + 3), "map[$mapIndex] ${formatId(mapName)} = ${value.text}", true)
                    value.reference?.let { references += ResourceReferenceInfo(resourceId, it, value.kind ?: "reference") }
                }
            } else {
                val valueOffset = entryOffset + entrySize
                if (valueOffset.toLong() + 8L > (offset + chunk.size).toLong()) {
                    errors += "Simple entry $entryName has a truncated Res_value."
                    return@forEach
                }
                val value = decodeValue(data, valueOffset, globalStrings)
                resources += ResourceEntryInfo(resourceId, packageId, actualTypeId, entryIndex.toLong(), packageName, typeName, entryName, config,
                    u8(data, valueOffset + 3), value.text)
                value.reference?.let { references += ResourceReferenceInfo(resourceId, it, value.kind ?: "reference") }
            }
        }
    }

    private fun decodeValue(data: ByteArray, offset: Int, globalStrings: List<String>): ValueResult {
        val valueSize = u16(data, offset)
        if (valueSize < 8) return ValueResult("<invalid Res_value size $valueSize>", null, null)
        val dataType = u8(data, offset + 3)
        val value = u32(data, offset + 4)
        return when (dataType) {
            TYPE_NULL -> ValueResult(if (value == 1L) "@empty" else "@null", null, null)
            TYPE_REFERENCE -> ValueResult("@${formatId(value)}", value, "reference")
            TYPE_ATTRIBUTE -> ValueResult("?${formatId(value)}", value, "attribute")
            TYPE_DYNAMIC_REFERENCE -> ValueResult("@*${formatId(value)}", value, "dynamic-reference")
            TYPE_DYNAMIC_ATTRIBUTE -> ValueResult("?*${formatId(value)}", value, "dynamic-attribute")
            TYPE_STRING -> ValueResult(globalStrings.getOrNull(value.toInt())?.let { "\"$it\"" } ?: "<invalid string index $value>", null, null)
            TYPE_FLOAT -> ValueResult(java.lang.Float.intBitsToFloat(value.toInt()).toString(), null, null)
            TYPE_DIMENSION -> ValueResult(formatComplex(value, false), null, null)
            TYPE_FRACTION -> ValueResult(formatComplex(value, true), null, null)
            TYPE_INT_DEC -> ValueResult(value.toInt().toString(), null, null)
            TYPE_INT_HEX -> ValueResult("0x${value.toString(16)}", null, null)
            TYPE_INT_BOOLEAN -> ValueResult(if (value != 0L) "true" else "false", null, null)
            in TYPE_FIRST_COLOR_INT..TYPE_LAST_COLOR_INT -> ValueResult("#${value.toString(16).padStart(8, '0')}", null, null)
            else -> ValueResult("dataType=0x${dataType.toString(16)} data=0x${value.toString(16)}", null, null)
        }
    }

    private fun formatComplex(value: Long, fraction: Boolean): String {
        val radix = ((value ushr 4) and 0x3).toInt()
        val mantissa = (value and 0xffffff00L).toInt()
        val multipliers = doubleArrayOf(1.0 / 256.0, 1.0 / 32768.0, 1.0 / 8388608.0, 1.0 / 2147483648.0)
        val amount = mantissa * multipliers[radix] * if (fraction) 100.0 else 1.0
        val unit = (value and 0xf).toInt()
        val units = if (fraction) arrayOf("%", "%p", "unit2", "unit3") else arrayOf("px", "dp", "sp", "pt", "in", "mm")
        return "${amount}${units.getOrElse(unit) { "unit$unit" }}"
    }

    private fun parseStringPool(data: ByteArray, offset: Int, chunk: ChunkHeader, errors: MutableList<String>): StringPool? {
        if (chunk.headerSize < 28) { errors += "String-pool chunk at $offset has an undersized header."; return null }
        val stringCount = u32(data, offset + 8)
        val styleCount = u32(data, offset + 12)
        val flags = u32(data, offset + 16)
        val stringsStart = u32(data, offset + 20)
        val stylesStart = u32(data, offset + 24)
        if (stringCount > 1_000_000L || styleCount > 1_000_000L) { errors += "String-pool count is unreasonable at $offset."; return null }
        val offsetsCount = stringCount + styleCount
        val offsetsBytes = offsetsCount * 4L
        if (offsetsBytes > chunk.size - chunk.headerSize.toLong()) { errors += "String-pool offset tables exceed chunk boundary at $offset."; return null }
        val tableEnd = chunk.headerSize.toLong() + offsetsBytes
        if (stringCount > 0 && (stringsStart < tableEnd || stringsStart >= chunk.size.toLong())) { errors += "String-pool string data offset is outside chunk at $offset."; return null }
        if (styleCount > 0 && (stylesStart < tableEnd || stylesStart >= chunk.size.toLong())) { errors += "String-pool style data offset is outside chunk at $offset."; return null }
        val utf8 = flags and 0x100L != 0L
        val strings = ArrayList<String>(stringCount.toInt())
        repeat(stringCount.toInt()) { index ->
            val relative = u32(data, offset + chunk.headerSize + index * 4)
            val absolute = offset.toLong() + stringsStart + relative
            if (absolute < offset || absolute >= offset.toLong() + chunk.size) {
                errors += "String-pool string offset $index is outside chunk at $offset."
                strings += "<invalid-string-$index>"
            } else {
                val decoded = decodePoolString(data, absolute.toInt(), offset + chunk.size, utf8)
                if (decoded == null) {
                    errors += "String-pool string $index is malformed at offset $offset."
                    strings += "<invalid-string-$index>"
                } else strings += decoded
            }
        }
        if (styleCount > 0) {
            if (stylesStart < tableEnd || stylesStart >= chunk.size.toLong()) {
                errors += "String-pool style data offset is outside chunk at $offset."
            } else {
                repeat(styleCount.toInt()) { styleIndex ->
                    val styleOffset = u32(data, offset + chunk.headerSize + stringCount.toInt() * 4 + styleIndex * 4)
                    if (styleOffset != NO_ENTRY) {
                        var span = offset.toLong() + stylesStart + styleOffset
                        val styleEnd = offset.toLong() + chunk.size
                        var terminated = false
                        while (span + 4L <= styleEnd) {
                            val name = u32(data, span.toInt())
                            if (name == NO_ENTRY) { terminated = true; break }
                            if (span + 12L > styleEnd) break
                            val firstChar = u32(data, span.toInt() + 4)
                            val lastChar = u32(data, span.toInt() + 8)
                            if (firstChar > lastChar || lastChar >= (strings.getOrNull(styleIndex)?.length ?: 0).toLong()) {
                                errors += "String-pool style span $styleIndex has invalid character bounds."
                                break
                            }
                            span += 12L
                        }
                        if (!terminated) errors += "String-pool style span $styleIndex is not terminated within its chunk."
                    }
                }
            }
        }
        return StringPool(strings)
    }

    private fun decodePoolString(data: ByteArray, start: Int, end: Int, utf8: Boolean): String? {
        if (start < 0 || start >= end) return null
        return if (utf8) {
            val first = readLength8(data, start, end) ?: return null
            val second = readLength8(data, first.second, end) ?: return null
            val byteLength = second.first
            val contentStart = second.second
            if (byteLength > end - contentStart - 1) return null
            if (data[contentStart + byteLength].toInt() != 0) return null
            String(data, contentStart, byteLength, Charsets.UTF_8)
        } else {
            val length = readLength16(data, start, end) ?: return null
            val byteLength = length.first.toLong() * 2L
            val contentStart = length.second
            if (byteLength > (end - contentStart - 2).toLong()) return null
            if (u16(data, contentStart + byteLength.toInt()) != 0) return null
            String(data, contentStart, byteLength.toInt(), Charsets.UTF_16LE)
        }
    }

    private fun readLength8(data: ByteArray, offset: Int, end: Int): Pair<Int, Int>? {
        if (offset >= end) return null
        val first = u8(data, offset)
        return if (first and 0x80 != 0) {
            if (offset + 1 >= end) null else Pair(((first and 0x7f) shl 8) or u8(data, offset + 1), offset + 2)
        } else Pair(first, offset + 1)
    }

    private fun readLength16(data: ByteArray, offset: Int, end: Int): Pair<Int, Int>? {
        if (offset + 2 > end) return null
        val first = u16(data, offset)
        return if (first and 0x8000 != 0) {
            if (offset + 4 > end) null else Pair(((first and 0x7fff) shl 16) or u16(data, offset + 2), offset + 4)
        } else Pair(first, offset + 2)
    }

    private fun decodeConfiguration(data: ByteArray, offset: Int, available: Int): String {
        if (available < 4 || offset < 0 || offset + 4 > data.size) return "default"
        val configSize = u32(data, offset).toInt()
        if (configSize < 4 || configSize > available || offset.toLong() + configSize > data.size.toLong()) return "invalid-config"
        val parts = mutableListOf<String>()
        if (configSize >= 10) {
            val language = decodeLocalePart(u8(data, offset + 8), u8(data, offset + 9))
            if (language.isNotBlank()) parts += language
        }
        if (configSize >= 16) {
            val density = u16(data, offset + 14)
            if (density != 0) parts += if (density == 0xffff) "anydpi" else if (density == 0xfffe) "nodpi" else "${density}dpi"
            val orientation = u8(data, offset + 12)
            when (orientation) { 1 -> parts += "port"; 2 -> parts += "land"; 3 -> parts += "square" }
        }
        if (configSize >= 26) {
            val sdk = u16(data, offset + 24)
            if (sdk > 0) parts += "v$sdk"
        }
        return parts.joinToString("-").ifBlank { "default" }
    }

    private fun decodeLocalePart(first: Int, second: Int): String {
        if (first == 0 && second == 0) return ""
        return if (first and 0x80 != 0) {
            val base = if (first and 0x80 != 0) 'a'.code else '0'.code
            val c1 = base + ((first and 0x7c) ushr 2)
            val c2 = base + (((first and 0x03) shl 3) or ((second and 0xe0) ushr 5))
            val c3 = base + (second and 0x1f)
            "${c1.toChar()}${c2.toChar()}${c3.toChar()}"
        } else "${first.toChar()}${second.toChar()}".trim()
    }

    private fun decodePackageName(data: ByteArray, offset: Int): String {
        val chars = CharArray(128)
        for (index in 0 until 128) {
            val code = u16(data, offset + index * 2)
            if (code == 0) break
            chars[index] = code.toChar()
        }
        return String(chars).trimEnd('\u0000')
    }

    private fun formatId(value: Long): String = "0x${value.toString(16).padStart(8, '0')}"
    private fun u8(data: ByteArray, offset: Int): Int = data[offset].toInt() and 0xff
    private fun u16(data: ByteArray, offset: Int): Int = u8(data, offset) or (u8(data, offset + 1) shl 8)
    private fun u32(data: ByteArray, offset: Int): Long =
        u8(data, offset).toLong() or (u8(data, offset + 1).toLong() shl 8) or
            (u8(data, offset + 2).toLong() shl 16) or (u8(data, offset + 3).toLong() shl 24)

    private fun readHeader(data: ByteArray, offset: Int, limit: Int, errors: MutableList<String>): ChunkHeader? {
        if (offset < 0 || limit - offset < 8) { errors += "Truncated chunk header at offset $offset."; return null }
        val type = u16(data, offset)
        val headerSize = u16(data, offset + 2)
        val sizeLong = u32(data, offset + 4)
        if (headerSize < 8 || sizeLong < headerSize.toLong() || sizeLong > Int.MAX_VALUE.toLong()) {
            errors += "Invalid chunk header/size at offset $offset."; return null
        }
        val size = sizeLong.toInt()
        if (size > limit - offset) { errors += "Chunk at offset $offset extends beyond its parent boundary."; return null }
        return ChunkHeader(type, headerSize, size)
    }

    private fun result(
        count: Long?, packages: List<ResourcePackageInfo>, chunks: List<ResourceChunkInfo>,
        errors: List<String>, warnings: List<String>
    ) = ResourceTableInspection(errors.isEmpty(), count, packages.toList(), chunks.toList(), errors.toList(), warnings.toList())
}
