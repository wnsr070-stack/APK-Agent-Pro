package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.RecentItemEntity
import com.example.domain.model.AgentRole
import com.example.ui.components.AgentAvatar
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    language: AppLanguage,
    recentItems: List<RecentItemEntity>,
    activeTargetName: String,
    skillCount: Int,
    onOpenSettings: () -> Unit,
    onOpenTeamSkills: () -> Unit,
    onOpenInstalledApps: () -> Unit,
    onImportArchive: () -> Unit,
    onInspectSelfApk: () -> Unit,
    onOpenRecent: (RecentItemEntity) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenInspector: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.ARABIC
    var showPickSheet by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header (matches Screenshot 1: "APK Agent" + Settings Gear)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "APK Agent",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = if (isAr) "الإعدادات" else "Settings",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        // Hero Greeting (matches Screenshot 1: "ماذا نطوّر اليوم؟")
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (isAr) "ماذا نطوّر اليوم؟" else "What are we building today?",
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 31.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isAr) "اختر تطبيقاً واكتب ما تريده بكلامك العادي."
                    else "Pick an app and describe what you want in plain words.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Primary Dark Pill Button (matches Screenshot 1: "+ اختر تطبيقاً")
        item {
            Button(
                onClick = { showPickSheet = true },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(vertical = 18.dp, horizontal = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_app_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isAr) "اختر تطبيقاً" else "Pick an app",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                )
            }
        }

        // Team & Skills Card (matches Screenshot 1: "فريقك ومكتبة المهارات" + 4 robot avatars)
        item {
            WarmCard(
                cornerRadius = 24.dp,
                onClick = onOpenTeamSkills,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("team_skills_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isAr) "فريقك" else "Your Team",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isAr) "ومكتبة المهارات ($skillCount)" else "& Skills ($skillCount)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgentAvatar(role = AgentRole.REPAIR, size = 46.dp)
                        AgentAvatar(role = AgentRole.CODER, size = 46.dp)
                        AgentAvatar(role = AgentRole.ANALYZER, size = 46.dp)
                        AgentAvatar(role = AgentRole.COORDINATOR, size = 46.dp)
                    }
                }
            }
        }

        // Active Workspace shortcut strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                WarmCard(
                    cornerRadius = 18.dp,
                    onClick = onOpenWorkspace,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_open_workspace")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = if (isAr) "مساحة الوكلاء" else "Agents Studio",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = activeTargetName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                WarmCard(
                    cornerRadius = 18.dp,
                    onClick = onOpenInspector,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_open_inspector")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = if (isAr) "مستكشف الكود" else "Code Inspector",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isAr) "فحص وتحرير الملفات" else "Browse & edit files",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Recent Section Label (matches Screenshot 1: "الأخيرة")
        item {
            Text(
                text = if (isAr) "الأخيرة" else "Recent",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
            )
        }

        if (recentItems.isEmpty()) {
            item {
                WarmCard(
                    cornerRadius = 22.dp,
                    onClick = onInspectSelfApk,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(46.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(14.dp)
                                )
                        ) {
                            Text(
                                text = "A",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isAr) "ابدأ بفحص هذا التطبيق (APK Agent Pro)" else "Inspect APK Agent Pro (Self-Test)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isAr) "اختبار فوري حقيقي لملف APK آمن ومصرح به" else "Run a real safe scan on our own APK",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(recentItems, key = { it.id }) { item ->
                RecentAppRowCard(
                    item = item,
                    isArabic = isAr,
                    onClick = { onOpenRecent(item) },
                    onRemove = { onRemoveRecent(item.id) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    if (showPickSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPickSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isAr) "اختر مصدر التطبيق أو المشروع" else "Choose app or project source",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )

                PickerOptionCard(
                    icon = Icons.Filled.Android,
                    title = if (isAr) "التطبيقات المثبتة على الجهاز" else "Installed Applications",
                    subtitle = if (isAr) "اكتشاف عبر PackageManager الرسمي" else "Discovered via official PackageManager",
                    onClick = {
                        showPickSheet = false
                        onOpenInstalledApps()
                    }
                )
                PickerOptionCard(
                    icon = Icons.Filled.FolderOpen,
                    title = if (isAr) "استيراد APK أو مشروع ZIP" else "Import APK or Project ZIP",
                    subtitle = if (isAr) "اختيار آمن عبر Storage Access Framework" else "Safe selection via Storage Access Framework",
                    onClick = {
                        showPickSheet = false
                        onImportArchive()
                    }
                )
                PickerOptionCard(
                    icon = Icons.Filled.VerifiedUser,
                    title = if (isAr) "فحص التطبيق الحالي (APK Agent Pro)" else "Inspect APK Agent Pro (Built-in)",
                    subtitle = if (isAr) "اختبار التحليل على حزمة آمنة ومصرح بها" else "Real analysis on an authorized local APK",
                    onClick = {
                        showPickSheet = false
                        onInspectSelfApk()
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PickerOptionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        MaterialTheme.colorScheme.secondaryContainer,
                        RoundedCornerShape(14.dp)
                    )
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RecentAppRowCard(
    item: RecentItemEntity,
    isArabic: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val initial = item.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
    val tintColor = Color(item.badgeColorHex).copy(alpha = 0.14f)
    val textColor = Color(item.badgeColorHex)
    val minutesAgo = ((System.currentTimeMillis() - item.openedAt) / 60000L).coerceAtLeast(1L)
    val timeLabel = when {
        minutesAgo < 60 -> if (isArabic) "قبل $minutesAgo دقيقة" else "${minutesAgo}m ago"
        minutesAgo < 1440 -> if (isArabic) "قبل ${minutesAgo / 60} ساعة" else "${minutesAgo / 60}h ago"
        else -> if (isArabic) "قبل ${minutesAgo / 1440} يوم" else "${minutesAgo / 1440}d ago"
    }

    WarmCard(
        cornerRadius = 22.dp,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .background(tintColor, RoundedCornerShape(14.dp))
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = textColor
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = if (isArabic) "إزالة" else "Remove",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
