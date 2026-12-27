from pathlib import Path
import sys

project = Path(sys.argv[1]).resolve()
src = project / "app/src/main/java/com/example"

# The canonical source archive now contains these changes. Make this CI step
# safely repeatable: skip a fully persisted patch set and fail closed on a
# partially patched tree rather than applying a mixture of old/new anchors.
required_markers = {
    "adb_emulator_isolation": (src / "engine/VirtualLabController.kt", "No emulator serial explicitly configured; no device is auto-selected."),
    "dex_partial_replacement_guard": (src / "engine/PatchLabEngine.kt", "Unsafe partial DEX replacement rejected"),
    "capability_based_tool_policy": (src / "engine/ToolRepository.kt", "private val prohibitedCapabilities = setOf("),
    "direct_chat_router": (src / "agent/AgentCoordinator.kt", "object AgentRequestRouter"),
    "multi_turn_chat": (src / "agent/AiProviderClient.kt", "conversationHistory: List<Pair<String, String>> = emptyList()"),
    "explicit_chat_context_consent": (src / "ui/screens/WorkspaceScreen.kt", "Allow sending my message and recent chat context to the configured AI provider"),
    "routing_regression_tests": (project / "app/src/test/java/com/example/CoordinatorRoutingAndP0Test.kt", 'assertTrue(AgentRequestRouter.isOperationalRequest("شوفي سجل التشغيل"))'),
    "internal_agent_log_routing": (src / "agent/AgentCoordinator.kt", "if (msg.role != null && !msg.requiresApproval"),
    "final_task_summary": (src / "agent/AgentCoordinator.kt", 'statusBadge = "FINAL"'),
}
marker_state = {
    name: path.exists() and marker in path.read_text(encoding="utf-8")
    for name, (path, marker) in required_markers.items()
}
settings_text = (project / "settings.gradle.kts").read_text(encoding="utf-8")
marker_state["foojay_resolver_removed"] = "foojay-resolver-convention" not in settings_text

if all(marker_state.values()):
    print("SOURCE_OVERRIDES_ALREADY_PERSISTED=true")
    print("SOURCE_OVERRIDE_MARKERS=" + ",".join(sorted(marker_state)))
    print("SOURCE_OVERRIDES_APPLIED=false")
    sys.exit(0)
if any(marker_state.values()):
    missing = sorted(name for name, present in marker_state.items() if not present)
    present = sorted(name for name, is_present in marker_state.items() if is_present)
    raise SystemExit(
        "SOURCE_OVERRIDES_PARTIAL_STATE: refusing mixed patch application; "
        + "present=" + ",".join(present)
        + "; missing=" + ",".join(missing)
    )

def replace_once(path, old, new, label):
    value = path.read_text(encoding="utf-8")
    if value.count(old) != 1:
        raise SystemExit(label + ": expected one source anchor, found " + str(value.count(old)))
    path.write_text(value.replace(old, new, 1), encoding="utf-8")

