package com.example.engine

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition
import com.android.tools.smali.baksmali.BaksmaliOptions
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import com.example.core.HashUtils
import java.io.File
import java.io.StringWriter
import java.util.zip.ZipFile

data class DexClassSummary(
    val descriptor: String,
    val superClass: String?,
    val methodCount: Int,
    val fieldCount: Int,
    val sampleMethods: List<String>
)

data class DexInspectionResult(
    val success: Boolean,
    val sourceName: String,
    val apiLevel: Int,
    val totalClasses: Int,
    val totalMethods: Int,
    val totalFields: Int,
    val classes: List<DexClassSummary>,
    val error: String? = null
)

data class SmaliDisassemblyResult(
    val success: Boolean,
    val classDescriptor: String,
    val smaliCode: String,
    val error: String? = null
)

data class SmaliAssemblyResult(
    val success: Boolean,
    val outputDexPath: String?,
    val outputSizeBytes: Long,
    val outputSha256: String?,
    val verifiedClassCount: Int,
    val verifiedMethodCount: Int,
    val error: String? = null
)

/**
 * Real Google Smali / Baksmali / Dexlib2 3.0.9 engine (BSD-3-Clause).
 * Zero mocks: performs genuine DEX parsing, Baksmali disassembly, Smali assembly,
 * and immediate Dexlib2 re-parse validation directly on-device or on host JVM.
 */
object DexSmaliEngine {

    const val VERSION = "3.0.9"
    const val LICENSE = "BSD-3-Clause"
    const val OFFICIAL_SOURCE = "https://github.com/google/smali"

    fun isAvailable(): Boolean = runCatching {
        Class.forName("com.android.tools.smali.dexlib2.DexFileFactory")
        Class.forName("com.android.tools.smali.baksmali.Baksmali")
        Class.forName("com.android.tools.smali.smali.Smali")
        true
    }.getOrDefault(false)

    fun inspectDexFile(dexFile: File, maxClasses: Int = 50, apiLevel: Int = 34): DexInspectionResult {
        if (!dexFile.exists() || !dexFile.canRead()) {
            return DexInspectionResult(false, dexFile.name, apiLevel, 0, 0, 0, emptyList(), "DEX file missing or unreadable.")
        }
        return runCatching {
            val loaded = DexFileFactory.loadDexFile(dexFile, Opcodes.forApi(apiLevel))
            val allClasses: Set<ClassDef> = loaded.classes
            var totalMethods = 0
            var totalFields = 0
            val summaries = mutableListOf<DexClassSummary>()
            for (cls in allClasses) {
                val methods = cls.methods.toList()
                val fields = cls.fields.toList()
                totalMethods += methods.size
                totalFields += fields.size
                if (summaries.size < maxClasses) {
                    summaries.add(
                        DexClassSummary(
                            descriptor = cls.type,
                            superClass = cls.superclass,
                            methodCount = methods.size,
                            fieldCount = fields.size,
                            sampleMethods = methods.take(5).map { it.name }
                        )
                    )
                }
            }
            DexInspectionResult(
                success = true,
                sourceName = dexFile.name,
                apiLevel = loaded.opcodes.api,
                totalClasses = allClasses.size,
                totalMethods = totalMethods,
                totalFields = totalFields,
                classes = summaries.sortedBy { it.descriptor }
            )
        }.getOrElse {
            DexInspectionResult(false, dexFile.name, apiLevel, 0, 0, 0, emptyList(), it.localizedMessage ?: it.javaClass.simpleName)
        }
    }

