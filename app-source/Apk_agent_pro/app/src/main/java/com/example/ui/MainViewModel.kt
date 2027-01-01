package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.AgentCoordinator
import com.example.agent.AiProviderClient
import com.example.agent.CoordinatorState
import com.example.core.DiffEngine
import com.example.core.HashUtils
import com.example.data.local.AppDatabase
import com.example.data.local.BackupEntity
import com.example.data.local.BuildRecordEntity
import com.example.data.local.BuiltInSkills
import com.example.data.local.ExecutionReportEntity
import com.example.data.local.MemoryScanEntity
import com.example.data.local.PatchEntity
import com.example.data.local.RecentItemEntity
import com.example.data.local.SkillEntity
import com.example.data.local.TaskHistoryEntity
import com.example.domain.model.AiProviderConfig
import com.example.domain.model.ApkAnalysisReport
import com.example.domain.model.CompareMode
import com.example.domain.model.DiffLine
import com.example.domain.model.ExecutionMode
import com.example.domain.model.InstalledAppInfo
import com.example.domain.model.MemoryCellResult
import com.example.domain.model.MemoryValueType
import com.example.domain.model.CapabilityProbeReport
import com.example.domain.model.WorkspaceFile
import com.example.engine.ApkAnalysisEngine
import com.example.engine.ApkCompareEngine
import com.example.engine.ApkCompareResult
import com.example.engine.ApkEngineDescriptor
import com.example.engine.ApkSigningEngine
import com.example.engine.ApkVerificationResult
import com.example.engine.BuildActionResult
import com.example.engine.DexInspectionResult
import com.example.engine.DexSmaliEngine
import com.example.engine.EngineRegistry
import com.example.engine.GuestProfile
import com.example.engine.InstalledAppsEngine
import com.example.engine.ApkInstallLaunchEngine
import com.example.engine.ApkIdentityReport
import com.example.engine.MemoryDiffEntry
import com.example.engine.MemorySandboxEngine
import com.example.engine.AndroidMemoryTargetIpcClient
import com.example.engine.MemoryTargetAuditRecord
import com.example.engine.MemoryTargetAuditStore
import com.example.engine.MemorySnapshot
import com.example.engine.ModificationEngine
import com.example.engine.OperationIntent
import com.example.engine.OwnProcessTelemetry
import com.example.engine.PatchEngine
import com.example.engine.PatchIntent
import com.example.engine.PatchStrategy
import com.example.engine.PatchStrategyPlan
import com.example.engine.AdaptivePatchGenerator
import com.example.engine.AdaptiveApkExecutionPipeline
import com.example.engine.PatchGenerationRequest
import com.example.engine.PatchProposalStatus
import com.example.engine.PatchLabEngine
import com.example.engine.PatchValidationResult
import com.example.engine.ProcessMapEntry
import com.example.engine.RebuildEngine
import com.example.engine.ResourceDoctorEngine
import com.example.engine.ResourceDoctorReport
import com.example.engine.RepoToolEntry
import com.example.engine.SecurityFinding
import com.example.engine.SecurityReviewEngine
import com.example.engine.SignatureDecisionEngine
import com.example.engine.SignatureDecisionResult
import com.example.engine.SkillExecutionEngine
import com.example.engine.SkillSelfTestResult
import com.example.engine.ToolRepository
import com.example.engine.ToolRepositoryManager
import com.example.engine.VirtualLabController
import com.example.engine.VirtualLabStatus
import com.example.engine.WorkerJobState
import com.example.storage.SecureKeyStorage
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import org.json.JSONObject