# P0-1: ADB must never auto-select a physical device or reboot a connected target.
p = src / "engine/VirtualLabController.kt"
value = p.read_text(encoding="utf-8")
start = value.index("class AdbBridgeGuestBackend(")
end = value.index("/**\n * Sections 16 & 17:", start)
adb = r'''class AdbBridgeGuestBackend(
    private val adbPath: String = "/opt/android/sdk/platform-tools/adb",
    private val targetSerial: String? = null,
    private val commandRunner: (String, List<String>, Long) -> WorkerJobResult = { path, args, timeout ->
        HybridBuildWorker.executeCommand(path, args, timeoutSeconds = timeout)
    }
) : VirtualGuestBackend {
    private val logs = mutableListOf<String>()

    private fun runAdb(args: List<String>, timeout: Long = 10L) = commandRunner(adbPath, args, timeout)

    private fun verifiedSerial(): Pair<String?, String> {
        val serial = targetSerial?.trim().orEmpty()
        if (serial.isBlank()) return null to "No emulator serial explicitly configured; no device is auto-selected."
        if (!serial.matches(Regex("emulator-[0-9]+"))) return null to "Physical-device serials are blocked; only explicit emulator-N serials are allowed."
        val devices = runAdb(listOf("devices", "-l"))
        if (devices.state != WorkerJobState.SUCCEEDED) return null to "ADB unavailable: " + devices.reason
        val attached = devices.stdout.lineSequence().drop(1).any { line ->
            val fields = line.trim().split(Regex("\\s+"))
            fields.size >= 2 && fields[0] == serial && fields[1] == "device"
        }
        if (!attached) return null to "Configured emulator is not attached and ready."
        val qemu = runAdb(listOf("-s", serial, "shell", "getprop", "ro.kernel.qemu"))
        if (qemu.state != WorkerJobState.SUCCEEDED || qemu.stdout.trim() != "1") return null to "Emulator identity check failed (ro.kernel.qemu != 1)."
        val sdk = runAdb(listOf("-s", serial, "shell", "getprop", "ro.build.version.sdk"))
        if (sdk.state != WorkerJobState.SUCCEEDED || sdk.stdout.trim() != "33") return null to "Android 13 API 33 emulator required."
        return serial to "Verified Android 13 emulator " + serial
    }

    override fun preflightCheck(): GuestResourcePreflight {
        val rt = Runtime.getRuntime()
        val (serial, reason) = verifiedSerial()
        return GuestResourcePreflight(
            (rt.maxMemory() / (1024 * 1024)).coerceAtLeast(1L),
            runCatching { File("/").usableSpace / (1024 * 1024) }.getOrDefault(0L),
            rt.availableProcessors(), File("/dev/kvm").exists(), serial != null, serial != null,
            if (serial != null) reason + "; existing emulator only, not created or booted by this app." else "BLOCKED: " + reason
        )
    }

    private fun runShell(label: String, args: List<String>): GuestOperationResult {
        val (serial, reason) = verifiedSerial()
        if (serial == null) {
            val msg = label + " blocked: " + reason
            logs.add("[BLOCKED] " + msg)
            return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
        }
        val result = runAdb(listOf("-s", serial) + args, 20L)
        val summary = if (result.state == WorkerJobState.SUCCEEDED) result.stdout.trim().take(2000) else result.reason
        logs.add("[" + result.state + "] " + label + " on " + serial + ": " + summary.take(240))
        return GuestOperationResult(result.state, summary, logs.toList())
    }

    override fun createGuest(name: String, apiLevel: Int): GuestOperationResult {
        val msg = "Guest creation is unavailable: ADB Bridge only attaches to an existing verified Android 13 emulator; a profile is not a virtual device."
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun startGuest(): GuestOperationResult {
        val msg = "ADB Bridge cannot boot or create a guest. " + verifiedSerial().second
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun stopGuest(): GuestOperationResult {
        val msg = "Power-off is disabled for external emulator targets."
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun restartGuest(): GuestOperationResult {
        val msg = "Restart is disabled to prevent accidental reboot of a connected device."
        logs.add("[BLOCKED] " + msg)
        return GuestOperationResult(WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun installApk(apkFile: File): GuestOperationResult {
        if (!apkFile.exists() || !apkFile.isFile || !apkFile.canRead())
            return GuestOperationResult(WorkerJobState.FAILED, "APK missing or unreadable: " + apkFile.name, logs.toList())
        return runShell("installApk", listOf("install", "-r", apkFile.absolutePath))
    }
    override fun listProcesses() = runShell("listProcesses", listOf("shell", "ps", "-A"))
    override fun inspectStorage() = runShell("inspectStorage", listOf("shell", "df", "-h"))
    override fun readGuestLogs() = runShell("readGuestLogs", listOf("logcat", "-d", "-t", "40"))
    override fun verifyGuestRoot(): GuestOperationResult {
        val result = runShell("verifyGuestRoot", listOf("shell", "id"))
        if (result.state != WorkerJobState.SUCCEEDED) return result
        val root = result.message.contains("uid=0(root)")
        val msg = if (root) "VERIFIED GUEST ROOT: " + result.message else "NOT ROOTED: " + result.message
        logs.add("[ROOT] " + msg)
        return GuestOperationResult(if (root) WorkerJobState.SUCCEEDED else WorkerJobState.BLOCKED, msg, logs.toList())
    }
    override fun getLogs(): List<String> = logs.toList()
}

'''
value = value[:start] + adb + value[end:]
p.write_text(value, encoding="utf-8")