    fun inspectApkDex(
        apkFile: File,
        dexEntryName: String = "classes.dex",
        maxClasses: Int = 50,
        apiLevel: Int = 34
    ): DexInspectionResult {
        if (!apkFile.exists() || !apkFile.canRead()) {
            return DexInspectionResult(false, apkFile.name, apiLevel, 0, 0, 0, emptyList(), "APK file missing or unreadable.")
        }
        val tempDex = File.createTempFile("apk_agent_dex_", ".dex")
        return try {
            val extracted = ZipFile(apkFile).use { zip ->
                val entry = zip.getEntry(dexEntryName) ?: return DexInspectionResult(
                    false, dexEntryName, apiLevel, 0, 0, 0, emptyList(), "Entry '$dexEntryName' not found in ${apkFile.name}."
                )
                zip.getInputStream(entry).use { input ->
                    tempDex.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }
            if (!extracted) {
                DexInspectionResult(false, dexEntryName, apiLevel, 0, 0, 0, emptyList(), "Failed to extract $dexEntryName.")
            } else {
                inspectDexFile(tempDex, maxClasses = maxClasses, apiLevel = apiLevel).copy(sourceName = "${apkFile.name}!$dexEntryName")
            }
        } catch (t: Throwable) {
            DexInspectionResult(false, dexEntryName, apiLevel, 0, 0, 0, emptyList(), t.localizedMessage ?: t.javaClass.simpleName)
        } finally {
            runCatching { if (tempDex.exists()) tempDex.delete() }
        }
    }

    fun disassembleClassToSmali(
        dexFile: File,
        classDescriptor: String,
        apiLevel: Int = 34
    ): SmaliDisassemblyResult {
        if (!dexFile.exists() || !dexFile.canRead()) {
            return SmaliDisassemblyResult(false, classDescriptor, "", "DEX file missing or unreadable.")
        }
        return runCatching {
            val loaded = DexFileFactory.loadDexFile(dexFile, Opcodes.forApi(apiLevel))
            val target = loaded.classes.firstOrNull { it.type == classDescriptor }
                ?: return SmaliDisassemblyResult(false, classDescriptor, "", "Class '$classDescriptor' not found in ${dexFile.name}.")
            val options = BaksmaliOptions().apply {
                this.apiLevel = apiLevel
                debugInfo = false
                localsDirective = true
            }
            val sw = StringWriter()
            BaksmaliWriter(sw).use { writer ->
                ClassDefinition(options, target).writeTo(writer)
            }
            SmaliDisassemblyResult(true, classDescriptor, sw.toString())
        }.getOrElse {
            SmaliDisassemblyResult(false, classDescriptor, "", it.localizedMessage ?: it.javaClass.simpleName)
        }
    }

    fun assembleSmaliToDex(
        smaliFiles: List<File>,
        outputDex: File,
        apiLevel: Int = 26
    ): SmaliAssemblyResult {
        if (smaliFiles.isEmpty()) {
            return SmaliAssemblyResult(false, null, 0L, null, 0, 0, "No .smali input files provided.")
        }
        if (smaliFiles.any { !it.exists() || !it.canRead() }) {
            return SmaliAssemblyResult(false, null, 0L, null, 0, 0, "One or more .smali files are missing or unreadable.")
        }
        return runCatching {
            outputDex.parentFile?.mkdirs()
            val options = SmaliOptions().apply {
                this.apiLevel = apiLevel
                outputDexFile = outputDex.absolutePath
                jobs = 1
                verboseErrors = true
            }
            val ok = Smali.assemble(options, smaliFiles.map { it.absolutePath })
            if (!ok || !outputDex.exists()) {
                return SmaliAssemblyResult(false, null, 0L, null, 0, 0, "Smali assembly failed (syntax or bytecode error).")
            }
            val verify = inspectDexFile(outputDex, maxClasses = 5, apiLevel = apiLevel)
            if (!verify.success) {
                return SmaliAssemblyResult(false, outputDex.absolutePath, outputDex.length(), HashUtils.sha256(outputDex), 0, 0, "Rebuilt DEX failed dexlib2 validation: ${verify.error}")
            }
            SmaliAssemblyResult(
                success = true,
                outputDexPath = outputDex.absolutePath,
                outputSizeBytes = outputDex.length(),
                outputSha256 = HashUtils.sha256(outputDex),
                verifiedClassCount = verify.totalClasses,
                verifiedMethodCount = verify.totalMethods
            )
        }.getOrElse {
            SmaliAssemblyResult(false, null, 0L, null, 0, 0, it.localizedMessage ?: it.javaClass.simpleName)
        }
    }
}
