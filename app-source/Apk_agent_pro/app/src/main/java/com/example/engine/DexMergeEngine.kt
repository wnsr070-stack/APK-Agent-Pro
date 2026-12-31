package com.example.engine

import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.writer.io.FileDataStore
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import java.io.File
import java.util.zip.ZipFile

/**
 * Replaces classes inside their original DEX containers while retaining every
 * untouched class and every unrelated multidex entry. New classes are rejected
 * until a multidex allocator with reference-limit accounting is implemented.
 */
object DexMergeEngine {
    private val dexName = Regex("classes(\\d*)\\.dex")

    fun mergeDexEntries(
        sourceApk: File,
        replacementDexes: Map<String, ByteArray>,
        apiLevel: Int = 34
    ): Map<String, ByteArray> {
        require(sourceApk.isFile && sourceApk.canRead()) { "Source APK is missing or unreadable." }
        require(replacementDexes.isNotEmpty()) { "No replacement DEX supplied." }
        require(replacementDexes.keys.all { dexName.matches(it) }) { "Invalid DEX entry name in replacement map." }

        val tempFiles = mutableListOf<File>()
        try {
            fun decode(bytes: ByteArray, prefix: String): Pair<File, Set<ClassDef>> {
                val file = File.createTempFile(prefix, ".dex")
                tempFiles += file
                file.writeBytes(bytes)
                val dex = DexFileFactory.loadDexFile(file, Opcodes.forApi(apiLevel))
                return file to dex.classes
            }

            val sourceDexes = linkedMapOf<String, Set<ClassDef>>()
            ZipFile(sourceApk).use { zip ->
                val names = zip.entries().asSequence()
                    .map { it.name }
                    .filter { dexName.matches(it) }
                    .sortedWith(compareBy<String> { if (it == "classes.dex") 1 else it.removePrefix("classes").removeSuffix(".dex").toIntOrNull() ?: Int.MAX_VALUE })
                    .toList()
                require(names.isNotEmpty()) { "APK contains no classes*.dex entries." }
                names.forEach { name ->
                    val entry = zip.getEntry(name) ?: error("Missing DEX entry: $name")
                    val file = File.createTempFile("apk_original_", ".dex")
                    tempFiles += file
                    zip.getInputStream(entry).use { input -> file.outputStream().use { output -> input.copyTo(output) } }
                    sourceDexes[name] = DexFileFactory.loadDexFile(file, Opcodes.forApi(apiLevel)).classes
                }
            }

            val originalOwners = mutableMapOf<String, String>()
            sourceDexes.forEach { (entry, classes) ->
                classes.forEach { cls ->
                    val previous = originalOwners.put(cls.type, entry)
                    require(previous == null) { "Duplicate class descriptor across multidex entries: ${cls.type} ($previous, $entry)." }
                }
            }

            val replacementsByOwner = mutableMapOf<String, MutableMap<String, ClassDef>>()
            val seenReplacementDescriptors = mutableSetOf<String>()
            replacementDexes.forEach { (requestedEntry, bytes) ->
                val (_, classes) = decode(bytes, "apk_replacement_")
                require(classes.isNotEmpty()) { "Replacement $requestedEntry contains no classes." }
                classes.forEach { replacement ->
                    require(seenReplacementDescriptors.add(replacement.type)) {
                        "Duplicate replacement class descriptor: ${replacement.type}"
                    }
                    val owner = originalOwners[replacement.type]
                        ?: throw IllegalArgumentException("New class ${replacement.type} is not supported yet; replacement must target an existing class.")
                    replacementsByOwner.getOrPut(owner) { linkedMapOf() }[replacement.type] = replacement
                }
            }

            val merged = linkedMapOf<String, ByteArray>()
            replacementsByOwner.forEach { (owner, replacementClasses) ->
                val original = sourceDexes.getValue(owner)
                val pool = DexPool(Opcodes.forApi(apiLevel))
                original.filterNot { it.type in replacementClasses }.forEach(pool::internClass)
                replacementClasses.values.forEach(pool::internClass)
                val output = File.createTempFile("apk_merged_", ".dex")
                tempFiles += output
                val store = FileDataStore(output)
                try { pool.writeTo(store) } finally { store.close() }
                val verified = DexFileFactory.loadDexFile(output, Opcodes.forApi(apiLevel)).classes
                val expectedDescriptors = original.map { it.type }.toSet()
                require(verified.map { it.type }.toSet() == expectedDescriptors) {
                    "Merged DEX class preservation check failed for $owner."
                }
                merged[owner] = output.readBytes()
            }

            require(merged.isNotEmpty()) { "No original classes matched the supplied replacement DEX." }
            return merged
        } finally {
            tempFiles.forEach { runCatching { it.delete() } }
        }
    }
}