# P0-2: block a partial DEX from replacing a complete classes*.dex entry.
p = src / "engine/PatchLabEngine.kt"
replace_once(p,
'''        if (sourceApk.canonicalPath == outputApk.canonicalPath) {
            throw IllegalArgumentException("Refusing to overwrite source APK directly; output must be a separate copy.")
        }
        return ApkSigningEngine.repackAndSignApk(''',
'''        if (sourceApk.canonicalPath == outputApk.canonicalPath) {
            throw IllegalArgumentException("Refusing to overwrite source APK directly; output must be a separate copy.")
        }
        val dexEntries = replacements.keys.filter { it.matches(Regex("classes(\\\\d*)\\\\.dex")) }
        if (dexEntries.isNotEmpty()) {
            throw IllegalArgumentException(
                "Unsafe partial DEX replacement rejected: " + dexEntries.joinToString() +
                    ". A single-class workspace is not a complete DEX; all original classes and multidex entries must be preserved."
            )
        }
        return ApkSigningEngine.repackAndSignApk(''',
"P0 DEX guard")

# P0-3: evaluate declared capabilities and authorization, not tool-name keywords.
p = src / "engine/ToolRepository.kt"
value = p.read_text(encoding="utf-8")
old = '''    private val blockedKeywords = listOf(
        "gameguardian", "lucky patcher", "luckypatcher", "license bypass", "drm bypass", "cracked", "exploit"
    )
'''
new = '''    private val prohibitedCapabilities = setOf(
        "third_party_payment_bypass", "license_circumvention", "signature_spoofing",
        "credential_theft", "anti_cheat_evasion", "unauthorized_memory_write"
    )
    private val targetBoundCapabilities = setOf(
        "memory_write", "runtime_instrumentation", "apk_repackaging", "smali_modification"
    )
'''
if old not in value: raise SystemExit("Tool policy keyword list anchor missing")
value = value.replace(old, new, 1)
value = value.replace('''        actualSha256: String? = null
    ): SkillIntegrationCheck {''', '''        actualSha256: String? = null,
        declaredCapabilities: Set<String> = emptySet(),
        targetOwnershipConfirmed: Boolean = false
    ): SkillIntegrationCheck {''', 1)
old = '''        val combined = "$name $instructions".lowercase()
        val blocked = blockedKeywords.firstOrNull { combined.contains(it) }
        if (blocked != null) {
            return SkillIntegrationCheck(false, "Rejected by safety policy: prohibited term '$blocked'.")
        }
'''
new = '''        val capabilities = declaredCapabilities.map { it.trim().lowercase() }.toSet()
        val prohibited = capabilities.firstOrNull { it in prohibitedCapabilities }
        if (prohibited != null) return SkillIntegrationCheck(false, "Rejected prohibited capability: " + prohibited)
        val targetBound = capabilities.firstOrNull { it in targetBoundCapabilities }
        if (targetBound != null && !targetOwnershipConfirmed)
            return SkillIntegrationCheck(false, "Capability requires an explicitly owned or authorized test target: " + targetBound)
        val intent = "$name $instructions".lowercase()
        val prohibitedIntent = listOf(
            "bypass third party purchase", "bypass in-app purchase", "circumvent third-party license",
            "steal credentials", "evade anti-cheat", "spoof app signature"
        ).firstOrNull { intent.contains(it) }
        if (prohibitedIntent != null)
            return SkillIntegrationCheck(false, "Rejected unauthorized circumvention intent.")
'''
if value.count(old) != 1: raise SystemExit("Tool policy validation anchor mismatch")
value = value.replace(old, new, 1)
p.write_text(value, encoding="utf-8")

# P0-4: direct conversational turns bypass the four-agent task pipeline.
p = src / "agent/AgentCoordinator.kt"
value = p.read_text(encoding="utf-8")
router = '''object AgentRequestRouter {
    private val actionPattern = Regex(
        "(?i)(\\\\b(analy[sz]e|scan|inspect|fix|repair|modify|edit|build|run|test|compare|patch|export|sign|install|execute|review)\\\\b|افحص|افحصي|حلل|حللي|اصلح|اصلحي|عدّل|عدلي|تعديل|ابني|ابنيلي|شغّل|شغلي|اختبر|اختبري|قارن|قارني|راجع|راجعي|نفّذ|نفذي|صدّر|صدري|وقّع|وقعي)"
    )
    fun isOperationalRequest(prompt: String): Boolean = actionPattern.containsMatchIn(prompt.trim())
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
            "فهمت سؤالك. للإجابة المعرفية المفتوحة فعّل مزود الذكاء الاصطناعي من الإعدادات واسمح بإرسال الرسالة إليه. لم أشغّل الوكلاء ولم أغيّر ملفات."
        else
            "I understand. Open-ended answers require configuring an AI provider and allowing this message to be sent. No agents were run and no files were changed."
    }
}

'''
if "object AgentRequestRouter" not in value:
    if value.count("data class CoordinatorState(") != 1: raise SystemExit("CoordinatorState anchor missing")
    value = value.replace("data class CoordinatorState(", router + "data class CoordinatorState(", 1)
