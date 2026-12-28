from pathlib import Path
import shutil
import sys

repo = Path(__file__).resolve().parents[2]
source_root = Path(sys.argv[1]).resolve()
if not source_root.is_dir():
    raise SystemExit("P1_CONVERSATIONAL_ROUTER_SOURCE_ROOT_MISSING")

pairs = [
    (repo / "patch-planner/ConversationalRequestPlanner.kt", source_root / "app/src/main/java/com/example/agent/ConversationalRequestPlanner.kt"),
    (repo / "patch-planner/ConversationalRequestPlannerTest.kt", source_root / "app/src/test/java/com/example/agent/ConversationalRequestPlannerTest.kt"),
]
for origin, target in pairs:
    if not origin.is_file():
        raise SystemExit("P1_CONVERSATIONAL_ROUTER_SOURCE_MISSING: " + str(origin))
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(origin, target)

coordinator = source_root / "app/src/main/java/com/example/agent/AgentCoordinator.kt"
source = coordinator.read_text(encoding="utf-8")
# The canonical archive may already contain the router patch from a previous
# successful run. Treat that exact postcondition as success rather than trying
# to replace the removed legacy fake-modification block a second time.
if ("ConversationalRequestPlanner.rankCandidatePaths" in source and
        "target discovery only" in source and
        'val targetRel = "res/values/strings.xml"' not in source and
        "APK Agent Pro Reviewed" not in source):
    print("P1_CONVERSATIONAL_ROUTER_ALREADY_APPLIED=true")
    print("P1_CONVERSATIONAL_INTENT_ROUTER=true")
    print("P1_NATURAL_LANGUAGE_ACTION_DETECTION=true")
    print("P1_APK_TARGET_CANDIDATE_DISCOVERY=true")
    print("P1_HARDCODED_FAKE_MODIFICATION_REMOVED=true")
    raise SystemExit(0)
old_operational = '    fun isOperationalRequest(prompt: String): Boolean = actionPattern.containsMatchIn(prompt.trim())'
new_operational = '''    fun isOperationalRequest(prompt: String): Boolean = actionPattern.containsMatchIn(prompt.trim()) ||
        ConversationalRequestPlanner.classify(prompt).intent != AgentRequestIntent.CONVERSATION'''
if source.count(old_operational) != 1:
    raise SystemExit("P1_CONVERSATIONAL_ROUTER_OPERATIONAL_ANCHOR_MISMATCH")
source = source.replace(old_operational, new_operational, 1)

start_intent = source.find("        val lower = userPrompt.lowercase()")
end_intent = source.find("\n\n        if (!AgentRequestRouter.isOperationalRequest", start_intent)
if start_intent < 0 or end_intent <= start_intent:
    raise SystemExit("P1_CONVERSATIONAL_ROUTER_INTENT_ANCHOR_MISMATCH")
new_intent = """        val lower = userPrompt.lowercase()
        val requestPlan = ConversationalRequestPlanner.classify(userPrompt)
        val wantsModify = requestPlan.requiresModification
        val wantsBuild = requestPlan.requiresBuild || lower.contains("build") || lower.contains("بناء") || lower.contains("validate") ||
            lower.contains("فحص المشروع") || lower.contains("export") || lower.contains("تصدير") ||
            lower.contains("smali") || lower.contains("تجميع") || lower.contains("dex")
        val wantsMemory = lower.contains("memory") || lower.contains("ذاكرة") || lower.contains("maps") || lower.contains("snapshot") || lower.contains("لقطة")
        val wantsVirtualLab = lower.contains("virtual") || lower.contains("guest") || lower.contains("root") ||
            lower.contains("مختبر") || lower.contains("روت") || lower.contains("qemu") || lower.contains("adb")
        val wantsTools = lower.contains("tool") || lower.contains("أداة") || lower.contains("أدوات") || lower.contains("repo") || lower.contains("مستودع")"""
source = source[:start_intent] + new_intent + source[end_intent:]

start_anchor = '            if (wantsModify) {\n                val targetRel = "res/values/strings.xml"'
end_anchor = '            } else {\n                skipped.add("Code modification not requested (read-only analysis)")'
start = source.find(start_anchor)
end = source.find(end_anchor, start)
if start < 0 or end <= start:
    raise SystemExit("P1_CONVERSATIONAL_ROUTER_FAKE_MODIFICATION_REGION_MISSING")
new_region = """            if (wantsModify || requestPlan.intent == AgentRequestIntent.PROTECTED_CONTROL) {
                val candidatePaths = mutableListOf<String>()
                if (activeTargetFile != null && activeTargetFile.exists() && activeTargetFile.canRead()) {
                    val archiveCandidates = apkAnalysisEngine.listArchiveEntries(activeTargetFile)
                    candidatePaths.addAll(archiveCandidates.filter { !it.isDirectory }.map { it.path })
                }
                val workspaceRoot = modificationEngine.getWorkspaceDir(workspaceId)
                candidatePaths.addAll(modificationEngine.listWorkspaceFiles(workspaceId).map {
                    it.relativeTo(workspaceRoot).path.replace('\\\\', '/')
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
                        if (isAr) "تم تصنيف طلبك تلقائيًا: $routeDescription\\nأقرب الملفات المرشحة:\\n${rankedCandidates.joinToString("\\n") { "• $it" }}\\nدي مرحلة تحديد الهدف فقط؛ لم يتم تعديل أي ملف لأن اقتراح التغيير الدقيق لم يُحلّل ويُراجع بعد." else "Request classified automatically: $routeDescription\\nTop target candidates:\\n${rankedCandidates.joinToString("\\n") { "• $it" }}\\nThis is target discovery only; no file was modified because an exact, reviewable edit proposal has not yet been generated."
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
"""
source = source[:start] + new_region + source[end:]
if 'val targetRel = "res/values/strings.xml"' in source or 'APK Agent Pro Reviewed' in source:
    raise SystemExit("P1_CONVERSATIONAL_ROUTER_FAKE_PATCH_REMAINS")
coordinator.write_text(source, encoding="utf-8")
assert "ConversationalRequestPlanner.classify(userPrompt)" in source
assert "rankCandidatePaths" in source
assert 'val targetRel = "res/values/strings.xml"' not in source
print("P1_CONVERSATIONAL_INTENT_ROUTER=true")
print("P1_NATURAL_LANGUAGE_ACTION_DETECTION=true")
print("P1_APK_TARGET_CANDIDATE_DISCOVERY=true")
print("P1_HARDCODED_FAKE_MODIFICATION_REMOVED=true")
