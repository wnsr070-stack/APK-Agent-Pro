package com.example

import android.net.Uri
import android.content.Intent
import android.app.Activity
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.AppRoutes
import com.example.ui.MainViewModel
import com.example.ui.screens.ApkAnalysisScreen
import com.example.ui.screens.ApkCompareScreen
import com.example.ui.screens.BackupsScreen
import com.example.ui.screens.CodeInspectorScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.InstalledAppsScreen
import com.example.ui.screens.MemorySandboxScreen
import com.example.ui.screens.PatchManagerScreen
import com.example.ui.screens.RebuildExportScreen
import com.example.ui.screens.ResourceDoctorScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignatureSecurityScreen
import com.example.ui.screens.TeamSkillsScreen
import com.example.ui.screens.ToolRepoLabScreen
import com.example.ui.screens.ToolsHubScreen
import com.example.ui.screens.WorkspaceScreen
import com.example.ui.theme.ApkAgentProTheme
import com.example.ui.theme.AppLanguage

private data class BottomNavItem(
    val route: String,
    val labelAr: String,
    val labelEn: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ApkAgentProApp(viewModel = viewModel)
        }
    }
}

@Composable
private fun ApkAgentProApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val apkInstallPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) viewModel.inspectApkForInstall(uri) }
    val installResult = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result -> viewModel.onInstallActivityResult(result.resultCode == Activity.RESULT_OK, result.resultCode == Activity.RESULT_CANCELED) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val coordinatorState by viewModel.coordinatorState.collectAsStateWithLifecycle()
    val recentItems by viewModel.recentItems.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val patches by viewModel.patches.collectAsStateWithLifecycle()
    val backups by viewModel.backups.collectAsStateWithLifecycle()
    val reports by viewModel.reports.collectAsStateWithLifecycle()
    val taskHistory by viewModel.taskHistory.collectAsStateWithLifecycle()
    val memoryScans by viewModel.memoryScans.collectAsStateWithLifecycle()
    val buildRecords by viewModel.buildRecords.collectAsStateWithLifecycle()

    val isAr = uiState.language == AppLanguage.ARABIC
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.HOME

    // Zero-permission Storage Access Framework picker for APK / ZIP archives
    val archivePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importArchiveFromUri(uri)
            navController.navigate(AppRoutes.APK_ANALYSIS)
        }
    }

    val openArchivePicker = {
        archivePicker.launch(
            arrayOf(
                "application/vnd.android.package-archive",
                "application/zip",
                "application/octet-stream"
            )
        )
    }

    val comparePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.compareArchiveWithActive(uri)
        }
    }

    val openComparePicker = {
        comparePicker.launch(
            arrayOf(
                "application/vnd.android.package-archive",
                "application/zip",
                "application/octet-stream"
            )
        )
    }

    var pendingKeystoreUri by remember { mutableStateOf<Uri?>(null) }
    var ksStorePass by remember { mutableStateOf("") }
    var ksAlias by remember { mutableStateOf("") }
    var ksKeyPass by remember { mutableStateOf("") }

    val keystorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingKeystoreUri = uri
        }
    }

    val openKeystorePicker = {
        keystorePicker.launch(arrayOf("*/*"))
    }

    LaunchedEffect(uiState.snackMessage) {
        uiState.snackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnack()
        }
    }

    val bottomItems = remember {
        listOf(
            BottomNavItem(AppRoutes.HOME, "الرئيسية", "Home", Icons.Filled.Home, Icons.Outlined.Home),
            BottomNavItem(AppRoutes.INSPECTOR, "المستكشف", "Inspector", Icons.Filled.Code, Icons.Outlined.Code),
            BottomNavItem(AppRoutes.WORKSPACE, "الوكلاء", "Agents", Icons.Filled.Psychology, Icons.Outlined.Psychology),
            BottomNavItem(AppRoutes.TOOLS, "الأدوات", "Tools", Icons.Filled.Build, Icons.Outlined.Build),
            BottomNavItem(AppRoutes.SETTINGS, "الإعدادات", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
        )
    }
    val topLevelRoutes = remember { bottomItems.map { it.route }.toSet() }

    ApkAgentProTheme(
        themeMode = uiState.themeMode,
        language = uiState.language
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (currentRoute in topLevelRoutes) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        bottomItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (currentRoute != item.route) {
                                        navController.navigate(item.route) {
                                            popUpTo(AppRoutes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = if (isAr) item.labelAr else item.labelEn
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (isAr) item.labelAr else item.labelEn,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.secondary,
                                    selectedTextColor = MaterialTheme.colorScheme.secondary,
                                    indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = AppRoutes.HOME,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                composable(AppRoutes.HOME) {
                    HomeScreen(
                        language = uiState.language,
                        recentItems = recentItems,
                        activeTargetName = uiState.activeTargetName,
                        skillCount = skills.size,
                        onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) },
                        onOpenTeamSkills = { navController.navigate(AppRoutes.TEAM_SKILLS) },
                        onOpenInstalledApps = { navController.navigate(AppRoutes.INSTALLED_APPS) },
                        onImportArchive = openArchivePicker,
                        onInspectSelfApk = {
                            viewModel.inspectOwnAppApk()
                            navController.navigate(AppRoutes.APK_ANALYSIS)
                        },
                        onOpenRecent = { item ->
                            viewModel.openRecentItem(item)
                            navController.navigate(AppRoutes.APK_ANALYSIS)
                        },
                        onRemoveRecent = viewModel::removeRecentItem,
                        onOpenWorkspace = { navController.navigate(AppRoutes.WORKSPACE) },
                        onOpenInspector = { navController.navigate(AppRoutes.INSPECTOR) }
                    )
                }

                composable(AppRoutes.INSPECTOR) {
                    CodeInspectorScreen(
                        language = uiState.language,
                        activeTargetName = uiState.activeTargetName,
                        workspaceFiles = uiState.workspaceFiles,
                        archiveEntries = uiState.archiveEntries,
                        searchQuery = uiState.inspectorSearchQuery,
                        selectedFilePath = uiState.selectedFilePath,
                        selectedFileIsArchive = uiState.selectedFileIsArchive,
                        selectedFileText = uiState.selectedFileText,
                        selectedFileHex = uiState.selectedFileHex,
                        selectedFileSha256 = uiState.selectedFileSha256,
                        selectedFileSize = uiState.selectedFileSize,
                        editorDraft = uiState.editorDraft,
                        editorDiffPreview = uiState.editorDiffPreview,
                        getRelativePath = viewModel::getWorkspaceRelativePath,
                        onSearchChange = viewModel::updateInspectorSearch,
                        onImportArchive = openArchivePicker,
                        onOpenWorkspaceFile = viewModel::openWorkspaceFile,
                        onOpenArchiveEntry = viewModel::openArchiveEntry,
                        onExtractArchiveEntry = viewModel::extractSelectedArchiveEntryToWorkspace,
                        onDraftChange = viewModel::updateEditorDraft,
                        onSaveEdit = viewModel::saveWorkspaceFileEdit,
                        onCreateFile = viewModel::createNewWorkspaceFile,
                        onDeleteFile = viewModel::deleteWorkspaceFile,
                        onCloseFile = viewModel::closeSelectedFile
                    )
                }

                composable(AppRoutes.WORKSPACE) {
                    WorkspaceScreen(
                        language = uiState.language,
                        activeTargetName = uiState.activeTargetName,
                        coordinatorState = coordinatorState,
                        taskHistory = taskHistory,
                        hasAiProviderConfigured = uiState.providerConfig.endpointUrl.isNotBlank(),
                        onSetMode = viewModel::setExecutionMode,
                        onSendPrompt = viewModel::sendAgentPrompt,
                        onPause = viewModel::pauseWorkflow,
                        onResume = viewModel::resumeWorkflow,
                        onCancel = viewModel::cancelWorkflow,
                        onApprove = viewModel::approvePendingAction,
                        onClearChat = viewModel::clearAgentChat,
                        onNavigateToRoute = { route -> navController.navigate(route) }
                    )
                }

                composable(AppRoutes.TOOLS) {
                    ToolsHubScreen(
                        language = uiState.language,
                        onNavigate = { route -> navController.navigate(route) }
                    )
                }

                composable(AppRoutes.SETTINGS) {
                    SettingsScreen(
                        language = uiState.language,
                        themeMode = uiState.themeMode,
                        providerConfig = uiState.providerConfig,
                        isTestingConnection = uiState.isTestingConnection,
                        testConnectionResult = uiState.testConnectionResult,
                        onChangeLanguage = viewModel::setLanguage,
                        onChangeTheme = viewModel::setThemeMode,
                        onSaveProvider = viewModel::saveProviderSettings,
                        onClearApiKey = viewModel::clearSavedApiKey,
                        onTestConnection = viewModel::testProviderConnection
                    )
                }

                composable(AppRoutes.TEAM_SKILLS) {
                    TeamSkillsScreen(
                        language = uiState.language,
                        themeMode = uiState.themeMode,
                        skills = skills,
                        onBack = { navController.popBackStack() },
                        onAddSkill = viewModel::addUserSkill,
                        onToggleSkill = viewModel::toggleSkillEnabled,
                        onDeleteUserSkill = viewModel::deleteUserSkill,
                        onChangeTheme = viewModel::setThemeMode,
                        onChangeLanguage = viewModel::setLanguage,
                        onTestSkill = viewModel::testAndVerifySkill,
                        onBumpSkillVersion = viewModel::bumpSkillVersion,
                        onImportSkillJson = viewModel::importSkillJson,
                        onExportSkillJson = viewModel::exportSkillJson
                    )
                }

                composable(AppRoutes.INSTALLED_APPS) {
                    InstalledAppsScreen(
                        language = uiState.language,
                        apps = uiState.installedApps,
                        isLoading = uiState.isLoadingApps,
                        searchQuery = uiState.appSearchQuery,
                        getAppIcon = viewModel.installedAppsEngine::getAppIcon,
                        onBack = { navController.popBackStack() },
                        onLoadApps = viewModel::loadInstalledApps,
                        onSearchChange = viewModel::updateAppSearchQuery,
                        onInspectApp = { app ->
                            viewModel.selectInstalledApp(app)
                            navController.navigate(AppRoutes.APK_ANALYSIS)
                        },
                        installIdentity = uiState.installIdentity,
                        installStatus = uiState.installStatus,
                        onPickApkToInstall = { apkInstallPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream")) },
                        onInstallSelectedApk = {
                            val uri = viewModel.selectedInstallUri
                            if (uri != null) {
                                if (android.os.Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                                else installResult.launch(viewModel.createInstallIntent(uri))
                            }
                        },
                        onLaunchPackage = viewModel::launchInstalledPackage
                    )
                }

                composable(AppRoutes.RESOURCE_DOCTOR) {
                    ResourceDoctorScreen(
                        language = uiState.language,
                        activeTargetName = uiState.activeTargetName,
                        hasActiveApk = uiState.activeArchivePath?.endsWith(".apk", ignoreCase = true) == true,
                        report = uiState.resourceDoctorReport,
                        isInspecting = uiState.isInspectingResources,
                        onInspect = viewModel::inspectActiveApkResources,
                        onImportApk = openArchivePicker,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(AppRoutes.APK_ANALYSIS) {
                    ApkAnalysisScreen(
                        language = uiState.language,
                        report = uiState.analysisReport,
                        isAnalyzing = uiState.isAnalyzing,
                        dexInspection = uiState.dexInspection,
                        onRunDexlib2Inspection = viewModel::inspectActiveApkWithDexlib2,
                        onDisassembleClass = { descriptor ->
                            viewModel.disassembleDexClass(descriptor) {
                                navController.navigate(AppRoutes.INSPECTOR)
                            }
                        },
                        onBack = { navController.popBackStack() },
                        onImportArchive = openArchivePicker,
                        onOpenInspector = { navController.navigate(AppRoutes.INSPECTOR) }
                    )
                }

                composable(AppRoutes.MEMORY_SANDBOX) {
                    MemorySandboxScreen(
                        language = uiState.language,
                        regions = viewModel.memorySandbox.regions,
                        selectedRegion = uiState.memorySelectedRegion,
                        results = uiState.memoryResults,
                        watchedCells = uiState.watchedMemory,
                        hexDump = uiState.memoryHexDump,
                        scanHistory = memoryScans,
                        ownProcessMaps = uiState.ownProcessMaps,
                        parsedProcessMaps = uiState.parsedProcessMaps,
                        ownTelemetry = uiState.ownTelemetry,
                        snapshots = uiState.memorySnapshots,
                        snapshotDiffEntries = uiState.memoryDiffEntries,
                        snapshotDiffText = uiState.snapshotDiffText,
                        guestAccessStatus = uiState.guestAccessStatus,
                        targetConnected = uiState.memoryTargetConnected,
                        targetBusy = uiState.memoryTargetBusy,
                        targetStatus = uiState.memoryTargetStatus,
                        targetValues = uiState.memoryTargetValues,
                        targetAudit = uiState.memoryTargetAudit,
                        onConnectTarget = viewModel::connectMemoryTarget,
                        onDisconnectTarget = viewModel::disconnectMemoryTarget,
                        onRefreshTarget = viewModel::refreshMemoryTarget,
                        onWriteTargetValue = viewModel::writeMemoryTargetValue,
                        onRefreshDiagnostics = viewModel::refreshMemoryDiagnostics,
                        onRangeSearch = viewModel::runMemoryRangeSearch,
                        onCaptureSnapshot = viewModel::captureMemorySnapshot,
                        onCompareSnapshot = viewModel::compareMemorySnapshot,
                        onDeleteSnapshot = viewModel::deleteMemorySnapshot,
                        onFilterMaps = viewModel::filterOwnProcessMaps,
                        onBack = { navController.popBackStack() },
                        onSelectRegion = viewModel::selectMemoryRegion,
                        onSearch = viewModel::runMemorySearch,
                        onWriteValue = viewModel::writeSandboxMemory,
                        onSimulateTick = viewModel::simulateMemoryTick,
                        onResetSandbox = viewModel::resetMemorySandbox,
                        onToggleWatch = viewModel::toggleMemoryWatch
                    )
                }

                composable(AppRoutes.PATCH_MANAGER) {
                    PatchManagerScreen(
                        language = uiState.language,
                        patches = patches,
                        targetPackageName = uiState.analysisReport?.packageName,
                        targetVersionName = uiState.analysisReport?.versionName,
                        onBack = { navController.popBackStack() },
                        onAddPatch = viewModel::addPatch,
                        onToggleTrusted = viewModel::togglePatchTrusted,
                        onDeletePatch = viewModel::deletePatch,
                        onPreviewPatch = viewModel::previewPatch,
                        onApplyPatch = viewModel::applyPatch,
                        onRollbackPatch = viewModel::rollbackPatch,
                        onExportPatchJson = viewModel::exportPatchJson,
                        onImportPatchJson = viewModel::importPatchJson
                    )
                }

                composable(AppRoutes.REBUILD_EXPORT) {
                    RebuildExportScreen(
                        language = uiState.language,
                        activeTargetName = uiState.activeTargetName,
                        hasActiveArchive = !uiState.activeArchivePath.isNullOrBlank(),
                        isBuilding = uiState.isBuilding,
                        lastResult = uiState.lastBuildResult,
                        buildHistory = buildRecords,
                        smaliBuildSummary = uiState.smaliBuildSummary,
                        repackSignSummary = uiState.repackSignSummary,
                        onAssembleWorkspaceSmali = viewModel::assembleWorkspaceSmaliDex,
                        onRepackAndSignWithKeystore = openKeystorePicker,
                        onBack = { navController.popBackStack() },
                        onValidateWorkspace = viewModel::validateCurrentWorkspace,
                        onExportWorkspaceZip = viewModel::exportWorkspaceZip,
                        onExportActiveApk = viewModel::exportActiveApk
                    )
                }

                composable(AppRoutes.SIGNATURE_SECURITY) {
                    SignatureSecurityScreen(
                        language = uiState.language,
                        activeTargetName = uiState.activeTargetName,
                        signatureDecision = uiState.signatureDecision,
                        apkVerification = uiState.apkVerification,
                        capabilityProbe = uiState.capabilityProbe,
                        securityFindings = uiState.securityFindings,
                        onBack = { navController.popBackStack() },
                        onRunAudit = viewModel::runSignatureAndSecurityAudit
                    )
                }

                composable(AppRoutes.TOOL_REPO_LAB) {
                    ToolRepoLabScreen(
                        language = uiState.language,
                        virtualLabStatus = uiState.virtualLabStatus,
                        capabilityProbe = uiState.capabilityProbe,
                        toolCatalog = uiState.toolCatalog,
                        engineDescriptors = uiState.engineDescriptors,
                        guestProfiles = uiState.guestProfiles,
                        guestLogs = uiState.guestLogs,
                        activeTransport = uiState.activeTransport,
                        lastToolActionMessage = uiState.lastToolActionMessage,
                        onSelectTransport = viewModel::selectGuestTransport,
                        onGuestAction = viewModel::runGuestAction,
                        onCreateGuestProfile = viewModel::createGuestProfile,
                        onRunToolSelfTest = viewModel::runToolSelfTest,
                        onUninstallTool = viewModel::uninstallToolArtifact,
                        onBack = { navController.popBackStack() },
                        onRefresh = viewModel::refreshEnvironmentCapabilities
                    )
                }

                composable(AppRoutes.APK_COMPARE) {
                    ApkCompareScreen(
                        language = uiState.language,
                        activeTargetName = uiState.activeTargetName,
                        hasActiveArchive = !uiState.activeArchivePath.isNullOrBlank(),
                        isComparing = uiState.isComparing,
                        compareResult = uiState.compareResult,
                        onBack = { navController.popBackStack() },
                        onPickSecondArchive = openComparePicker
                    )
                }

                composable(AppRoutes.REPORTS) {
                    ReportsScreen(
                        language = uiState.language,
                        reports = reports,
                        onBack = { navController.popBackStack() },
                        onDeleteReport = viewModel::deleteReport,
                        onExportReport = viewModel::exportReportText
                    )
                }

                composable(AppRoutes.BACKUPS) {
                    BackupsScreen(
                        language = uiState.language,
                        backups = backups,
                        onBack = { navController.popBackStack() },
                        onRestore = viewModel::restoreBackup
                    )
                }
            }
        }

        pendingKeystoreUri?.let { uri ->
            AlertDialog(
                onDismissRequest = {
                    pendingKeystoreUri = null
                    ksStorePass = ""
                    ksAlias = ""
                    ksKeyPass = ""
                },
                title = {
                    Text(if (isAr) "توقيع نسخة APK بمفتاح مصرح به" else "Sign APK Copy with Keystore")
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isAr)
                                "أدخل بيانات ملف Keystore المحدد. لا يتم تخزين كلمات المرور أو تعديل الـ APK الأصلي."
                            else
                                "Enter credentials for the selected keystore. Passwords are wiped after signing and the original APK is never overwritten.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = ksAlias,
                            onValueChange = { ksAlias = it },
                            label = { Text(if (isAr) "اسم المفتاح (Key Alias)" else "Key Alias") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ksStorePass,
                            onValueChange = { ksStorePass = it },
                            label = { Text(if (isAr) "كلمة مرور المتجر (Store Password)" else "Store Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ksKeyPass,
                            onValueChange = { ksKeyPass = it },
                            label = { Text(if (isAr) "كلمة مرور المفتاح (اختياري)" else "Key Password (optional)") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val sp = ksStorePass
                        val al = ksAlias
                        val kp = ksKeyPass.ifBlank { ksStorePass }
                        pendingKeystoreUri = null
                        ksStorePass = ""
                        ksAlias = ""
                        ksKeyPass = ""
                        viewModel.repackAndSignActiveApk(uri, sp, al, kp)
                    }) {
                        Text(if (isAr) "توقيع والتحقق" else "Sign & Verify")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        pendingKeystoreUri = null
                        ksStorePass = ""
                        ksAlias = ""
                        ksKeyPass = ""
                    }) {
                        Text(if (isAr) "إلغاء" else "Cancel")
                    }
                }
            )
        }
    }
}