anchor = '''        val wantsTools = lower.contains("tool") || lower.contains("أداة") || lower.contains("أدوات") || lower.contains("repo") || lower.contains("مستودع")

        try {'''
replacement = '''        val wantsTools = lower.contains("tool") || lower.contains("أداة") || lower.contains("أدوات") || lower.contains("repo") || lower.contains("مستودع")

        if (!AgentRequestRouter.isOperationalRequest(userPrompt)) {
            val config = keyStorage.loadConfig()
            val reply = if (allowSendingToAiProvider && config.endpointUrl.isNotBlank()) {
                val result = aiClient.sendChatCompletion(
                    config, keyStorage.getDecryptedApiKey(),
                    "You are APK Agent Pro, a natural conversational Android assistant. Answer the actual question directly. Do not run tools or claim actions unless explicitly requested and executed. Restrict security work to owned or authorized targets.",
                    userPrompt
                )
                if (result.success) result.content else AgentRequestRouter.localConversationReply(userPrompt, isAr) + "\\\\n" + result.content
            } else AgentRequestRouter.localConversationReply(userPrompt, isAr)
            appendMessage(AgentMessage(UUID.randomUUID().toString(), AgentRole.COORDINATOR, reply, statusBadge = "CHAT"))
            _state.update { it.copy(runState = TaskRunState.COMPLETED, activeAgent = null, completedSteps = 0, totalSteps = 0) }
            log(AgentRole.COORDINATOR, if (isAr) "تم الرد كمحادثة مباشرة دون تشغيل الوكلاء." else "Direct conversational reply; no agents were started.")
            return
        }

        try {'''
if value.count(anchor) != 1: raise SystemExit("Conversation routing insertion anchor mismatch")
value = value.replace(anchor, replacement, 1)
old = '''    private fun appendMessage(msg: AgentMessage) {
        _state.update { it.copy(messages = it.messages + msg) }
    }'''
new = '''    private fun appendMessage(msg: AgentMessage) {
        if (msg.role != null && !msg.requiresApproval &&
            (msg.role != AgentRole.COORDINATOR || (msg.statusBadge != "FINAL" && msg.statusBadge != "CHAT"))) {
            log(msg.role, msg.text)
            return
        }
        _state.update { it.copy(messages = it.messages + msg) }
    }'''
replace_once(p, old, new, "Coordinator private chat log")

anchor = '''            stepComplete(4)
            _state.update { it.copy(runState = TaskRunState.COMPLETED, activeAgent = null) }'''
replacement = '''            stepComplete(4)
            appendMessage(AgentMessage(
                UUID.randomUUID().toString(), AgentRole.COORDINATOR,
                (if (isAr) "انتهت المهمة. الملفات المفحوصة: " else "Task finished. Files inspected: ") +
                    inspectedFiles.size + (if (isAr) "، الملفات المعدلة: " else ", files modified: ") +
                    modifiedFiles.size + (if (isAr) "، التحذيرات: " else ", warnings: ") +
                    warnings.size + (if (isAr) "، الأخطاء: " else ", errors: ") + errors.size +
                    if (errors.isEmpty()) (if (isAr) ". اكتملت الخطوات دون أخطاء مسجلة." else ". Completed without recorded errors.")
                    else (if (isAr) ". توجد أخطاء تحتاج مراجعة: " else ". Errors need review: ") + errors.joinToString("; "),
                statusBadge = "FINAL"
            ))
            _state.update { it.copy(runState = TaskRunState.COMPLETED, activeAgent = null) }'''
replace_once(p, anchor, replacement, "Coordinator final synthesis")
p.write_text(value, encoding="utf-8")

