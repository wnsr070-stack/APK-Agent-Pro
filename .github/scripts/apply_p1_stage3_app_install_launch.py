from pathlib import Path
import sys

project = Path(sys.argv[1]).resolve()
src = project / "app/src/main/java/com/example"
main = src / "MainActivity.kt"
vm = project / "app/src/main/java/com/example/ui/MainViewModel.kt"
screen = project / "app/src/main/java/com/example/ui/screens/InstalledAppsScreen.kt"
manifest = project / "app/src/main/AndroidManifest.xml"
engine = src / "engine/ApkInstallLaunchEngine.kt"

markers = [
    (main, "val apkInstallPicker = rememberLauncherForActivityResult"),
    (vm, "fun inspectApkForInstall(uri: Uri)"),
    (screen, "Select APK to install"),
    (manifest, 'android.permission.REQUEST_INSTALL_PACKAGES'),
    (engine, "class ApkInstallLaunchEngine"),
]
state = [p.exists() and marker in p.read_text(encoding="utf-8") for p, marker in markers]
test_file = project / "app/src/androidTest/java/com/example/ApkInstallLaunchInstrumentedTest.kt"
test_file.parent.mkdir(parents=True, exist_ok=True)
test_source = """package com.example

import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.engine.ApkInstallLaunchEngine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ApkInstallLaunchInstrumentedTest {
    @Test
    fun installedApkIdentityAndSystemInstallerIntentAreReal() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val apk = File(context.applicationInfo.sourceDir)
        assertTrue("Installed APK must be readable", apk.isFile && apk.canRead())
        val uri = Uri.fromFile(apk)
        val engine = ApkInstallLaunchEngine(context)
        val identity = engine.inspect(uri)
        assertNull(identity.error)
        assertEquals(context.packageName, identity.packageName)
        assertNotNull(identity.versionName)
        assertNotNull(identity.versionCode)
        assertEquals(64, identity.apkSha256?.length)
        assertEquals(64, identity.signerSha256?.length)
        val intent = engine.createInstallIntent(uri)
        assertEquals(Intent.ACTION_INSTALL_PACKAGE, intent.action)
        assertEquals(uri, intent.data)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_RETURN_RESULT, false))
    }

    @Test
    fun missingLaunchTargetReturnsAnExplicitPlatformResolutionFailure() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val result = ApkInstallLaunchEngine(context).launch("com.example.stage3.missing.launch.target")
        assertTrue(result.startsWith("No launchable activity is visible"))
    }

    @Test
    fun installPermissionIsDeclaredForTheUserApprovedFlow() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        assertTrue(info.requestedPermissions.orEmpty().contains(android.Manifest.permission.REQUEST_INSTALL_PACKAGES))
    }
}
"""
if all(state):
    if not test_file.exists():
        test_file.write_text(test_source, encoding="utf-8")
        print("STAGE3_APP_INSTALL_LAUNCH_INSTRUMENTED_TEST_CREATED=true")
    else:
        print("STAGE3_APP_INSTALL_LAUNCH_ALREADY_APPLIED=true")
    raise SystemExit(0)
if any(state):
    raise SystemExit("STAGE3_APP_INSTALL_LAUNCH_PARTIAL_STATE: refusing partial patch")

def replace_once(path, old, new, label):
    value = path.read_text(encoding="utf-8")
    count = value.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected exactly one anchor, found {count}")
    path.write_text(value.replace(old, new, 1), encoding="utf-8")

replace_once(main, "import android.net.Uri\n",
             "import android.net.Uri\nimport android.app.Activity\nimport android.content.Intent\nimport android.provider.Settings\n",
             "Stage3 Android install imports")
replace_once(main, "import androidx.compose.ui.Modifier\n",
             "import androidx.compose.ui.Modifier\nimport androidx.compose.ui.platform.LocalContext\n",
             "Stage3 Compose context import")
