#!/usr/bin/env python3
from pathlib import Path

root = Path("app-source/Apk_agent_pro")
settings = root / "settings.gradle.kts"
settings_text = settings.read_text()
if 'include(":stage2demo")' not in settings_text:
    settings.write_text(settings_text.rstrip() + '\n\ninclude(":stage2demo")\n')

demo = root / "stage2demo"
(demo / "src/main/java/com/example/stage2demo").mkdir(parents=True, exist_ok=True)
(demo / "build.gradle.kts").write_text("""plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.stage2demo"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.stage2demo"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    signingConfigs {
        create("ciDebug") {
            storeFile = rootProject.file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("ciDebug")
        }
    }
}
""")
(demo / "src/main/AndroidManifest.xml").write_text("""<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:theme="@android:style/Theme.Material.Light.NoActionBar"
        android:label="APK Agent Stage 2 Demo" android:allowBackup="false">
        <activity android:name=".MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
""")
(demo / "src/main/java/com/example/stage2demo/MainActivity.kt").write_text("""package com.example.stage2demo

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "STAGE2_ORIGINAL_TEXT"
            textSize = 24f
            contentDescription = "STAGE2_ORIGINAL_TEXT"
        })
    }
}
""")

test = root / "app/src/test/java/com/example/Stage2RealSmaliDemoTest.kt"
test.parent.mkdir(parents=True, exist_ok=True)
test.write_text(r'''package com.example

import com.example.engine.ApkSigningEngine
import com.example.engine.DexMergeEngine
import com.example.engine.DexSmaliEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

class Stage2RealSmaliDemoTest {
    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }

    @Test
    fun realDemoApk_isInspectedPatchedRebuiltSignedAndVerifiedWithoutChangingOriginal() {
        val source = File("stage2demo/build/outputs/apk/debug/stage2demo-debug.apk")
        assertTrue("Stage 2 demo APK was not built: ${source.absolutePath}", source.isFile)
        val originalHash = sha256(source)
        val descriptor = "Lcom/example/stage2demo/MainActivity;"

        val inspection = DexSmaliEngine.inspectApkDex(source, "classes.dex", 100, 34)
        assertTrue("Demo DEX inspection failed: ${inspection.error}", inspection.success)
        assertTrue(inspection.classes.any { it.descriptor == descriptor })

        val temp = kotlin.io.path.createTempDirectory("stage2-real-smali-").toFile()
        try {
            val dex = File(temp, "classes.dex")
            ZipFile(source).use { zip ->
                val entry = zip.getEntry("classes.dex") ?: error("Demo APK does not contain classes.dex")
                zip.getInputStream(entry).use { input ->
                    dex.outputStream().use { output -> input.copyTo(output) }
                }
            }
            val before = DexSmaliEngine.disassembleClassToSmali(dex, descriptor, 34)
            assertTrue("Baksmali failed: ${before.error}", before.success)
            assertTrue(before.smaliCode.contains("STAGE2_ORIGINAL_TEXT"))
            val patchedText = before.smaliCode.replace("STAGE2_ORIGINAL_TEXT", "STAGE2_PATCHED_TEXT")
            assertFalse("Target string was not changed", patchedText == before.smaliCode)
            assertEquals(1, Regex("STAGE2_PATCHED_TEXT").findAll(patchedText).count())

            val smali = File(temp, "MainActivity.smali").apply { writeText(patchedText) }
            val replacementDex = File(temp, "replacement.dex")
            val assembled = DexSmaliEngine.assembleSmaliToDex(listOf(smali), replacementDex, 34)
            assertTrue("Modified Smali assembly failed: ${assembled.error}", assembled.success)

            val merged = DexMergeEngine.mergeDexEntries(
                source, mapOf("classes.dex" to replacementDex.readBytes()), 34
            )
            assertEquals(setOf("classes.dex"), merged.keys)
            val output = File(temp, "stage2demo-patched.apk")
            val signed = ApkSigningEngine.repackAndSignApk(
                sourceApk = source,
                outputApk = output,
                entryReplacements = merged,
                keystoreFile = File("debug.keystore"),
                storePassword = "android".toCharArray(),
                keyAlias = "androiddebugkey",
                keyPassword = "android".toCharArray()
            )
            assertTrue("Repack/sign failed: ${signed.message}", signed.success)
            assertTrue(output.isFile && output.length() > 0L)
            assertTrue("Modified APK signature invalid", ApkSigningEngine.verifyApkSignature(output).isVerified)
            assertEquals("Original demo APK was modified", originalHash, sha256(source))

            val patchedDex = File(temp, "patched-classes.dex")
            ZipFile(output).use { zip ->
                zip.getInputStream(zip.getEntry("classes.dex")).use { input ->
                    patchedDex.outputStream().use { out -> input.copyTo(out) }
                }
            }
            val after = DexSmaliEngine.disassembleClassToSmali(patchedDex, descriptor, 34)
            assertTrue("Patched DEX cannot be disassembled: ${after.error}", after.success)
            assertTrue(after.smaliCode.contains("STAGE2_PATCHED_TEXT"))
            assertFalse(after.smaliCode.contains("STAGE2_ORIGINAL_TEXT"))

            val evidence = File("app/build/stage2-evidence").apply { mkdirs() }
            source.copyTo(File(evidence, "stage2demo-original.apk"), overwrite = true)
            output.copyTo(File(evidence, "stage2demo-patched.apk"), overwrite = true)
            File(evidence, "stage2-smali-report.txt").writeText(
                "STAGE2_REAL_DEMO_PATCH=true\n" +
                "TARGET_CLASS=$descriptor\n" +
                "ORIGINAL_APK_SHA256=$originalHash\n" +
                "PATCHED_APK_SHA256=${sha256(output)}\n" +
                "ORIGINAL_PRESERVED=${sha256(source) == originalHash}\n" +
                "PATCHED_DEX_CONTAINS=STAGE2_PATCHED_TEXT\n" +
                "SIGNATURE_VERIFIED=true\n"
            )
        } finally {
            temp.deleteRecursively()
        }
    }
}
''')
print("STAGE2_DEMO_AND_REAL_SMALI_TEST_PREPARED")
