package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.security.MessageDigest

data class ApkIdentityReport(val packageName: String? = null, val versionName: String? = null, val versionCode: Long? = null, val apkSha256: String? = null, val signerSha256: String? = null, val error: String? = null)

class ApkInstallLaunchEngine(private val context: Context) {
    fun inspect(uri: Uri): ApkIdentityReport {
        return try {
            val file = java.io.File.createTempFile("apk-inspect-", ".apk", context.cacheDir)
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return ApkIdentityReport(error = "Unable to read selected APK URI")
                input.use { source -> file.outputStream().use { target -> source.copyTo(target) } }
                val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
                val info = (if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong())) else context.packageManager.getPackageArchiveInfo(file.absolutePath, flags))
                    ?: return ApkIdentityReport(error = "Android could not parse this APK")
                val signer = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray() else info.signatures?.firstOrNull()?.toByteArray()
                val version = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                ApkIdentityReport(info.packageName, info.versionName, version, sha256(file), signer?.let(::sha256))
            } finally { file.delete() }
        } catch (error: Exception) {
            ApkIdentityReport(error = "APK inspection failed: ${error.javaClass.simpleName}: ${error.message ?: "no detail"}")
        }
    }

    fun createInstallIntent(uri: Uri): Intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        putExtra(Intent.EXTRA_RETURN_RESULT, true)
    }

    fun launch(packageName: String): String {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return "No launchable activity is visible for $packageName"
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            "Launch intent dispatched for $packageName"
        } catch (error: Exception) {
            "Launch failed for $packageName: ${error.javaClass.simpleName}: ${error.message ?: "no detail"}"
        }
    }

    private fun sha256(file: java.io.File): String = file.inputStream().use { input ->
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        while (true) { val count = input.read(buffer); if (count < 0) break; md.update(buffer, 0, count) }
        md.digest().joinToString("") { "%02x".format(it) }
    }
    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}