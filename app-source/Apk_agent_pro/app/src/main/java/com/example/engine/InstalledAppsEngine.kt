package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import com.example.domain.model.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Discovers installed user-launchable applications using official Android PackageManager APIs
 * while strictly respecting Package Visibility (<queries> in AndroidManifest.xml).
 */
class InstalledAppsEngine(private val context: Context) {

    suspend fun loadInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seen = mutableSetOf<String>()
        val results = mutableListOf<InstalledAppInfo>()
        for (ri in resolveInfos) {
            val pkgName = ri.activityInfo?.packageName ?: continue
            if (!seen.add(pkgName)) continue
            val pkgInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkgName, 0)
                }
            }.getOrNull() ?: continue

            val appInfo = pkgInfo.applicationInfo ?: continue
            val label = runCatching { pm.getApplicationLabel(appInfo).toString() }.getOrDefault(pkgName)
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            val sourceDir = appInfo.sourceDir ?: ""
            val apkSize = if (sourceDir.isNotEmpty()) {
                runCatching { File(sourceDir).takeIf { it.exists() && it.canRead() }?.length() ?: -1L }
                    .getOrDefault(-1L)
            } else -1L

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            results.add(
                InstalledAppInfo(
                    appName = label,
                    packageName = pkgName,
                    versionName = pkgInfo.versionName ?: "—",
                    versionCode = versionCode,
                    sourceDir = sourceDir,
                    apkSizeBytes = apkSize,
                    isSystemApp = isSystem,
                    isDebuggable = isDebuggable,
                    minSdk = appInfo.minSdkVersion,
                    targetSdk = appInfo.targetSdkVersion,
                    firstInstallTime = pkgInfo.firstInstallTime,
                    lastUpdateTime = pkgInfo.lastUpdateTime
                )
            )
        }
        results.sortedBy { it.appName.lowercase() }
    }

    fun getAppIcon(packageName: String): Drawable? {
        return runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
    }
}
