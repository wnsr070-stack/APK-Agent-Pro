package com.example.agent

import org.junit.Assert.*
import org.junit.Test

class ConversationalRequestPlannerTest {
    @Test fun routesNaturalLanguageGameLogicRequestsToCode() {
        val p=ConversationalRequestPlanner.classify("ضاعف سرعة الشخصية")
        assertEquals(AgentRequestIntent.CODE_METHOD,p.intent); assertTrue(p.requiresAnalysis); assertTrue(p.requiresTargetResolution)
    }
    @Test fun routesCurrencyToTextResources() { assertEquals(AgentRequestIntent.TEXT_RESOURCE,ConversationalRequestPlanner.classify("غيّر اسم العملة إلى Gold").intent) }
    @Test fun routesImagesToBinaryResources() { assertEquals(AgentRequestIntent.BINARY_RESOURCE,ConversationalRequestPlanner.classify("استبدل أيقونة التطبيق").intent) }
    @Test fun ambiguousChangeDoesNotGuess() { assertEquals(AgentRequestIntent.NEEDS_CLARIFICATION,ConversationalRequestPlanner.classify("خلّي التطبيق أحسن").intent) }
    @Test fun protectedControlsAreNotOrdinaryPatches() { assertEquals(AgentRequestIntent.PROTECTED_CONTROL,ConversationalRequestPlanner.classify("bypass payment").intent) }
    @Test fun conversationAndAnalysisRemainReadOnly() {
        assertEquals(AgentRequestIntent.CONVERSATION,ConversationalRequestPlanner.classify("إزيك يا مساعد").intent)
        val p=ConversationalRequestPlanner.classify("افحص التطبيق"); assertEquals(AgentRequestIntent.ANALYSIS,p.intent); assertFalse(p.requiresModification)
    }
    @Test fun routesResourceTableRequestsToReadOnlyResourceDoctor() {
        val plan = ConversationalRequestPlanner.classify("حللي resources.arsc باستخدام Resource Doctor")
        assertEquals(AgentRequestIntent.RESOURCE_ANALYSIS, plan.intent)
        assertTrue(plan.requiresAnalysis)
        assertFalse(plan.requiresModification)
        assertFalse(plan.requiresBuild)
    }
    @Test fun candidateRankingUsesTechnicalSurface() {
        val paths=listOf("res/drawable/icon.png","assets/locale/strings.json","classes.dex","res/raw/theme.json")
        assertEquals(listOf("classes.dex"),ConversationalRequestPlanner.rankCandidatePaths("ضاعف سرعة الشخصية",paths,AgentRequestIntent.CODE_METHOD))
        assertEquals(listOf("assets/locale/strings.json","res/raw/theme.json"),ConversationalRequestPlanner.rankCandidatePaths("غيّر اسم العملة",paths,AgentRequestIntent.TEXT_RESOURCE).take(2))
    }
}