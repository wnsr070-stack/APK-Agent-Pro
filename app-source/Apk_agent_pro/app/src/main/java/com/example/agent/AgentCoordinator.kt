package com.example.agent

import com.example.core.DiffEngine
import com.example.core.HashUtils
import com.example.data.local.ExecutionReportDao
import com.example.data.local.ExecutionReportEntity
import com.example.data.local.SkillDao
import com.example.data.local.TaskHistoryDao
import com.example.data.local.TaskHistoryEntity
import com.example.domain.model.AgentMessage
import com.example.domain.model.AgentRole
import com.example.domain.model.ApkAnalysisReport
import com.example.domain.model.ExecutionLogEntry
import com.example.domain.model.ExecutionMode
import com.example.domain.model.PendingApproval
import com.example.domain.model.TaskRunState
import com.example.engine.ApkAnalysisEngine
import com.example.engine.AdaptiveApkExecutionPipeline
import com.example.engine.ApprovalAuditEvent
import com.example.engine.ApprovalAuditStore
import com.example.engine.ApprovalStream
import com.example.engine.SelfUpdateApprovalGate
import com.example.engine.SelfUpdateItem
import com.example.engine.SelfUpdateProposal
import com.example.engine.ApkSigningEngine
import com.example.engine.ApkVerificationResult
import com.example.engine.DexSmaliEngine
import com.example.engine.EngineRegistry
import com.example.engine.MemorySandboxEngine
import com.example.engine.ModificationEngine
import com.example.engine.OperationIntent
import com.example.engine.PatchLabEngine
import com.example.engine.RebuildEngine
import com.example.engine.ResourceDoctorEngine
import com.example.engine.SecurityFinding
import com.example.engine.SecurityReviewEngine
import com.example.engine.SignatureDecisionEngine
import com.example.engine.SignatureDecisionResult
import com.example.engine.VirtualLabController
import com.example.engine.WorkflowSessionGuard
import com.example.storage.SecureKeyStorage
import com.example.ui.AppRoutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.UUID

object AgentRequestRouter {
    private val actionPattern = Regex(
        "(?i)(\\b(analy[sz]e|scan|inspect|fix|repair|modify|edit|build|run|test|compare|patch|export|sign|install|execute|review)\\b|افحص|افحصي|حلل|حللي|اصلح|اصلحي|عدّل|عدلي|تعديل|ابني|ابنيلي|شغّل|شغلي|اختبر|اختبري|قارن|قارني|راجع|راجعي|نفّذ|نفذي|صدّر|صدري|وقّع|وقعي|شوف|شوفي|بص|بصي|اعمل|اعملي|ابدأ|ابدئي|نفّذ|نفذي|هات|هاتلي|ورّيني|وريني|شيّك|شيكي|كمّل|كملي)"
    )
    fun isOperationalRequest(prompt: String): Boolean = actionPattern.containsMatchIn(prompt.trim()) ||
        ConversationalRequestPlanner.classify(prompt).intent != AgentRequestIntent.CONVERSATION
    fun localConversationReply(prompt: String, arabic: Boolean): String {
        val value = prompt.trim().lowercase()
        val greetings = listOf("سلام", "السلام عليكم", "اهلا", "أهلا", "ازيك", "إزيك", "صباح الخير", "مساء الخير", "hello", "hi", "hey")
        if (greetings.any { value == it || value.startsWith(it + " ") })
            return if (arabic) "وعليكم السلام! أهلاً بيك 😊 أنا مساعد APK Agent Pro. اسألني مباشرة، ولو طلبك محتاج تنفيذ هوجّه المهمة للمساعدين المختصين."
                   else "Hello! 😊 I'm APK Agent Pro. Ask me directly; when a task needs execution, I'll route it to the appropriate agents."
        if (value.contains("مين انت") || value.contains("من انت") || value.contains("who are you"))
            return if (arabic) "أنا APK Agent Pro: مساعد للحوار وفهم تطبيقات Android وتحليل APK وفحص الأمان والعمل داخل مختبرات مصرح بها."
                   else "I'm APK Agent Pro, a conversational Android assistant for APK analysis, defensive security and authorized lab workflows."
        return if (arabic)
            "فاهم سؤالك. عشان أقدر أرد عليك بشكل طبيعي وأكمل معاك الكلام، فعّل مزود الذكاء الاصطناعي من الإعدادات واسمح بإرسال الرسالة. من غيره مش هقدر أجاوب الأسئلة المفتوحة، ومش هشغّل أي وكيل من نفسي."
        else
            "I understand. Open-ended answers require configuring an AI provider and allowing this message to be sent. No agents were run and no files were changed."
    }
}

data class CoordinatorState(
    val messages: List<AgentMessage> = emptyList(),
    val logs: List<ExecutionLogEntry> = emptyList(),
    val runState: TaskRunState = TaskRunState.IDLE,
    val executionMode: ExecutionMode = ExecutionMode.ASK_FIRST,
    val activeOperatingMode: String = "MODE_A_DIRECT_ON_DEVICE",
    val activeAgent: AgentRole? = null,
    val completedSteps: Int = 0,
    val totalSteps: Int = 0,
    val pendingApproval: PendingApproval? = null,
    val lastReport: ApkAnalysisReport? = null,
    val lastSignatureDecision: SignatureDecisionResult? = null,
    val lastApkVerification: ApkVerificationResult? = null,
    val lastSecurityFindings: List<SecurityFinding> = emptyList(),
    val isArabic: Boolean = true
)

