package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BackupEntity
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun BackupsScreen(
    language: AppLanguage,
    backups: List<BackupEntity>,
    onBack: () -> Unit,
    onRestore: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val isAr = language == AppLanguage.ARABIC

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        SubScreenHeader(
            title = if (isAr) "النسخ الاحتياطية والاسترجاع" else "Backups & Restore",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (backups.isEmpty()) {
                item {
                    EmptyStatePanel(
                        title = if (isAr) "لا توجد نسخ احتياطية بعد" else "No backups yet",
                        subtitle = if (isAr) "يتم إنشاء نسخة احتياطية تلقائياً قبل أي تعديل أو حذف أو تطبيق Patch."
                        else "Automatic backups are created before every edit, delete, or patch."
                    )
                }
            } else {
                items(backups, key = { it.id }) { bk ->
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(bk.originalPath, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                Button(
                                    onClick = { onRestore(bk.id) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                                ) {
                                    Text(if (isAr) "استرجاع" else "Restore")
                                }
                            }
                            Text(bk.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "SHA-256: ${bk.originalSha256.take(28)}…",
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
