package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class ApkVerificationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
    val archivePackageName: String? = null,
    val archiveVersionName: String? = null,
    val computedSha256: String? = null
)

/**
 * Verifies downloaded APK integrity before installation:
 * - File exists & meets minimum valid APK size
 * - Valid ZIP/APK magic header (PK\x03\x04)
 * - Optional SHA-256 digest match (when server supplies `sha256` / `checksum`)
 * - Android PackageManager archive parse succeeds & matches our application's packageName
 */
object ApkIntegrityVerifier {

    private const val MIN_APK_SIZE_BYTES = 1024L
    private val ZIP_LOCAL_FILE_HEADER = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun hasValidZipMagicHeader(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 4L) return false
        val header = ByteArray(4)
        val bytesRead = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        return bytesRead == 4 && header.contentEquals(ZIP_LOCAL_FILE_HEADER)
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha256: String = "",
        requirePackageManagerCheck: Boolean = true
    ): ApkVerificationResult {
        if (!apkFile.exists() || !apkFile.isFile) {
            return ApkVerificationResult(false, "Downloaded APK file is missing.")
        }
        if (apkFile.length() < MIN_APK_SIZE_BYTES) {
            return ApkVerificationResult(
                false,
                "Downloaded file is too small (${apkFile.length()} bytes) and appears truncated or invalid."
            )
        }
        if (!hasValidZipMagicHeader(apkFile)) {
            return ApkVerificationResult(
                false,
                "Downloaded file is not a valid APK package (corrupted or HTML error response)."
            )
        }

        val cleanExpectedHash = expectedSha256.trim().lowercase()
        var computedHash: String? = null
        if (cleanExpectedHash.isNotEmpty()) {
            computedHash = runCatching { computeSha256(apkFile) }.getOrNull()
            if (computedHash == null || !computedHash.equals(cleanExpectedHash, ignoreCase = true)) {
                return ApkVerificationResult(
                    isValid = false,
                    errorMessage = "APK security checksum mismatch. Download may be corrupted or tampered with.",
                    computedSha256 = computedHash
                )
            }
        }

        if (!requirePackageManagerCheck) {
            return ApkVerificationResult(
                isValid = true,
                archivePackageName = context.packageName,
                computedSha256 = computedHash
            )
        }

        val archiveInfo = runCatching {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()

        if (archiveInfo == null) {
            return ApkVerificationResult(
                isValid = false,
                errorMessage = "Android could not parse the downloaded APK package. Please retry downloading.",
                computedSha256 = computedHash
            )
        }

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult(
                isValid = false,
                errorMessage = "Package mismatch: downloaded APK belongs to '${archiveInfo.packageName}' instead of '${context.packageName}'.",
                archivePackageName = archiveInfo.packageName,
                archiveVersionName = archiveInfo.versionName,
                computedSha256 = computedHash
            )
        }

        return ApkVerificationResult(
            isValid = true,
            archivePackageName = archiveInfo.packageName,
            archiveVersionName = archiveInfo.versionName,
            computedSha256 = computedHash
        )
    }
}

/**
 * Manages app-private APK update storage, FileProvider content URIs (never `file://`),
 * Unknown Sources install permission flow, and official Android package installer intents.
 */
object ApkInstallerHelper {

    private const val UPDATES_SUBDIR = "app_updates"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    fun getUpdatesDirectory(context: Context): File {
        return File(context.filesDir, UPDATES_SUBDIR).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getTargetApkFile(context: Context, versionName: String): File {
        val safeSlug = versionName.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "latest" }
        return File(getUpdatesDirectory(context), "finplay_update_$safeSlug.apk")
    }

    fun getPartFile(finalApkFile: File): File {
        return File(finalApkFile.parentFile, "${finalApkFile.name}.part")
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun createInstallApkIntent(context: Context, apkFile: File): Intent {
        val authority = "${context.packageName}.fileprovider"
        val contentUri: Uri = FileProvider.getUriForFile(context, authority, apkFile)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun cleanupObsoleteApks(context: Context, keepFileName: String? = null) {
        runCatching {
            val dir = getUpdatesDirectory(context)
            dir.listFiles()?.forEach { file ->
                if (keepFileName == null || file.name != keepFileName) {
                    file.delete()
                }
            }
        }
    }
}
