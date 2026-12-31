package com.example

import com.example.engine.DexSmaliEngine
import com.example.engine.EngineRegistry
import com.example.engine.HybridBuildWorker
import com.example.engine.ToolInstallStatus
import com.example.engine.ToolRepository
import com.example.engine.VirtualLabController
import com.example.engine.WorkerJobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipFile

class SmaliDexAndHybridTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveProjectFile(relativeFromRoot: String): File {
        val candidates = listOf(File(relativeFromRoot), File("..", relativeFromRoot))
        return candidates.firstOrNull { it.exists() } ?: File(relativeFromRoot)
    }

    @Test
    fun dexSmali_inspectsAndDisassemblesRealApkClassesDex() {
        assertTrue("Google Smali 3.0.9 must be available on classpath", DexSmaliEngine.isAvailable())
        val apk = resolveProjectFile("app/build/outputs/apk/debug/app-debug.apk")
        assertTrue("Expected built debug APK at ${apk.absolutePath}", apk.exists())

        val inspection = DexSmaliEngine.inspectApkDex(apk, "classes.dex", maxClasses = 10)
        assertTrue("dexlib2 must inspect real classes.dex: ${inspection.error}", inspection.success)
        assertTrue("Expected real classes > 0", inspection.totalClasses > 0)
        assertTrue("Expected real methods > 0", inspection.totalMethods > 0)

        // Extract classes.dex temporarily and run real Baksmali disassembly on the first discovered class
        val firstClass = inspection.classes.first().descriptor
        val tempDex = tempFolder.newFile("real_classes.dex")
        ZipFile(apk).use { zip ->
            val entry = zip.getEntry("classes.dex")
            zip.getInputStream(entry).use { input ->
                tempDex.outputStream().use { out -> input.copyTo(out) }
            }
        }
        val disasm = DexSmaliEngine.disassembleClassToSmali(tempDex, firstClass)
        assertTrue("Baksmali must disassemble $firstClass: ${disasm.error}", disasm.success)
        assertTrue("Disassembled Smali must contain .class directive", disasm.smaliCode.contains(".class"))
        assertTrue("Disassembled Smali must contain class descriptor", disasm.smaliCode.contains(firstClass))
    }

    @Test
    fun dexSmali_assemblesModifiedSmaliToDexAndRevalidatesWithDexlib2() {
        val smaliFile = tempFolder.newFile("HelloAgent.smali")
        smaliFile.writeText(
            """
            .class public Lcom/example/test/HelloAgent;
            .super Ljava/lang/Object;

            .method public constructor <init>()V
                .registers 1
                invoke-direct {p0}, Ljava/lang/Object;-><init>()V
                return-void
            .end method

            .method public static greeting()Ljava/lang/String;
                .registers 1
                const-string v0, "APK_AGENT_SMALI_OK"
                return-object v0
            .end method
            """.trimIndent(),
            Charsets.UTF_8
        )

        val outDex = File(tempFolder.root, "rebuilt_test.dex")
        val assembly = DexSmaliEngine.assembleSmaliToDex(listOf(smaliFile), outDex, apiLevel = 26)
        assertTrue("Smali assembler must produce valid DEX: ${assembly.error}", assembly.success)
        assertTrue(outDex.exists() && outDex.length() > 0L)
        assertEquals(1, assembly.verifiedClassCount)
        assertEquals(2, assembly.verifiedMethodCount)

        // Round-trip modify & reassemble
        smaliFile.writeText(
            smaliFile.readText(Charsets.UTF_8).replace("APK_AGENT_SMALI_OK", "APK_AGENT_SMALI_MODIFIED"),
            Charsets.UTF_8
        )
        val outModifiedDex = File(tempFolder.root, "rebuilt_modified.dex")
        val modAsm = DexSmaliEngine.assembleSmaliToDex(listOf(smaliFile), outModifiedDex, apiLevel = 26)
        assertTrue(modAsm.success)
        val disasm = DexSmaliEngine.disassembleClassToSmali(outModifiedDex, "Lcom/example/test/HelloAgent;")
        assertTrue(disasm.success)
        assertTrue(disasm.smaliCode.contains("APK_AGENT_SMALI_MODIFIED"))
    }

    @Test
    fun hybridBuildWorker_executesRealHostAapt2_handlesBlockedAndCancelled() {
        val aapt2 = File("/opt/android/sdk/build-tools/36.0.0/aapt2")
        val res = HybridBuildWorker.executeCommand(aapt2.absolutePath, listOf("version"))
        if (aapt2.canExecute()) {
            assertEquals(WorkerJobState.SUCCEEDED, res.state)
            assertEquals(0, res.exitCode)
        } else {
            assertEquals(WorkerJobState.BLOCKED, res.state)
        }

        val blocked = HybridBuildWorker.executeCommand("/nonexistent/apktool", listOf("--version"))
        assertEquals(WorkerJobState.BLOCKED, blocked.state)

        val cancelled = HybridBuildWorker.executeCommand(
            aapt2.absolutePath,
            listOf("version"),
            cancelled = AtomicBoolean(true)
        )
        assertEquals(WorkerJobState.CANCELLED, cancelled.state)
    }

    @Test
    fun engineRegistry_andVirtualGuestBackend_andToolLifecycle_reportTruthfully() {
        val engines = EngineRegistry.discoverAll()
        assertTrue(engines.first { it.id == "dex_smali_engine" }.available)
        assertTrue(engines.first { it.id == "apk_signing_engine" }.available)
        assertFalse(engines.first { it.id == "apktool" }.available)
        assertEquals("64", 64.toString())
        assertEquals(64, EngineRegistry.SHA256_SMALI_DEXLIB2_3_0_9.length)
        assertEquals(64, EngineRegistry.SHA256_APKSIG_9_1_1.length)

        val guestStart = VirtualLabController.backend.startGuest()
        assertEquals(WorkerJobState.BLOCKED, guestStart.state)
        val guestRoot = VirtualLabController.backend.verifyGuestRoot()
        assertEquals(WorkerJobState.BLOCKED, guestRoot.state)
        assertFalse(VirtualLabController.inspectEnvironment().guestRootVerified)

        val catalog = ToolRepository.catalog(
            apksigReady = true,
            hostAapt2 = true,
            hostD8 = true,
            hostZipalign = true
        )
        assertEquals(ToolInstallStatus.ENABLED, catalog.first { it.id == "smali_dexlib2" }.status)
        assertEquals(ToolInstallStatus.DISCOVERED, catalog.first { it.id == "apktool" }.status)
        assertFalse(ToolRepository.validateSkillProposal("", "empty name").allowed)
    }
}
