package com.example.update

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties

object AppUpdateDefaults {
    const val DEFAULT_APK_DOWNLOAD_URL = "https://jtblion.top/app/app.apk"
    const val DEFAULT_VERSION_CHECK_URL = "https://jtblion.top/app/version.json"
    const val EXTRA_OPEN_UPDATE_INSTALLER = "com.example.update.EXTRA_OPEN_UPDATE_INSTALLER"
    const val MAX_URL_LENGTH = 512
}

/**
 * Complete 12-state lifecycle machine for the FinPlay Pro In-App Update System.
 */
enum class AppUpdateState {
    IDLE,
    FETCHING_CONFIG,
    CHECKING_UPDATE,
    NO_UPDATE,
    UPDATE_AVAILABLE,
    MANDATORY_UPDATE_REQUIRED,
    DOWNLOADING,
    DOWNLOAD_PAUSED,
    DOWNLOAD_FAILED,
    DOWNLOAD_COMPLETED,
    INSTALL_PERMISSION_REQUIRED,
    INSTALL_PENDING,
    INSTALL_COMPLETED
}

enum class UpdateConfigSource {
    CLOUD_LIVE,
    LOCAL_CACHE_FALLBACK,
    DEFAULT_FALLBACK
}

@Keep
@IgnoreExtraProperties
data class GlobalUpdateConfig(
    val apkDownloadUrl: String = AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL,
    val versionCheckUrl: String = AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL,
    val updatedByEmail: String = "",
    val updatedByUid: String = "",
    val updatedAtMillis: Long = 0L,
    val configVersion: Long = 0L,
    val source: UpdateConfigSource = UpdateConfigSource.DEFAULT_FALLBACK
)

@Keep
@IgnoreExtraProperties
data class UpdateConfigHistoryEntry(
    val id: String = "",
    val apkDownloadUrl: String = "",
    val versionCheckUrl: String = "",
    val previousApkDownloadUrl: String = "",
    val previousVersionCheckUrl: String = "",
    val adminEmail: String = "",
    val adminUid: String = "",
    val changedAtMillis: Long = 0L
)

data class InstalledAppVersion(
    val versionName: String,
    val versionCode: Long
)

data class RemoteVersionInfo(
    val latestVersion: String,
    val latestVersionCode: Long = 0L,
    val forceUpdate: Boolean = true,
    val changelog: List<String> = emptyList(),
    val downloadUrl: String = "",
    val sha256: String = "",
    val fileSizeBytes: Long = -1L,
    val releaseDate: String = ""
)

data class UpdateDownloadProgress(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val progressPercent: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val filePath: String = "",
    val targetVersion: String = "",
    val statusMessage: String = ""
) {
    val isIndeterminate: Boolean
        get() = totalBytes <= 0L && downloadedBytes > 0L
}

data class PersistedDownloadCheckpoint(
    val targetVersion: String,
    val targetVersionCode: Long,
    val forceUpdate: Boolean,
    val downloadUrl: String,
    val expectedSha256: String,
    val apkFilePath: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val status: String, // DOWNLOADING, PAUSED, FAILED, COMPLETED
    val changelog: List<String>,
    val updatedAtMillis: Long
)

data class AppUpdateUiState(
    val state: AppUpdateState = AppUpdateState.IDLE,
    val installedVersion: InstalledAppVersion = InstalledAppVersion("1.0", 1L),
    val globalConfig: GlobalUpdateConfig = GlobalUpdateConfig(),
    val remoteVersion: RemoteVersionInfo? = null,
    val effectiveDownloadUrl: String = AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL,
    val progress: UpdateDownloadProgress = UpdateDownloadProgress(),
    val errorMessage: String? = null,
    val optionalDismissed: Boolean = false,
    val autoInstallTriggeredForVersion: String? = null
) {
    val isForceUpdate: Boolean
        get() = remoteVersion?.forceUpdate ?: true

    val isOverlayVisible: Boolean
        get() = when (state) {
            AppUpdateState.MANDATORY_UPDATE_REQUIRED,
            AppUpdateState.DOWNLOADING,
            AppUpdateState.DOWNLOAD_PAUSED,
            AppUpdateState.DOWNLOAD_FAILED,
            AppUpdateState.DOWNLOAD_COMPLETED,
            AppUpdateState.INSTALL_PERMISSION_REQUIRED,
            AppUpdateState.INSTALL_PENDING -> true
            AppUpdateState.UPDATE_AVAILABLE -> !optionalDismissed
            else -> false
        }

    val isMandatoryLockActive: Boolean
        get() = isOverlayVisible && isForceUpdate
}
