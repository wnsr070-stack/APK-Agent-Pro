package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.CoordinatorState
import com.example.data.local.TaskHistoryEntity
import com.example.domain.model.AgentMessage
import com.example.domain.model.ExecutionMode
import com.example.domain.model.TaskRunState
import com.example.ui.components.AgentAvatar
import com.example.ui.components.DiffViewerBlock
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PillBadge
import com.example.ui.components.WarmCard
import com.example.ui.components.accentColor
import com.example.ui.components.shortName
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun WorkspaceScreen(
    language: AppLanguage,
    activeTargetName: String,
    coordinatorState: CoordinatorState,
    taskHistory: List<TaskHistoryEntity>,
    hasAiProviderConfigured: Boolean,
    onSetMode: (ExecutionMode) -> Unit,
    onSendPrompt: (String, Boolean) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onApprove: (String, Boolean) -> Unit,
    onClearChat: () -> Unit,
    onNavigateToRoute: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.ARABIC
    var prompt by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }
    var sendToAiConsent by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Header + Execution Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "مساحة عمل الوكلاء الأربعة" else "4-Agent Workspace",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${if (isAr) "الهدف:" else "Target:"} $activeTargetName",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onClearChat) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = if (isAr) "مسح المحادثة" else "Clear",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Execution mode chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = coordinatorState.executionMode == ExecutionMode.ASK_FIRST,
                    onClick = { onSetMode(ExecutionMode.ASK_FIRST) },
                    label = { Text(if (isAr) "اسأل أولاً" else "Ask First") }
                )
                FilterChip(
                    selected = coordinatorState.executionMode == ExecutionMode.AUTO_EXECUTE,
                    onClick = { onSetMode(ExecutionMode.AUTO_EXECUTE) },
                    label = { Text(if (isAr) "تنفيذ تلقائي" else "Auto Execute") }
                )
                Spacer(modifier = Modifier.weight(1f))
                if (coordinatorState.runState == TaskRunState.RUNNING) {
                    IconButton(onClick = onPause) {
                        Icon(Icons.Filled.Pause, contentDescription = "Pause")
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Filled.Stop, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                    }
                } else if (coordinatorState.runState == TaskRunState.PAUSED) {
                    IconButton(onClick = onResume) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Resume", tint = MaterialTheme.colorScheme.secondary)
                    }
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Filled.Stop, contentDescription = "Cancel", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Real progress bar bound to actual step count
            if (coordinatorState.totalSteps > 0) {
                val progress = coordinatorState.completedSteps.toFloat() / coordinatorState.totalSteps.toFloat()
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    Text(
                        text = "${coordinatorState.runState.name} • ${coordinatorState.completedSteps}/${coordinatorState.totalSteps} ${if (isAr) "خطوات فعلية" else "real steps"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Tabs: Chat / Logs / History
        TabRow(selectedTabIndex = selectedTab, containerColor = MaterialTheme.colorScheme.background) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text(if (isAr) "المحادثة" else "Chat") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text(if (isAr) "السجلات (${coordinatorState.logs.size})" else "Logs (${coordinatorState.logs.size})") }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text(if (isAr) "السجل" else "History") }
            )
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (coordinatorState.messages.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                title = if (isAr) "فريق الوكلاء جاهز" else "Your 4-Agent Team is ready",
                                subtitle = if (isAr) "اكتب طلباً لتنفيذ تحليل حقيقي أو تعديل آمن مع نسخة احتياطية وتقرير كامل."
                                else "Describe a task to run real inspection, safe edits with backup, and validation."
                            )
                        }
                    } else {
                        items(coordinatorState.messages, key = { it.id }) { msg ->
                            AgentChatBubble(
                                message = msg,
                                isArabic = isAr,
                                onApprove = { approved -> onApprove(msg.approvalId.orEmpty(), approved) },
                                onNavigateToRoute = onNavigateToRoute
                            )
                        }
                    }
                }
            }
            1 -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(coordinatorState.logs, key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "[${entry.agent.shortName(isAr)}]",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = entry.agent.accentColor(),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = entry.message,
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 11.sp,
                                    color = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
            2 -> {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (taskHistory.isEmpty()) {
                        item {
                            EmptyStatePanel(
                                title = if (isAr) "لا يوجد سجل مهام بعد" else "No task history yet",
                                subtitle = if (isAr) "ستظهر هنا كل المهام المنفذة مع عدد الخطوات." else "Completed tasks will appear here."
                            )
                        }
                    } else {
                        items(taskHistory, key = { it.id }) { h ->
                            WarmCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = h.userPrompt,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        PillBadge(
                                            text = h.status,
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Text(
                                        text = "${h.executionMode} • ${h.stepsCompleted}/${h.totalSteps} • ${h.summary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick Suggestions + Input Composer
        Surface(
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val suggestions = if (isAr) {
                        listOf("تحليل APK شامل", "تعديل ملف strings.xml بأمان", "تجميع Smali والتحقق", "فحص الذاكرة /proc/self/maps", "فحص المختبر الافتراضي والأدوات")
                    } else {
                        listOf("Full APK Analysis", "Edit strings.xml safely", "Assemble Smali & validate", "Inspect memory maps", "Check Virtual Lab & tools")
                    }
                    suggestions.forEach { s ->
                        Surface(
                            onClick = { prompt = s },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = s,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                if (hasAiProviderConfigured) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = sendToAiConsent,
                            onCheckedChange = { sendToAiConsent = it }
                        )
                        Text(
                            text = if (isAr) "أوافق على إرسال رسالتي وسياق المحادثة الأخير إلى مزود الذكاء الاصطناعي" else "Allow sending my message and recent chat context to the configured AI provider",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = { prompt = it },
                        placeholder = { Text(if (isAr) "اكتب طلبك للوكلاء..." else "Describe your task...") },
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("agent_prompt_input")
                    )
                    Button(
                        onClick = {
                            if (prompt.isNotBlank()) {
                                val text = prompt
                                prompt = ""
                                onSendPrompt(text, sendToAiConsent)
                            }
                        },
                        enabled = prompt.isNotBlank() && coordinatorState.runState != TaskRunState.RUNNING,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.testTag("send_agent_prompt_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentChatBubble(
    message: AgentMessage,
    isArabic: Boolean,
    onApprove: (Boolean) -> Unit,
    onNavigateToRoute: (String) -> Unit = {}
) {
    if (message.role == null) {
        // User bubble
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 48.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    } else {
        WarmCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AgentAvatar(role = message.role, size = 34.dp)
                    Text(
                        text = message.role.shortName(isArabic),
                        style = MaterialTheme.typography.labelLarge,
                        color = message.role.accentColor(),
                        modifier = Modifier.weight(1f)
                    )
                    message.statusBadge?.let { badge ->
                        PillBadge(
                            text = badge,
                            containerColor = message.role.accentColor().copy(alpha = 0.14f),
                            contentColor = message.role.accentColor()
                        )
                    }
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!message.diffPreview.isNullOrEmpty()) {
                    DiffViewerBlock(diff = message.diffPreview, maxVisible = 20)
                }
                if (!message.actionRoute.isNullOrBlank() && !message.actionLabel.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onNavigateToRoute(message.actionRoute) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(message.actionLabel)
                    }
                }
                if (message.requiresApproval && message.isApproved == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onApprove(true) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("approve_action_button")
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isArabic) "موافقة وتطبيق" else "Approve")
                        }
                        OutlinedButton(
                            onClick = { onApprove(false) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isArabic) "رفض" else "Decline")
                        }
                    }
                }
            }
        }
    }
}