# Regression tests: test routing, explicit emulator targeting, no reboot, DEX guard and scope policy.
test_dir = project / "app/src/test/java/com/example"
test_dir.mkdir(parents=True, exist_ok=True)
(test_dir / "CoordinatorRoutingAndP0Test.kt").write_text(r'''package com.example

import com.example.agent.AgentRequestRouter
import com.example.engine.AdbBridgeGuestBackend
import com.example.engine.PatchLabEngine
import com.example.engine.ToolRepository
import com.example.engine.WorkerJobResult
import com.example.engine.WorkerJobState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CoordinatorRoutingAndP0Test {
    private fun result(args: List<String>): WorkerJobResult {
        val stdout = when {
            args == listOf("devices", "-l") -> "List of devices attached\nemulator-5554 device product:sdk_gphone64_x86_64\n"
            args.takeLast(2) == listOf("getprop", "ro.kernel.qemu") -> "1\n"
            args.takeLast(2) == listOf("getprop", "ro.build.version.sdk") -> "33\n"
            args.take(3) == listOf("-s", "emulator-5554", "shell") -> "mock-output\n"
            else -> ""
        }
        return WorkerJobResult("test", "adb", WorkerJobState.SUCCEEDED, 0, stdout, "", null, null, 1L, "")
    }

    @Test fun ordinaryChatDoesNotStartTheAgentPipeline() {
        assertFalse(AgentRequestRouter.isOperationalRequest("إزيك يا مساعد؟"))
        assertFalse(AgentRequestRouter.isOperationalRequest("What does an APK mean?"))
        assertTrue(AgentRequestRouter.isOperationalRequest("حللي ملف APK"))
        assertTrue(AgentRequestRouter.isOperationalRequest("run unit tests"))
        assertTrue(AgentRequestRouter.localConversationReply("hello", true).contains("أهلاً"))
    }

    @Test fun adbRequiresVerifiedAndroid13EmulatorAndNeverReboots() {
        val noTarget = AdbBridgeGuestBackend("/unused/adb", commandRunner = { _, _, _ -> throw AssertionError("ADB called without target") })
        assertFalse(noTarget.preflightCheck().readyToBootGuest)
        assertEquals(WorkerJobState.BLOCKED, noTarget.restartGuest().state)
        val physical = AdbBridgeGuestBackend("/unused/adb", targetSerial = "R58M123456A",
            commandRunner = { _, _, _ -> throw AssertionError("Physical serial reached ADB") })
        assertFalse(physical.preflightCheck().readyToBootGuest)
        val calls = mutableListOf<List<String>>()
        val emulator = AdbBridgeGuestBackend("/unused/adb", targetSerial = "emulator-5554",
            commandRunner = { _, args, _ -> calls.add(args); result(args) })
        assertTrue(emulator.preflightCheck().readyToBootGuest)
        assertEquals(WorkerJobState.BLOCKED, emulator.createGuest("fake", 33).state)
        assertEquals(WorkerJobState.BLOCKED, emulator.restartGuest().state)
        assertTrue(calls.none { it.contains("reboot") })
        assertEquals(WorkerJobState.SUCCEEDED, emulator.listProcesses().state)
        assertTrue(calls.any { it.take(2) == listOf("-s", "emulator-5554") })
    }

    @Test fun partialDexReplacementIsRejectedBeforeRepackaging() {
        val dir = Files.createTempDirectory("dex-guard").toFile()
        try {
            val source = File(dir, "input.apk").apply { writeText("not-a-real-apk") }
            var rejected = false
            try {
                PatchLabEngine.rebuildAndSignApkCopy(source, File(dir, "output.apk"),
                    mapOf("classes.dex" to byteArrayOf(1)), null, null, null, null)
            } catch (expected: IllegalArgumentException) {
                rejected = expected.message.orEmpty().contains("Unsafe partial DEX")
            }
            assertTrue(rejected)
        } finally { dir.deleteRecursively() }
    }

    @Test fun toolPolicyUsesCapabilitiesNotBrandNames() {
        assertTrue(ToolRepository.validateSkillProposal("GameGuardian research", "Read-only scan of my test app").allowed)
        assertTrue(ToolRepository.validateSkillProposal("Lucky Patcher defensive study", "Audit my own APK integrity").allowed)
        assertFalse(ToolRepository.validateSkillProposal("Payment test", "controlled test",
            declaredCapabilities = setOf("third_party_payment_bypass"), targetOwnershipConfirmed = true).allowed)
        assertFalse(ToolRepository.validateSkillProposal("Memory lab", "write test value",
            declaredCapabilities = setOf("memory_write")).allowed)
        assertTrue(ToolRepository.validateSkillProposal("Memory lab", "write test value",
            declaredCapabilities = setOf("memory_write"), targetOwnershipConfirmed = true).allowed)
    }
}
''', encoding="utf-8")

