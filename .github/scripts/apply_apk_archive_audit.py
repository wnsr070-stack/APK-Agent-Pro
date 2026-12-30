from pathlib import Path
import sys

root = Path(sys.argv[1]).resolve()
base = root / "app/src/main/java/com/example"
models = base / "domain/model/Models.kt"
engine = base / "engine/ApkAnalysisEngine.kt"
screen = base / "ui/screens/ApkAnalysisScreen.kt"
tests = root / "app/src/test/java/com/example/ApkAgentRobolectricTest.kt"

def replace_once(path, old, new, marker, label):
    data = path.read_text(encoding="utf-8")
    if marker in data:
        print("APK_ARCHIVE_AUDIT_ALREADY_APPLIED=" + label)
        return
    count = data.count(old)
    if count != 1:
        raise SystemExit(label + ": expected one anchor, found " + str(count))
    path.write_text(data.replace(old, new, 1), encoding="utf-8")
    print("APK_ARCHIVE_AUDIT_PATCHED=" + label)

replace_once(models, "@Immutable\ndata class ManifestComponentAnalysis(",
"""@Immutable
data class ArchiveSafetyReport(
    val duplicateEntries: List<String>,
    val unsafePaths: List<String>,
    val oversizedEntries: List<String>,
    val extremeCompressionEntries: List<String>,
    val totalUncompressedBytes: Long,
    val entryCount: Int,
    val isSafe: Boolean
)

@Immutable
data class ManifestComponentAnalysis(""", "data class ArchiveSafetyReport", "archive-safety-model")

replace_once(models, "    val manifestComponents: List<ManifestComponentAnalysis> = emptyList()",
"""    val manifestComponents: List<ManifestComponentAnalysis> = emptyList(),
    val archiveSafety: ArchiveSafetyReport? = null""", "val archiveSafety: ArchiveSafetyReport?", "report-archive-safety-field")


replace_once(engine, "        var hasObfuscatedHint = false",
"""        var hasObfuscatedHint = false
        val seenArchiveNames = mutableSetOf<String>()
        val duplicateArchiveNames = linkedSetOf<String>()
        val unsafeArchivePaths = linkedSetOf<String>()
        val oversizedArchiveEntries = linkedSetOf<String>()
        val extremeCompressionEntries = linkedSetOf<String>()
        var totalUncompressedBytes = 0L
        var archiveSafetyEntryCount = 0""", "val seenArchiveNames", "archive-audit-collectors")

replace_once(engine, "                    val e = enum.nextElement()\n                    if (e.isDirectory) continue",
"""                    val e = enum.nextElement()
                    archiveSafetyEntryCount++
                    val normalizedName = e.name.replace(92.toChar(), '/')
                    if (!seenArchiveNames.add(normalizedName)) duplicateArchiveNames.add(normalizedName)
                    val pathParts = normalizedName.split('/')
                    val hasWindowsDrivePrefix = normalizedName.length >= 2 &&
                        normalizedName[0].isLetter() && normalizedName[1] == ':'
                    if (normalizedName.startsWith("/") || hasWindowsDrivePrefix ||
                        pathParts.any { part -> part == ".." } || normalizedName.indexOf(0.toChar()) >= 0) {
                        unsafeArchivePaths.add(e.name)
                    }
                    val declaredSize = e.size.coerceAtLeast(0L)
                    totalUncompressedBytes = if (Long.MAX_VALUE - totalUncompressedBytes < declaredSize) Long.MAX_VALUE
                        else totalUncompressedBytes + declaredSize
                    if (declaredSize > 256L * 1024L * 1024L) oversizedArchiveEntries.add(e.name)
                    if (declaredSize >= 1024L * 1024L && e.compressedSize > 0L &&
                        declaredSize.toDouble() / e.compressedSize.toDouble() > 200.0) {
                        extremeCompressionEntries.add(e.name)
                    }
                    if (e.isDirectory) continue""", "val normalizedName", "archive-entry-audit")

engine_data = engine.read_text(encoding="utf-8")
archive_safety_declarations = engine_data.count("val archiveSafety =")
exported_count_anchor = "        val exportedCount = manifestComponents.count { it.exported }"
exported_count_declarations = engine_data.count(exported_count_anchor)
if exported_count_declarations != 1:
    raise SystemExit(
        "archive-safety-evaluation: expected exactly one exportedCount declaration before archive audit, found "
        + str(exported_count_declarations)
    )
if archive_safety_declarations > 1:
    raise SystemExit("archive-safety-evaluation: source already contains duplicate archiveSafety declarations")