/**
 * Coordinates the 4 logical agents:
 * - Main AI Coordinator (routes tasks using trusted active skills, prevents conflicts, synthesizes final reports)
 * - APK Analysis Agent (real ZIP/DEX/dexlib2/ELF/Manifest/Permission/Memory Lab scans)
 * - Code Modification Agent (real workspace edits, Smali assembly, backups, diffs)
 * - Repair & Rebuild Agent (real project validation, apksig verification, Virtual Lab probe, export)
 */
class AgentCoordinator(
    private val apkAnalysisEngine: ApkAnalysisEngine,
    private val modificationEngine: ModificationEngine,
    private val rebuildEngine: RebuildEngine,
    private val reportDao: ExecutionReportDao,
    private val taskHistoryDao: TaskHistoryDao,
    private val skillDao: SkillDao,
    private val keyStorage: SecureKeyStorage,
    private val aiClient: AiProviderClient,
    private val memorySandbox: MemorySandboxEngine = MemorySandboxEngine()
) {
    private val _state = MutableStateFlow(CoordinatorState())
    val state: StateFlow<CoordinatorState> = _state.asStateFlow()

    @Volatile
    private var paused = false

    @Volatile
    private var cancelled = false

    private val workflowSessionGuard = WorkflowSessionGuard()
    private val approvalAudit = ApprovalAuditStore(keyStorage.auditFile("task_approval_audit.jsonl"))
    private val selfUpdateGate = SelfUpdateApprovalGate(
        keyStorage.auditFile("self_update_approval_state.json"),
        ApprovalAuditStore(keyStorage.auditFile("self_update_approval_audit.jsonl"))
    )
    @Volatile private var activeSessionId: String? = null
    @Volatile private var activeExecutionMode: ExecutionMode = ExecutionMode.ASK_FIRST
    @Volatile private var approvalSignal: CompletableDeferred<Pair<String, Boolean>>? = null

    init {
        val restored = runCatching { ExecutionMode.valueOf(keyStorage.getTaskExecutionMode()) }
            .getOrDefault(ExecutionMode.ASK_FIRST)
        _state.update { it.copy(executionMode = restored) }
    }

    fun setExecutionMode(mode: ExecutionMode) {
        keyStorage.setTaskExecutionMode(mode.name)
        _state.update { it.copy(executionMode = mode) }
    }

    /** Creates a human-readable proposal; no download, install, replacement, or execution occurs here. */
    fun requestSelfUpdateProposal(items: List<SelfUpdateItem>, expectedChanges: String): SelfUpdateProposal =
        selfUpdateGate.request(SelfUpdateProposal(items = items, expectedChanges = expectedChanges))

    /** Requires an explicit conversational confirmation bound to the exact proposal ID and digest. */
    fun decideSelfUpdateProposal(proposalId: String, approved: Boolean, confirmationText: String): Boolean =
        selfUpdateGate.decide(proposalId, approved, confirmationText)

    /** One-shot authorization handoff for a later staged verifier; this method never executes downloaded code. */
    fun consumeApprovedSelfUpdateProposal(): SelfUpdateProposal? = selfUpdateGate.consumeApprovedProposal()

    fun setLanguage(isArabic: Boolean) {
        _state.update { it.copy(isArabic = isArabic) }
    }

    fun pause() {
        paused = true
        _state.update { it.copy(runState = TaskRunState.PAUSED) }
        log(AgentRole.COORDINATOR, if (_state.value.isArabic) "تم إيقاف التنفيذ مؤقتاً." else "Execution paused.")
    }

    fun resume() {
        paused = false
        _state.update { it.copy(runState = TaskRunState.RUNNING) }
        log(AgentRole.COORDINATOR, if (_state.value.isArabic) "تم استئناف التنفيذ." else "Execution resumed.")
    }

    fun cancel() {
        cancelled = true
        paused = false
        val pending = _state.value.pendingApproval
        if (pending != null) {
            approvalAudit.append(ApprovalAuditEvent(
                stream = ApprovalStream.TASK_OPERATION, sessionId = pending.sessionId,
                approvalId = pending.id, operation = pending.onApproveAction, target = pending.targetPath,
                decision = "CANCELLED", executionMode = activeExecutionMode.name
            ))
        }
        approvalSignal?.complete("" to false)
        approvalSignal = null
        _state.update {
            it.copy(
                runState = TaskRunState.CANCELLED,
                activeAgent = null,
                pendingApproval = null
            )
        }
        log(AgentRole.COORDINATOR, if (_state.value.isArabic) "تم إلغاء المهمة." else "Task cancelled.", isWarning = true)
    }

    fun submitApproval(approvalId: String, approved: Boolean): Boolean {
        val pending = _state.value.pendingApproval ?: return false
        val sessionId = activeSessionId ?: return false
        if (pending.id != approvalId || pending.sessionId != sessionId) return false
        val signal = approvalSignal ?: return false
        if (!signal.complete(approvalId to approved)) return false
        approvalAudit.append(ApprovalAuditEvent(
            stream = ApprovalStream.TASK_OPERATION, sessionId = sessionId,
            approvalId = approvalId, operation = pending.onApproveAction,
            target = pending.targetPath, decision = if (approved) "APPROVED" else "REJECTED",
            executionMode = activeExecutionMode.name
        ))
        _state.update { state ->
            state.copy(
                pendingApproval = null,
                runState = TaskRunState.RUNNING,
                messages = state.messages.map { msg ->
                    if (msg.approvalId == approvalId) msg.copy(isApproved = approved) else msg
                }
            )
        }
        return true
    }

    fun clearChat() {
        val pending = _state.value.pendingApproval
        if (pending != null) {
            approvalAudit.append(ApprovalAuditEvent(
                stream = ApprovalStream.TASK_OPERATION, sessionId = pending.sessionId,
                approvalId = pending.id, operation = pending.onApproveAction, target = pending.targetPath,
                decision = "CANCELLED_BY_CHAT_CLEAR", executionMode = activeExecutionMode.name
            ))
        }
        approvalSignal?.complete("" to false)
        approvalSignal = null
        _state.update {
            it.copy(
                messages = emptyList(),
                logs = emptyList(),
                runState = TaskRunState.IDLE,
                completedSteps = 0,
                totalSteps = 0,
                pendingApproval = null
            )
        }
    }

    suspend fun runWorkflow(
        userPrompt: String,
        workspaceId: String,
        activeTargetFile: File?,
        activeTargetName: String,
        activePackageName: String?,
        allowSendingToAiProvider: Boolean = false
    ) {
        val isAr = _state.value.isArabic
        paused = false
        cancelled = false
        activeSessionId = workspaceId
        activeExecutionMode = _state.value.executionMode
        approvalSignal = null
        val startMs = System.currentTimeMillis()
        val inspectedFiles = mutableListOf<String>()
        val modifiedFiles = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        appendMessage(AgentMessage(UUID.randomUUID().toString(), null, userPrompt))
        _state.update {
            it.copy(
                runState = TaskRunState.RUNNING,
                activeAgent = AgentRole.COORDINATOR,
                completedSteps = 0,
                totalSteps = 4
            )
        }

        val lower = userPrompt.lowercase()
        val requestPlan = ConversationalRequestPlanner.classify(userPrompt)
        val wantsModify = requestPlan.requiresModification
        val wantsResourceAnalysis = requestPlan.intent == AgentRequestIntent.RESOURCE_ANALYSIS
        val wantsBuild = requestPlan.requiresBuild || lower.contains("build") || lower.contains("بناء") || lower.contains("validate") ||
            lower.contains("فحص المشروع") || lower.contains("export") || lower.contains("تصدير") ||
            lower.contains("smali") || lower.contains("تجميع") || lower.contains("dex")
        val wantsMemory = lower.contains("memory") || lower.contains("ذاكرة") || lower.contains("maps") || lower.contains("snapshot") || lower.contains("لقطة")
        val wantsVirtualLab = lower.contains("virtual") || lower.contains("guest") || lower.contains("root") ||
            lower.contains("مختبر") || lower.contains("روت") || lower.contains("qemu") || lower.contains("adb")
        val wantsTools = lower.contains("tool") || lower.contains("أداة") || lower.contains("أدوات") || lower.contains("repo") || lower.contains("مستودع")

        if (!AgentRequestRouter.isOperationalRequest(userPrompt)) {
            val config = keyStorage.loadConfig()
            val reply = if (allowSendingToAiProvider && config.endpointUrl.isNotBlank()) {
                val conversationHistory = _state.value.messages.dropLast(1).takeLast(12).mapNotNull { message ->
                    when {
                        message.role == null -> "user" to message.text
                        message.role == AgentRole.COORDINATOR && message.statusBadge == "CHAT" -> "assistant" to message.text
                        else -> null
                    }
                }
                val chatSystemPrompt = if (isAr) {
                    "أنت APK Agent Pro، مساعد ذكي بيتكلم مع المستخدم بالمصري الطبيعي السلس، مش بالفصحى. استخدم تعبيرات مصرية مفهومة ومحترمة زي: تمام، بص، خليني أوضح، أقدر أساعدك. رد على السؤال نفسه مباشرة وبنبرة ودودة من غير تكلف أو مبالغة، وافتكر سياق الرسائل السابقة. لو المستخدم بيتكلم بالمصري رد بالمصري. ما تدّعيش إنك نفذت حاجة أو شغّلت أداة إلا لو التنفيذ حصل فعلًا. لو الطلب محتاج تنفيذ، وضّح ده ووجّهه لمسار الوكلاء بدل ما تخترع نتيجة. في الأمن السيبراني اشتغل فقط على تطبيقات وأهداف يملكها المستخدم أو عنده تصريح باختبارها، وارفض تجاوز مشتريات أو تراخيص الغير."
                } else {
                    "You are APK Agent Pro, a natural, friendly conversational Android assistant. Answer directly, remember recent conversation context, and never claim actions or tool execution that did not happen. Route explicit operational requests to the agents. Restrict security testing to owned or authorized targets; do not facilitate third-party payment or license circumvention."
                }
                val result = aiClient.sendChatCompletion(
                    config, keyStorage.getDecryptedApiKey(),
                    chatSystemPrompt,
                    userPrompt,
                    conversationHistory
                )
                if (result.success) result.content else AgentRequestRouter.localConversationReply(userPrompt, isAr) + "\\n" + result.content
            } else AgentRequestRouter.localConversationReply(userPrompt, isAr)
            appendMessage(AgentMessage(UUID.randomUUID().toString(), AgentRole.COORDINATOR, reply, statusBadge = "CHAT"))
            _state.update { it.copy(runState = TaskRunState.COMPLETED, activeAgent = null, completedSteps = 0, totalSteps = 0) }
            log(AgentRole.COORDINATOR, if (isAr) "تم الرد كمحادثة مباشرة دون تشغيل الوكلاء." else "Direct conversational reply; no agents were started.")
            return
        }

        if (!workflowSessionGuard.tryAcquire(workspaceId)) {
            appendMessage(
                AgentMessage(
                    UUID.randomUUID().toString(),
                    AgentRole.COORDINATOR,
                    if (isAr) "فيه مهمة تنفيذ تانية شغالة بالفعل. استني لحد ما تخلص قبل بدء مهمة جديدة."
                    else "Another operational workflow is already active. Wait for it to finish before starting a new task.",
                    statusBadge = if (isAr) "مشغول" else "BUSY"
                )
            )
            log(AgentRole.COORDINATOR,
                if (isAr) "تم رفض تشغيل متزامن لحماية عزل الجلسات والموافقات."
                else "Concurrent workflow rejected to preserve session and approval isolation.",
                isWarning = true
            )
            return
        }

        paused = false
        cancelled = false
        activeSessionId = workspaceId
        activeExecutionMode = _state.value.executionMode
        approvalSignal = null

        try {
            // STEP 1: Coordinator triage using active trusted skills
            val trustedSkills = runCatching { skillDao.getActiveTrustedSkills() }.getOrDefault(emptyList())
            val enabledEngines = EngineRegistry.discoverAll().filter { it.available }
            val routeTags = buildList {
                add("ANALYSIS")
                if (wantsMemory) add("MEMORY_LAB")
                if (wantsModify) add("PATCH_MOD")
                if (wantsBuild) add("SMALI_BUILD")
                if (wantsVirtualLab) add("VIRTUAL_LAB")
                if (wantsTools) add("TOOL_REPO")
                if (wantsResourceAnalysis) add("RESOURCE_DOCTOR")
            }
            log(AgentRole.COORDINATOR, if (isAr) "تحليل الطلب وتوزيع المهام: ${routeTags.joinToString(", ")} (مهارات موثوقة: ${trustedSkills.size})" else "Routing [${routeTags.joinToString(", ")}] with ${trustedSkills.size} trusted skills & ${enabledEngines.size} available engines.")
            appendMessage(
                AgentMessage(
                    UUID.randomUUID().toString(),
                    AgentRole.COORDINATOR,
                    if (isAr) "تم استلام الطلب للهدف: $activeTargetName\nالمسار: ${routeTags.joinToString(" • ")}\nالمهارات الموثوقة المفعّلة: ${trustedSkills.size} | المحركات المتاحة: ${enabledEngines.size}\nالوضع: ${_state.value.executionMode.name}"
                    else "Task accepted for: $activeTargetName\nPlan: ${routeTags.joinToString(" • ")}\nTrusted active skills: ${trustedSkills.size} | Available engines: ${enabledEngines.size}\nMode: ${_state.value.executionMode.name}",
                    statusBadge = if (isAr) "تنسيق" else "ROUTING",
                    actionRoute = when {
                        wantsMemory -> AppRoutes.MEMORY_SANDBOX
                        wantsResourceAnalysis -> AppRoutes.RESOURCE_DOCTOR
                        wantsVirtualLab || wantsTools -> AppRoutes.TOOL_REPO_LAB
                        else -> null
                    },
                    actionLabel = when {
                        wantsMemory -> if (isAr) "فتح مختبر الذاكرة" else "Open Memory Lab"
                        wantsResourceAnalysis -> if (isAr) "فتح Resource Doctor" else "Open Resource Doctor"
                        wantsVirtualLab || wantsTools -> if (isAr) "فتح المختبر والمستودع" else "Open Lab & Tools"
                        else -> null
                    }
                )
            )
            stepComplete(1)
            if (!awaitGate()) return

            // STEP 2: APK Analysis Agent (REAL scan + Memory Lab telemetry if requested)
            _state.update { it.copy(activeAgent = AgentRole.ANALYZER) }
            log(AgentRole.ANALYZER, if (isAr) "بدء الفحص الفعلي للملفات..." else "Running real static inspection...")
            val report = if (activeTargetFile != null && activeTargetFile.exists() && activeTargetFile.canRead()) {
                val r = apkAnalysisEngine.analyzeArchive(
                    file = activeTargetFile,
                    displayName = activeTargetName,
                    installedPackageName = activePackageName
                )
                inspectedFiles.addAll(r.inspectedItems)
                skipped.addAll(r.skippedItems)
                warnings.addAll(r.issues)
                _state.update { it.copy(lastReport = r) }
                skillDao.recordExecution("skill_app_recon", System.currentTimeMillis())
                r
            } else {
                val wsFiles = modificationEngine.listWorkspaceFiles(workspaceId)
                inspectedFiles.add("Workspace files (${wsFiles.size})")
                null
            }

            val resourceDoctorReport = if (wantsResourceAnalysis && activeTargetFile != null && activeTargetFile.isFile && activeTargetFile.canRead()) {
                runCatching {
                    require(activeTargetFile.extension.equals("apk", ignoreCase = true)) { "Resource Doctor requires an APK target." }
                    ResourceDoctorEngine().inspectApk(activeTargetFile)
                }.onFailure { errors += "Resource Doctor: ${it.message ?: it.javaClass.simpleName}" }.getOrNull()
            } else null
            if (wantsResourceAnalysis && resourceDoctorReport != null) {
                val table = resourceDoctorReport.table
                inspectedFiles += "resources.arsc (${table?.uniqueResourceCount ?: 0} resource IDs, ${table?.resources?.size ?: 0} decoded values)"
                warnings += resourceDoctorReport.warnings
                errors += resourceDoctorReport.errors
            } else if (wantsResourceAnalysis && resourceDoctorReport == null && errors.none { it.startsWith("Resource Doctor:") }) {
                errors += "Resource Doctor requires a readable active APK."
            }

            // Defensive security review & signature dependency analysis on readable workspace files
            val wsFileContents = modificationEngine.listWorkspaceFiles(workspaceId)
                .take(20)
                .filter { it.length() < 128_000L }
                .associate { it.name to runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("") }
            val secFindings = SecurityReviewEngine.audit(report, wsFileContents)
            val sigDeps = SignatureDecisionEngine.analyzeDependencies(report, wsFileContents.values.toList())
            val sigIntent = if (wantsModify) OperationIntent.CONTENT_MODIFICATION else OperationIntent.ANALYSIS_ONLY
            val modeLabel = if (lower.contains("compare") || lower.contains("مقارن") || lower.contains("security") || lower.contains("أمان") || lower.contains("توقيع") || lower.contains("signature")) {
                "MODE_B_ADVANCED_TOOLKIT"
            } else {
                "MODE_A_DIRECT_ON_DEVICE"
            }
            _state.update {
                it.copy(
                    activeOperatingMode = modeLabel,
                    lastSecurityFindings = secFindings
                )
            }

            val dexSummary = if (activeTargetFile != null && activeTargetFile.exists() && activeTargetFile.name.endsWith(".apk", true)) {
                val dx = DexSmaliEngine.inspectApkDex(activeTargetFile, "classes.dex", maxClasses = 15)
                if (dx.success) {
                    inspectedFiles.add("classes.dex (dexlib2 3.0.9: ${dx.totalClasses} classes, ${dx.totalMethods} methods)")
                    " | dexlib2: ${dx.totalClasses} classes / ${dx.totalMethods} methods"
                } else {
                    " | dexlib2: ${dx.error}"
                }
            } else ""

            val memoryLine = if (wantsMemory) {
                val tel = memorySandbox.readOwnProcessTelemetry()
                val mapsCount = memorySandbox.readParsedOwnProcessMaps(maxEntries = 100).size
                val guestRes = memorySandbox.checkGuestProcessAccess()
                inspectedFiles.add("Own process /proc/self/maps ($mapsCount entries), PID=${tel.pid}")
                "\n• Memory Lab (own UID): PID=${tel.pid} | Heap ${tel.heapUsedMb}/${tel.heapTotalMb}MB | Maps=$mapsCount\n• Guest process access: ${guestRes.state.name}"
            } else ""

            val resourceSummary = resourceDoctorReport?.let { resource ->
                val table = resource.table
                if (isAr) {
                    "\n\nResource Doctor: ${if (table?.valid == true) "جدول الموارد سليم بنيوياً" else "الجدول يحتاج مراجعة"}\n• الحزم: ${table?.packages?.size ?: 0} | معرفات الموارد: ${table?.uniqueResourceCount ?: 0} | القيم المفكوكة: ${table?.resources?.size ?: 0}\n• المراجع: ${table?.references?.size ?: 0} | سلاسل النصوص: ${table?.stringCount ?: 0} | ملفات res/: ${resource.resourceFileCount}"
                } else {
                    "\n\nResource Doctor: ${if (table?.valid == true) "resource table structurally valid" else "resource table requires review"}\n• Packages: ${table?.packages?.size ?: 0} | Resource IDs: ${table?.uniqueResourceCount ?: 0} | Decoded values: ${table?.resources?.size ?: 0}\n• References: ${table?.references?.size ?: 0} | Strings: ${table?.stringCount ?: 0} | res/ files: ${resource.resourceFileCount}"
                }
            } ?: if (wantsResourceAnalysis) "\n\nResource Doctor did not run; see errors." else ""

            val analysisMsg = if (report != null) {
                if (isAr) {
                    "اكتمل التحليل الفعلي ($modeLabel):\n• الحزمة: ${report.packageName}\n• الإصدار: ${report.versionName} (${report.versionCode})\n• الملفات: ${report.entryCount} | DEX: ${report.dexFiles.size} | Native: ${report.nativeLibs.size}$dexSummary\n• الأذونات: ${report.permissions.size} (حساسة: ${report.permissions.count { it.isSensitive }})\n• نتائج الأمان: ${secFindings.size} | SHA-256: ${report.sha256.take(18)}…\n• الأُطر: ${report.detectedFrameworks.joinToString(", ")}$memoryLine$resourceSummary"
                } else {
                    "Real inspection complete ($modeLabel):\n• Package: ${report.packageName}\n• Version: ${report.versionName} (${report.versionCode})\n• Files: ${report.entryCount} | DEX: ${report.dexFiles.size} | Native: ${report.nativeLibs.size}$dexSummary\n• Permissions: ${report.permissions.size} (sensitive: ${report.permissions.count { it.isSensitive }})\n• Security Findings: ${secFindings.size} | SHA-256: ${report.sha256.take(18)}…\n• Frameworks: ${report.detectedFrameworks.joinToString(", ")}$memoryLine$resourceSummary"
                }
            } else {
                (if (isAr) "تم فحص مساحة العمل المحلية (${inspectedFiles.firstOrNull() ?: "0"}) • نتائج الأمان: ${secFindings.size}."
                else "Scanned local workspace (${inspectedFiles.firstOrNull() ?: "0"}) • Security findings: ${secFindings.size}.") + memoryLine
            }
            appendMessage(
                AgentMessage(
                    UUID.randomUUID().toString(),
                    AgentRole.ANALYZER,
                    analysisMsg,
                    statusBadge = "REAL SCAN",
                    actionRoute = when {
                        wantsResourceAnalysis -> AppRoutes.RESOURCE_DOCTOR
                        report != null -> AppRoutes.APK_ANALYSIS
                        else -> AppRoutes.INSPECTOR
                    },
                    actionLabel = when {
                        wantsResourceAnalysis -> if (isAr) "عرض Resource Doctor" else "View Resource Doctor"
                        report != null -> if (isAr) "عرض التحليل" else "View Analysis"
                        else -> if (isAr) "فتح المستكشف" else "Open Inspector"
                    }
                )
            )
            stepComplete(2)
            if (!awaitGate()) return

            // STEP 3: Code Modification Agent (real diff + Smali validation + approval gate in Ask First!)
            _state.update { it.copy(activeAgent = AgentRole.CODER) }
            if (wantsBuild && (lower.contains("smali") || lower.contains("تجميع") || lower.contains("dex"))) {
                val outDex = File(modificationEngine.getWorkspaceDir(workspaceId), ".build_check/classes.dex")
                val smaliRes = AdaptiveApkExecutionPipeline(modificationEngine).assembleSmali(modificationEngine.getWorkspaceDir(workspaceId), outDex)
                if (smaliRes.success) {
                    inspectedFiles.add("Smali→DEX validated (${smaliRes.smaliFileCount} files, ${smaliRes.verifiedClasses} classes)")
                    appendMessage(
                        AgentMessage(
                            UUID.randomUUID().toString(),
                            AgentRole.CODER,
                            if (isAr) "تم تجميع Smali إلى DEX والتحقق بـ dexlib2:\n• ملفات: ${smaliRes.smaliFileCount} | كلاسات: ${smaliRes.verifiedClasses} | دوال: ${smaliRes.verifiedMethods}\n• SHA-256: ${smaliRes.outputSha256?.take(18)}…"
                            else "Smali assembled to DEX & verified via dexlib2:\n• Files: ${smaliRes.smaliFileCount} | Classes: ${smaliRes.verifiedClasses} | Methods: ${smaliRes.verifiedMethods}\n• SHA-256: ${smaliRes.outputSha256?.take(18)}…",
                            statusBadge = "SMALI OK",
                            actionRoute = AppRoutes.REBUILD_EXPORT,
                            actionLabel = if (isAr) "فتح البناء والتوقيع" else "Open Rebuild & Sign"
                        )
                    )
                } else {
                    warnings.add("Smali check: ${smaliRes.error}")
                }
            }
            if (wantsModify || requestPlan.intent == AgentRequestIntent.PROTECTED_CONTROL) {
                val candidatePaths = mutableListOf<String>()
                if (activeTargetFile != null && activeTargetFile.exists() && activeTargetFile.canRead()) {
                    val archiveCandidates = apkAnalysisEngine.listArchiveEntries(activeTargetFile)
                    candidatePaths.addAll(archiveCandidates.filter { !it.isDirectory }.map { it.path })
                }
                val workspaceRoot = modificationEngine.getWorkspaceDir(workspaceId)
                candidatePaths.addAll(modificationEngine.listWorkspaceFiles(workspaceId).map {
                    it.relativeTo(workspaceRoot).path.replace('\\', '/')
                })
                val rankedCandidates = ConversationalRequestPlanner.rankCandidatePaths(userPrompt, candidatePaths, requestPlan.intent)
                val routeDescription = when (requestPlan.intent) {
                    AgentRequestIntent.TEXT_RESOURCE -> "TEXT_RESOURCE / exact text patch"
                    AgentRequestIntent.CODE_METHOD -> "CODE_METHOD / DEX-Smali"
                    AgentRequestIntent.BINARY_RESOURCE -> "BINARY_RESOURCE / resource rebuild"
                    AgentRequestIntent.PROTECTED_CONTROL -> "BLOCKED / protected control surface"
                    else -> "TARGET CLARIFICATION REQUIRED"
                }
                val message = when {
                    requestPlan.intent == AgentRequestIntent.PROTECTED_CONTROL ->
                        if (isAr) "الطلب يستهدف آلية دفع أو ترخيص أو DRM أو مكافحة غش محمية؛ لن أوجّه له تعديلًا." else "The request targets a protected payment, licensing, DRM, or anti-cheat control surface; no patch route was created."
                    requestPlan.intent == AgentRequestIntent.NEEDS_CLARIFICATION ->
                        if (isAr) "فهمت إنك عايز تعديل، لكن نوع الهدف مش واضح بما يكفي لاختيار محرك صحيح. تقصد تعديل نص/قيمة ظاهرة، ولا منطق وسلوك التطبيق؟" else "I understand that you want a change, but the target type is ambiguous. Do you mean visible text/value or application logic/behavior?"
                    rankedCandidates.isEmpty() ->
                        if (isAr) "تم تصنيف الطلب كـ $routeDescription، لكن لم أجد ملفًا مرشحًا مطابقًا داخل APK أو مساحة العمل. لم يتم تعديل أي ملف." else "Request classified as $routeDescription, but no matching target file was found in the APK or workspace. No file was changed."
                    else ->
                        if (isAr) "تم تصنيف طلبك تلقائيًا: $routeDescription\nأقرب الملفات المرشحة:\n${rankedCandidates.joinToString("\n") { "• $it" }}\nدي مرحلة تحديد الهدف فقط؛ لم يتم تعديل أي ملف لأن اقتراح التغيير الدقيق لم يُحلّل ويُراجع بعد." else "Request classified automatically: $routeDescription\nTop target candidates:\n${rankedCandidates.joinToString("\n") { "• $it" }}\nThis is target discovery only; no file was modified because an exact, reviewable edit proposal has not yet been generated."
                }
                if (requestPlan.intent == AgentRequestIntent.PROTECTED_CONTROL) errors.add("Protected control surface request blocked.")
                else skipped.add("No edit applied: target and exact transformation must be resolved before execution.")
                appendMessage(
                    AgentMessage(
                        UUID.randomUUID().toString(), AgentRole.CODER, message,
                        statusBadge = if (requestPlan.intent == AgentRequestIntent.PROTECTED_CONTROL) "BLOCKED" else "TARGET PLAN",
                        actionRoute = if (rankedCandidates.isNotEmpty()) AppRoutes.APK_ANALYSIS else AppRoutes.INSPECTOR,
                        actionLabel = if (isAr) "عرض الملفات المرشحة" else "View target candidates"
                    )
                )
            } else {
                skipped.add("Code modification not requested (read-only analysis)")
                appendMessage(
                    AgentMessage(
                        UUID.randomUUID().toString(),
                        AgentRole.CODER,
                        if (isAr) "وضع القراءة فقط: لم يتم تعديل أي ملف." else "Read-only mode: no files were modified.",
                        statusBadge = "SAFE"
                    )
                )
            }
            stepComplete(3)
            if (!awaitGate()) return

            // STEP 4: Repair, Signature Policy & Rebuild Agent (+ optional external AI synthesis)
            _state.update { it.copy(activeAgent = AgentRole.REPAIR) }
            val buildCheck = rebuildEngine.validateWorkspaceProject(workspaceId, activeTargetName)
            if (!buildCheck.success && wantsBuild) {
                errors.addAll(buildCheck.errors)
            }
            warnings.addAll(buildCheck.warnings)

            val apksigVerification = activeTargetFile?.takeIf { it.exists() && it.canRead() && it.name.endsWith(".apk", true) }
                ?.let { ApkSigningEngine.verifyApkSignature(it) }
            val capProbe = ApkSigningEngine.probeCapabilities(VirtualLabController.inspectEnvironment().hostSuBinaryPresent)
            val sigDecision = SignatureDecisionEngine.evaluate(
                intent = if (modifiedFiles.isNotEmpty()) OperationIntent.CONTENT_MODIFICATION else sigIntent,
                originalSignatureValid = apksigVerification?.isVerified ?: if (report?.signatureSha256 != null) true else null,
                originalCertFingerprint = apksigVerification?.certSha256 ?: report?.signatureSha256,
                originalPrivateKeyAvailable = false,
                signingToolAvailable = capProbe.apksigSigningAvailable, // Real runtime probe (Apache-2.0 apksig)
                dependencyFindings = sigDeps
            )
            _state.update {
                it.copy(
                    lastSignatureDecision = sigDecision,
                    lastApkVerification = apksigVerification
                )
            }
            warnings.add("ROOTED_ANDROID_13_LAB: NOT AVAILABLE")
            val capLines = capProbe.toSummaryLines().joinToString("\n")

            val aiConfig = keyStorage.loadConfig()
            val aiNote = if (allowSendingToAiProvider && aiConfig.endpointUrl.isNotBlank()) {
                val aiRes = aiClient.sendChatCompletion(
                    config = aiConfig,
                    apiKey = keyStorage.getDecryptedApiKey(),
                    systemPrompt = "أنت APK Agent Pro، مساعد أمني وتقني بيتكلم بالمصري الطبيعي. اشرح النتائج بوضوح وبأسلوب محادثة مصري، وميّز بين اللي اتفحص فعلاً واللي لسه محتاج اختبار. ممنوع تدّعي تنفيذ إجراء لم يحدث. اختبارات الأمن تكون على تطبيقات مملوكة للمستخدم أو مصرح بها فقط، وممنوع المساعدة في تجاوز مشتريات أو تراخيص تطبيقات الغير.",
                    userPrompt = "Request: $userPrompt\nInspection summary: $analysisMsg\nValidation: ${buildCheck.status}\nSIGNATURE_ACTION: ${sigDecision.signatureAction.label}\nCapabilities:\n$capLines"
                )
                if (aiRes.success) "\n\n[AI Provider]\n${aiRes.content}"
                else {
                    warnings.add("AI Provider error: ${aiRes.content}")
                    "\n\n[AI Provider Error] ${aiRes.content}"
                }
            } else {
                ""
            }

            appendMessage(
                AgentMessage(
                    UUID.randomUUID().toString(),
                    AgentRole.REPAIR,
                    (if (isAr) "حالة التحقق: ${buildCheck.status}\nSIGNATURE_ACTION: ${sigDecision.signatureAction.label}\napksig (Apache-2.0): ${if (capProbe.apksigSigningAvailable) "متاح" else "غير متاح"}\nROOTED_ANDROID_13_LAB: NOT AVAILABLE\nتحذيرات: ${buildCheck.warnings.size} | أخطاء: ${buildCheck.errors.size}"
                    else "Validation: ${buildCheck.status}\nSIGNATURE_ACTION: ${sigDecision.signatureAction.label}\napksig (Apache-2.0): ${if (capProbe.apksigSigningAvailable) "AVAILABLE" else "UNAVAILABLE"}\nROOTED_ANDROID_13_LAB: NOT AVAILABLE\nWarnings: ${buildCheck.warnings.size} | Errors: ${buildCheck.errors.size}") + aiNote,
                    statusBadge = sigDecision.signatureAction.label
                )
            )

            val duration = System.currentTimeMillis() - startMs
            val secSummary = secFindings.joinToString("\n") { "[${it.severity.name}] ${it.title}: ${it.evidence}" }
            val verifyBlock = apksigVerification?.toSummaryText() ?: "apksig verification skipped (no .apk archive loaded)."
            val enginesLine = EngineRegistry.discoverAll()
                .filter { it.available }
                .joinToString(", ") { "${it.id}(${it.version})" }
            reportDao.insert(
                ExecutionReportEntity(
                    id = "rpt_${UUID.randomUUID().toString().take(8)}",
                    operationName = userPrompt.take(60),
                    agentName = "4-Agent Team (Coordinator + Analyzer + Coder + Repair)",
                    durationMs = duration,
                    inspectedFiles = (inspectedFiles + "MODE: $modeLabel" + "ACTIVE_ENGINES: $enginesLine" + "ROOTED_ANDROID_13_LAB: NOT AVAILABLE").joinToString("\n"),
                    modifiedFiles = modifiedFiles.joinToString("\n"),
                    testResults = "SHA-256: ${report?.sha256?.take(16) ?: "N/A"} | SIGNATURE_ACTION: ${sigDecision.signatureAction.label}\n\n[Capabilities A-E]\n$capLines\n\n[apksig Verification]\n$verifyBlock\n\n[Security Review]\n$secSummary\n\n${sigDecision.toReportBlock()}",
                    errors = errors.joinToString("\n"),
                    warnings = warnings.joinToString("\n"),
                    skippedOperations = skipped.joinToString("\n"),
                    buildStatus = buildCheck.status,
                    outputPath = buildCheck.outputPath,
                    isSuccess = errors.isEmpty()
                )
            )
            taskHistoryDao.insert(
                TaskHistoryEntity(
                    id = "tsk_${UUID.randomUUID().toString().take(8)}",
                    userPrompt = userPrompt,
                    executionMode = activeExecutionMode.name,
                    status = if (errors.isEmpty()) "COMPLETED" else "COMPLETED_WITH_ERRORS",
                    stepsCompleted = 4,
                    totalSteps = 4,
                    summary = "${inspectedFiles.size} inspected, ${modifiedFiles.size} modified"
                )
            )
            stepComplete(4)
            _state.update { it.copy(runState = TaskRunState.COMPLETED, activeAgent = null) }
            log(AgentRole.COORDINATOR, if (isAr) "اكتملت المهمة بنجاح (${duration}ms)." else "Workflow completed (${duration}ms).")
        } catch (e: Exception) {
            errors.add(e.localizedMessage ?: "Unknown error")
            _state.update { it.copy(runState = TaskRunState.FAILED, activeAgent = null) }
            log(AgentRole.COORDINATOR, "Error: ${e.localizedMessage}", isError = true)
        } finally {
            approvalSignal?.complete("" to false)
            approvalSignal = null
            if (activeSessionId == workspaceId) activeSessionId = null
            check(workflowSessionGuard.release(workspaceId)) {
                "Workflow session ownership was lost before cleanup"
            }
        }
    }

    private fun appendMessage(msg: AgentMessage) {
        _state.update { it.copy(messages = it.messages + msg) }
    }

    private fun stepComplete(step: Int) {
        _state.update { it.copy(completedSteps = step) }
    }

    private fun log(agent: AgentRole, message: String, isError: Boolean = false, isWarning: Boolean = false) {
        _state.update {
            it.copy(
                logs = it.logs + ExecutionLogEntry(
                    id = UUID.randomUUID().toString(),
                    timestamp = System.currentTimeMillis(),
                    agent = agent,
                    message = message,
                    isError = isError,
                    isWarning = isWarning
                )
            )
        }
    }

    private suspend fun awaitGate(): Boolean {
        while (paused && !cancelled) {
            delay(150)
        }
        return !cancelled
    }

    private suspend fun waitForApproval(approvalId: String, sessionId: String): Boolean {
        if (activeSessionId != sessionId) return false
        val signal = approvalSignal ?: return false
        val (receivedId, approved) = signal.await()
        if (receivedId != approvalId || activeSessionId != sessionId || cancelled) return false
        approvalSignal = null
        return approved
    }
}