data class MainUiState(
    val language: AppLanguage = AppLanguage.ARABIC,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val activeWorkspaceId: String = "sandbox_default",
    val activeTargetName: String = "Sandbox Demo App",
    val activePackageName: String? = null,
    val activeArchivePath: String? = null,
    val archiveEntries: List<WorkspaceFile> = emptyList(),
    val workspaceFiles: List<File> = emptyList(),
    val selectedFilePath: String? = null,
    val selectedFileIsArchive: Boolean = false,
    val selectedFileText: String = "",
    val selectedFileHex: String = "",
    val selectedFileSha256: String = "",
    val selectedFileSize: Long = 0L,
    val editorDraft: String = "",
    val editorDiffPreview: List<DiffLine> = emptyList(),
    val inspectorSearchQuery: String = "",
    val analysisReport: ApkAnalysisReport? = null,
    val isAnalyzing: Boolean = false,
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val installIdentity: ApkIdentityReport? = null,
    val installStatus: String? = null,
    val isLoadingApps: Boolean = false,
    val appSearchQuery: String = "",
    val memoryResults: List<MemoryCellResult> = emptyList(),
    val watchedMemory: List<MemoryCellResult> = emptyList(),
    val memoryHexDump: String = "",
    val memorySelectedRegion: String = "sandbox.player",
    val providerConfig: AiProviderConfig = AiProviderConfig(),
    val isTestingConnection: Boolean = false,
    val testConnectionResult: String? = null,
    val lastBuildResult: BuildActionResult? = null,
    val isBuilding: Boolean = false,
    val signatureDecision: SignatureDecisionResult? = null,
    val apkVerification: ApkVerificationResult? = null,
    val capabilityProbe: CapabilityProbeReport? = null,
    val virtualLabStatus: VirtualLabStatus? = null,
    val toolCatalog: List<RepoToolEntry> = emptyList(),
    val engineDescriptors: List<ApkEngineDescriptor> = emptyList(),
    val dexInspection: DexInspectionResult? = null,
    val resourceDoctorReport: ResourceDoctorReport? = null,
    val isInspectingResources: Boolean = false,
    val ownProcessMaps: List<String> = emptyList(),
    val parsedProcessMaps: List<ProcessMapEntry> = emptyList(),
    val ownTelemetry: OwnProcessTelemetry? = null,
    val memorySnapshots: List<MemorySnapshot> = emptyList(),
    val memoryDiffEntries: List<MemoryDiffEntry> = emptyList(),
    val guestAccessStatus: String = "BLOCKED: No verified rooted Android guest active.",
    val memoryTargetConnected: Boolean = false,
    val memoryTargetBusy: Boolean = false,
    val memoryTargetStatus: String = "لم يتم الاتصال بالهدف التجريبي.",
    val memoryTargetValues: Map<String, String> = emptyMap(),
    val memoryTargetAudit: List<String> = emptyList(),
    val snapshotDiffText: String = "",
    val smaliBuildSummary: String? = null,
    val repackSignSummary: String? = null,
    val guestProfiles: List<GuestProfile> = VirtualLabController.listProfiles(),
    val guestLogs: List<String> = emptyList(),
    val activeTransport: String = VirtualLabController.activeTransport,
    val lastToolActionMessage: String? = null,
    val securityFindings: List<SecurityFinding> = emptyList(),
    val compareResult: ApkCompareResult? = null,
    val isComparing: Boolean = false,
    val snackMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext
    private val db = AppDatabase.getInstance(context)
    val keyStorage = SecureKeyStorage(context)
    val installedAppsEngine = InstalledAppsEngine(context)
    private val apkInstallLaunchEngine = ApkInstallLaunchEngine(context)
    var selectedInstallUri: Uri? = null
        private set
    private val apkAnalysisEngine = ApkAnalysisEngine(context)
    private val modificationEngine = ModificationEngine(context, db.backupDao())
    private val adaptiveApkExecutionPipeline = AdaptiveApkExecutionPipeline(modificationEngine)
    val memorySandbox = MemorySandboxEngine()
    private var memoryTargetClient: AndroidMemoryTargetIpcClient? = null
    private val memoryTargetAuditStore = MemoryTargetAuditStore(File(context.filesDir, "memory_target_audit.jsonl"))
    private val toolRepoManager = ToolRepositoryManager(context)
    private val patchEngine = PatchEngine(db.patchDao(), modificationEngine)
    private val rebuildEngine = RebuildEngine(context, modificationEngine, db.buildRecordDao())
    private val aiClient = AiProviderClient()
    private val coordinator = AgentCoordinator(
        apkAnalysisEngine = apkAnalysisEngine,
        modificationEngine = modificationEngine,
        rebuildEngine = rebuildEngine,
        reportDao = db.executionReportDao(),
        taskHistoryDao = db.taskHistoryDao(),
        skillDao = db.skillDao(),
        keyStorage = keyStorage,
        aiClient = aiClient,
        memorySandbox = memorySandbox
    )

    val coordinatorState: StateFlow<CoordinatorState> = coordinator.state

    val recentItems: StateFlow<List<RecentItemEntity>> = db.recentItemDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val skills: StateFlow<List<SkillEntity>> = db.skillDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val patches: StateFlow<List<PatchEntity>> = db.patchDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val backups: StateFlow<List<BackupEntity>> = db.backupDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val reports: StateFlow<List<ExecutionReportEntity>> = db.executionReportDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val taskHistory: StateFlow<List<TaskHistoryEntity>> = db.taskHistoryDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memoryScans: StateFlow<List<MemoryScanEntity>> = db.memoryScanDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val buildRecords: StateFlow<List<BuildRecordEntity>> = db.buildRecordDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var activeWorkflowJob: Job? = null

    init {
        val savedLang = if (keyStorage.getLanguageCode() == "en") AppLanguage.ENGLISH else AppLanguage.ARABIC
        val savedTheme = runCatching { ThemeMode.valueOf(keyStorage.getThemeMode()) }.getOrDefault(ThemeMode.LIGHT)
        coordinator.setLanguage(savedLang == AppLanguage.ARABIC)
        val vLab = VirtualLabController.inspectEnvironment()
        val capProbe = ApkSigningEngine.probeCapabilities(vLab.hostSuBinaryPresent)
        val guestGate = memorySandbox.checkGuestProcessAccess()
        _uiState.update {
            it.copy(
                language = savedLang,
                themeMode = savedTheme,
                providerConfig = keyStorage.loadConfig(),
                watchedMemory = memorySandbox.getWatchedCells(),
                memoryHexDump = memorySandbox.hexDumpRegion(memorySandbox.regions.first()),
                ownProcessMaps = memorySandbox.readOwnProcessMaps(60),
                parsedProcessMaps = memorySandbox.readParsedOwnProcessMaps(maxEntries = 100),
                ownTelemetry = memorySandbox.readOwnProcessTelemetry(),
                memorySnapshots = memorySandbox.listSnapshots(),
                guestAccessStatus = guestGate.message,
                memoryTargetAudit = loadMemoryTargetAudit(),
                snapshotDiffText = memorySandbox.compareWithSnapshotReport(),
                virtualLabStatus = vLab,
                guestProfiles = VirtualLabController.listProfiles(),
                guestLogs = VirtualLabController.backend.getLogs(),
                activeTransport = VirtualLabController.activeTransport,
                capabilityProbe = capProbe,
                engineDescriptors = EngineRegistry.discoverAll(),
                toolCatalog = ToolRepository.catalog(
                    apksigReady = capProbe.apksigSigningAvailable,
                    hostAapt2 = capProbe.aapt2Available,
                    hostD8 = capProbe.d8Available,
                    hostZipalign = capProbe.zipalignAvailable
                )
            )
        }
        viewModelScope.launch {
            seedBuiltInSkillsAndWorkspace()
        }
    }

    private suspend fun seedBuiltInSkillsAndWorkspace() {
        if (db.skillDao().count() == 0) {
            db.skillDao().insertAllIgnore(BuiltInSkills.defaultSkills)
        }
        val existingFiles = modificationEngine.listWorkspaceFiles("sandbox_default")
        if (existingFiles.isEmpty()) {
            modificationEngine.createStarterWorkspaceFiles("sandbox_default", "APK Agent Sandbox")
        }
        refreshWorkspaceFiles()
    }

    fun consumeSnack() {
        _uiState.update { it.copy(snackMessage = null) }
    }

    fun setThemeMode(mode: ThemeMode) {
        keyStorage.setThemeMode(mode.name)
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setLanguage(language: AppLanguage) {
        keyStorage.setLanguageCode(language.code)
        coordinator.setLanguage(language == AppLanguage.ARABIC)
        _uiState.update { it.copy(language = language) }
    }

    fun loadInstalledApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val apps = installedAppsEngine.loadInstalledApps()
            _uiState.update { it.copy(installedApps = apps, isLoadingApps = false) }
        }
    }

    fun inspectApkForInstall(uri: Uri) {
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
    fun launchInstalledPackage(packageName: String) { _uiState.update { it.copy(installStatus = apkInstallLaunchEngine.launch(packageName) } ) }

    fun updateAppSearchQuery(query: String) {
        _uiState.update { it.copy(appSearchQuery = query) }
    }

    fun selectInstalledApp(app: InstalledAppInfo) {
        viewModelScope.launch {
            val badgeColors = listOf(0xFF246BCE, 0xFFE07A28, 0xFF7B4CE2, 0xFF158062)
            val color = badgeColors[kotlin.math.abs(app.packageName.hashCode()) % badgeColors.size]
            db.recentItemDao().upsert(
                RecentItemEntity(
                    id = "pkg_${app.packageName}",
                    title = app.appName,
                    packageName = app.packageName,
                    sourceKind = "INSTALLED_APP",
                    sourcePath = app.sourceDir,
                    badgeColorHex = color
                )
            )
            val wsId = "ws_${app.packageName.replace('.', '_')}"
            if (modificationEngine.listWorkspaceFiles(wsId).isEmpty()) {
                modificationEngine.createStarterWorkspaceFiles(wsId, app.appName)
            }
            _uiState.update {
                it.copy(
                    activeWorkspaceId = wsId,
                    activeTargetName = app.appName,
                    activePackageName = app.packageName,
                    activeArchivePath = app.sourceDir,
                    resourceDoctorReport = null,
                    isInspectingResources = false,
                    isAnalyzing = true
                )
            }
            refreshWorkspaceFiles()
            val file = File(app.sourceDir)
            if (file.exists() && file.canRead()) {
                val entries = apkAnalysisEngine.listArchiveEntries(file)
                val report = apkAnalysisEngine.analyzeArchive(
                    file = file,
                    displayName = app.appName,
                    sourceKind = "APK",
                    installedPackageName = app.packageName
                )
                _uiState.update {
                    it.copy(
                        archiveEntries = entries,
                        analysisReport = report,
                        isAnalyzing = false,
                        snackMessage = if (it.language == AppLanguage.ARABIC) "تم تحليل ${app.appName}" else "Analyzed ${app.appName}"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        archiveEntries = emptyList(),
                        analysisReport = null,
                        isAnalyzing = false,
                        snackMessage = if (it.language == AppLanguage.ARABIC) "تعذرت قراءة ملف APK لهذا التطبيق." else "APK path restricted by system."
                    )
                }
            }
        }
    }

    fun openRecentItem(item: RecentItemEntity) {
        viewModelScope.launch {
            val wsId = if (item.sourceKind == "INSTALLED_APP") {
                "ws_${item.packageName.replace('.', '_')}"
            } else {
                "ws_import_${item.id}"
            }
            if (modificationEngine.listWorkspaceFiles(wsId).isEmpty()) {
                modificationEngine.createStarterWorkspaceFiles(wsId, item.title)
            }
            _uiState.update {
                it.copy(
                    activeWorkspaceId = wsId,
                    activeTargetName = item.title,
                    activePackageName = item.packageName.ifBlank { null },
                    activeArchivePath = item.sourcePath.ifBlank { null },
                    resourceDoctorReport = null,
                    isInspectingResources = false,
                    isAnalyzing = true
                )
            }
            refreshWorkspaceFiles()
            val file = File(item.sourcePath)
            if (item.sourcePath.isNotBlank() && file.exists() && file.canRead()) {
                val entries = apkAnalysisEngine.listArchiveEntries(file)
                val report = apkAnalysisEngine.analyzeArchive(
                    file = file,
                    displayName = item.title,
                    sourceKind = if (item.sourceKind == "PROJECT_ZIP") "PROJECT_ZIP" else "APK",
                    installedPackageName = item.packageName.ifBlank { null }
                )
                _uiState.update { it.copy(archiveEntries = entries, analysisReport = report, isAnalyzing = false) }
            } else {
                _uiState.update { it.copy(isAnalyzing = false) }
            }
        }
    }

    fun removeRecentItem(id: String) {
        viewModelScope.launch { db.recentItemDao().deleteById(id) }
    }

    fun importArchiveFromUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAnalyzing = true) }
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = resolveDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.apk"
                    val importsDir = File(context.filesDir, "imports").apply { mkdirs() }
                    val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val dest = File(importsDir, safeName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    dest to fileName
                }.getOrNull()
            }
            if (copied == null) {
                _uiState.update {
                    it.copy(
                        isAnalyzing = false,
                        snackMessage = if (it.language == AppLanguage.ARABIC) "فشل استيراد الملف." else "Failed to import file."
                    )
                }
                return@launch
            }
            val (file, displayName) = copied
            val kind = if (displayName.endsWith(".apk", true)) "APK" else "PROJECT_ZIP"
            val id = "imp_${UUID.randomUUID().toString().take(8)}"
            val wsId = "ws_import_$id"
            modificationEngine.createStarterWorkspaceFiles(wsId, displayName.substringBeforeLast('.'))
            val entries = apkAnalysisEngine.listArchiveEntries(file)
            val report = apkAnalysisEngine.analyzeArchive(file, displayName, sourceKind = kind)
            db.recentItemDao().upsert(
                RecentItemEntity(
                    id = id,
                    title = displayName,
                    packageName = report.packageName,
                    sourceKind = kind,
                    sourcePath = file.absolutePath,
                    badgeColorHex = if (kind == "APK") 0xFF158062 else 0xFF246BCE
                )
            )
            _uiState.update {
                it.copy(
                    activeWorkspaceId = wsId,
                    activeTargetName = displayName,
                    activePackageName = report.packageName.takeIf { p -> p != "unknown" },
                    activeArchivePath = file.absolutePath,
                    resourceDoctorReport = null,
                    isInspectingResources = false,
                    archiveEntries = entries,
                    analysisReport = report,
                    isAnalyzing = false,
                    snackMessage = if (it.language == AppLanguage.ARABIC) "تم استيراد وتحليل $displayName" else "Imported & analyzed $displayName"
                )
            }
            refreshWorkspaceFiles()
        }
    }

    fun inspectOwnAppApk() {
        viewModelScope.launch {
            val ownApp = installedAppsEngine.loadInstalledApps()
                .firstOrNull { it.packageName == context.packageName }
                ?: InstalledAppInfo(
                    appName = "APK Agent Pro",
                    packageName = context.packageName,
                    versionName = "1.0.0",
                    versionCode = 1L,
                    sourceDir = context.applicationInfo.sourceDir ?: "",
                    apkSizeBytes = File(context.applicationInfo.sourceDir ?: "").takeIf { it.exists() }?.length() ?: 0L,
                    isSystemApp = false,
                    isDebuggable = true,
                    minSdk = 26,
                    targetSdk = 37,
                    firstInstallTime = System.currentTimeMillis(),
                    lastUpdateTime = System.currentTimeMillis()
                )
            selectInstalledApp(ownApp)
        }
    }

    fun updateInspectorSearch(query: String) {
        _uiState.update { it.copy(inspectorSearchQuery = query) }
    }

    fun openWorkspaceFile(relativePath: String) {
        viewModelScope.launch {
            val wsId = _uiState.value.activeWorkspaceId
            val text = modificationEngine.readFileText(wsId, relativePath) ?: return@launch
            val bytes = text.toByteArray(Charsets.UTF_8)
            _uiState.update {
                it.copy(
                    selectedFilePath = relativePath,
                    selectedFileIsArchive = false,
                    selectedFileText = text,
                    selectedFileHex = HashUtils.formatHexDump(bytes, 384),
                    selectedFileSha256 = HashUtils.sha256(bytes),
                    selectedFileSize = bytes.size.toLong(),
                    editorDraft = text,
                    editorDiffPreview = emptyList()
                )
            }
        }
    }

    fun openArchiveEntry(entry: WorkspaceFile) {
        if (entry.isDirectory) return
        val archivePath = _uiState.value.activeArchivePath ?: return
        viewModelScope.launch {
            val bytes = apkAnalysisEngine.readEntryBytes(File(archivePath), entry.path, maxBytes = 64 * 1024)
            val isText = entry.isEditable && bytes.none { it == 0.toByte() }
            val previewText = if (isText) String(bytes, Charsets.UTF_8) else ""
            _uiState.update {
                it.copy(
                    selectedFilePath = entry.path,
                    selectedFileIsArchive = true,
                    selectedFileText = previewText,
                    selectedFileHex = HashUtils.formatHexDump(bytes, 512),
                    selectedFileSha256 = HashUtils.sha256(bytes),
                    selectedFileSize = entry.sizeBytes,
                    editorDraft = previewText,
                    editorDiffPreview = emptyList()
                )
            }
        }
    }

    fun extractSelectedArchiveEntryToWorkspace() {
        val entryPath = _uiState.value.selectedFilePath ?: return
        val archivePath = _uiState.value.activeArchivePath ?: return
        viewModelScope.launch {
            val extracted = apkAnalysisEngine.run {
                modificationEngine.extractArchiveEntryToWorkspace(
                    archiveFile = File(archivePath),
                    workspaceId = _uiState.value.activeWorkspaceId,
                    entryPath = entryPath
                )
            }
            if (extracted != null) {
                refreshWorkspaceFiles()
                _uiState.update {
                    it.copy(
                        selectedFileIsArchive = false,
                        snackMessage = if (it.language == AppLanguage.ARABIC) "تم استخراج الملف إلى مساحة العمل." else "Extracted to workspace."
                    )
                }
            }
        }
    }

    fun closeSelectedFile() {
        _uiState.update {
            it.copy(
                selectedFilePath = null,
                selectedFileText = "",
                selectedFileHex = "",
                editorDraft = "",
                editorDiffPreview = emptyList()
            )
        }
    }

    fun updateEditorDraft(newText: String) {
        val orig = _uiState.value.selectedFileText
        val diff = DiffEngine.computeDiff(orig, newText)
        _uiState.update { it.copy(editorDraft = newText, editorDiffPreview = diff) }
    }

    fun saveWorkspaceFileEdit() {
        val path = _uiState.value.selectedFilePath ?: return
        if (_uiState.value.selectedFileIsArchive) return
        val draft = _uiState.value.editorDraft
        viewModelScope.launch {
            val res = modificationEngine.modifyFileWithBackup(
                workspaceId = _uiState.value.activeWorkspaceId,
                relativePath = path,
                newContent = draft,
                note = "Edited in Code Inspector"
            )
            refreshWorkspaceFiles()
            _uiState.update {
                it.copy(
                    selectedFileText = if (res.success) draft else it.selectedFileText,
                    selectedFileSha256 = res.afterSha256 ?: it.selectedFileSha256,
                    editorDiffPreview = if (res.success) emptyList() else it.editorDiffPreview,
                    snackMessage = res.message
                )
            }
        }
    }

    fun createNewWorkspaceFile(relativePath: String, content: String) {
        viewModelScope.launch {
            val res = modificationEngine.createFile(_uiState.value.activeWorkspaceId, relativePath, content)
            refreshWorkspaceFiles()
            if (res.success) openWorkspaceFile(relativePath)
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }

    fun deleteWorkspaceFile(relativePath: String) {
        viewModelScope.launch {
            val res = modificationEngine.deleteFileWithBackup(_uiState.value.activeWorkspaceId, relativePath)
            refreshWorkspaceFiles()
            _uiState.update {
                it.copy(
                    selectedFilePath = if (it.selectedFilePath == relativePath) null else it.selectedFilePath,
                    snackMessage = res.message
                )
            }
        }
    }

    fun restoreBackup(backupId: String) {
        viewModelScope.launch {
            val res = modificationEngine.restoreBackup(backupId)
            refreshWorkspaceFiles()
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }

    private suspend fun refreshWorkspaceFiles() {
        val files = modificationEngine.listWorkspaceFiles(_uiState.value.activeWorkspaceId)
        _uiState.update { it.copy(workspaceFiles = files) }
    }

    fun getWorkspaceRelativePath(file: File): String {
        val wsDir = modificationEngine.getWorkspaceDir(_uiState.value.activeWorkspaceId)
        return file.relativeTo(wsDir).path.replace('\\', '/')
    }

    // ---- Skills Manager ----
    fun addUserSkill(name: String, whenToUse: String, instructions: String, agentId: String = "coordinator") {
        val check = ToolRepository.validateSkillProposal(name = name, instructions = instructions)
        if (!check.allowed) {
            _uiState.update { it.copy(snackMessage = check.reason) }
            return
        }
        viewModelScope.launch {
            db.skillDao().upsert(
                SkillEntity(
                    id = "skill_user_${UUID.randomUUID().toString().take(8)}",
                    name = name.trim(),
                    whenToUse = whenToUse.trim(),
                    instructions = instructions.trim(),
                    linkedAction = "workspace_approval",
                    assignedAgentId = agentId,
                    permissionsNote = "User-defined instructions (No code execution)",
                    compatibility = "All projects",
                    version = "1.0.0",
                    isEnabled = true,
                    isBuiltIn = false,
                    isTrusted = false
                )
            )
            _uiState.update {
                it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "تم حفظ المهارة الجديدة." else "New skill saved.")
            }
        }
    }

    fun toggleSkillEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { db.skillDao().setEnabled(id, enabled) }
    }

    fun deleteUserSkill(id: String) {
        viewModelScope.launch { db.skillDao().deleteUserSkill(id) }
    }

    fun testAndVerifySkill(skill: SkillEntity): SkillSelfTestResult {
        val result = SkillExecutionEngine.testAndValidateSkill(skill)
        viewModelScope.launch {
            if (result.passed) {
                db.skillDao().upsert(skill.copy(isTrusted = true, isEnabled = true))
            } else {
                db.skillDao().upsert(skill.copy(isTrusted = false, isEnabled = false))
            }
        }
        _uiState.update {
            it.copy(snackMessage = "${result.status}: ${result.details.take(120)}")
        }
        return result
    }

    fun bumpSkillVersion(skill: SkillEntity) {
        val next = SkillExecutionEngine.bumpPatchVersion(skill.version)
        viewModelScope.launch {
            db.skillDao().upsert(skill.copy(version = next))
            _uiState.update {
                it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "تم تحديث الإصدار إلى v$next" else "Updated skill version to v$next")
            }
        }
    }

    fun exportSkillJson(skill: SkillEntity): String = SkillExecutionEngine.exportSkillToJson(skill)

    fun importSkillJson(jsonText: String) {
        val (skill, msg) = SkillExecutionEngine.importSkillFromJson(jsonText)
        if (skill != null) {
            viewModelScope.launch {
                db.skillDao().upsert(skill)
                _uiState.update { it.copy(snackMessage = msg) }
            }
        } else {
            _uiState.update { it.copy(snackMessage = msg) }
        }
    }

    // ---- Patch Manager ----
    fun addPatch(
        title: String,
        targetPkg: String,
        targetVer: String,
        targetFile: String,
        findText: String,
        replaceText: String,
        description: String
    ) {
        viewModelScope.launch {
            val base = PatchEntity(
                id = "patch_${UUID.randomUUID().toString().take(8)}",
                title = title.trim(),
                targetAppPackage = targetPkg.trim(),
                targetVersion = targetVer.trim(),
                targetFilePath = targetFile.trim(),
                findText = findText,
                replaceText = replaceText,
                description = description.trim(),
                expectedSha256 = "",
                isTrusted = false
            )
            val checksum = patchEngine.computePatchChecksum(base)
            db.patchDao().upsert(base.copy(expectedSha256 = checksum))
            _uiState.update { it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "تمت إضافة الباتش (غير موثوق حتى المراجعة)." else "Patch added (untrusted until reviewed).") }
        }
    }

    fun togglePatchTrusted(patch: PatchEntity) {
        viewModelScope.launch { db.patchDao().upsert(patch.copy(isTrusted = !patch.isTrusted)) }
    }

    fun deletePatch(id: String) {
        viewModelScope.launch { db.patchDao().deleteById(id) }
    }

    private suspend fun prepareAdaptivePatch(patch: PatchEntity): PatchValidationResult {
        val state = _uiState.value
        val report = state.analysisReport
        fun blocked(message: String): PatchValidationResult {
            val plan = PatchStrategyPlan(
                strategy = PatchStrategy.BLOCKED,
                compatible = false,
                reason = message,
                requiredCapabilities = emptyList()
            )
            return PatchValidationResult(false, false, false, emptyList(), message, strategyPlan = plan)
        }
        if (report == null || report.sourceKind != "APK") return blocked("Analyze or import the exact APK before planning a patch.")
        if (report.archiveSafety?.isSafe == false) return blocked("APK archive failed safety validation; patch planning is blocked.")
        if (report.packageName.isBlank() || report.packageName == "unknown" || report.versionName.isBlank() || report.versionName == "—") {
            return blocked("APK package/version metadata is incomplete; target identity cannot be verified.")
        }
        if (!patch.targetAppPackage.equals(report.packageName, ignoreCase = true) || patch.targetVersion != report.versionName) {
            return blocked("Patch package/version does not match the analyzed APK.")
        }
        val relative = patch.targetFilePath
        val segments = relative.split('/')
        if (relative.isBlank() || relative.startsWith('/') || relative.contains('\\') || relative.contains(':') ||
            relative.indexOf(0.toChar()) >= 0 || segments.any { it.isBlank() || it == "." || it == ".." }) {
            return blocked("Unsafe target path rejected by workspace integrity validation.")
        }
        val archive = File(state.activeArchivePath ?: report.sourcePath)
        if (!archive.isFile || !archive.canRead()) return blocked("The analyzed APK file is no longer readable.")
        val workspaceDir = modificationEngine.getWorkspaceDir(state.activeWorkspaceId)
        val target = modificationEngine.resolveSafeChild(workspaceDir, relative)
            ?: return blocked("Unsafe workspace target path rejected.")
        if (!target.isFile) {
            val extracted = modificationEngine.extractArchiveEntryToWorkspace(archive, state.activeWorkspaceId, relative)
                ?: return blocked("APK entry is missing or failed bounded safe extraction: " + relative)
            if (!extracted.isFile) return blocked("Archive entry did not produce a regular workspace file.")
        }
        val bytes = runCatching { target.readBytes() }.getOrNull()
            ?: return blocked("Unable to read the selected APK entry.")
        if (bytes.isEmpty()) return blocked("The selected APK entry is empty.")
        if (bytes.size > 8 * 1024 * 1024) return blocked("Selected text target exceeds the 8 MiB safety limit.")
        val text = bytes.toString(Charsets.UTF_8)
        if (!text.toByteArray(Charsets.UTF_8).contentEquals(bytes)) {
            return blocked("Selected entry is not UTF-8 text. The adaptive binary/DEX execution path is not connected yet.")
        }
        val validation = patchEngine.validatePatch(state.activeWorkspaceId, patch)
        val sourceHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val generated = AdaptivePatchGenerator.generate(
            PatchGenerationRequest(
                packageName = report.packageName,
                versionName = report.versionName,
                intent = PatchIntent.TEXT_RESOURCE,
                userGoal = patch.description.ifBlank { patch.title },
                targetFilePath = relative,
                sourceText = text,
                findText = patch.findText,
                replacementText = patch.replaceText,
                expectedSourceSha256 = sourceHash
            ),
            expectedPackageName = report.packageName,
            expectedVersionName = report.versionName
        )
        if (generated.status != PatchProposalStatus.READY || generated.patch == null || generated.strategyPlan == null) {
            return blocked(generated.reason)
        }
        val plan = generated.strategyPlan
        val compatible = validation.compatible && plan.compatible &&
            plan.strategy == PatchStrategy.EXACT_TEXT && generated.patch.expectedOccurrences == 1 &&
            generated.patch.sourceSha256.equals(sourceHash, ignoreCase = true)
        val message = if (compatible) {
            "Adaptive generator approved " + plan.strategy + ": " + generated.reason +
                " Workspace preview only; APK rebuild/signing remains separate."
        } else if (!plan.compatible) plan.reason else validation.message
        return validation.copy(compatible = compatible, message = message, strategyPlan = plan)
    }

    suspend fun previewPatch(patch: PatchEntity): PatchValidationResult = prepareAdaptivePatch(patch)

    fun applyPatch(patch: PatchEntity) {
        viewModelScope.launch {
            val planned = prepareAdaptivePatch(patch)
            val plan = planned.strategyPlan
            if (!planned.compatible || plan == null || plan.strategy != PatchStrategy.EXACT_TEXT) {
                _uiState.update { it.copy(snackMessage = planned.message) }
                return@launch
            }
            val res = adaptiveApkExecutionPipeline.applyTextPatch(_uiState.value.activeWorkspaceId, patch, patchEngine, plan)
            refreshWorkspaceFiles()
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }

    fun rollbackPatch(patch: PatchEntity) {
        viewModelScope.launch {
            val res = patchEngine.rollbackPatch(_uiState.value.activeWorkspaceId, patch)
            refreshWorkspaceFiles()
            _uiState.update { it.copy(snackMessage = res.message) }
        }
    }

    fun exportPatchJson(patch: PatchEntity): String = patchEngine.exportPatchToJson(patch)

    fun importPatchJson(json: String) {
        viewModelScope.launch {
            val patch = patchEngine.importPatchFromJson(json)
            if (patch != null) {
                db.patchDao().upsert(patch)
                _uiState.update { it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "تم استيراد الباتش (غير موثوق افتراضياً)." else "Patch imported (untrusted by default).") }
            } else {
                _uiState.update { it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "صيغة JSON غير صالحة." else "Invalid patch JSON.") }
            }
        }
    }

    // ---- Authorized synthetic Memory Target IPC ----
    private fun loadMemoryTargetAudit(): List<String> = runCatching {
        memoryTargetAuditStore.readLast(100)
    }.getOrDefault(emptyList())

    private fun memoryTargetValueType(id: String): String = when (id) {
        "player.hp", "wallet.coins", "debug.feature_flag" -> "INT32"
        "movement.speed" -> "FLOAT32"
        else -> "UNKNOWN"
    }

    private fun recordMemoryTargetAudit(op: String, id: String, old: String?, new: String?, ok: Boolean, detail: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                memoryTargetAuditStore.append(
                    MemoryTargetAuditRecord(
                        timestamp = System.currentTimeMillis(),
                        packageName = AndroidMemoryTargetIpcClient.TARGET_PACKAGE,
                        processName = AndroidMemoryTargetIpcClient.TARGET_PROCESS_NAME,
                        targetId = AndroidMemoryTargetIpcClient.TARGET_ID,
                        regionId = AndroidMemoryTargetIpcClient.TARGET_REGION_ID,
                        operation = op,
                        variableId = id,
                        valueType = memoryTargetValueType(id),
                        oldValue = old,
                        newValue = new,
                        success = ok,
                        detail = detail
                    )
                )
            }
            val rows = loadMemoryTargetAudit()
            withContext(Dispatchers.Main) { _uiState.update { it.copy(memoryTargetAudit = rows) } }
        }
    }

    fun connectMemoryTarget() {
        if (_uiState.value.memoryTargetBusy || _uiState.value.memoryTargetConnected) return
        _uiState.update { it.copy(memoryTargetBusy = true, memoryTargetStatus = "جارٍ التحقق من هوية الهدف وصلاحية التوقيع...") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val client = AndroidMemoryTargetIpcClient(context)
                val attempt = runCatching {
                    val d = client.connect() ?: error("TARGET_IDENTITY_OR_CAPABILITY_REJECTED")
                    check(d.packageName == AndroidMemoryTargetIpcClient.TARGET_PACKAGE)
                    check(d.processName == AndroidMemoryTargetIpcClient.TARGET_PROCESS_NAME)
                    check(d.targetId == AndroidMemoryTargetIpcClient.TARGET_ID)
                    check(d.regionId == AndroidMemoryTargetIpcClient.TARGET_REGION_ID)
                    check(d.protocolVersion == 1 && d.debuggable && d.canRead && d.canWrite)
                    val ids = client.listValues()
                    check(ids.containsAll(setOf("player.hp", "wallet.coins", "movement.speed", "debug.feature_flag")))
                    ids.associateWith { id -> client.read(id) ?: "<unavailable>" }
                }
                attempt.onFailure { client.disconnect() }
                attempt.map { client to it }
            }
            result.onSuccess { pair ->
                memoryTargetClient?.disconnect()
                memoryTargetClient = pair.first
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetConnected = true,
                    memoryTargetStatus = "متصل بهدف الاختبار: " + AndroidMemoryTargetIpcClient.TARGET_ID,
                    memoryTargetValues = pair.second) }
                recordMemoryTargetAudit("CONNECT", "*", null, null, true, "Verified package, target ID, protocol, debug and capabilities")
                pair.second.forEach { (id, value) -> recordMemoryTargetAudit("READ", id, null, value, value != "<unavailable>", "Initial allowlisted read") }
            }.onFailure { e ->
                memoryTargetClient?.disconnect()
                memoryTargetClient = null
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetConnected = false,
                    memoryTargetStatus = "تعذر الاتصال: " + (e.message ?: e.javaClass.simpleName), memoryTargetValues = emptyMap()) }
                recordMemoryTargetAudit("CONNECT", "*", null, null, false, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun refreshMemoryTarget() {
        val client = memoryTargetClient ?: return
        if (_uiState.value.memoryTargetBusy) return
        _uiState.update { it.copy(memoryTargetBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { client.listValues().associateWith { id -> client.read(id) ?: "<unavailable>" } } }
            result.onSuccess { values ->
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetValues = values, memoryTargetStatus = "تم تحديث القيم من الهدف.") }
                values.forEach { (id, value) -> recordMemoryTargetAudit("READ", id, null, value, value != "<unavailable>", "Refreshed allowlisted read") }
            }.onFailure { e -> _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetStatus = "فشل التحديث: " + (e.message ?: "unknown")) } }
        }
    }

    fun writeMemoryTargetValue(id: String, value: String) {
        val client = memoryTargetClient ?: return
        if (_uiState.value.memoryTargetBusy || id !in _uiState.value.memoryTargetValues) return
        _uiState.update { it.copy(memoryTargetBusy = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val before = client.read(id)
                    val accepted = client.write(id, value)
                    val after = if (accepted) client.read(id) else null
                    Triple(before, accepted, after)
                }
            }
            result.onSuccess { r ->
                val verified = r.second && r.third == value
                _uiState.update { it.copy(memoryTargetBusy = false,
                    memoryTargetValues = if (verified) it.memoryTargetValues + (id to r.third!!) else it.memoryTargetValues,
                    memoryTargetStatus = if (verified) "تمت الكتابة والتحقق بالقراءة اللاحقة." else "رفض الهدف الكتابة أو فشل التحقق.") }
                recordMemoryTargetAudit("WRITE", id, r.first, r.third ?: value, verified,
                    if (verified) "Write and read-back verified" else "Write rejected or read-back mismatch")
            }.onFailure { e ->
                _uiState.update { it.copy(memoryTargetBusy = false, memoryTargetStatus = "فشلت الكتابة: " + (e.message ?: "unknown")) }
                recordMemoryTargetAudit("WRITE", id, null, value, false, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun disconnectMemoryTarget() {
        val client = memoryTargetClient
        memoryTargetClient = null
        viewModelScope.launch(Dispatchers.IO) { runCatching { client?.disconnect() } }
        _uiState.update { it.copy(memoryTargetConnected = false, memoryTargetBusy = false,
            memoryTargetValues = emptyMap(), memoryTargetStatus = "تم فصل هدف الاختبار.") }
        recordMemoryTargetAudit("DISCONNECT", "*", null, null, true, "Client disconnected")
    }

    // ---- Memory Sandbox ----
    fun selectMemoryRegion(regionName: String) {
        val region = memorySandbox.regions.firstOrNull { it.name == regionName } ?: memorySandbox.regions.first()
        _uiState.update {
            it.copy(
                memorySelectedRegion = region.name,
                memoryHexDump = memorySandbox.hexDumpRegion(region)
            )
        }
    }

    fun runMemorySearch(query: String, type: MemoryValueType, compareMode: CompareMode, refine: Boolean) {
        val currentHits = if (refine) _uiState.value.memoryResults else null
        val hits = memorySandbox.search(query, type, compareMode, _uiState.value.memorySelectedRegion, currentHits)
        _uiState.update {
            it.copy(
                memoryResults = hits,
                watchedMemory = memorySandbox.getWatchedCells()
            )
        }
        viewModelScope.launch {
            db.memoryScanDao().insert(
                MemoryScanEntity(
                    id = "scan_${UUID.randomUUID().toString().take(8)}",
                    valueType = type.label,
                    queryText = query.ifBlank { compareMode.name },
                    compareMode = compareMode.name,
                    hitsCount = hits.size,
                    targetRegion = _uiState.value.memorySelectedRegion
                )
            )
        }
    }

    fun writeSandboxMemory(offset: Int, type: MemoryValueType, newValue: String) {
        val ok = memorySandbox.writeValue(offset, type, newValue)
        val region = memorySandbox.regions.firstOrNull { it.name == _uiState.value.memorySelectedRegion }
            ?: memorySandbox.regions.first()
        _uiState.update {
            it.copy(
                watchedMemory = memorySandbox.getWatchedCells(),
                memoryHexDump = memorySandbox.hexDumpRegion(region),
                memoryResults = it.memoryResults.map { cell ->
                    if (cell.offset == offset) cell.copy(previousValue = cell.currentValue, currentValue = newValue) else cell
                },
                snackMessage = if (ok) "Sandbox updated at 0x%08X".format(0x000A1000 + offset) else "Invalid value format"
            )
        }
    }

    fun simulateMemoryTick() {
        memorySandbox.simulateTickMutation()
        val region = memorySandbox.regions.firstOrNull { it.name == _uiState.value.memorySelectedRegion }
            ?: memorySandbox.regions.first()
        _uiState.update {
            it.copy(
                watchedMemory = memorySandbox.getWatchedCells(),
                memoryHexDump = memorySandbox.hexDumpRegion(region)
            )
        }
    }

    fun resetMemorySandbox() {
        memorySandbox.resetArena()
        val region = memorySandbox.regions.firstOrNull { it.name == _uiState.value.memorySelectedRegion }
            ?: memorySandbox.regions.first()
        _uiState.update {
            it.copy(
                memoryResults = emptyList(),
                watchedMemory = memorySandbox.getWatchedCells(),
                memoryHexDump = memorySandbox.hexDumpRegion(region),
                snackMessage = if (it.language == AppLanguage.ARABIC) "تمت إعادة ضبط ساحة اختبار الذاكرة." else "Memory sandbox reset."
            )
        }
    }

    fun toggleMemoryWatch(offset: Int) {
        memorySandbox.toggleWatch(offset)
        _uiState.update { it.copy(watchedMemory = memorySandbox.getWatchedCells()) }
    }

    fun runMemoryRangeSearch(minValue: Double, maxValue: Double, type: MemoryValueType, refine: Boolean) {
        val currentHits = if (refine) _uiState.value.memoryResults else null
        val hits = memorySandbox.searchRange(minValue, maxValue, type, _uiState.value.memorySelectedRegion, currentHits)
        _uiState.update {
            it.copy(
                memoryResults = hits,
                watchedMemory = memorySandbox.getWatchedCells()
            )
        }
        viewModelScope.launch {
            db.memoryScanDao().insert(
                MemoryScanEntity(
                    id = "scan_${UUID.randomUUID().toString().take(8)}",
                    valueType = type.label,
                    queryText = "$minValue..$maxValue",
                    compareMode = "RANGE",
                    hitsCount = hits.size,
                    targetRegion = _uiState.value.memorySelectedRegion
                )
            )
        }
    }

    fun captureMemorySnapshot(label: String) {
        val snap = memorySandbox.captureNamedSnapshot(label)
        _uiState.update {
            it.copy(
                memorySnapshots = memorySandbox.listSnapshots(),
                snapshotDiffText = memorySandbox.compareWithSnapshotReport(),
                snackMessage = if (it.language == AppLanguage.ARABIC) "تم حفظ اللقطة: ${snap.label}" else "Snapshot captured: ${snap.label}"
            )
        }
    }

    fun compareMemorySnapshot(snapshotId: String) {
        val diffs = memorySandbox.compareCurrentAgainstSnapshot(snapshotId)
        _uiState.update {
            it.copy(
                memoryDiffEntries = diffs,
                snapshotDiffText = if (diffs.isEmpty()) {
                    "[INTERNAL_TEST_BUFFER] 0 changed 32-bit words vs selected snapshot."
                } else {
                    "${diffs.size} changed words vs selected snapshot."
                }
            )
        }
    }

    fun deleteMemorySnapshot(snapshotId: String) {
        memorySandbox.deleteSnapshot(snapshotId)
        _uiState.update {
            it.copy(memorySnapshots = memorySandbox.listSnapshots())
        }
    }

    fun filterOwnProcessMaps(perm: String, name: String) {
        _uiState.update {
            it.copy(
                parsedProcessMaps = memorySandbox.readParsedOwnProcessMaps(permFilter = perm, nameFilter = name, maxEntries = 120)
            )
        }
    }

    // ---- AI Provider Settings ----
    fun saveProviderSettings(
        endpointUrl: String,
        apiKeyInput: String,
        modelName: String,
        freeModelMode: Boolean,
        fallbackEndpointUrl: String,
        requireConsent: Boolean
    ) {
        keyStorage.saveConfig(
            providerName = "Custom Endpoint",
            endpointUrl = endpointUrl,
            apiKeyInput = apiKeyInput.ifBlank { null },
            modelName = modelName,
            freeModelMode = freeModelMode,
            fallbackEndpointUrl = fallbackEndpointUrl,
            requireConsent = requireConsent
        )
        _uiState.update {
            it.copy(
                providerConfig = keyStorage.loadConfig(),
                snackMessage = if (it.language == AppLanguage.ARABIC) "تم حفظ الإعدادات بأمان داخل Android Keystore." else "Settings encrypted & saved via Android Keystore."
            )
        }
    }

    fun clearSavedApiKey() {
        keyStorage.clearApiKey()
        _uiState.update {
            it.copy(
                providerConfig = keyStorage.loadConfig(),
                snackMessage = if (it.language == AppLanguage.ARABIC) "تم حذف مفتاح API." else "API key removed."
            )
        }
    }

    fun testProviderConnection(endpointUrl: String, apiKeyInput: String, modelName: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingConnection = true, testConnectionResult = null) }
            val keyToUse = apiKeyInput.ifBlank { keyStorage.getDecryptedApiKey() }
            val res = aiClient.testConnection(endpointUrl, keyToUse, modelName)
            _uiState.update {
                it.copy(
                    isTestingConnection = false,
                    testConnectionResult = if (res.success) "OK: ${res.content}" else "ERR: ${res.content}"
                )
            }
        }
    }

    // ---- Agent Workflow Controls ----
    fun setExecutionMode(mode: ExecutionMode) = coordinator.setExecutionMode(mode)
    fun pauseWorkflow() = coordinator.pause()
    fun resumeWorkflow() = coordinator.resume()
    fun cancelWorkflow() {
        coordinator.cancel()
        activeWorkflowJob?.cancel()
    }
    fun approvePendingAction(approvalId: String, approved: Boolean) = coordinator.submitApproval(approvalId, approved)
    fun clearAgentChat() = coordinator.clearChat()

    fun sendAgentPrompt(prompt: String, allowAiSend: Boolean) {
        if (prompt.isBlank() || activeWorkflowJob?.isActive == true) return
        activeWorkflowJob = viewModelScope.launch {
            val s = _uiState.value
            val archiveFile = s.activeArchivePath?.let { File(it) }
            coordinator.runWorkflow(
                userPrompt = prompt,
                workspaceId = s.activeWorkspaceId,
                activeTargetFile = archiveFile,
                activeTargetName = s.activeTargetName,
                activePackageName = s.activePackageName,
                allowSendingToAiProvider = allowAiSend
            )
            refreshWorkspaceFiles()
        }
    }

    // ---- Rebuild & Export ----
    fun validateCurrentWorkspace() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBuilding = true) }
            val res = rebuildEngine.validateWorkspaceProject(_uiState.value.activeWorkspaceId, _uiState.value.activeTargetName)
            _uiState.update { it.copy(isBuilding = false, lastBuildResult = res) }
        }
    }

    fun exportWorkspaceZip() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBuilding = true) }
            val res = rebuildEngine.packageAndExportWorkspaceZip(_uiState.value.activeWorkspaceId, _uiState.value.activeTargetName)
            _uiState.update {
                it.copy(
                    isBuilding = false,
                    lastBuildResult = res,
                    snackMessage = if (res.success) "Saved: ${res.outputPath}" else "Export failed"
                )
            }
        }
    }

    fun exportActiveApk() {
        val path = _uiState.value.activeArchivePath ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBuilding = true) }
            val res = rebuildEngine.exportExistingApkToDownloads(File(path), _uiState.value.activeTargetName)
            _uiState.update {
                it.copy(
                    isBuilding = false,
                    lastBuildResult = res,
                    snackMessage = if (res.success) "Saved: ${res.outputPath}" else "APK unreadable"
                )
            }
        }
    }

    fun deleteReport(id: String) {
        viewModelScope.launch { db.executionReportDao().deleteById(id) }
    }

    fun exportReportText(title: String, body: String) {
        viewModelScope.launch {
            val savedPath = rebuildEngine.exportReportTextFile(title, body)
            _uiState.update {
                it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "تم حفظ التقرير: $savedPath" else "Report saved: $savedPath")
            }
        }
    }

    fun runSignatureAndSecurityAudit(intent: OperationIntent = OperationIntent.ANALYSIS_ONLY) {
        viewModelScope.launch {
            val s = _uiState.value
            val wsFiles = modificationEngine.listWorkspaceFiles(s.activeWorkspaceId)
                .take(30)
                .filter { it.length() < 128_000L }
                .associate { getWorkspaceRelativePath(it) to runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("") }
            val findings = SecurityReviewEngine.audit(s.analysisReport, wsFiles)
            val deps = SignatureDecisionEngine.analyzeDependencies(s.analysisReport, wsFiles.values.toList())
            val archiveFile = s.activeArchivePath?.let(::File)?.takeIf { it.exists() && it.canRead() && it.name.endsWith(".apk", true) }
            val verification = withContext(Dispatchers.IO) {
                archiveFile?.let { ApkSigningEngine.verifyApkSignature(it) }
            }
            val vLab = VirtualLabController.inspectEnvironment()
            val capProbe = ApkSigningEngine.probeCapabilities(vLab.hostSuBinaryPresent)
            val sigDecision = SignatureDecisionEngine.evaluate(
                intent = intent,
                originalSignatureValid = verification?.isVerified ?: if (s.analysisReport?.signatureSha256 != null) true else null,
                originalCertFingerprint = verification?.certSha256 ?: s.analysisReport?.signatureSha256,
                originalPrivateKeyAvailable = false,
                signingToolAvailable = capProbe.apksigSigningAvailable, // Real runtime probe via Apache-2.0 apksig
                dependencyFindings = deps
            )
            _uiState.update {
                it.copy(
                    signatureDecision = sigDecision,
                    apkVerification = verification,
                    capabilityProbe = capProbe,
                    virtualLabStatus = vLab,
                    securityFindings = findings
                )
            }
        }
    }

    fun refreshMemoryDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            val maps = memorySandbox.readOwnProcessMaps(80)
            val parsed = memorySandbox.readParsedOwnProcessMaps(maxEntries = 100)
            val telemetry = memorySandbox.readOwnProcessTelemetry()
            val guestGate = memorySandbox.checkGuestProcessAccess()
            _uiState.update {
                it.copy(
                    ownProcessMaps = maps,
                    parsedProcessMaps = parsed,
                    ownTelemetry = telemetry,
                    memorySnapshots = memorySandbox.listSnapshots(),
                    guestAccessStatus = guestGate.message,
                    snapshotDiffText = memorySandbox.compareWithSnapshotReport()
                )
            }
        }
    }

    fun refreshEnvironmentCapabilities() {
        viewModelScope.launch(Dispatchers.IO) {
            val vLab = VirtualLabController.inspectEnvironment()
            val capProbe = ApkSigningEngine.probeCapabilities(vLab.hostSuBinaryPresent)
            _uiState.update {
                it.copy(
                    virtualLabStatus = vLab,
                    guestProfiles = VirtualLabController.listProfiles(),
                    guestLogs = VirtualLabController.backend.getLogs(),
                    activeTransport = VirtualLabController.activeTransport,
                    capabilityProbe = capProbe,
                    engineDescriptors = EngineRegistry.discoverAll(),
                    toolCatalog = ToolRepository.catalog(
                        apksigReady = capProbe.apksigSigningAvailable,
                        hostAapt2 = capProbe.aapt2Available,
                        hostD8 = capProbe.d8Available,
                        hostZipalign = capProbe.zipalignAvailable
                    )
                )
            }
        }
    }

    // ---- Virtual Lab & Tool Repository ----
    fun selectGuestTransport(transport: String) {
        VirtualLabController.activeTransport = if (transport == "ADB_BRIDGE") "ADB_BRIDGE" else "QEMU_KVM"
        refreshEnvironmentCapabilities()
    }

    fun runGuestAction(action: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val backend = VirtualLabController.backend
            val res = when (action) {
                "start" -> backend.startGuest()
                "stop" -> backend.stopGuest()
                "restart" -> backend.restartGuest()
                "install_apk" -> {
                    val apk = _uiState.value.activeArchivePath?.let(::File)
                    if (apk != null && apk.exists() && apk.name.endsWith(".apk", true)) {
                        backend.installApk(apk)
                    } else {
                        com.example.engine.GuestOperationResult(
                            WorkerJobState.BLOCKED,
                            "Select or import an APK first before installing to a guest.",
                            backend.getLogs()
                        )
                    }
                }
                "processes" -> backend.listProcesses()
                "storage" -> backend.inspectStorage()
                "logs" -> backend.readGuestLogs()
                "verify_root" -> backend.verifyGuestRoot()
                else -> com.example.engine.GuestOperationResult(WorkerJobState.FAILED, "Unknown guest action: $action", backend.getLogs())
            }
            val updatedLab = VirtualLabController.inspectEnvironment()
            _uiState.update {
                it.copy(
                    virtualLabStatus = updatedLab,
                    guestLogs = res.logs.takeLast(60),
                    guestAccessStatus = if (action == "verify_root") res.message else it.guestAccessStatus,
                    lastToolActionMessage = "[${res.state}] ${res.message.take(260)}",
                    snackMessage = res.message.take(140)
                )
            }
        }
    }

    fun createGuestProfile(name: String, apiLevel: Int, transport: String) {
        val profile = VirtualLabController.addProfile(
            name = name,
            apiLevel = apiLevel,
            ramMb = 4096,
            storageMb = 8192,
            abi = "arm64-v8a",
            transport = transport
        )
        VirtualLabController.backend.createGuest(profile.name, profile.apiLevel)
        _uiState.update {
            it.copy(
                guestProfiles = VirtualLabController.listProfiles(),
                guestLogs = VirtualLabController.backend.getLogs().takeLast(60),
                snackMessage = if (it.language == AppLanguage.ARABIC) "تم حفظ ملف البيئة: ${profile.name}" else "Guest profile saved: ${profile.name}"
            )
        }
    }

    fun runToolSelfTest(toolId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = toolRepoManager.runIntegrationSelfTest(toolId)
            _uiState.update {
                it.copy(
                    lastToolActionMessage = "[${res.newStatus}] $toolId: ${res.message}",
                    snackMessage = res.message.take(120)
                )
            }
        }
    }

    fun uninstallToolArtifact(toolId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val removed = toolRepoManager.uninstallToolArtifacts(toolId)
            _uiState.update {
                val msg = if (removed) "Removed downloaded artifacts for $toolId." else "No local downloaded artifacts found for $toolId."
                it.copy(lastToolActionMessage = msg, snackMessage = msg)
            }
        }
    }

    fun inspectActiveApkResources() {
        val path = _uiState.value.activeArchivePath
        if (path.isNullOrBlank()) {
            _uiState.update { it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "استورد APK أولاً." else "Import an APK first.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isInspectingResources = true, resourceDoctorReport = null) }
            val result = withContext(Dispatchers.IO) {
                runCatching { ResourceDoctorEngine().inspectApk(File(path)) }
            }
            _uiState.update { state ->
                if (state.activeArchivePath != path) return@update state
                val report = result.getOrNull()
                state.copy(
                    resourceDoctorReport = report,
                    isInspectingResources = false,
                    snackMessage = report?.let {
                        if (it.table?.valid == true) "Resource Doctor: ${it.table.uniqueResourceCount} resources decoded."
                        else "Resource Doctor: ${it.errors.firstOrNull() ?: "Resource table requires review."}"
                    } ?: "Resource Doctor failed: ${result.exceptionOrNull()?.message ?: "unknown error"}"
                )
            }
        }
    }

    // ---- Patch Lab (Baksmali / Smali / Repack & apksig Sign) ----
    fun inspectActiveApkWithDexlib2() {
        val path = _uiState.value.activeArchivePath ?: return
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                DexSmaliEngine.inspectApkDex(File(path), "classes.dex", maxClasses = 40)
            }
            _uiState.update {
                it.copy(
                    dexInspection = res,
                    snackMessage = if (res.success) "dexlib2: ${res.totalClasses} classes, ${res.totalMethods} methods"
                    else "dexlib2: ${res.error}"
                )
            }
        }
    }

    fun disassembleDexClass(classDescriptor: String, onSaved: (() -> Unit)? = null) {
        val path = _uiState.value.activeArchivePath ?: run {
            _uiState.update { it.copy(snackMessage = "Select or import an APK first.") }
            return
        }
        val wsId = _uiState.value.activeWorkspaceId
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                PatchLabEngine.disassembleApkClassToWorkspace(
                    apkFile = File(path),
                    dexEntryName = "classes.dex",
                    classDescriptor = classDescriptor,
                    workspaceDir = modificationEngine.getWorkspaceDir(wsId)
                )
            }
            if (res.success && res.workspaceRelativePath != null) {
                refreshWorkspaceFiles()
                openWorkspaceFile(res.workspaceRelativePath)
                _uiState.update {
                    it.copy(snackMessage = "Disassembled via baksmali: ${res.workspaceRelativePath}")
                }
                onSaved?.invoke()
            } else {
                _uiState.update {
                    it.copy(snackMessage = "baksmali error: ${res.error ?: "unknown"}")
                }
            }
        }
    }

    fun assembleWorkspaceSmaliDex() {
        val wsId = _uiState.value.activeWorkspaceId
        viewModelScope.launch {
            _uiState.update { it.copy(isBuilding = true) }
            val outDir = File(context.filesDir, "builds").apply { mkdirs() }
            val outDex = File(outDir, "rebuilt_${wsId}.dex")
            val res = withContext(Dispatchers.IO) {
                adaptiveApkExecutionPipeline.assembleSmali(
                    workspaceDir = modificationEngine.getWorkspaceDir(wsId),
                    outputDex = outDex
                )
            }
            val summary = if (res.success) {
                "OK: ${res.smaliFileCount} .smali -> ${res.outputDexPath} (${res.outputSizeBytes} B, ${res.verifiedClasses} classes / ${res.verifiedMethods} methods, SHA-256: ${res.outputSha256?.take(20)}…)"
            } else {
                "ERR: ${res.error}"
            }
            _uiState.update {
                it.copy(
                    isBuilding = false,
                    smaliBuildSummary = summary,
                    snackMessage = summary.take(120)
                )
            }
        }
    }

    fun repackAndSignActiveApk(
        keystoreUri: Uri?,
        storePassword: String,
        keyAlias: String,
        keyPassword: String
    ) {
        val sourcePath = _uiState.value.activeArchivePath
        if (sourcePath.isNullOrBlank() || !File(sourcePath).exists()) {
            _uiState.update { it.copy(snackMessage = "Select or import an APK first.") }
            return
        }
        val wsId = _uiState.value.activeWorkspaceId
        viewModelScope.launch {
            _uiState.update { it.copy(isBuilding = true) }
            val storeChars = storePassword.toCharArray()
            val keyChars = keyPassword.toCharArray()
            var tempKeystore: File? = null
            val summary = withContext(Dispatchers.IO) {
                try {
                    if (keystoreUri != null) {
                        tempKeystore = File.createTempFile("user_ks_", ".jks", context.cacheDir)
                        context.contentResolver.openInputStream(keystoreUri)?.use { input ->
                            tempKeystore!!.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                    val rebuiltDex = File(File(context.filesDir, "builds"), "rebuilt_${wsId}.dex")
                    val analyzed = _uiState.value.analysisReport
                        ?: throw IllegalStateException("Analyze the exact source APK before rebuilding applied patches.")
                    require(analyzed.packageName.isNotBlank() && analyzed.versionName.isNotBlank()) {
                        "APK package/version metadata is required before rebuilding applied patches."
                    }
                    val assetReplacements = patchEngine.readAppliedArchiveEntries(
                        workspaceId = wsId,
                        expectedPackage = analyzed.packageName,
                        expectedVersion = analyzed.versionName
                    )
                    val dexReplacements = if (rebuiltDex.exists() && rebuiltDex.length() > 0L) {
                        mapOf("classes.dex" to rebuiltDex.readBytes())
                    } else emptyMap()
                    val replacements = assetReplacements + dexReplacements
                    val outDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "signed_apks").apply { mkdirs() }
                    val sourceFile = File(sourcePath)
                    val outApk = File(outDir, "repacked_${System.currentTimeMillis()}_${sourceFile.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                    val res = PatchLabEngine.rebuildAndSignApkCopy(
                        sourceApk = sourceFile,
                        outputApk = outApk,
                        replacements = replacements,
                        keystoreFile = tempKeystore,
                        storePassword = storeChars.takeIf { it.isNotEmpty() },
                        keyAlias = keyAlias.ifBlank { null },
                        keyPassword = keyChars.takeIf { it.isNotEmpty() }
                    )
                    if (res.success) {
                        "OK: Repacked & signed copy -> ${res.outputApkPath}\nSize: ${res.outputSizeBytes} B | Verified: ${res.verification?.isVerified ?: false}\nSHA-256: ${res.outputApkSha256}\nCert: ${res.finalCertSha256 ?: "n/a"}\nIdentity changed: ${res.identityChanged}"
                    } else {
                        "ERR [${res.signatureAction}]: ${res.message}"
                    }
                } catch (t: Throwable) {
                    "ERR: ${t.localizedMessage ?: t.javaClass.simpleName}"
                } finally {
                    storeChars.fill('\u0000')
                    keyChars.fill('\u0000')
                    runCatching { tempKeystore?.delete() }
                }
            }
            _uiState.update {
                it.copy(
                    isBuilding = false,
                    repackSignSummary = summary,
                    snackMessage = summary.lineSequence().firstOrNull()?.take(120)
                )
            }
        }
    }

    fun compareArchiveWithActive(compareUri: Uri) {
        val activePath = _uiState.value.activeArchivePath
        if (activePath.isNullOrBlank()) {
            _uiState.update {
                it.copy(snackMessage = if (it.language == AppLanguage.ARABIC) "اختر أو استورد ملف APK أولاً." else "Import or select an APK first.")
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isComparing = true) }
            val secondFile = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = resolveDisplayName(compareUri) ?: "compare_${System.currentTimeMillis()}.apk"
                    val dir = File(context.filesDir, "imports").apply { mkdirs() }
                    val safeName = "cmp_" + fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val dest = File(dir, safeName)
                    context.contentResolver.openInputStream(compareUri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    dest
                }.getOrNull()
            }
            if (secondFile == null) {
                _uiState.update { it.copy(isComparing = false, snackMessage = "Failed to load second archive.") }
                return@launch
            }
            val res = ApkCompareEngine.compare(File(activePath), secondFile)
            _uiState.update { it.copy(isComparing = false, compareResult = res) }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
        }
    }
    override fun onCleared() {
        runCatching { memoryTargetClient?.disconnect() }
        memoryTargetClient = null
        super.onCleared()
    }
}
