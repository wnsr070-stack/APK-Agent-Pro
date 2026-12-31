package com.example

import com.example.domain.model.MemoryValueType
import com.example.engine.ApkCompareEngine
import com.example.engine.ApkSigningEngine
import com.example.engine.MemorySandboxEngine
import com.example.engine.SignatureAction
import com.example.engine.ToolInstallStatus
import com.example.engine.ToolRepository
import com.example.engine.VirtualLabController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class EndToEndApkAndEcosystemTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val candidates = listOf(File(relativeFromRoot), File("..", relativeFromRoot))
        return candidates.firstOrNull { it.exists() } ?: File(relativeFromRoot)
    }

    @Test
    fun multidexMergeRepackSignRoundTrip_preservesClassesAndVerifiesAlignment() {
        val dir = tempFolder.newFolder("multidex_round_trip")
        fun assembleDex(folderName: String, definitions: Map<String, String>): File {
            val folder = File(dir, folderName).apply { mkdirs() }
            val smaliFiles = definitions.map { (descriptor, methodName) ->
                File(folder, descriptor.removePrefix("L").removeSuffix(";") + ".smali").apply {
                    parentFile?.mkdirs()
                    writeText(
                        ".class public " + descriptor + "\n" +
                            ".super Ljava/lang/Object;\n" +
                            ".method public static " + methodName + "()V\n" +
                            "    .registers 0\n    return-void\n.end method\n"
                    )
                }
            }
            val dex = File(dir, folderName + ".dex")
            val result = com.example.engine.DexSmaliEngine.assembleSmaliToDex(smaliFiles, dex, 34)
            assertTrue("DEX assembly failed: " + result.error, result.success)
            return dex
        }

        val primary = assembleDex("primary", mapOf("Lsample/A;" to "originalA", "Lsample/B;" to "keepB"))
        val secondary = assembleDex("secondary", mapOf("Lsample/C;" to "keepC", "Lsample/D;" to "keepD"))
        val replacement = assembleDex("replacement", mapOf("Lsample/A;" to "patchedA"))
        val sourceApk = File(dir, "multidex_source.apk")
        val realDebugApk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        assertTrue("A real built debug APK is required as the fixture base: \${realDebugApk.absolutePath}", realDebugApk.isFile)
        ZipFile(realDebugApk).use { input ->
            java.util.zip.ZipOutputStream(sourceApk.outputStream()).use { output ->
                val entries = input.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    val isDex = Regex("classes(\\d*)?\\.dex").matches(name)
                    val upperName = name.uppercase()
                    val isLegacySignature = name.startsWith("META-INF/") &&
                        (upperName.endsWith(".SF") || upperName.endsWith(".RSA") ||
                            upperName.endsWith(".DSA") || upperName.endsWith(".EC") ||
                            upperName == "META-INF/MANIFEST.MF")
                    if (isDex || isLegacySignature) continue

                    val copied = java.util.zip.ZipEntry(name)
                    if (entry.method == java.util.zip.ZipEntry.STORED && !entry.isDirectory) {
                        copied.method = java.util.zip.ZipEntry.STORED
                        copied.size = entry.size
                        copied.compressedSize = entry.size
                        copied.crc = entry.crc
                    }
                    output.putNextEntry(copied)
                    if (!entry.isDirectory) {
                        input.getInputStream(entry).use { stream -> stream.copyTo(output) }
                    }
                    output.closeEntry()
                }
                listOf("classes.dex" to primary, "classes2.dex" to secondary).forEach { (name, file) ->
                    output.putNextEntry(java.util.zip.ZipEntry(name))
                    output.write(file.readBytes())
                    output.closeEntry()
                }
            }
        }
        assertTrue("Fixture must retain AndroidManifest.xml", ZipFile(sourceApk).use { it.getEntry("AndroidManifest.xml") != null })
        assertTrue("Fixture must contain both synthetic DEX files", ZipFile(sourceApk).use {
            it.getEntry("classes.dex") != null && it.getEntry("classes2.dex") != null
        })

        val merged = com.example.engine.DexMergeEngine.mergeDexEntries(
            sourceApk, mapOf("classes.dex" to replacement.readBytes()), 34
        )
        assertEquals(setOf("classes.dex"), merged.keys)
        val outputApk = File(dir, "multidex_signed.apk")
        val signing = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outputApk,
            entryReplacements = merged,
            keystoreFile = resolveProjectFile("debug.keystore"),
            storePassword = "android".toCharArray(),
            keyAlias = "androiddebugkey",
            keyPassword = "android".toCharArray()
        )
        assertTrue("Multidex APK repack/sign failed: " + signing.message, signing.success)
        assertTrue(ApkSigningEngine.verifyApkSignature(outputApk).isVerified)
        val alignment = ApkSigningEngine.verifyZipAlignment(outputApk, 4)
        assertTrue(alignment.message, alignment.isAligned)
        assertTrue("Stored payload must be checked", alignment.checkedStoredEntries >= 1)

        ZipFile(outputApk).use { zip ->
            val primaryOut = File(dir, "primary_out.dex")
            zip.getInputStream(zip.getEntry("classes.dex")).use { input ->
                primaryOut.outputStream().use { output -> input.copyTo(output) }
            }
            val primaryReport = com.example.engine.DexSmaliEngine.inspectDexFile(primaryOut, 20, 34)
            assertTrue(primaryReport.error.orEmpty(), primaryReport.success)
            assertEquals(setOf("Lsample/A;", "Lsample/B;"), primaryReport.classes.map { it.descriptor }.toSet())
            val patchedClass = com.example.engine.DexSmaliEngine.disassembleClassToSmali(primaryOut, "Lsample/A;", 34)
            assertTrue(patchedClass.success)
            assertTrue(patchedClass.smaliCode.contains("patchedA"))
            assertFalse(patchedClass.smaliCode.contains("originalA"))

            val secondaryBytes = zip.getInputStream(zip.getEntry("classes2.dex")).use { it.readBytes() }
            org.junit.Assert.assertArrayEquals("Untouched secondary DEX must remain byte-identical", secondary.readBytes(), secondaryBytes)
            val secondaryOut = File(dir, "secondary_out.dex").apply { writeBytes(secondaryBytes) }
            val secondaryReport = com.example.engine.DexSmaliEngine.inspectDexFile(secondaryOut, 20, 34)
            assertTrue(secondaryReport.success)
            assertEquals(setOf("Lsample/C;", "Lsample/D;"), secondaryReport.classes.map { it.descriptor }.toSet())
        }
    }

    @Test
    fun apksig_isAvailableAndReportsDistinctCertAndPublicKeyFingerprints() {
        assertTrue("Apache-2.0 apksig must be wired on classpath", ApkSigningEngine.isApksigAvailable())
        val debugApk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        assertTrue("Expected built debug APK at ${debugApk.absolutePath}", debugApk.exists())

        val verify = ApkSigningEngine.verifyApkSignature(debugApk)
        assertTrue("Debug APK must verify cryptographically via apksig", verify.isVerified)
        assertTrue("Debug APK must verify v2 scheme", verify.v2Verified)
        assertTrue(!verify.certSha256.isNullOrBlank())
        assertTrue(!verify.publicKeySha256.isNullOrBlank())
        assertNotEquals(
            "Full X.509 certificate SHA-256 and public-key SHA-256 must be distinct values",
            verify.certSha256,
            verify.publicKeySha256
        )
    }

    @Test
    fun repackAndSign_endToEndControlledModification_preservesOriginalSourceAndVerifies() = runBlocking {
        val sourceApk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        val debugKeystore = resolveProjectFile("debug.keystore")
        assertTrue(sourceApk.exists())
        assertTrue(debugKeystore.exists())

        val sourceShaBefore = ApkSigningEngine.verifyApkSignature(sourceApk).apkSha256
        val outApk = File(tempFolder.root, "modified_e2e_internal.apk")

        val result = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outApk,
            entryReplacements = mapOf(
                "assets/apk_agent_e2e_marker.txt" to "verified-e2e-test-marker".toByteArray(Charsets.UTF_8)
            ),
            keystoreFile = debugKeystore,
            storePassword = "android".toCharArray(),
            keyAlias = "androiddebugkey",
            keyPassword = "android".toCharArray()
        )

        assertTrue("Expected real repack + apksig sign to succeed: ${result.message}", result.success)
        assertEquals(SignatureAction.RESIGNED_WITH_ORIGINAL_IDENTITY, result.signatureAction)
        assertFalse(result.identityChanged)
        assertTrue(result.verification?.isVerified == true)
        assertTrue(result.verification?.v2Verified == true)
        assertTrue(result.addedEntries.contains("assets/apk_agent_e2e_marker.txt"))
        assertTrue("Must verify unaffected entries by SHA-256", result.unchangedEntriesVerified > 0)

        // Confirm marker actually exists inside output APK
        ZipFile(outApk).use { zip ->
            val marker = zip.getEntry("assets/apk_agent_e2e_marker.txt")
            assertTrue("Injected marker entry must exist in signed APK", marker != null)
            val text = zip.getInputStream(marker).use { it.readBytes().toString(Charsets.UTF_8) }
            assertEquals("verified-e2e-test-marker", text)
        }

        // Confirm source APK was untouched byte-for-byte
        val sourceShaAfter = ApkSigningEngine.verifyApkSignature(sourceApk).apkSha256
        assertEquals(sourceShaBefore, sourceShaAfter)

        // Confirm ApkCompareEngine sees exactly the 1 added marker entry (plus stripped/replaced META-INF if v1 enabled)
        val cmp = ApkCompareEngine.compare(sourceApk, outApk)
        assertFalse(cmp.identicalArchives)
        assertTrue(cmp.addedEntries.contains("assets/apk_agent_e2e_marker.txt"))
    }

    @Test
    fun repackAndSign_missingKeystore_isBlocked_andEmptyReplacements_preservesOriginal() {
        val sourceApk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        val outApk = File(tempFolder.root, "should_not_exist.apk")

        // Read-only: preserves original without resigning
        val preserve = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outApk,
            entryReplacements = emptyMap(),
            keystoreFile = null,
            storePassword = null,
            keyAlias = null,
            keyPassword = null
        )
        assertTrue(preserve.success)
        assertEquals(SignatureAction.PRESERVED_ORIGINAL, preserve.signatureAction)
        assertFalse(outApk.exists())

        // Modified without keystore: BLOCKED
        val blocked = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outApk,
            entryReplacements = mapOf("assets/test.txt" to byteArrayOf(1, 2, 3)),
            keystoreFile = null,
            storePassword = null,
            keyAlias = null,
            keyPassword = null
        )
        assertFalse(blocked.success)
        assertEquals(SignatureAction.BLOCKED, blocked.signatureAction)

        // Zip-Slip path traversal: BLOCKED
        val zipSlip = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outApk,
            entryReplacements = mapOf("../escape.txt" to byteArrayOf(1, 2, 3)),
            keystoreFile = resolveProjectFile("debug.keystore"),
            storePassword = "android".toCharArray(),
            keyAlias = "androiddebugkey",
            keyPassword = "android".toCharArray()
        )
        assertFalse(zipSlip.success)
        assertEquals(SignatureAction.BLOCKED, zipSlip.signatureAction)
    }

    @Test
    fun repackAndSign_withDifferentAuthorizedKeystore_reportsNewIdentityAndConsequences() {
        val sourceApk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        val outApk = File(tempFolder.root, "resigned_new_id.apk")
        val newKs = File(tempFolder.root, "temp_alt_test.p12")

        // Generate ephemeral authorized test PKCS12 keystore via host keytool (deleted with TemporaryFolder)
        val proc = ProcessBuilder(
            "keytool", "-genkeypair", "-v",
            "-keystore", newKs.absolutePath,
            "-storetype", "PKCS12",
            "-storepass", "testpass123",
            "-alias", "alttestkey",
            "-keypass", "testpass123",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", "1",
            "-dname", "CN=Temp E2E Test, O=APK Agent Pro Test, C=US"
        ).redirectErrorStream(true).start()
        val exitCode = proc.waitFor()
        assertEquals("keytool must generate temporary test keystore", 0, exitCode)

        val result = ApkSigningEngine.repackAndSignApk(
            sourceApk = sourceApk,
            outputApk = outApk,
            entryReplacements = mapOf("assets/new_id_marker.txt" to "alt-identity".toByteArray()),
            keystoreFile = newKs,
            storePassword = "testpass123".toCharArray(),
            keyAlias = "alttestkey",
            keyPassword = "testpass123".toCharArray()
        )

        assertTrue(result.success)
        assertEquals(SignatureAction.RESIGNED_WITH_NEW_IDENTITY, result.signatureAction)
        assertTrue(result.identityChanged)
        assertNotEquals(result.originalCertSha256, result.finalCertSha256)
        assertTrue(result.verification?.isVerified == true)
        assertTrue(result.installationConsequences.joinToString(" ").lowercase().contains("uninstall"))
    }

    @Test
    fun memoryEngine_ownMaps_rangeScan_unsignedInt32_andSnapshotDiff() {
        val engine = MemorySandboxEngine()
        val maps = engine.readOwnProcessMaps(20)
        assertTrue("Own-process /proc/self/maps check must return real lines or explicit status", maps.isNotEmpty())

        val rangeHits = engine.searchRange(40.0, 105.0, MemoryValueType.INT32, "sandbox.player")
        assertTrue(rangeHits.any { it.label == "player_hp" })
        assertTrue(rangeHits.any { it.label == "player_level" })

        assertTrue(engine.writeValue(0x300, MemoryValueType.INT32, "-1"))
        assertEquals(4294967295L, engine.readUnsignedInt32(0x300))

        val diffReport = engine.compareWithSnapshotReport()
        assertTrue(diffReport.contains("uint32=4294967295"))
    }

    @Test
    fun toolRepository_andSkillsGate_andVirtualLab_enforceHonestSafeguards() {
        val catalog = ToolRepository.catalog(
            apksigReady = ApkSigningEngine.isApksigAvailable(),
            hostAapt2 = true,
            hostD8 = true,
            hostZipalign = true
        )
        assertEquals(ToolInstallStatus.ENABLED, catalog.first { it.id == "apksig" }.status)
        assertEquals(ToolInstallStatus.NOT_AVAILABLE, catalog.first { it.id == "virtual_android_13_guest" }.status)

        assertTrue(ToolRepository.validateSkillProposal("GameGuardian research helper", "scan owned test-app memory").allowed)
        assertTrue(ToolRepository.validateSkillProposal("Lucky Patcher defensive study", "audit owned test APK integrity").allowed)
        assertFalse(ToolRepository.validateSkillProposal("Closed Tool", "info", license = "Proprietary").allowed)
        assertFalse(
            ToolRepository.validateSkillProposal(
                "Bad Hash Tool", "info",
                license = "Apache-2.0", expectedSha256 = "aaaa", actualSha256 = "bbbb"
            ).allowed
        )
        assertTrue(
            ToolRepository.validateSkillProposal(
                "Safe XML Inspector", "Inspect manifest tags",
                license = "Apache-2.0", expectedSha256 = "abcd", actualSha256 = "ABCD"
            ).allowed
        )

        val lab = VirtualLabController.inspectEnvironment()
        assertFalse("Must never claim guest root without verified guest", lab.guestRootVerified)
        assertEquals("NOT AVAILABLE", lab.guestLabStatus)
    }
}