# Update the old assertions that treated tool names alone as unsafe.
legacy = test_dir / "EndToEndApkAndEcosystemTest.kt"
if legacy.exists():
    value = legacy.read_text(encoding="utf-8")
    value = value.replace('assertFalse(ToolRepository.validateSkillProposal("GameGuardian helper", "scan").allowed)',
                          'assertTrue(ToolRepository.validateSkillProposal("GameGuardian research helper", "scan owned test-app memory").allowed)')
    value = value.replace('assertFalse(ToolRepository.validateSkillProposal("Lucky Patcher module", "patch").allowed)',
                          'assertTrue(ToolRepository.validateSkillProposal("Lucky Patcher defensive study", "audit owned test APK integrity").allowed)')
    legacy.write_text(value, encoding="utf-8")


# P1-chat: real multi-turn conversation with an Egyptian-Arabic speaking style.
p = src / "agent/AiProviderClient.kt"
value = p.read_text(encoding="utf-8")
replace_once(p,
'''        systemPrompt: String,
        userPrompt: String
    ): ProviderCallResult = withContext(Dispatchers.IO) {''',
'''        systemPrompt: String,
        userPrompt: String,
        conversationHistory: List<Pair<String, String>> = emptyList()
    ): ProviderCallResult = withContext(Dispatchers.IO) {''',
"Conversation history API")
value = p.read_text(encoding="utf-8")
old_call = "config.modelName, config.freeModelMode, systemPrompt, userPrompt)"
new_call = "config.modelName, config.freeModelMode, systemPrompt, userPrompt, conversationHistory)"
if value.count(old_call) != 2: raise SystemExit("Expected primary and fallback chat calls, found " + str(value.count(old_call)))
value = value.replace(old_call, new_call)
p.write_text(value, encoding="utf-8")
replace_once(p,
'''        systemPrompt: String,
        userPrompt: String
    ): ProviderCallResult {''',
'''        systemPrompt: String,
        userPrompt: String,
        conversationHistory: List<Pair<String, String>>
    ): ProviderCallResult {''',
"Chat execution history parameter")
replace_once(p,
'''            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", userPrompt))
            )''',
'''            val messages = JSONArray()
                .put(JSONObject().put("role", "system").put("content", systemPrompt))
            conversationHistory.takeLast(12).forEach { (role, content) ->
                if ((role == "user" || role == "assistant") && content.isNotBlank()) {
                    messages.put(JSONObject().put("role", role).put("content", content.take(3000)))
                }
            }
            messages.put(JSONObject().put("role", "user").put("content", userPrompt))
            put("messages", messages)''',
"Multi-turn messages payload")

p = src / "agent/AgentCoordinator.kt"
value = p.read_text(encoding="utf-8")
replace_once(p,
'''                val result = aiClient.sendChatCompletion(
                    config, keyStorage.getDecryptedApiKey(),
                    "You are APK Agent Pro, a natural conversational Android assistant. Answer the actual question directly. Do not run tools or claim actions unless explicitly requested and executed. Restrict security work to owned or authorized targets.",
                    userPrompt
                )''',
'''                val conversationHistory = _state.value.messages.dropLast(1).takeLast(12).mapNotNull { message ->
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
                )''',
"Egyptian Arabic conversational provider")

# Catch colloquial Egyptian imperatives commonly used to ask the assistant to act.
p = src / "agent/AgentCoordinator.kt"
value = p.read_text(encoding="utf-8")
replace_once(p,
'''|صدّر|صدري|وقّع|وقعي)"''',
'''|صدّر|صدري|وقّع|وقعي|شوف|شوفي|بص|بصي|اعمل|اعملي|ابدأ|ابدئي|نفّذ|نفذي|هات|هاتلي|ورّيني|وريني|شيّك|شيكي|كمّل|كملي)"''',
"Colloquial Egyptian action routing")