replace_once(main,
"""private fun ApkAgentProApp(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()""",
"""private fun ApkAgentProApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val apkInstallPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspectApkForInstall(uri)
    }
    val installResult = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        viewModel.onInstallActivityResult(result.resultCode == Activity.RESULT_OK, result.resultCode == Activity.RESULT_CANCELED)
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()""",
"Stage3 activity result launchers")
replace_once(main,
"""                        onInspectApp = { app ->
                            viewModel.selectInstalledApp(app)
                            navController.navigate(AppRoutes.APK_ANALYSIS)
                        }
                    )""",
"""                        onInspectApp = { app ->
                            viewModel.selectInstalledApp(app)
                            navController.navigate(AppRoutes.APK_ANALYSIS)
                        },
                        installIdentity = uiState.installIdentity,
                        installStatus = uiState.installStatus,
                        onPickApkToInstall = { apkInstallPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                        onInstallSelectedApk = {
                            val uri = viewModel.selectedInstallUri
                            if (uri != null) {
                                if (android.os.Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                                } else installResult.launch(viewModel.createInstallIntent(uri))
                            }
                        },
                        onLaunchPackage = viewModel::launchInstalledPackage
                    )""",
"Stage3 installed-app route")
replace_once(vm, "import android.app.Application\n",
             "import android.app.Application\nimport android.content.Intent\n",
             "Stage3 ViewModel Intent import")
replace_once(vm, "import com.example.engine.InstalledAppsEngine\n",
             "import com.example.engine.InstalledAppsEngine\nimport com.example.engine.ApkInstallLaunchEngine\nimport com.example.engine.ApkIdentityReport\n",
             "Stage3 engine imports")
replace_once(vm, "    val installedApps: List<InstalledAppInfo> = emptyList(),",
             "    val installedApps: List<InstalledAppInfo> = emptyList(),\n    val installIdentity: ApkIdentityReport? = null,\n    val installStatus: String? = null,",
             "Stage3 UI state")
replace_once(vm, "    val installedAppsEngine = InstalledAppsEngine(context)\n",
             "    val installedAppsEngine = InstalledAppsEngine(context)\n    private val apkInstallLaunchEngine = ApkInstallLaunchEngine(context)\n    var selectedInstallUri: Uri? = null\n        private set\n",
             "Stage3 engine instance")
replace_once(vm, "    fun updateAppSearchQuery(query: String) {",
"""    fun inspectApkForInstall(uri: Uri) {
        selectedInstallUri = uri
        viewModelScope.launch {
            _uiState.update { it.copy(installIdentity = null, installStatus = if (it.language == AppLanguage.ARABIC) "جارٍ فحص ملف APK..." else "Inspecting APK...") }
            val result = withContext(Dispatchers.IO) { apkInstallLaunchEngine.inspect(uri) }
            _uiState.update { it.copy(installIdentity = result, installStatus = result.error ?: if (it.language == AppLanguage.ARABIC) "تم فحص APK؛ التثبيت ينتظر موافقتك من Android." else "APK inspected; Android confirmation is required to install.") }
        }
    }

    fun createInstallIntent(uri: Uri): Intent = apkInstallLaunchEngine.createInstallIntent(uri)

    fun onInstallActivityResult(success: Boolean, cancelled: Boolean) {
        val message = when {
            success -> if (_uiState.value.language == AppLanguage.ARABIC) "أبلغ Android عن نجاح التثبيت." else "Android reported installation success."
            cancelled -> if (_uiState.value.language == AppLanguage.ARABIC) "أعاد مثبت Android نتيجة إلغاء؛ قد يكون المستخدم رفض أو ألغى النظام العملية." else "Android installer returned cancelled; user or platform may have cancelled."
            else -> if (_uiState.value.language == AppLanguage.ARABIC) "لم يُرجع مثبت Android تأكيد نجاح." else "Android installer did not confirm success."
        }
        _uiState.update { it.copy(installStatus = message) }
        if (success) loadInstalledApps()
    }

    fun launchInstalledPackage(packageName: String) {
        _uiState.update { it.copy(installStatus = apkInstallLaunchEngine.launch(packageName)) }
    }

    fun updateAppSearchQuery(query: String) {""",
"Stage3 ViewModel operations")
replace_once(screen,
"""    onInspectApp: (InstalledAppInfo) -> Unit,
    modifier: Modifier = Modifier""",
"""    onInspectApp: (InstalledAppInfo) -> Unit,
    installIdentity: com.example.engine.ApkIdentityReport? = null,
    installStatus: String? = null,
    onPickApkToInstall: () -> Unit = {},
    onInstallSelectedApk: () -> Unit = {},
    onLaunchPackage: (String) -> Unit = {},
    modifier: Modifier = Modifier""",
"Stage3 screen callbacks")
replace_once(screen,
"""        OutlinedTextField(
            value = searchQuery,""",
"""        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPickApkToInstall, modifier = Modifier.fillMaxWidth()) { Text(if (isAr) "اختيار APK وتثبيته" else "Select APK to install") }
            installIdentity?.let { identity ->
                WarmCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (isAr) "هوية ملف APK" else "APK file identity", style = MaterialTheme.typography.titleSmall)
                        Text("Package: ${identity.packageName ?: "—"}", style = MaterialTheme.typography.bodySmall)
                        Text("Version: ${identity.versionName ?: "—"} (${identity.versionCode ?: "—"})", style = MaterialTheme.typography.bodySmall)
                        Text("APK SHA-256: ${identity.apkSha256 ?: "—"}", style = MaterialTheme.typography.labelSmall)
                        Text("Signer SHA-256: ${identity.signerSha256 ?: "—"}", style = MaterialTheme.typography.labelSmall)
                        if (identity.error == null) Button(onClick = onInstallSelectedApk, modifier = Modifier.fillMaxWidth()) { Text(if (isAr) "متابعة إلى تأكيد Android" else "Continue to Android confirmation") }
                    }
                }
            }
            installStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
        }
        OutlinedTextField(
            value = searchQuery,""",
"Stage3 install controls")
replace_once(screen, "            dismissButton = {\n                TextButton(onClick = {",
             "            dismissButton = {\n                TextButton(onClick = { onLaunchPackage(app.packageName) }) { Text(if (isAr) \"فتح التطبيق\" else \"Launch app\") }\n                TextButton(onClick = {",
             "Stage3 launch button")
