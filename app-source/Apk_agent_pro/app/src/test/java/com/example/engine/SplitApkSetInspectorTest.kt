package com.example.engine

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SplitApkSetInspectorTest {
    private fun member(f: File, split: String? = null, pkg: String = "com.sample.app",
        version: Long = 7, signer: Set<String> = setOf("cert-a")) = SplitApkMember(
        f.name, f.length(), "hash-" + f.name, pkg, version, split, signer, 23, 35
    )
    private fun fixture(reader: (File) -> SplitApkMember?): Pair<File, SplitApkSetInspector> {
        val dir = Files.createTempDirectory("split-apk-set").toFile()
        listOf("base.apk", "config.apk", "feature.apk", "other.apk", "notes.txt").forEach {
            File(dir, it).writeBytes(byteArrayOf(1, 2, 3))
        }
        return dir to SplitApkSetInspector(SplitApkMetadataReader(reader))
    }
    @Test fun acceptsConsistentSetButNeverClaimsCompleteness() {
        val (dir, inspector) = fixture { f -> when (f.name) {
            "base.apk" -> member(f)
            "config.apk" -> member(f, "config.arm64_v8a")
            "feature.apk" -> member(f, "feature_chat")
            else -> null
        } }
        try {
            val r = inspector.inspect(listOf(File(dir,"base.apk"), File(dir,"config.apk"), File(dir,"feature.apk")))
            assertTrue(r.structurallyValid)
            assertEquals("com.sample.app", r.packageName)
            assertEquals("base.apk", r.baseApkFileName)
            assertEquals(2, r.members.count { it.splitName != null })
            assertEquals("STRUCTURALLY_VALID_COMPLETENESS_UNVERIFIED", r.completeness)
            assertTrue(r.warnings.any { it.contains("completeness") })
        } finally { dir.deleteRecursively() }
    }
    @Test fun rejectsMissingBaseDuplicateSplitAndMixedPackageVersionOrSigner() {
        val (dir, inspector) = fixture { f -> when (f.name) {
            "base.apk" -> member(f)
            "config.apk" -> member(f, "config.arm64")
            "feature.apk" -> member(f, "config.arm64")
            "other.apk" -> member(f, "feature_other", "com.other", 8, setOf("cert-b"))
            else -> null
        } }
        try {
            val noBase = inspector.inspect(listOf(File(dir,"config.apk")))
            assertFalse(noBase.structurallyValid)
            assertTrue(noBase.errors.any { it.contains("base APK") })
            val dup = inspector.inspect(listOf(File(dir,"base.apk"), File(dir,"config.apk"), File(dir,"feature.apk")))
            assertFalse(dup.structurallyValid)
            assertTrue(dup.errors.any { it.contains("Duplicate split") })
            val mixed = inspector.inspect(listOf(File(dir,"base.apk"), File(dir,"other.apk")))
            assertFalse(mixed.structurallyValid)
            assertTrue(mixed.errors.any { it.contains("different package") })
            assertTrue(mixed.errors.any { it.contains("different version") })
            assertTrue(mixed.errors.any { it.contains("different signing") })
        } finally { dir.deleteRecursively() }
    }
    @Test fun rejectsNonApkUnparseableAndEmptyInputs() {
        val (dir, inspector) = fixture { f -> if (f.name == "base.apk") member(f) else null }
        try {
            val r = inspector.inspect(listOf(File(dir,"base.apk"), File(dir,"notes.txt"), File(dir,"feature.apk")))
            assertFalse(r.structurallyValid)
            assertTrue(r.errors.any { it.contains("non-APK") })
            assertTrue(r.errors.any { it.contains("could not be parsed") })
            assertFalse(inspector.inspect(emptyList()).structurallyValid)
        } finally { dir.deleteRecursively() }
    }
}
