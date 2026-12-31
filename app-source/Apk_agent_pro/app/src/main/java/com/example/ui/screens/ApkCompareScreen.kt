package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.HashUtils
import com.example.engine.ApkCompareResult
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SubScreenHeader
import com.example.ui.components.WarmCard
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun ApkCompareScreen(
    language: AppLanguage,
    activeTargetName: String,
    hasActiveArchive: Boolean,
    isComparing: Boolean,
    compareResult: ApkCompareResult?,
    onBack: () -> Unit,
    onPickSecondArchive: () -> Unit,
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
            title = if (isAr) "مقارنة إصدارين من APK" else "Compare Two APK Versions",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                WarmCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${if (isAr) "الأرشيف الأساسي:" else "Base Archive:"} $activeTargetName",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "SIGNATURE_ACTION: PRESERVED_ORIGINAL (comparison never modifies or resigns either APK).",
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isComparing) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.secondary)
                        } else {
                            Button(
                                onClick = onPickSecondArchive,
                                enabled = hasActiveArchive,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isAr) "اختيار ملف APK / ZIP الثاني للمقارنة" else "Pick Second APK / ZIP to Compare")
                            }
                        }
                    }
                }
            }

            if (compareResult == null) {
                item {
                    EmptyStatePanel(
                        title = if (isAr) "اختر ملفاً للمقارنة" else "Ready to compare",
                        subtitle = if (hasActiveArchive) {
                            if (isAr) "اختر إصداراً ثانياً لعرض الملفات المضافة والمحذوفة والمعدّلة بدقة."
                            else "Pick a second archive to inspect added, removed, and modified entries."
                        } else {
                            if (isAr) "استورد أو اختر تطبيقاً أساسياً من الصفحة الرئيسية أولاً."
                            else "First pick or import a base APK from the Home screen."
                        }
                    )
                }
            } else {
                item {
                    WarmCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = compareResult.toSummaryText(),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                            Text(
                                text = "Base: ${HashUtils.formatFileSize(compareResult.leftSizeBytes)} (${compareResult.leftSha256.take(14)}…)\nTarget: ${HashUtils.formatFileSize(compareResult.rightSizeBytes)} (${compareResult.rightSha256.take(14)}…)",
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
