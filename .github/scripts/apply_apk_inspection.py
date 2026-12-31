from pathlib import Path
import sys
root = Path(sys.argv[1]).resolve()
models = root / "app/src/main/java/com/example/domain/model/Models.kt"
engine = root / "app/src/main/java/com/example/engine/ApkAnalysisEngine.kt"
screen = root / "app/src/main/java/com/example/ui/screens/ApkAnalysisScreen.kt"
tests = root / "app/src/test/java/com/example/ApkAgentRobolectricTest.kt"

def replace_once(path, old, new, label):
    data = path.read_text(encoding="utf-8")
    if new in data:
        print("APK_INSPECTION_ALREADY_APPLIED=" + label)
        return
    if data.count(old) != 1:
        raise SystemExit(label + ": expected one anchor, found " + str(data.count(old)))
    path.write_text(data.replace(old, new, 1), encoding="utf-8")
    print("APK_INSPECTION_PATCHED=" + label)

replace_once(models, "@Immutable\ndata class ApkAnalysisReport(", """@Immutable
data class ManifestComponentAnalysis(
    val componentType: String,
    val className: String,
    val exported: Boolean,
    val enabled: Boolean,
    val permission: String?,
    val processName: String?
)

@Immutable
data class ApkAnalysisReport(""", "manifest-component-model")

replace_once(models, "    val skippedItems: List<String>,\n    val analyzedAt: Long = System.currentTimeMillis()", "    val skippedItems: List<String>,\n    val analyzedAt: Long = System.currentTimeMillis(),\n    val manifestComponents: List<ManifestComponentAnalysis> = emptyList()", "report-component-field")

replace_once(engine, "        val permissions = mutableListOf<PermissionAnalysis>()", "        val permissions = mutableListOf<PermissionAnalysis>()\n        var manifestComponents = emptyList<com.example.domain.model.ManifestComponentAnalysis>()", "component-collector")

replace_once(engine, "            val flags = PackageManager.GET_PERMISSIONS or", """            val flags = PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_PROVIDERS or""", "package-manager-component-flags")

replace_once(engine, "            requestedPerms.forEach { perm ->\n                permissions.add(classifyPermission(perm))\n            }", """            requestedPerms.forEach { perm ->
                permissions.add(classifyPermission(perm))
            }
            manifestComponents = extractManifestComponents(pkgInfo)
            if (manifestComponents.isNotEmpty()) {
                val counts = manifestComponents.groupingBy { it.componentType }.eachCount().entries
                    .sortedBy { it.key }.joinToString { it.key + "=" + it.value }
                inspected.add("Manifest Components (" + manifestComponents.size + ": " + counts + ")")
            }""", "component-extraction")

engine_data = engine.read_text(encoding="utf-8")
if "val exportedCount = manifestComponents.count { it.exported }" in engine_data:
    print("APK_INSPECTION_ALREADY_APPLIED=exported-component-review")
else:
    replace_once(engine, "        if (isDebuggable) {\n            issues.add(\"android:debuggable is enabled (review before release).\")\n        }", """        if (isDebuggable) {
                issues.add("android:debuggable is enabled (review before release).")
            }
            val exportedCount = manifestComponents.count { it.exported }
            if (exportedCount > 0) {
                issues.add("Manifest exposes " + exportedCount + " exported component(s); review intent filters and access controls.")
            }""", "exported-component-review")

assignment_candidates = [
    "            skippedItems = skipped\\n        )",
    "            skippedItems = skipped,\\n        )",
]
for assignment_anchor in assignment_candidates:
    if engine.read_text(encoding="utf-8").count(assignment_anchor) == 1:
        replace_once(
            engine,
            assignment_anchor,
            "            skippedItems = skipped,\\n            manifestComponents = manifestComponents\\n        )",
            "report-component-assignment"
        )
        break
else:
    current = engine.read_text(encoding="utf-8")
    if "manifestComponents = manifestComponents" in current:
        print("APK_INSPECTION_ALREADY_APPLIED=report-component-assignment")
    else:
        raise SystemExit("report-component-assignment: no supported constructor anchor found")

if "internal fun extractManifestComponents(" in engine.read_text(encoding="utf-8"):
    print("APK_INSPECTION_ALREADY_APPLIED=component-extraction-helper")
else:
    replace_once(engine, "    internal fun parseDexHeader(fileName: String, header: ByteArray): DexInfo {", """    internal fun extractManifestComponents(
            pkgInfo: android.content.pm.PackageInfo
        ): List<com.example.domain.model.ManifestComponentAnalysis> {
            val result = mutableListOf<com.example.domain.model.ManifestComponentAnalysis>()
            fun add(type: String, component: android.content.pm.ComponentInfo?, permission: String?) {
                if (component == null) return
                result.add(com.example.domain.model.ManifestComponentAnalysis(
                    componentType = type,
                    className = component.name.orEmpty(),
                    exported = component.exported,
                    enabled = component.enabled,
                    permission = permission,
                    processName = component.processName
                ))
            }
            pkgInfo.activities.orEmpty().forEach { add("ACTIVITY", it, it.permission) }
            pkgInfo.services.orEmpty().forEach { add("SERVICE", it, it.permission) }
            pkgInfo.receivers.orEmpty().forEach { add("RECEIVER", it, it.permission) }
            pkgInfo.providers.orEmpty().forEach { add("PROVIDER", it, it.readPermission ?: it.writePermission) }
            return result.sortedWith(compareBy<com.example.domain.model.ManifestComponentAnalysis> { it.componentType }
                .thenBy { it.className })
        }
    
        internal fun parseDexHeader(fileName: String, header: ByteArray): DexInfo {""", "component-extraction-helper")

replace_once(screen, "                // Honest Inspected vs Skipped breakdown", """                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                (if (isAr) "مكوّنات Manifest" else "Manifest Components") +
                                    " (" + report.manifestComponents.size + ")",
                                style = MaterialTheme.typography.titleSmall
                            )
                            if (report.manifestComponents.isEmpty()) {
                                Text(
                                    if (isAr) "لم تُستخرج مكوّنات Manifest من PackageManager." else "No manifest components were returned by PackageManager.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                report.manifestComponents.take(60).forEach { component ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            component.componentType + " • " + component.className,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 10.sp
                                        )
                                        Text(
                                            "exported=" + component.exported + " • enabled=" + component.enabled +
                                                (component.permission?.let { " • permission=" + it } ?: "") +
                                                (component.processName?.let { " • process=" + it } ?: ""),
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 9.sp,
                                            color = if (component.exported) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (report.manifestComponents.size > 60) {
                                    Text("Showing 60 of " + report.manifestComponents.size + " components.", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                // Honest Inspected vs Skipped breakdown""", "manifest-components-ui")

test_data = tests.read_text(encoding="utf-8")
if "fun manifestComponentInventoryPreservesTypeExportAndPermissionMetadata()" in test_data:
    print("APK_INSPECTION_ALREADY_APPLIED=manifest-component-regression-test")
else:
    replace_once(tests, "    @Before\n    fun setup() {", """    @Test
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
    
        @Before
        fun setup() {""", "manifest-component-regression-test")

print("APK_STRUCTURED_MANIFEST_INSPECTION_APPLIED=true")
