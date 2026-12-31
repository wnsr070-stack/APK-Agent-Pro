package com.example.ui.screens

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.AppRoutes
import com.example.ui.components.PillBadge
import com.example.ui.components.WarmCard
import com.example.ui.theme.AgentBlue
import com.example.ui.theme.AgentGreen
import com.example.ui.theme.AgentOrange
import com.example.ui.theme.AgentPurple
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors
import androidx.compose.ui.unit.sp

private data class ToolTile(
    val route: String,
    val titleAr: String,
    val titleEn: String,
    val subtitleAr: String,
    val subtitleEn: String,
    val icon: ImageVector,
    val accent: Color,
    val status: String
)

@Composable
fun ToolsHubScreen(
    language: AppLanguage,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAr = language == AppLanguage.ARABIC
    val semantic = LocalSemanticColors.current
    val tools = listOf(
        ToolTile(AppRoutes.APK_ANALYSIS, "تحليل APK", "APK Analysis", "Manifest / DEX / ELF / SHA-256", "Manifest / DEX / ELF / SHA-256", Icons.Filled.Security, AgentBlue, "READY"),
        ToolTile(AppRoutes.RESOURCE_DOCTOR, "طبيب الموارد", "Resource Doctor", "فك resources.arsc والقيم والمراجع", "Decode resources.arsc, values & references", Icons.Filled.Description, AgentPurple, "ON-DEVICE"),
        ToolTile(AppRoutes.SIGNATURE_SECURITY, "التوقيع والأمان", "Signature & Security", "سياسة التوقيع وapksig والفحص", "Signing policy, apksig & audit", Icons.Filled.VerifiedUser, AgentGreen, "READY"),
        ToolTile(AppRoutes.TOOL_REPO_LAB, "مستودع الأدوات والمختبر", "Tool Repo & Virtual Lab", "الأدوات مفتوحة المصدر والقدرات A–E", "Open-source tools & A–E matrix", Icons.Filled.Extension, AgentBlue, "READY"),
        ToolTile(AppRoutes.APK_COMPARE, "مقارنة APK", "APK Compare", "مقارنة إصدارين بدون إعادة توقيع", "Compare two archives read-only", Icons.Filled.CompareArrows, AgentOrange, "READY"),
        ToolTile(AppRoutes.INSTALLED_APPS, "التطبيقات المثبتة", "Installed Apps", "PackageManager الرسمي", "Official PackageManager", Icons.Filled.Android, AgentGreen, "READY"),
        ToolTile(AppRoutes.INSPECTOR, "مستكشف الكود", "Code Inspector", "عرض وتحرير ومقارنة وHex", "Browse, edit, diff & Hex", Icons.Filled.Code, AgentOrange, "READY"),
        ToolTile(AppRoutes.MEMORY_SANDBOX, "فحص الذاكرة (آمن)", "Memory Sandbox", "بيئة اختبار داخلية مصرح بها", "Authorized in-app arena", Icons.Filled.Memory, AgentPurple, "SANDBOX"),
        ToolTile(AppRoutes.PATCH_MANAGER, "إدارة الباتش", "Patch Manager", "فحص SHA-256 وRollback", "SHA-256 verify & Rollback", Icons.Filled.Extension, AgentBlue, "READY"),
        ToolTile(AppRoutes.TEAM_SKILLS, "الفريق والمهارات", "Team & Skills", "4 وكلاء و18+ مهارة", "4 agents & 18+ skills", Icons.Filled.Psychology, AgentGreen, "READY"),
        ToolTile(AppRoutes.BACKUPS, "النسخ الاحتياطية", "Backups & Restore", "استرجاع فوري وآمن", "Safe restore & checksum", Icons.Filled.Restore, AgentOrange, "READY"),
        ToolTile(AppRoutes.REBUILD_EXPORT, "التحقق والتصدير", "Build & Export", "تحقق من المشروع وتصدير ZIP/APK", "Validate & export Downloads", Icons.Filled.Build, AgentPurple, "HONEST"),
        ToolTile(AppRoutes.REPORTS, "تقارير التنفيذ", "Execution Reports", "نسخ وتصدير .TXT بالكامل", "Full report + COPY & .TXT", Icons.Filled.Description, AgentBlue, "READY"),
        ToolTile(AppRoutes.SETTINGS, "إعدادات مزود AI", "AI Provider", "مفتاح مشفر عبر Keystore", "Encrypted via Keystore", Icons.Filled.Settings, AgentGreen, "READY")
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(
                text = if (isAr) "مركز الأدوات" else "Tools Hub",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = if (isAr) "كل أداة هنا مرتبطة بمحرك فعلي ومصرح به." else "Every tool is backed by a real, authorized local engine.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = semantic.statusInfoBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "MODE_A: ACTIVE • MODE_B: ACTIVE • ROOTED_ANDROID_13_LAB: NOT AVAILABLE",
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 9.5.sp,
                    color = semantic.statusInfo,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(tools, key = { it.route }) { tile ->
                WarmCard(
                    cornerRadius = 22.dp,
                    onClick = { onNavigate(tile.route) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(42.dp)
                                    .background(tile.accent.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            ) {
                                Icon(tile.icon, contentDescription = null, tint = tile.accent, modifier = Modifier.size(22.dp))
                            }
                            PillBadge(
                                text = tile.status,
                                containerColor = tile.accent.copy(alpha = 0.12f),
                                contentColor = tile.accent
                            )
                        }
                        Text(
                            text = if (isAr) tile.titleAr else tile.titleEn,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isAr) tile.subtitleAr else tile.subtitleEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
