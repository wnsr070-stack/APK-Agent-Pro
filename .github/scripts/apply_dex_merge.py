from pathlib import Path
import sys

project = Path(sys.argv[1]).resolve()
src = project / "app/src/main/java/com/example"
engine = src / "engine"
(engine / "DexMergeEngine.kt").write_text(r'''package com.example.engine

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
''', encoding="utf-8")

p = engine / "PatchLabEngine.kt"
value = p.read_text(encoding="utf-8")
old = '''        val dexEntries = replacements.keys.filter { it.matches(Regex("classes(\\\\d*)\\\\.dex")) }
        if (dexEntries.isNotEmpty()) {
            throw IllegalArgumentException(
                "Unsafe partial DEX replacement rejected: " + dexEntries.joinToString() +
                    ". A single-class workspace is not a complete DEX; all original classes and multidex entries must be preserved."
            )
        }
        return ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outputApk,
            entryReplacements = replacements,'''
new = '''        val dexReplacements = replacements.filterKeys { it.matches(Regex("classes(\\\\d*)\\\\.dex")) }
        val mergedDexEntries = if (dexReplacements.isEmpty()) emptyMap() else
            DexMergeEngine.mergeDexEntries(sourceApk, dexReplacements)
        val safeReplacements = replacements.filterKeys { !it.matches(Regex("classes(\\\\d*)\\\\.dex")) } + mergedDexEntries
        return ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outputApk,
            entryReplacements = safeReplacements,'''
if value.count(old) == 1:
    p.write_text(value.replace(old, new, 1), encoding="utf-8")
    print("DEX_MERGE_PATCHED=PatchLabEngine integration")
elif "DexMergeEngine.mergeDexEntries" in value:
    print("DEX_MERGE_ALREADY_APPLIED=PatchLabEngine integration")
else:
    raise SystemExit("PatchLabEngine DEX guard anchor mismatch: " + str(value.count(old)))

test = project / "app/src/test/java/com/example/CoordinatorRoutingAndP0Test.kt"
value = test.read_text(encoding="utf-8")
if '    @Test fun dexMergePreservesEveryOriginalClassAcrossMultidex()' in value:
    print("DEX_MERGE_ALREADY_APPLIED=multidex-preservation-test")
else:
    start = value.index('    @Test fun partialDexReplacementIsRejectedBeforeRepackaging()')
    end = value.index('\n    @Test fun toolPolicyUsesCapabilitiesNotBrandNames()', start)
    replacement = '''    @Test fun dexMergePreservesEveryOriginalClassAcrossMultidex() {
        val dir = Files.createTempDirectory("dex-merge").toFile()
        try {
            fun assemble(name: String, classes: Map<String, String>): File {
                val smaliDir = File(dir, name).apply { mkdirs() }
                val files = classes.map { (descriptor, method) ->
                    val path = File(smaliDir, descriptor.removePrefix("L").removeSuffix(";") + ".smali")
                    path.parentFile?.mkdirs()
                    path.writeText(
                        ".class public $descriptor\\n.super Ljava/lang/Object;\\n" +
                            ".method public static $method()V\\n    .registers 0\\n    return-void\\n.end method\\n"
                    )
                    path
                }
                val dex = File(dir, "$name.dex")
                val result = com.example.engine.DexSmaliEngine.assembleSmaliToDex(files, dex, 34)
                assertTrue(result.error.orEmpty(), result.success)
                return dex
            }
            val originalPrimary = assemble("primary", mapOf("Lsample/A;" to "originalA", "Lsample/B;" to "keepB"))
            val originalSecondary = assemble("secondary", mapOf("Lsample/C;" to "keepC", "Lsample/D;" to "keepD"))
            val replacement = assemble("replacement", mapOf("Lsample/A;" to "patchedA"))
            val apk = File(dir, "input.apk")
            java.util.zip.ZipOutputStream(apk.outputStream()).use { zip ->
                listOf("classes.dex" to originalPrimary, "classes2.dex" to originalSecondary).forEach { (entry, file) ->
                    zip.putNextEntry(java.util.zip.ZipEntry(entry))
                    zip.write(file.readBytes())
                    zip.closeEntry()
                }
            }
            val merged = com.example.engine.DexMergeEngine.mergeDexEntries(
                apk, mapOf("classes.dex" to replacement.readBytes()), 34
            )
            assertEquals(setOf("classes.dex"), merged.keys)
            val mergedFile = File(dir, "merged.dex").apply { writeBytes(merged.getValue("classes.dex")) }
            val primary = com.example.engine.DexSmaliEngine.inspectDexFile(mergedFile, 20, 34)
            assertTrue(primary.success)
            assertEquals(2, primary.totalClasses)
            assertEquals(setOf("Lsample/A;", "Lsample/B;"), primary.classes.map { it.descriptor }.toSet())
            val secondaryFile = File(dir, "secondary-check.dex").apply { writeBytes(originalSecondary.readBytes()) }
            val secondary = com.example.engine.DexSmaliEngine.inspectDexFile(secondaryFile, 20, 34)
            assertEquals(setOf("Lsample/C;", "Lsample/D;"), secondary.classes.map { it.descriptor }.toSet())
            val disassembled = com.example.engine.DexSmaliEngine.disassembleClassToSmali(mergedFile, "Lsample/A;", 34)
            assertTrue(disassembled.success)
            assertTrue(disassembled.smaliCode.contains("patchedA"))
            assertFalse(disassembled.smaliCode.contains("originalA"))
        } finally { dir.deleteRecursively() }
    }
'''
    test.write_text(value[:start] + replacement + value[end:], encoding="utf-8")

print("DEX_MERGE_ENGINE_APPLIED=true")
print("DEX_MERGE_POLICY=REPLACE_EXISTING_CLASSES_IN_ORIGINAL_DEX_ENTRY_PRESERVE_ALL_OTHER_CLASSES_AND_MULTIDEX_ENTRIES")