if archive_safety_declarations == 1:
    print("APK_ARCHIVE_AUDIT_ALREADY_APPLIED=archive-safety-evaluation")
else:
    collector_index = engine_data.find("val seenArchiveNames")
    target_index = engine_data.find(exported_count_anchor, collector_index)
    if collector_index < 0 or target_index < 0:
        raise SystemExit("archive-safety-evaluation: no exported-component anchor after archive collectors")
    new_evaluation = """        val archiveSafety = com.example.domain.model.ArchiveSafetyReport(
            duplicateEntries = duplicateArchiveNames.toList(),
            unsafePaths = unsafeArchivePaths.toList(),
            oversizedEntries = oversizedArchiveEntries.toList(),
            extremeCompressionEntries = extremeCompressionEntries.toList(),
            totalUncompressedBytes = totalUncompressedBytes,
            entryCount = archiveSafetyEntryCount,
            isSafe = duplicateArchiveNames.isEmpty() && unsafeArchivePaths.isEmpty() &&
                oversizedArchiveEntries.isEmpty() && extremeCompressionEntries.isEmpty() &&
                archiveSafetyEntryCount <= 100_000 && totalUncompressedBytes <= 1024L * 1024L * 1024L
        )
        if (duplicateArchiveNames.isNotEmpty()) issues.add("Archive contains duplicate entry names.")
        if (unsafeArchivePaths.isNotEmpty()) issues.add("Archive contains absolute or traversal-style paths.")
        if (oversizedArchiveEntries.isNotEmpty()) issues.add("Archive contains entries larger than 256 MiB.")
        if (extremeCompressionEntries.isNotEmpty()) issues.add("Archive contains entries with compression ratio above 200:1.")
        if (archiveSafetyEntryCount > 100_000) issues.add("Archive entry count exceeds the 100,000-entry safety limit.")
        if (totalUncompressedBytes > 1024L * 1024L * 1024L) issues.add("Archive declared uncompressed size exceeds 1 GiB.")
"""
    engine.write_text(engine_data[:target_index] + new_evaluation + engine_data[target_index:], encoding="utf-8")
    print("APK_ARCHIVE_AUDIT_PATCHED=archive-safety-evaluation")
    engine_data = engine.read_text(encoding="utf-8")
    if engine_data.count(exported_count_anchor) != 1:
        raise SystemExit("archive-safety-evaluation: exportedCount declaration count changed during insertion")
    if engine_data.count("val archiveSafety =") != 1:
        raise SystemExit("archive-safety-evaluation: archiveSafety declaration count is not exactly one")


replace_once(engine, "            manifestComponents = manifestComponents\n        )",
"""            manifestComponents = manifestComponents,
            archiveSafety = archiveSafety
        )""", "archiveSafety = archiveSafety", "archive-safety-report-assignment")

replace_once(screen, "                // DEX Header Inspector",
"""                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val audit = report.archiveSafety
                            Text(if (isAr) "سلامة أرشيف APK" else "APK Archive Safety",
                                style = MaterialTheme.typography.titleSmall)
                            if (audit == null) {
                                Text(if (isAr) "بيانات فحص الأرشيف غير متاحة." else "Archive safety data unavailable.",
                                    style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text((if (audit.isSafe) "SAFE" else "REVIEW REQUIRED") +
                                    " • " + audit.entryCount + " entries • " +
                                    HashUtils.formatFileSize(audit.totalUncompressedBytes),
                                    fontWeight = FontWeight.Bold,
                                    color = if (audit.isSafe) semantic.statusSuccess else MaterialTheme.colorScheme.error)
                                Text("Duplicates: ${audit.duplicateEntries.size} • Unsafe paths: ${audit.unsafePaths.size} • Oversized: ${audit.oversizedEntries.size} • High ratio: ${audit.extremeCompressionEntries.size}",
                                    fontFamily = JetBrainsMonoFamily, fontSize = 10.sp)
                                (audit.duplicateEntries + audit.unsafePaths + audit.oversizedEntries +
                                    audit.extremeCompressionEntries).take(8).forEach { finding ->
                                    Text("• " + finding, fontFamily = JetBrainsMonoFamily, fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                // DEX Header Inspector""", "APK Archive Safety", "archive-safety-ui")

replace_once(tests, "    @Before\n    fun setup() {",
"""    @Test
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
    fun setup() {""", "fun archiveSafetyAuditFlagsTraversalPathsAndAcceptsNormalArchives", "archive-safety-regression-test")

print("APK_ARCHIVE_SAFETY_AUDIT_APPLIED=true")
