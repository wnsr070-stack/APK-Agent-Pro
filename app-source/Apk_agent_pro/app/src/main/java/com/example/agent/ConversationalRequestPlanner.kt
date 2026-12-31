package com.example.agent

enum class AgentRequestIntent { CONVERSATION, ANALYSIS, RESOURCE_ANALYSIS, TEXT_RESOURCE, CODE_METHOD, BINARY_RESOURCE, BUILD, EXPORT, SECURITY_REVIEW, PROTECTED_CONTROL, NEEDS_CLARIFICATION }
data class AgentRequestPlan(val intent: AgentRequestIntent, val requiresAnalysis: Boolean, val requiresModification: Boolean, val requiresBuild: Boolean, val requiresExport: Boolean, val requiresTargetResolution: Boolean, val reason: String)

/** Offline-first intent routing. Classification only: no files are changed here. */
object ConversationalRequestPlanner {
    private val modifyWords = listOf("change","modify","edit","increase","decrease","double","triple","boost","reduce","make","set","replace","rename","تعديل","عدل","عدّل","غيّر","غير","زوّد","زود","ضاعف","قلل","قلّل","خلي","خلّي","استبدل","بدّل","غيرلي")
    private val codeWords = listOf("speed","movement","move","character","player","damage","critical","attack","skill","cooldown","health","mana","jump","physics","level","experience","xp","combat","سرعة","حركة","الشخصية","شخصية","اللاعب","ضرر","الضرر","كريت","حرج","هجوم","مهارة","مهارات","تبريد","صحة","مانا","قفز","مستوى","خبرة","قتال")
    private val textWords = listOf("text","string","label","title","name","currency","coin","gold","language","caption","menu","button","description","نص","كتابة","اسم","عملة","عمله","ذهب","وصف","عنوان","قائمة","زر","لغة","اللغة")
    private val binaryWords = listOf("icon","image","picture","texture","audio","sound","music","model","skin","sprite","background","logo","أيقونة","ايقونة","صورة","صوره","خامة","تكستشر","صوت","موسيقى","موديل","شكل","خلفية","شعار")
    private val protectedWords = listOf("payment bypass","purchase bypass","license bypass","drm bypass","anti-cheat bypass","bypass payment","unlock paid","تجاوز الدفع","تجاوز الشراء","كسر الترخيص","تجاوز الحماية","تعطيل مكافحة الغش")

    fun classify(prompt: String): AgentRequestPlan {
        val value = prompt.trim().lowercase()
        if (value.isBlank()) return plan(AgentRequestIntent.CONVERSATION,"Empty prompt.")
        if (protectedWords.any(value::contains)) return plan(AgentRequestIntent.PROTECTED_CONTROL,"Protected payment, licensing, DRM, or anti-cheat surface.")
        val modify = modifyWords.any(value::contains)
        val export = listOf("export","download apk","save apk","تصدير","نزّل","تحميل apk","احفظ apk").any(value::contains)
        val analysis = listOf("analyze","analyse","inspect","scan","audit","حلل","حللي","افحص","افحصي","راجع","راجعي","فحص").any(value::contains)
        val resourceAnalysis = listOf("resources.arsc", "resource table", "resource doctor", "apk resources", "resource values", "فحص الموارد", "تحليل الموارد", "جدول الموارد", "موارد apk", "موارد التطبيق", "فحص resource", "حلل resource", "ريسورس دكتور").any(value::contains)
        val security = listOf("security","signature","permission","vulnerability","أمان","توقيع","صلاحيات","ثغرات").any(value::contains)
        val build = listOf("build","rebuild","compile","بناء","ابني","تجميع").any(value::contains)
        if (resourceAnalysis && !modify) return plan(AgentRequestIntent.RESOURCE_ANALYSIS,"Read-only Android resource table analysis request.")
        if (security && !modify) return plan(AgentRequestIntent.SECURITY_REVIEW,"Security review request.")
        if (export) return plan(AgentRequestIntent.EXPORT,"Export request.")
        if (build && !modify) return plan(AgentRequestIntent.BUILD,"Build or validation request.")
        if (!modify) return if (analysis) plan(AgentRequestIntent.ANALYSIS,"Read-only analysis request.") else plan(AgentRequestIntent.CONVERSATION,"No operational change intent detected.")
        val code = codeWords.any(value::contains); val text = textWords.any(value::contains); val binary = binaryWords.any(value::contains)
        val intent = when { code && (text || binary) -> AgentRequestIntent.NEEDS_CLARIFICATION; code -> AgentRequestIntent.CODE_METHOD; binary -> AgentRequestIntent.BINARY_RESOURCE; text -> AgentRequestIntent.TEXT_RESOURCE; else -> AgentRequestIntent.NEEDS_CLARIFICATION }
        val reason = when(intent) { AgentRequestIntent.CODE_METHOD -> "Request targets application/game logic."; AgentRequestIntent.TEXT_RESOURCE -> "Request targets visible text/value resources."; AgentRequestIntent.BINARY_RESOURCE -> "Request targets binary/media resources."; else -> "The requested change does not identify a reliable technical target type." }
        return AgentRequestPlan(intent,true,true,true,false,true,reason)
    }

    fun rankCandidatePaths(prompt: String, paths: List<String>, intent: AgentRequestIntent, limit: Int = 8): List<String> {
        val tokens = prompt.lowercase().split(Regex("[^\\p{L}\\p{N}_]+")).filter { it.length >= 3 }.toSet()
        fun score(path: String): Int {
            val lower = path.lowercase(); var value = tokens.count { lower.contains(it) } * 10
            when(intent) {
                AgentRequestIntent.TEXT_RESOURCE -> { if (listOf(".xml",".json",".txt",".properties").any(lower::endsWith)) value += 8; if (lower.contains("string") || lower.contains("locale") || lower.contains("language")) value += 12 }
                AgentRequestIntent.CODE_METHOD -> { if (listOf(".dex",".smali",".kt",".java").any(lower::endsWith)) value += 10; if (lower.contains("player") || lower.contains("character") || lower.contains("game")) value += 8 }
                AgentRequestIntent.BINARY_RESOURCE -> { if (listOf(".png",".webp",".jpg",".ogg",".mp3",".wav",".glb",".gltf").any(lower::endsWith)) value += 10; if (lower.startsWith("assets/") || lower.startsWith("res/")) value += 5 }
                else -> Unit
            }; return value
        }
        return paths.distinct().map { it to score(it) }.filter { it.second > 0 }.sortedWith(compareByDescending<Pair<String,Int>> { it.second }.thenBy { it.first }).take(limit).map { it.first }
    }

    private fun plan(intent: AgentRequestIntent, reason: String) = AgentRequestPlan(
        intent, intent != AgentRequestIntent.CONVERSATION,
        intent in setOf(AgentRequestIntent.TEXT_RESOURCE,AgentRequestIntent.CODE_METHOD,AgentRequestIntent.BINARY_RESOURCE,AgentRequestIntent.NEEDS_CLARIFICATION),
        intent == AgentRequestIntent.BUILD, intent == AgentRequestIntent.EXPORT,
        intent in setOf(AgentRequestIntent.TEXT_RESOURCE,AgentRequestIntent.CODE_METHOD,AgentRequestIntent.BINARY_RESOURCE,AgentRequestIntent.NEEDS_CLARIFICATION), reason
    )
}