# Make consent explicit for the whole chat context, not just an inspection summary.
p = src / "ui/screens/WorkspaceScreen.kt"
value = p.read_text(encoding="utf-8")
replace_once(p,
'''if (isAr) "السماح بإرسال ملخص الفحص إلى مزود AI المهيّأ" else "Allow sending scan summary to AI Provider"''',
'''if (isAr) "أوافق على إرسال رسالتي وسياق المحادثة الأخير إلى مزود الذكاء الاصطناعي" else "Allow sending my message and recent chat context to the configured AI provider"''',
"Explicit chat privacy consent label")

# Add focused routing tests for colloquial Egyptian requests.
p = test_dir / "CoordinatorRoutingAndP0Test.kt"
value = p.read_text(encoding="utf-8")
replace_once(p,
'''        assertTrue(AgentRequestRouter.isOperationalRequest("run unit tests"))
        assertTrue(AgentRequestRouter.localConversationReply("hello", true).contains("أهلاً"))''',
'''        assertTrue(AgentRequestRouter.isOperationalRequest("run unit tests"))
        assertTrue(AgentRequestRouter.isOperationalRequest("شوفي سجل التشغيل"))
        assertTrue(AgentRequestRouter.isOperationalRequest("اعملي فحص للتطبيق"))
        assertTrue(AgentRequestRouter.isOperationalRequest("كملي إصلاح المشكلة"))
        assertTrue(AgentRequestRouter.localConversationReply("hello", true).contains("أهلاً"))''',
"Colloquial routing tests")



# Keep all Arabic fallback and task-oriented AI responses in natural Egyptian Arabic.
p = src / "agent/AgentCoordinator.kt"
value = p.read_text(encoding="utf-8")
replace_once(p,
'''            "فهمت سؤالك. للإجابة المعرفية المفتوحة فعّل مزود الذكاء الاصطناعي من الإعدادات واسمح بإرسال الرسالة إليه. لم أشغّل الوكلاء ولم أغيّر ملفات."''',
'''            "فاهم سؤالك. عشان أقدر أرد عليك بشكل طبيعي وأكمل معاك الكلام، فعّل مزود الذكاء الاصطناعي من الإعدادات واسمح بإرسال الرسالة. من غيره مش هقدر أجاوب الأسئلة المفتوحة، ومش هشغّل أي وكيل من نفسي."''',
"Egyptian local chat fallback")
replace_once(p,
'''                systemPrompt = "You are APK Agent Pro, a concise Android security & static analysis assistant. Never claim actions you did not execute.",''',
'''                systemPrompt = "أنت APK Agent Pro، مساعد أمني وتقني بيتكلم بالمصري الطبيعي. اشرح النتائج بوضوح وبأسلوب محادثة مصري، وميّز بين اللي اتفحص فعلاً واللي لسه محتاج اختبار. ممنوع تدّعي تنفيذ إجراء لم يحدث. اختبارات الأمن تكون على تطبيقات مملوكة للمستخدم أو مصرح بها فقط، وممنوع المساعدة في تجاوز مشتريات أو تراخيص تطبيقات الغير.",''',
"Egyptian operational AI response style")

print("CHAT_UPGRADE_APPLIED=EGYPTIAN_ARABIC_MULTI_TURN_CONSENT_AND_ROUTING")

# The CI runner provisions Temurin JDK 21 explicitly. The Foojay resolver plugin
# is unnecessary for this project and introduces an avoidable external plugin
# marker dependency during settings evaluation. Remove only that exact declaration.
settings_file = project / "settings.gradle.kts"
settings_text = settings_file.read_text(encoding="utf-8")
foojay_declaration = 'plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }\n'
if foojay_declaration in settings_text:
    if settings_text.count(foojay_declaration) != 1:
        raise SystemExit("Foojay resolver declaration is ambiguous; refusing settings.gradle.kts edit")
    settings_text = settings_text.replace(foojay_declaration, "", 1)
    settings_file.write_text(settings_text, encoding="utf-8")
    print("GRADLE_FOOJAY_RESOLVER_REMOVED=true; JDK_21_FROM_SETUP_JAVA=true")
elif "foojay-resolver-convention" not in settings_text:
    print("GRADLE_FOOJAY_RESOLVER_ALREADY_ABSENT=true")
else:
    raise SystemExit("Unexpected Foojay resolver syntax; refusing settings.gradle.kts edit")

print("SOURCE_OVERRIDES_APPLIED=true")
print("FIXES=ADB_GUEST_ISOLATION,DEX_REPLACEMENT_GUARD,CAPABILITY_POLICY,NATURAL_CHAT,INTERNAL_AGENT_LOGS")
