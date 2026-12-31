package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.local.SkillEntity
import com.example.domain.model.AgentRole
import com.example.ui.components.AgentAvatar
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.components.accentColor
import com.example.ui.components.displayName
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.ThemeMode

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import com.example.engine.SkillSelfTestResult

@Composable
fun TeamSkillsScreen(
    language: AppLanguage,
    themeMode: ThemeMode,
    skills: List<SkillEntity>,
    onBack: () -> Unit,
    onAddSkill: (name: String, whenToUse: String, instructions: String) -> Unit,
    onToggleSkill: (String, Boolean) -> Unit,
    onDeleteUserSkill: (String) -> Unit,
    onChangeTheme: (ThemeMode) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit,
    onTestSkill: (SkillEntity) -> SkillSelfTestResult? = { null },
    onBumpSkillVersion: (SkillEntity) -> Unit = {},
    onImportSkillJson: (String) -> Unit = {},
    onExportSkillJson: (SkillEntity) -> String = { "" },
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current
    var showNewSkillDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var exportedSkillJson by remember { mutableStateOf<String?>(null) }
    var showCustomizeDialog by remember { mutableStateOf(false) }
    var selectedSkill by remember { mutableStateOf<SkillEntity?>(null) }
    var lastTestResult by remember { mutableStateOf<SkillSelfTestResult?>(null) }
    var agentFilter by remember { mutableStateOf<String?>(null) }
    val filteredSkills = remember(skills, agentFilter) {
        if (agentFilter == null) skills else skills.filter { it.assignedAgentId == agentFilter }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header matching Screenshots 2/3 ("فريقك ومهاراته" + green "تخصيص الشكل")
        SubScreenHeader(
            title = if (isAr) "فريقك ومهاراته" else "Your Team & Skills",
            onBack = onBack,
            action = {
                TextButton(
                    onClick = { showCustomizeDialog = true },
                    modifier = Modifier.testTag("customize_look_button")
                ) {
                    Text(
                        text = if (isAr) "تخصيص الشكل" else "Customize",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 2x2 Robot Team Grid (visible behind modal in Screenshot 4!)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AgentTeamCard(AgentRole.ANALYZER, isAr, Modifier.weight(1f))
                        AgentTeamCard(AgentRole.COORDINATOR, isAr, Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AgentTeamCard(AgentRole.CODER, isAr, Modifier.weight(1f))
                        AgentTeamCard(AgentRole.REPAIR, isAr, Modifier.weight(1f))
                    }
                }
            }

            // Skills Library heading + count + Add Skill pill
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isAr) "مكتبة المهارات" else "Skills Library",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        PillBadge(
                            text = filteredSkills.size.toString(),
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(onClick = { showImportDialog = true }) {
                            Text(if (isAr) "استيراد" else "Import")
                        }
                        Button(
                            onClick = { showNewSkillDialog = true },
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("add_skill_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isAr) "جديد" else "New")
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = agentFilter == null, onClick = { agentFilter = null }, label = { Text(if (isAr) "الكل" else "All") })
                    FilterChip(selected = agentFilter == "analyzer", onClick = { agentFilter = "analyzer" }, label = { Text(if (isAr) "تحليل" else "Analyzer") })
                    FilterChip(selected = agentFilter == "coder", onClick = { agentFilter = "coder" }, label = { Text(if (isAr) "تعديل" else "Coder") })
                    FilterChip(selected = agentFilter == "repair", onClick = { agentFilter = "repair" }, label = { Text(if (isAr) "إصلاح" else "Repair") })
                    FilterChip(selected = agentFilter == "coordinator", onClick = { agentFilter = "coordinator" }, label = { Text(if (isAr) "تنسيق" else "Lead") })
                }
            }

            // Skill Pill Cards (matching Screenshots 2 & 3)
            items(filteredSkills, key = { it.id }) { skill ->
                WarmCard(
                    cornerRadius = 22.dp,
                    onClick = { selectedSkill = skill; lastTestResult = null },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = skill.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (skill.isEnabled) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "v${skill.version} • ${skill.assignedAgentId} • ${if (skill.isTrusted) "trusted" else "unverified"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!skill.isBuiltIn) {
                            Spacer(modifier = Modifier.width(8.dp))
                            PillBadge(
                                text = if (isAr) "من إضافتك" else "Custom",
                                containerColor = semantic.statusInfoBg,
                                contentColor = semantic.statusInfo
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }

    // New Skill Modal Dialog (faithfully matches Screenshot 4!)
    if (showNewSkillDialog) {
        NewSkillDialog(
            isArabic = isAr,
            onDismiss = { showNewSkillDialog = false },
            onSave = { name, whenToUse, instructions ->
                onAddSkill(name, whenToUse, instructions)
                showNewSkillDialog = false
            }
        )
    }

    // Skill Details Dialog
    selectedSkill?.let { skill ->
        AlertDialog(
            onDismissRequest = { selectedSkill = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            title = {
                Text(skill.name, style = MaterialTheme.typography.titleLarge)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillBadge(
                            text = if (skill.isTrusted) (if (isAr) "موثوقة" else "Trusted") else (if (isAr) "غير موثوقة" else "Untrusted"),
                            containerColor = if (skill.isTrusted) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                            contentColor = if (skill.isTrusted) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                        )
                        PillBadge(
                            text = "v${skill.version}",
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${if (isAr) "متى تُستخدم:" else "When to use:"} ${skill.whenToUse}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "${if (isAr) "التعليمات:" else "Instructions:"}\n${skill.instructions}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${if (isAr) "الصلاحية:" else "Permission:"} ${skill.permissionsNote}\n${if (isAr) "التوافق:" else "Compatibility:"} ${skill.compatibility}\n${if (isAr) "مرات التنفيذ:" else "Executions:"} ${skill.executionCount}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(
                            onClick = {
                                val res = onTestSkill(skill)
                                lastTestResult = res
                                if (res?.passed == true) {
                                    selectedSkill = skill.copy(isTrusted = true, isEnabled = true)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isAr) "فحص واعتماد" else "Test & Verify")
                        }
                        OutlinedButton(onClick = { exportedSkillJson = onExportSkillJson(skill) }) {
                            Text("JSON")
                        }
                        if (!skill.isBuiltIn) {
                            OutlinedButton(onClick = {
                                onBumpSkillVersion(skill)
                                selectedSkill = null
                            }) {
                                Text("v+")
                            }
                        }
                    }
                    lastTestResult?.let { tr ->
                        Text(
                            text = "[${tr.status}] ${tr.details}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (tr.passed) semantic.statusSuccess else MaterialTheme.colorScheme.error
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(if (isAr) "تفعيل المهارة" else "Enabled", style = MaterialTheme.typography.labelLarge)
                        Switch(
                            checked = skill.isEnabled,
                            onCheckedChange = { enabled ->
                                onToggleSkill(skill.id, enabled)
                                selectedSkill = skill.copy(isEnabled = enabled)
                            }
                        )
                    }
                }
            },
            dismissButton = {
                if (!skill.isBuiltIn) {
                    IconButton(onClick = {
                        onDeleteUserSkill(skill.id)
                        selectedSkill = null
                    }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedSkill = null }) {
                    Text(if (isAr) "إغلاق" else "Close", color = MaterialTheme.colorScheme.secondary)
                }
            }
        )
    }

    if (showImportDialog) {
        var json by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (isAr) "استيراد مهارة JSON" else "Import Skill JSON") },
            text = {
                OutlinedTextField(
                    value = json,
                    onValueChange = { json = it },
                    label = { Text("JSON") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text(if (isAr) "إلغاء" else "Cancel") } },
            confirmButton = {
                Button(onClick = {
                    onImportSkillJson(json)
                    showImportDialog = false
                }) {
                    Text(if (isAr) "استيراد" else "Import")
                }
            }
        )
    }

    exportedSkillJson?.let { json ->
        AlertDialog(
            onDismissRequest = { exportedSkillJson = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Skill JSON") },
            text = { Text(json, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { exportedSkillJson = null }) { Text(if (isAr) "إغلاق" else "Close") }
            }
        )
    }

    // Customize Appearance Dialog
    if (showCustomizeDialog) {
        AlertDialog(
            onDismissRequest = { showCustomizeDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            title = { Text(if (isAr) "تخصيص الشكل واللغة" else "Appearance & Language") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (isAr) "المظهر" else "Theme Mode", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = themeMode == mode
                            Surface(
                                onClick = { onChangeTheme(mode) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = when (mode) {
                                        ThemeMode.LIGHT -> if (isAr) "فاتح" else "Light"
                                        ThemeMode.DARK -> if (isAr) "داكن" else "Dark"
                                        ThemeMode.SYSTEM -> if (isAr) "النظام" else "System"
                                    },
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                    Text(if (isAr) "اللغة" else "Language", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = language == lang
                            Surface(
                                onClick = { onChangeLanguage(lang) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = lang.displayName,
                                    color = if (selected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomizeDialog = false }) {
                    Text(if (isAr) "تم" else "Done", color = MaterialTheme.colorScheme.secondary)
                }
            }
        )
    }
}

@Composable
private fun AgentTeamCard(
    role: AgentRole,
    isArabic: Boolean,
    modifier: Modifier = Modifier
) {
    WarmCard(cornerRadius = 22.dp, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AgentAvatar(role = role, size = 76.dp)
            Text(
                text = role.displayName(isArabic),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            PillBadge(
                text = when (role) {
                    AgentRole.ANALYZER -> if (isArabic) "تحليل" else "Scan"
                    AgentRole.CODER -> if (isArabic) "تعديل" else "Edit"
                    AgentRole.REPAIR -> if (isArabic) "إصلاح وبناء" else "Repair"
                    AgentRole.COORDINATOR -> if (isArabic) "تنسيق" else "Lead"
                },
                containerColor = role.accentColor().copy(alpha = 0.14f),
                contentColor = role.accentColor()
            )
        }
    }
}

@Composable
private fun NewSkillDialog(
    isArabic: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var whenToUse by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    val canSave = name.isNotBlank() && instructions.isNotBlank()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isArabic) "مهارة جديدة" else "New Skill",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                val fieldColors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.secondary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isArabic) "الاسم" else "Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_name_input")
                )
                OutlinedTextField(
                    value = whenToUse,
                    onValueChange = { whenToUse = it },
                    label = { Text(if (isArabic) "متى تُستخدم؟" else "When to use?") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_when_input")
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(if (isArabic) "التعليمات" else "Instructions") },
                    minLines = 3,
                    maxLines = 5,
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("skill_instructions_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = if (isArabic) "إلغاء" else "Cancel",
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = { if (canSave) onSave(name, whenToUse, instructions) },
                        enabled = canSave,
                        modifier = Modifier.testTag("save_skill_button")
                    ) {
                        Text(
                            text = if (isArabic) "حفظ" else "Save",
                            color = if (canSave) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }
    }
}
