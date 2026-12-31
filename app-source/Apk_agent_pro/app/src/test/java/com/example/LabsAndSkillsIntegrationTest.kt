package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.core.HashUtils
import com.example.data.local.PatchEntity
import com.example.data.local.SkillEntity
import com.example.domain.model.MemoryValueType
import com.example.engine.AdbBridgeGuestBackend
import com.example.engine.MemorySandboxEngine
import com.example.engine.PatchLabEngine
import com.example.engine.QemuKvmProbeBackend
import com.example.engine.SkillExecutionEngine
import com.example.engine.ToolInstallStatus
import com.example.engine.ToolRepositoryManager
import com.example.engine.VirtualLabController
import com.example.engine.WorkerJobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LabsAndSkillsIntegrationTest {

    @Test
    fun memoryLab_rangeSearchSnapshotsAndHonestGuestGate() {
        val engine = MemorySandboxEngine()
        val initialRange = engine.searchRange(90.0, 110.0, MemoryValueType.INT32, "sandbox.player")
        assertTrue("Expected player HP (100) within 90..110", initialRange.size >= 2)

        val baseSnap = engine.captureNamedSnapshot("before_tick")
        assertTrue(baseSnap.sha256.length == 64)
        engine.simulateTickMutation()
        val afterSnap = engine.captureNamedSnapshot("after_tick")
        assertEquals(2, engine.listSnapshots().size)

        val diffs = engine.compareSnapshots(baseSnap.id, afterSnap.id)
        assertTrue("Expected mutated words between snapshots", diffs.isNotEmpty())
        assertTrue(diffs.any { it.label == "player_hp" && it.delta == -5L })

        val refined = engine.searchRange(90.0, 99.0, MemoryValueType.INT32, "sandbox.player", initialRange)
        assertTrue("Refined range should locate mutated player_hp=95", refined.any { it.label == "player_hp" })

        val deleted = engine.deleteSnapshot(baseSnap.id)
        assertTrue(deleted)
        assertEquals(1, engine.listSnapshots().size)

        val telemetry = engine.readOwnProcessTelemetry()
        assertTrue(telemetry.heapMaxMb > 0L)
        assertTrue(telemetry.pid.isNotBlank())

        val parsed = engine.readParsedOwnProcessMaps(maxEntries = 10)
        assertTrue(parsed.size <= 10)

        // Never fabricate cross-process/root access
        val guestGate = engine.checkGuestProcessAccess()
        assertEquals(WorkerJobState.BLOCKED, guestGate.state)
    }

    @Test
    fun patchLab_compareAndSmaliRoundTripAndNoOverwriteGuard() {
        val left = PatchEntity(
            id = "p1", title = "Left Patch", targetAppPackage = "com.example.demo",
            targetVersion = "1.0.0", targetFilePath = "res/values/strings.xml",
            findText = "Hello", replaceText = "World", description = "d1", expectedSha256 = ""
        )
        val right = left.copy(id = "p2", title = "Right Patch", replaceText = "Universe")
        val cmp = PatchLabEngine.comparePatches(left, right)
        assertTrue(cmp.sameTargetFile)
        assertFalse(cmp.sameChecksum)
        assertTrue(cmp.replaceDiff.isNotEmpty())

        val tempWs = Files.createTempDirectory("patchlab_test_").toFile()
        try {
            val smaliFile = File(tempWs, "smali/com/test/Sample.smali").apply {
                parentFile?.mkdirs()
                writeText(
                    """
                    .class public Lcom/test/Sample;
                    .super Ljava/lang/Object;

                    .method public static getMagic()I
                        .registers 1
                        const/16 v0, 0x2a
                        return v0
                    .end method
                    """.trimIndent(),
                    Charsets.UTF_8
                )
            }
            assertTrue(smaliFile.exists())
            val outDex = File(tempWs, "out.dex")
            val asm = PatchLabEngine.assembleWorkspaceSmali(tempWs, outDex)
            assertTrue("Smali assembly failed: ${asm.error}", asm.success)
            assertEquals(1, asm.verifiedClasses)
            assertTrue(outDex.exists() && outDex.length() > 0L)

            // Guard against overwriting source APK in place
            val fakeApk = File(tempWs, "sample.apk").apply { writeText("zip-placeholder") }
            var threw = false
            try {
                PatchLabEngine.rebuildAndSignApkCopy(fakeApk, fakeApk, emptyMap(), null, null, null, null)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Must refuse to overwrite source APK directly", threw)
        } finally {
            tempWs.deleteRecursively()
        }
    }

    @Test
    fun virtualLab_backendsRemainHonestAndProfilesPersist() {
        val qemu = QemuKvmProbeBackend()
        assertEquals(WorkerJobState.BLOCKED, qemu.verifyGuestRoot().state)
        assertEquals(WorkerJobState.BLOCKED, qemu.inspectStorage().state)
        assertEquals(WorkerJobState.BLOCKED, qemu.readGuestLogs().state)

        val adb = AdbBridgeGuestBackend("/nonexistent/adb_binary")
        assertEquals(WorkerJobState.BLOCKED, adb.verifyGuestRoot().state)

        val beforeCount = VirtualLabController.listProfiles().size
        val created = VirtualLabController.addProfile("Test Lab API 34", 34, 4096, 8192, "arm64-v8a", "ADB_BRIDGE")
        assertEquals(beforeCount + 1, VirtualLabController.listProfiles().size)
        assertEquals("ADB_BRIDGE", created.transport)
    }

    @Test
    fun toolRepositoryManager_sha256AndLicenseEnforcementAndSelfTests() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = ToolRepositoryManager(context)

        val tempJar = File.createTempFile("tool_verify_", ".jar", context.cacheDir).apply {
            writeText("authentic-artifact-bytes")
        }
        val goodSha = HashUtils.sha256(tempJar)
        val okRes = manager.verifyDownloadedArtifact("demo_tool", tempJar, goodSha, "Apache-2.0", minSdk = 24)
        assertTrue(okRes.success)
        assertEquals(ToolInstallStatus.VERIFIED, okRes.newStatus)

        val badLicenseRes = manager.verifyDownloadedArtifact("demo_tool", tempJar, goodSha, "Proprietary", minSdk = 24)
        assertFalse(badLicenseRes.success)
        assertEquals(ToolInstallStatus.BLOCKED, badLicenseRes.newStatus)

        val mismatchRes = manager.verifyDownloadedArtifact("demo_tool", tempJar, "0".repeat(64), "Apache-2.0", minSdk = 24)
        assertFalse(mismatchRes.success)
        assertEquals(ToolInstallStatus.FAILED, mismatchRes.newStatus)
        assertFalse("Mismatched artifact must be deleted/quarantined", tempJar.exists())

        val apksigTest = manager.runIntegrationSelfTest("apksig")
        assertTrue("apksig should be available in classpath", apksigTest.success)
        assertEquals(ToolInstallStatus.ENABLED, apksigTest.newStatus)

        val smaliTest = manager.runIntegrationSelfTest("smali_dexlib2")
        assertTrue("dexlib2 should be available in classpath", smaliTest.success)
        assertEquals(ToolInstallStatus.ENABLED, smaliTest.newStatus)
    }

    @Test
    fun skillExecutionEngine_validationImportExportAndVersioning() {
        val skill = SkillEntity(
            id = "s_demo",
            name = "Resource String Audit",
            whenToUse = "When inspecting localized string entries",
            instructions = "List missing translations and report duplicates safely.",
            linkedAction = "apk_analysis",
            assignedAgentId = "analyzer",
            permissionsNote = "Read-only",
            compatibility = "Android 8.0+",
            version = "1.2.3",
            isEnabled = false,
            isBuiltIn = false,
            isTrusted = false
        )
        val pass = SkillExecutionEngine.testAndValidateSkill(skill)
        assertTrue(pass.passed)
        assertEquals("PASS", pass.status)

        val badAction = skill.copy(linkedAction = "unregistered_exec")
        val failAction = SkillExecutionEngine.testAndValidateSkill(badAction)
        assertFalse(failAction.passed)
        assertEquals("INCOMPATIBLE_ACTION", failAction.status)

        val json = SkillExecutionEngine.exportSkillToJson(skill)
        val (imported, msg) = SkillExecutionEngine.importSkillFromJson(json)
        assertNotNull("Expected valid import: $msg", imported)
        assertFalse("Imported skill must start disabled", imported!!.isEnabled)
        assertFalse("Imported skill must start untrusted", imported.isTrusted)

        val tampered = json.replace("Resource String Audit", "Tampered Skill Name")
        val (rejected, _) = SkillExecutionEngine.importSkillFromJson(tampered)
        assertNull("Tampered SHA-256 JSON must be rejected", rejected)

        assertEquals("1.2.4", SkillExecutionEngine.bumpPatchVersion("1.2.3"))
        assertEquals("1.0.1", SkillExecutionEngine.bumpPatchVersion("invalid"))
    }
}