replace_once(manifest,
             '    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />',
             '    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />\n    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES" />',
             "Stage3 install permission")

engine.parent.mkdir(parents=True, exist_ok=True)
engine.write_text("""package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.security.MessageDigest

data class ApkIdentityReport(
    val packageName: String? = null,
    val versionName: String? = null,
    val versionCode: Long? = null,
    val apkSha256: String? = null,
    val signerSha256: String? = null,
    val error: String? = null
)

class ApkInstallLaunchEngine(private val context: Context) {
    fun inspect(uri: Uri): ApkIdentityReport {
        return try {
            val file = java.io.File.createTempFile("apk-inspect-", ".apk", context.cacheDir)
            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: return ApkIdentityReport(error = "Unable to read selected APK URI")
                input.use { source -> file.outputStream().use { target -> source.copyTo(target) } }
                val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
                val info = (if (Build.VERSION.SDK_INT >= 33) {
                    context.packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
                }) ?: return ApkIdentityReport(error = "Android could not parse this APK")
                val signer = if (Build.VERSION.SDK_INT >= 28) {
                    info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
                } else {
                    @Suppress("DEPRECATION")
                    info.signatures?.firstOrNull()?.toByteArray()
                }
                val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                ApkIdentityReport(info.packageName, info.versionName, version, sha256(file), signer?.let(::sha256))
            } finally {
                file.delete()
            }
        } catch (error: Exception) {
            ApkIdentityReport(error = "APK inspection failed: ${error.javaClass.simpleName}: ${error.message ?: "no detail"}")
        }
    }

    fun createInstallIntent(uri: Uri): Intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        putExtra(Intent.EXTRA_RETURN_RESULT, true)
    }

    fun launch(packageName: String): String {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return "No launchable activity is visible for $packageName"
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Launch intent dispatched for $packageName"
        } catch (error: Exception) {
            "Launch failed for $packageName: ${error.javaClass.simpleName}: ${error.message ?: "no detail"}"
        }
    }

    private fun sha256(file: java.io.File): String = file.inputStream().use { input ->
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            md.update(buffer, 0, count)
        }
        md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
""", encoding="utf-8")
test_file.write_text(test_source, encoding="utf-8")
print("STAGE3_APP_INSTALL_LAUNCH_PATCH_VERSION=2")
print("STAGE3_APP_INSTALL_LAUNCH_PATCH_APPLIED=true")
