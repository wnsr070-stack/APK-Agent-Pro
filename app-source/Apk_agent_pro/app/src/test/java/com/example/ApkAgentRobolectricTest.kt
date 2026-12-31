package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.BuiltInSkills
import com.example.data.local.PatchEntity
import com.example.engine.ApkAnalysisEngine
import com.example.engine.ModificationEngine
import com.example.engine.PatchEngine
import com.example.engine.RebuildEngine
import com.example.storage.SecureKeyStorage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApkAgentRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var modEngine: ModificationEngine
    private lateinit var patchEngine: PatchEngine
    private lateinit var rebuildEngine: RebuildEngine
    private lateinit var apkEngine: ApkAnalysisEngine

    @Test
    fun manifestComponentInventoryPreservesTypeExportAndPermissionMetadata() {
        val info = android.content.pm.PackageInfo().apply {
            activities = arrayOf(android.content.pm.ActivityInfo().apply {
                name = "com.sample.MainActivity"
                exported = true
                enabled = true
                permission = "com.sample.OPEN"
                processName = "com.sample"
            })
            services = arrayOf(android.content.pm.ServiceInfo().apply {
                name = "com.sample.SyncService"
                exported = false
                enabled = true
            })
            receivers = arrayOf(android.content.pm.ActivityInfo().apply {
                name = "com.sample.BootReceiver"
                exported = true
                enabled = false
            })
            providers = arrayOf(android.content.pm.ProviderInfo().apply {
                name = "com.sample.DataProvider"
                exported = false
                enabled = true
                readPermission = "com.sample.READ_DATA"
            })
        }
        val components = apkEngine.extractManifestComponents(info)
        assertEquals(4, components.size)
        assertEquals(listOf("ACTIVITY", "PROVIDER", "RECEIVER", "SERVICE"), components.map { it.componentType })
        val activity = components.single { it.className == "com.sample.MainActivity" }
        assertTrue(activity.exported)
        assertEquals("com.sample.OPEN", activity.permission)
        assertEquals("com.sample", activity.processName)
        val receiver = components.single { it.componentType == "RECEIVER" }
        assertTrue(receiver.exported)
        assertFalse(receiver.enabled)
        assertFalse(components.single { it.componentType == "PROVIDER" }.exported)
    }

    @Test
    fun archiveSafetyAuditFlagsTraversalPathsAndAcceptsNormalArchives() = runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("apk-archive-audit").toFile()
        try {
            val safe = java.io.File(dir, "safe.apk")
            java.util.zip.ZipOutputStream(safe.outputStream()).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("classes.dex"))
                zip.write(byteArrayOf(1, 2, 3, 4))
                zip.closeEntry()
                zip.putNextEntry(java.util.zip.ZipEntry("res/values/strings.xml"))
                zip.write("<resources/>".toByteArray())
                zip.closeEntry()
            }
            val safeReport = apkEngine.analyzeArchive(safe, sourceKind = "APK")
            assertTrue(safeReport.archiveSafety!!.isSafe)
            assertTrue(safeReport.archiveSafety!!.unsafePaths.isEmpty())

            val unsafe = java.io.File(dir, "unsafe.apk")
            java.util.zip.ZipOutputStream(unsafe.outputStream()).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("../outside.txt"))
                zip.write("not safe".toByteArray())
                zip.closeEntry()
            }
            val unsafeReport = apkEngine.analyzeArchive(unsafe, sourceKind = "PROJECT_ZIP")
            assertFalse(unsafeReport.archiveSafety!!.isSafe)
            assertEquals(listOf("../outside.txt"), unsafeReport.archiveSafety!!.unsafePaths)
            assertTrue(unsafeReport.issues.any { it.contains("traversal-style") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        modEngine = ModificationEngine(context, db.backupDao())
        patchEngine = PatchEngine(db.patchDao(), modEngine)
        rebuildEngine = RebuildEngine(context, modEngine, db.buildRecordDao())
        apkEngine = ApkAnalysisEngine(context)
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `built in skills seed 18 entries cleanly`() = runBlocking {
        db.skillDao().insertAllIgnore(BuiltInSkills.defaultSkills)
        assertEquals(18, db.skillDao().count())
    }

    @Test
    fun `modification engine enforces zip slip guard backup and restore`() = runBlocking {
        val wsId = "test_ws"
        // Path traversal must be rejected
        assertNull(modEngine.resolveSafeChild(modEngine.getWorkspaceDir(wsId), "../../etc/passwd"))

        val created = modEngine.createFile(wsId, "res/values/strings.xml", "<resources><string name=\"a\">v1</string></resources>")
        assertTrue(created.success)

        val edited = modEngine.modifyFileWithBackup(
            wsId,
            "res/values/strings.xml",
            "<resources><string name=\"a\">v2</string></resources>",
            "Test edit"
        )
        assertTrue(edited.success)
        assertNotNull(edited.backupId)
        assertTrue(modEngine.readFileText(wsId, "res/values/strings.xml")!!.contains("v2"))

        val restored = modEngine.restoreBackup(edited.backupId!!)
        assertTrue(restored.success)
        assertTrue(modEngine.readFileText(wsId, "res/values/strings.xml")!!.contains("v1"))
    }

    @Test
    fun `patch engine blocks untrusted patches validates sha256 applies and rolls back`() = runBlocking {
        val wsId = "patch_ws"
        modEngine.createFile(wsId, "config/app.json", "{\"mode\":\"safe\"}")

        val base = PatchEntity(
            id = "p1",
            title = "Test mode change",
            targetAppPackage = "com.sandbox.demo",
            targetVersion = "1.0.0",
            targetFilePath = "config/app.json",
            findText = "\"safe\"",
            replaceText = "\"audit\"",
            description = "Switch mode",
            expectedSha256 = "",
            isTrusted = false
        )
        val withHash = base.copy(expectedSha256 = patchEngine.computePatchChecksum(base))

        // Untrusted patch blocked
        val blocked = patchEngine.applyPatch(wsId, withHash)
        assertFalse(blocked.success)

        // Trusted patch validated and applied
        val trusted = withHash.copy(isTrusted = true)
        val preview = patchEngine.validatePatch(wsId, trusted)
        assertTrue(preview.compatible)
        assertTrue(preview.sha256Matched)

        val applied = patchEngine.applyPatch(wsId, trusted)
        assertTrue(applied.success)
        assertTrue(modEngine.readFileText(wsId, "config/app.json")!!.contains("audit"))

        // Export & re-import defaults back to untrusted
        val json = patchEngine.exportPatchToJson(trusted)
        val imported = patchEngine.importPatchFromJson(json)
        assertNotNull(imported)
        assertFalse(imported!!.isTrusted)

        // Rollback restores original
        val saved = db.patchDao().observeAll().first().first()
        val rolled = patchEngine.rollbackPatch(saved)
        assertTrue(rolled.success)
        assertTrue(modEngine.readFileText(wsId, "config/app.json")!!.contains("safe"))
    }

    @Test
    fun patchEngineRejectsDuplicateMatches() = runBlocking {
        val wsId = "patch_duplicate_ws"
        val original = "mode=safe; fallback=safe"
        modEngine.createFile(wsId, "config/duplicate.txt", original)
        val patch = PatchEntity(id="duplicate", title="Ambiguous", targetAppPackage="com.sandbox.demo",
            targetVersion="1.0.0", targetFilePath="config/duplicate.txt", findText="safe",
            replaceText="audit", description="duplicate guard", expectedSha256="", isTrusted=true)
        val validation = patchEngine.validatePatch(wsId, patch)
        assertFalse(validation.compatible)
        assertEquals(2, validation.matchedOccurrences)
        assertTrue(validation.message.contains("Ambiguous"))
        assertFalse(patchEngine.applyPatch(wsId, patch).success)
        assertEquals(original, modEngine.readFileText(wsId, "config/duplicate.txt"))
    }

    @Test
    fun patchEngineRejectsBlankPattern() = runBlocking {
        val wsId = "patch_blank_ws"
        val original = "mode=safe"
        modEngine.createFile(wsId, "config/blank.txt", original)
        val patch = PatchEntity(id="blank", title="Blank", targetAppPackage="com.sandbox.demo",
            targetVersion="1.0.0", targetFilePath="config/blank.txt", findText="",
            replaceText="changed", description="blank guard", expectedSha256="", isTrusted=true)
        val validation = patchEngine.validatePatch(wsId, patch)
        assertFalse(validation.compatible)
        assertEquals(0, validation.matchedOccurrences)
        assertFalse(patchEngine.applyPatch(wsId, patch).success)
        assertEquals(original, modEngine.readFileText(wsId, "config/blank.txt"))
    }

    @Test
    fun `apk analysis parses valid dex and elf64 arm64 headers`() {
        val dex = ByteArray(112)
        "dex\n039\u0000".toByteArray(Charsets.US_ASCII).copyInto(dex, 0)
        val dbb = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        dbb.putInt(32, 2048)
        dbb.putInt(36, 112)
        dbb.putInt(40, 0x12345678)
        dbb.putInt(56, 120)
        dbb.putInt(60, 112)
        dbb.putInt(96, 15)
        dbb.putInt(100, 592)
        val dexInfo = apkEngine.parseDexHeader("classes.dex", dex)
        assertTrue(dexInfo.isValid)
        assertEquals("039", dexInfo.magicVersion)
        assertEquals(120, dexInfo.stringIdsSize)
        assertEquals(15, dexInfo.classDefsSize)

        val elf = ByteArray(24)
        elf[0] = 0x7F; elf[1] = 'E'.code.toByte(); elf[2] = 'L'.code.toByte(); elf[3] = 'F'.code.toByte()
        elf[4] = 2 // ELF64
        elf[5] = 1 // LE
        ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN).putShort(18, 0xB7.toShort()) // AArch64
        val elfInfo = apkEngine.parseElfHeader("lib/arm64-v8a/libsample.so", 4096, elf)
        assertTrue(elfInfo.isValid)
        assertEquals("ELF64", elfInfo.elfClass)
        assertEquals("ARM64 (AArch64)", elfInfo.machineArch)
        assertEquals("arm64-v8a", elfInfo.abiFolder)
    }

    @Test
    fun dexHeaderRejectsEntrySizeMismatchAndOutOfBoundsTables() {
        val header = ByteArray(112)
        "dex\n039\u0000".toByteArray(Charsets.US_ASCII).copyInto(header, 0)
        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(32, 2048)
        bb.putInt(36, 112)
        bb.putInt(40, 0x12345678)
        bb.putInt(56, 2)
        bb.putInt(60, 2044)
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
    fun `secure key storage masks saved api keys`() {
        val storage = SecureKeyStorage(context)
        storage.saveConfig(
            providerName = "Test",
            endpointUrl = "https://api.example.com/v1",
            apiKeyInput = "sk-test-secret-9876",
            modelName = "gpt-4o-mini",
            freeModelMode = false,
            fallbackEndpointUrl = "",
            requireConsent = true
        )
        val cfg = storage.loadConfig()
        assertTrue(cfg.hasApiKey)
        assertFalse(cfg.apiKeyMasked.contains("secret"))
        assertTrue(cfg.apiKeyMasked.endsWith("9876"))
        assertEquals("sk-test-secret-9876", storage.getDecryptedApiKey())
    }

    @Test
    fun `rebuild engine validates workspace project honestly`() = runBlocking {
        val wsId = "bld_ws"
        modEngine.createStarterWorkspaceFiles(wsId, "DemoApp")
        val res = rebuildEngine.validateWorkspaceProject(wsId, "DemoApp")
        assertTrue(res.success)
        assertTrue(res.warnings.any { it.contains("Gradle") })
    }
}
