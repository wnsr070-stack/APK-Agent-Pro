package com.example

import com.example.agent.AgentRequestRouter
import com.example.engine.AdbBridgeGuestBackend
import com.example.engine.PatchLabEngine
import com.example.engine.ToolRepository
import com.example.engine.WorkerJobResult
import com.example.engine.WorkerJobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CoordinatorRoutingAndP0Test {
    private fun result(args: List<String>): WorkerJobResult {
        val stdout = when {
            args == listOf("devices", "-l") -> "List of devices attached\nemulator-5554 device product:sdk_gphone64_x86_64\n"
            args.takeLast(2) == listOf("getprop", "ro.kernel.qemu") -> "1\n"
            args.takeLast(2) == listOf("getprop", "ro.build.version.sdk") -> "33\n"
            args.take(3) == listOf("-s", "emulator-5554", "shell") -> "mock-output\n"
            else -> ""
        }
        return WorkerJobResult("test", "adb", WorkerJobState.SUCCEEDED, 0, stdout, "", null, null, 1L, "")
    }

    @Test fun ordinaryChatDoesNotStartTheAgentPipeline() {
        assertFalse(AgentRequestRouter.isOperationalRequest("إزيك يا مساعد؟"))
        assertFalse(AgentRequestRouter.isOperationalRequest("What does an APK mean?"))
        assertTrue(AgentRequestRouter.isOperationalRequest("حللي ملف APK"))
        assertTrue(AgentRequestRouter.isOperationalRequest("run unit tests"))
        assertTrue(AgentRequestRouter.isOperationalRequest("شوفي سجل التشغيل"))
        assertTrue(AgentRequestRouter.isOperationalRequest("اعملي فحص للتطبيق"))
        assertTrue(AgentRequestRouter.isOperationalRequest("كملي إصلاح المشكلة"))
        assertTrue(AgentRequestRouter.localConversationReply("hello", true).contains("أهلاً"))
    }

    @Test fun adbRequiresVerifiedAndroid13EmulatorAndNeverReboots() {
        val noTarget = AdbBridgeGuestBackend("/unused/adb", commandRunner = { _, _, _ -> throw AssertionError("ADB called without target") })
        assertFalse(noTarget.preflightCheck().readyToBootGuest)
        assertEquals(WorkerJobState.BLOCKED, noTarget.restartGuest().state)
        val physical = AdbBridgeGuestBackend("/unused/adb", targetSerial = "R58M123456A",
            commandRunner = { _, _, _ -> throw AssertionError("Physical serial reached ADB") })
        assertFalse(physical.preflightCheck().readyToBootGuest)
        val calls = mutableListOf<List<String>>()
        val emulator = AdbBridgeGuestBackend("/unused/adb", targetSerial = "emulator-5554",
            commandRunner = { _, args, _ -> calls.add(args); result(args) })
        assertTrue(emulator.preflightCheck().readyToBootGuest)
        assertEquals(WorkerJobState.BLOCKED, emulator.createGuest("fake", 33).state)
        assertEquals(WorkerJobState.BLOCKED, emulator.restartGuest().state)
        assertTrue(calls.none { it.contains("reboot") })
        assertEquals(WorkerJobState.SUCCEEDED, emulator.listProcesses().state)
        assertTrue(calls.any { it.take(2) == listOf("-s", "emulator-5554") })
    }

    @Test fun dexMergePreservesEveryOriginalClassAcrossMultidex() {
        val dir = Files.createTempDirectory("dex-merge").toFile()
        try {
            fun assemble(name: String, classes: Map<String, String>): File {
                val smaliDir = File(dir, name).apply { mkdirs() }
                val files = classes.map { (descriptor, method) ->
                    val path = File(smaliDir, descriptor.removePrefix("L").removeSuffix(";") + ".smali")
                    path.parentFile?.mkdirs()
                    path.writeText(
                        ".class public $descriptor\n.super Ljava/lang/Object;\n" +
                            ".method public static $method()V\n    .registers 0\n    return-void\n.end method\n"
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

    @Test fun toolPolicyUsesCapabilitiesNotBrandNames() {
        assertTrue(ToolRepository.validateSkillProposal("GameGuardian research", "Read-only scan of my test app").allowed)
        assertTrue(ToolRepository.validateSkillProposal("Lucky Patcher defensive study", "Audit my own APK integrity").allowed)
        assertFalse(ToolRepository.validateSkillProposal("Payment test", "controlled test",
            declaredCapabilities = setOf("third_party_payment_bypass"), targetOwnershipConfirmed = true).allowed)
        assertFalse(ToolRepository.validateSkillProposal("Memory lab", "write test value",
            declaredCapabilities = setOf("memory_write")).allowed)
        assertTrue(ToolRepository.validateSkillProposal("Memory lab", "write test value",
            declaredCapabilities = setOf("memory_write"), targetOwnershipConfirmed = true).allowed)
    }
}
