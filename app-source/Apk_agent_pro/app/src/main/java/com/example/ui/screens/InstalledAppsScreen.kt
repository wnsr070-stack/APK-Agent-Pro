package com.example.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.HashUtils
import com.example.domain.model.InstalledAppInfo
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PillBadge
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage

@Composable
fun InstalledAppsScreen(
    language: AppLanguage,
    apps: List<InstalledAppInfo>,
    isLoading: Boolean,
    searchQuery: String,
    getAppIcon: (String) -> Drawable?,
    onBack: () -> Unit,
    onLoadApps: () -> Unit,
    onSearchChange: (String) -> Unit,
    onInspectApp: (InstalledAppInfo) -> Unit,
    installIdentity: com.example.engine.ApkIdentityReport? = null,
    installStatus: String? = null,
    onPickApkToInstall: () -> Unit = {},
    onInstallSelectedApk: () -> Unit = {},
    onLaunchPackage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC
    val context = LocalContext.current
    var showSystem by remember { mutableStateOf(false) }
    var detailApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    LaunchedEffect(Unit) {
        if (apps.isEmpty()) onLoadApps()
    }

    val filtered = remember(apps, searchQuery, showSystem) {
        apps.filter {
            (showSystem || !it.isSystemApp) &&
                (searchQuery.isBlank() || it.appName.contains(searchQuery, true) || it.packageName.contains(searchQuery, true))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "التطبيقات المثبتة" else "Installed Apps",
            onBack = onBack,
            action = {
                TextButton(onClick = onLoadApps) {
                    Text(if (isAr) "تحديث" else "Refresh", color = MaterialTheme.colorScheme.secondary)
                }
            }
        )

        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onPickApkToInstall, modifier = Modifier.fillMaxWidth()) { Text(if (isAr) "اختيار APK وتثبيته" else "Select APK to install") }
            installIdentity?.let { identity -> WarmCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (isAr) "هوية ملف APK" else "APK file identity", style = MaterialTheme.typography.titleSmall)
                    Text("Package: ${identity.packageName ?: "—"}", style = MaterialTheme.typography.bodySmall)
                    Text("Version: ${identity.versionName ?: "—"} (${identity.versionCode ?: "—"})", style = MaterialTheme.typography.bodySmall)
                    Text("APK SHA-256: ${identity.apkSha256 ?: "—"}", style = MaterialTheme.typography.labelSmall)
                    Text("Signer SHA-256: ${identity.signerSha256 ?: "—"}", style = MaterialTheme.typography.labelSmall)
                    if (identity.error == null) Button(onClick = onInstallSelectedApk, modifier = Modifier.fillMaxWidth()) { Text(if (isAr) "متابعة إلى تأكيد Android" else "Continue to Android confirmation") }
                }
            } }
            installStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
        }
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text(if (isAr) "ابحث باسم التطبيق أو الحزمة..." else "Search app or package...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !showSystem,
                onClick = { showSystem = false },
                label = { Text(if (isAr) "تطبيقات المستخدم" else "User Apps") }
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = true },
                label = { Text(if (isAr) "الكل (مع النظام)" else "All (+System)") }
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "${filtered.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            title = if (isAr) "لا توجد تطبيقات مرئية" else "No visible apps found",
                            subtitle = if (isAr) "يتم الالتزام بقيود Package Visibility الرسمية في Android." else "Respecting official Android Package Visibility limits."
                        )
                    }
                } else {
                    items(filtered, key = { it.packageName }) { app ->
                        val iconBitmap = remember(app.packageName) {
                            runCatching { getAppIcon(app.packageName)?.toSafeBitmap(96) }.getOrNull()
                        }
                        WarmCard(
                            cornerRadius = 20.dp,
                            onClick = { detailApp = app },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap.asImageBitmap(),
                                        contentDescription = app.appName,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                                    ) {
                                        Text(app.appName.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "v${app.versionName} (${app.versionCode}) • ${HashUtils.formatFileSize(app.apkSizeBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                                PillBadge(
                                    text = if (app.isSystemApp) (if (isAr) "نظام" else "SYS") else (if (isAr) "مستخدم" else "USER"),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    detailApp?.let { app ->
        AlertDialog(
            onDismissRequest = { detailApp = null },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(26.dp),
            title = { Text(app.appName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${if (isAr) "الحزمة:" else "Package:"} ${app.packageName}", style = MaterialTheme.typography.bodySmall)
                    Text("${if (isAr) "الإصدار:" else "Version:"} ${app.versionName} (${app.versionCode})", style = MaterialTheme.typography.bodySmall)
                    Text("SDK: min ${app.minSdk} / target ${app.targetSdk}", style = MaterialTheme.typography.bodySmall)
                    Text("${if (isAr) "حجم APK:" else "APK Size:"} ${HashUtils.formatFileSize(app.apkSizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${if (isAr) "النوع:" else "Type:"} ${if (app.isSystemApp) "System" else "User"} | Debuggable: ${app.isDebuggable}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = if (isAr) "ملاحظة: لا يمكن قراءة البيانات الخاصة للتطبيقات الأخرى بسبب حماية Android Sandbox."
                        else "Note: Private app data directories remain protected by the Android Sandbox.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { onLaunchPackage(app.packageName) }) { Text(if (isAr) "فتح التطبيق" else "Launch app") }
                TextButton(onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${app.packageName}")
                    }
                    runCatching { context.startActivity(intent) }
                }) {
                    Text(if (isAr) "تفاصيل النظام" else "System Info")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        detailApp = null
                        onInspectApp(app)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text(if (isAr) "تحليل التطبيق" else "Inspect APK")
                }
            }
        )
    }
}

private fun Drawable.toSafeBitmap(sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}
