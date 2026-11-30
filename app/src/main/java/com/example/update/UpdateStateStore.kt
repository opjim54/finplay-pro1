package com.example.update

import android.content.Context
import org.json.JSONArray

/**
 * Persistent local state store for:
 * 1) Last-valid GlobalUpdateConfig fallback (used ONLY when central Firestore config is temporarily unreachable).
 * 2) Active download / install checkpoint so app minimize, process death, or restart recovers smoothly
 *    and never forgets a mandatory update or already-downloaded APK.
 */
class UpdateStateStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadFallbackGlobalConfig(): GlobalUpdateConfig {
        val apkUrl = prefs.getString(KEY_CFG_APK_URL, null)
        val verUrl = prefs.getString(KEY_CFG_VER_URL, null)
        if (apkUrl.isNullOrBlank() || verUrl.isNullOrBlank()) {
            return GlobalUpdateConfig(source = UpdateConfigSource.DEFAULT_FALLBACK)
        }
        val validApk = UpdateUrlValidator.validateHttpsUrl(apkUrl)
        val validVer = UpdateUrlValidator.validateHttpsUrl(verUrl)
        if (!validApk.isValid || !validVer.isValid) {
            return GlobalUpdateConfig(source = UpdateConfigSource.DEFAULT_FALLBACK)
        }
        return GlobalUpdateConfig(
            apkDownloadUrl = validApk.normalizedUrl,
            versionCheckUrl = validVer.normalizedUrl,
            updatedByEmail = prefs.getString(KEY_CFG_UPDATED_BY_EMAIL, "").orEmpty(),
            updatedByUid = prefs.getString(KEY_CFG_UPDATED_BY_UID, "").orEmpty(),
            updatedAtMillis = prefs.getLong(KEY_CFG_UPDATED_AT, 0L),
            configVersion = prefs.getLong(KEY_CFG_VERSION, 0L),
            source = UpdateConfigSource.LOCAL_CACHE_FALLBACK
        )
    }

    fun saveFallbackGlobalConfig(config: GlobalUpdateConfig) {
        val validApk = UpdateUrlValidator.validateHttpsUrl(config.apkDownloadUrl)
        val validVer = UpdateUrlValidator.validateHttpsUrl(config.versionCheckUrl)
        if (!validApk.isValid || !validVer.isValid) return

        prefs.edit()
            .putString(KEY_CFG_APK_URL, validApk.normalizedUrl)
            .putString(KEY_CFG_VER_URL, validVer.normalizedUrl)
            .putString(KEY_CFG_UPDATED_BY_EMAIL, config.updatedByEmail)
            .putString(KEY_CFG_UPDATED_BY_UID, config.updatedByUid)
            .putLong(KEY_CFG_UPDATED_AT, config.updatedAtMillis)
            .putLong(KEY_CFG_VERSION, config.configVersion)
            .apply()
    }

    fun saveDownloadCheckpoint(checkpoint: PersistedDownloadCheckpoint) {
        val changelogArray = JSONArray().apply {
            checkpoint.changelog.forEach { put(it) }
        }
        prefs.edit()
            .putString(KEY_DL_TARGET_VERSION, checkpoint.targetVersion)
            .putLong(KEY_DL_TARGET_CODE, checkpoint.targetVersionCode)
            .putBoolean(KEY_DL_FORCE_UPDATE, checkpoint.forceUpdate)
            .putString(KEY_DL_URL, checkpoint.downloadUrl)
            .putString(KEY_DL_SHA256, checkpoint.expectedSha256)
            .putString(KEY_DL_FILE_PATH, checkpoint.apkFilePath)
            .putLong(KEY_DL_DOWNLOADED_BYTES, checkpoint.downloadedBytes)
            .putLong(KEY_DL_TOTAL_BYTES, checkpoint.totalBytes)
            .putString(KEY_DL_STATUS, checkpoint.status)
            .putString(KEY_DL_CHANGELOG, changelogArray.toString())
            .putLong(KEY_DL_UPDATED_AT, checkpoint.updatedAtMillis)
            .apply()
    }

    fun loadDownloadCheckpoint(): PersistedDownloadCheckpoint? {
        val targetVersion = prefs.getString(KEY_DL_TARGET_VERSION, null) ?: return null
        val status = prefs.getString(KEY_DL_STATUS, null) ?: return null
        val changelogRaw = prefs.getString(KEY_DL_CHANGELOG, "[]").orEmpty()
        val changelog = runCatching {
            val arr = JSONArray(changelogRaw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }.getOrDefault(emptyList())

        return PersistedDownloadCheckpoint(
            targetVersion = targetVersion,
            targetVersionCode = prefs.getLong(KEY_DL_TARGET_CODE, 0L),
            forceUpdate = prefs.getBoolean(KEY_DL_FORCE_UPDATE, true),
            downloadUrl = prefs.getString(KEY_DL_URL, AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL).orEmpty(),
            expectedSha256 = prefs.getString(KEY_DL_SHA256, "").orEmpty(),
            apkFilePath = prefs.getString(KEY_DL_FILE_PATH, "").orEmpty(),
            downloadedBytes = prefs.getLong(KEY_DL_DOWNLOADED_BYTES, 0L),
            totalBytes = prefs.getLong(KEY_DL_TOTAL_BYTES, -1L),
            status = status,
            changelog = changelog,
            updatedAtMillis = prefs.getLong(KEY_DL_UPDATED_AT, 0L)
        )
    }

    fun clearDownloadCheckpoint() {
        prefs.edit()
            .remove(KEY_DL_TARGET_VERSION)
            .remove(KEY_DL_TARGET_CODE)
            .remove(KEY_DL_FORCE_UPDATE)
            .remove(KEY_DL_URL)
            .remove(KEY_DL_SHA256)
            .remove(KEY_DL_FILE_PATH)
            .remove(KEY_DL_DOWNLOADED_BYTES)
            .remove(KEY_DL_TOTAL_BYTES)
            .remove(KEY_DL_STATUS)
            .remove(KEY_DL_CHANGELOG)
            .remove(KEY_DL_UPDATED_AT)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "finplay_in_app_update_store"
        private const val KEY_CFG_APK_URL = "cfg_apk_url"
        private const val KEY_CFG_VER_URL = "cfg_ver_url"
        private const val KEY_CFG_UPDATED_BY_EMAIL = "cfg_updated_by_email"
        private const val KEY_CFG_UPDATED_BY_UID = "cfg_updated_by_uid"
        private const val KEY_CFG_UPDATED_AT = "cfg_updated_at"
        private const val KEY_CFG_VERSION = "cfg_version"

        private const val KEY_DL_TARGET_VERSION = "dl_target_version"
        private const val KEY_DL_TARGET_CODE = "dl_target_code"
        private const val KEY_DL_FORCE_UPDATE = "dl_force_update"
        private const val KEY_DL_URL = "dl_url"
        private const val KEY_DL_SHA256 = "dl_sha256"
        private const val KEY_DL_FILE_PATH = "dl_file_path"
        private const val KEY_DL_DOWNLOADED_BYTES = "dl_downloaded_bytes"
        private const val KEY_DL_TOTAL_BYTES = "dl_total_bytes"
        private const val KEY_DL_STATUS = "dl_status"
        private const val KEY_DL_CHANGELOG = "dl_changelog"
        private const val KEY_DL_UPDATED_AT = "dl_updated_at"

        const val STATUS_DOWNLOADING = "DOWNLOADING"
        const val STATUS_PAUSED = "PAUSED"
        const val STATUS_FAILED = "FAILED"
        const val STATUS_COMPLETED = "COMPLETED"
    }
}
