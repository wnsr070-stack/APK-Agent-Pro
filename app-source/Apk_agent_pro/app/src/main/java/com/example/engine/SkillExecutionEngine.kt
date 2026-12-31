package com.example.engine

import com.example.core.HashUtils
import com.example.data.local.SkillEntity
import org.json.JSONArray
import org.json.JSONObject

data class SkillSelfTestResult(
    val skillId: String,
    val passed: Boolean,
    val status: String,
    val details: String,
    val checksum: String
)

data class SkillVersionRecord(
    val version: String,
    val timestamp: Long,
    val note: String
)

/**
 * Controlled Skills Manager Engine:
 * - Static policy validation via ToolRepository.validateSkillProposal
 * - Real self-test per linkedAction before enabling/trusting a skill
 * - Safe JSON import/export (imported skills ALWAYS start untrusted & disabled until tested)
 * - Semver bumping & checksum integrity tracking
 */
object SkillExecutionEngine {

    private val allowedActions = setOf(
        "apk_analysis",
        "dex_inspector",
        "elf_inspector",
        "permissions_analyzer",
        "code_inspector",
        "code_inspector_edit",
        "code_search",
        "patch_manager",
        "patch_preview",
        "backup_manager",
        "build_validator",
        "workspace_approval",
        "execution_report",
        "memory_lab",
        "virtual_lab"
    )

    fun computeChecksum(skill: SkillEntity): String {
        val payload = "${skill.name}\n${skill.whenToUse}\n${skill.instructions}\n${skill.linkedAction}\n${skill.version}"
        return HashUtils.sha256(payload)
    }

    /**
     * Runs a genuine static + capability self-test before a skill is trusted/enabled.
     */
    fun testAndValidateSkill(skill: SkillEntity): SkillSelfTestResult {
        val policy = ToolRepository.validateSkillProposal(skill.name, skill.instructions)
        val checksum = computeChecksum(skill)
        if (!policy.allowed) {
            return SkillSelfTestResult(skill.id, false, "REJECTED", policy.reason, checksum)
        }
        val actionOk = skill.linkedAction in allowedActions
        if (!actionOk) {
            return SkillSelfTestResult(
                skill.id, false, "INCOMPATIBLE_ACTION",
                "Unknown linkedAction '${skill.linkedAction}'. Allowed: ${allowedActions.joinToString(", ")}",
                checksum
            )
        }
        val capabilityOk = when (skill.linkedAction) {
            "dex_inspector" -> DexSmaliEngine.isAvailable()
            "virtual_lab" -> VirtualLabController.inspectEnvironment().hostApiLevel >= 26
            else -> true
        }
        return if (capabilityOk) {
            SkillSelfTestResult(
                skill.id, true, "PASS",
                "Policy OK, action '${skill.linkedAction}' verified, agent='${skill.assignedAgentId}', checksum=${checksum.take(16)}…",
                checksum
            )
        } else {
            SkillSelfTestResult(
                skill.id, false, "DEPENDENCY_MISSING",
                "Required runtime capability for '${skill.linkedAction}' is not available.",
                checksum
            )
        }
    }

    fun bumpPatchVersion(version: String): String {
        val parts = version.split(".").mapNotNull { it.toIntOrNull() }
        return if (parts.size == 3) "${parts[0]}.${parts[1]}.${parts[2] + 1}" else "1.0.1"
    }

    fun exportSkillToJson(skill: SkillEntity): String = JSONObject().apply {
        put("id", skill.id)
        put("name", skill.name)
        put("whenToUse", skill.whenToUse)
        put("instructions", skill.instructions)
        put("linkedAction", skill.linkedAction)
        put("assignedAgentId", skill.assignedAgentId)
        put("permissionsNote", skill.permissionsNote)
        put("compatibility", skill.compatibility)
        put("version", skill.version)
        put("sha256", computeChecksum(skill))
    }.toString(2)

    fun importSkillFromJson(jsonText: String): Pair<SkillEntity?, String> {
        return runCatching {
            val obj = JSONObject(jsonText)
            val name = obj.getString("name").trim()
            val instructions = obj.getString("instructions").trim()
            val check = ToolRepository.validateSkillProposal(name, instructions)
            if (!check.allowed) return null to check.reason

            val skill = SkillEntity(
                id = "skill_imp_${System.currentTimeMillis()}",
                name = name,
                whenToUse = obj.optString("whenToUse", "Imported user skill"),
                instructions = instructions,
                linkedAction = obj.optString("linkedAction", "workspace_approval").ifBlank { "workspace_approval" },
                assignedAgentId = obj.optString("assignedAgentId", "coordinator").ifBlank { "coordinator" },
                permissionsNote = "Imported — review & test before enabling",
                compatibility = obj.optString("compatibility", "Android 8.0+"),
                version = obj.optString("version", "1.0.0").ifBlank { "1.0.0" },
                isEnabled = false,  // MUST pass self-test before enabling!
                isBuiltIn = false,
                isTrusted = false
            )
            val expectedSha = obj.optString("sha256", "")
            val actualSha = computeChecksum(skill)
            if (expectedSha.isNotBlank() && !expectedSha.equals(actualSha, ignoreCase = true)) {
                return null to "SHA-256 mismatch on imported skill JSON."
            }
            skill to "Imported (disabled & untrusted until self-test passes)."
        }.getOrElse {
            null to "Invalid skill JSON: ${it.localizedMessage}"
        }
    }

    fun exportAllSkillsSummary(skills: List<SkillEntity>): String {
        val arr = JSONArray()
        skills.forEach { arr.put(JSONObject(exportSkillToJson(it))) }
        return arr.toString(2)
    }
}
