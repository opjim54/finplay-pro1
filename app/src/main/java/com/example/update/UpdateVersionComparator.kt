package com.example.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dynamic installed version reader, semantic version comparator, and defensive version.json parser.
 * Never hardcodes the app version — reads directly from PackageManager at runtime.
 */
object UpdateVersionComparator {

    fun readInstalledAppVersion(context: Context): InstalledAppVersion {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val versionName = pkgInfo.versionName?.trim().orEmpty().ifBlank { BuildConfig.VERSION_NAME }
            val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
            InstalledAppVersion(versionName = versionName, versionCode = versionCode)
        }.getOrElse {
            InstalledAppVersion(
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE.toLong()
            )
        }
    }

    /**
     * Compares two semantic version strings (e.g., "1.0", "1.10.2", "v2.0.0-rc.1").
     * Returns > 0 if v1 > v2, < 0 if v1 < v2, 0 if equal.
     */
    fun compareSemanticVersions(v1: String, v2: String): Int {
        val parsed1 = parseSemVer(v1)
        val parsed2 = parseSemVer(v2)

        val maxCore = maxOf(parsed1.core.size, parsed2.core.size)
        for (i in 0 until maxCore) {
            val a = parsed1.core.getOrElse(i) { 0L }
            val b = parsed2.core.getOrElse(i) { 0L }
            if (a != b) return a.compareTo(b)
        }

        // Release version > pre-release version (e.g. 2.0.0 > 2.0.0-beta.1)
        val pre1 = parsed1.preRelease
        val pre2 = parsed2.preRelease
        if (pre1.isEmpty() && pre2.isEmpty()) return 0
        if (pre1.isEmpty()) return 1
        if (pre2.isEmpty()) return -1

        val maxPre = maxOf(pre1.size, pre2.size)
        for (i in 0 until maxPre) {
            val p1 = pre1.getOrNull(i) ?: return -1
            val p2 = pre2.getOrNull(i) ?: return 1
            val n1 = p1.toLongOrNull()
            val n2 = p2.toLongOrNull()
            val cmp = when {
                n1 != null && n2 != null -> n1.compareTo(n2)
                n1 != null -> -1
                n2 != null -> 1
                else -> p1.compareTo(p2, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    /**
     * Determines whether a remote release is strictly newer than the installed application.
     * - If latest > installed -> true
     * - If identical -> false
     * - If installed > latest -> false (never prompts downgrade!)
     */
    fun isUpdateAvailable(installed: InstalledAppVersion, remote: RemoteVersionInfo): Boolean {
        val remoteVer = remote.latestVersion.trim()
        val installedVer = installed.versionName.trim()

        if (remoteVer.isNotEmpty() && installedVer.isNotEmpty()) {
            val semCmp = compareSemanticVersions(remoteVer, installedVer)
            if (semCmp > 0) return true
            if (semCmp < 0) return false
            // Same semantic version name: check versionCode if server provided a positive versionCode
            if (remote.latestVersionCode > 0L && installed.versionCode > 0L) {
                return remote.latestVersionCode > installed.versionCode
            }
            return false
        }

        if (remote.latestVersionCode > 0L && installed.versionCode > 0L) {
            return remote.latestVersionCode > installed.versionCode
        }
        return false
    }

    /**
     * Verifies whether the currently installed app has reached or exceeded the target update version.
     */
    fun isInstalledAtLeastTarget(
        installed: InstalledAppVersion,
        targetVersion: String,
        targetVersionCode: Long = 0L
    ): Boolean {
        val cleanTarget = targetVersion.trim()
        if (cleanTarget.isNotEmpty() && installed.versionName.isNotBlank()) {
            val cmp = compareSemanticVersions(installed.versionName, cleanTarget)
            if (cmp > 0) return true
            if (cmp < 0) return false
            return targetVersionCode <= 0L || installed.versionCode >= targetVersionCode
        }
        return targetVersionCode > 0L && installed.versionCode >= targetVersionCode
    }

    /**
     * Parses remote version JSON defensively.
     * Supports flexible keys while defaulting `forceUpdate` to `true` when omitted (safety default).
     */
    fun parseVersionJson(rawJson: String): Result<RemoteVersionInfo> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Empty version response from server." }
        val root = JSONObject(trimmed)

        val latestVersion = listOf("latestVersion", "version", "versionName", "latest_version")
            .firstNotNullOfOrNull { key ->
                root.optString(key, "").trim().takeIf { it.isNotEmpty() && !root.isNull(key) }
            }.orEmpty()

        val latestVersionCode = listOf("versionCode", "latestVersionCode", "version_code", "buildNumber")
            .firstNotNullOfOrNull { key ->
                if (root.has(key) && !root.isNull(key)) root.optLong(key, 0L).takeIf { it > 0L } else null
            } ?: 0L

        require(latestVersion.isNotEmpty() || latestVersionCode > 0L) {
            "Version JSON is missing 'latestVersion' and 'versionCode'."
        }

        // CRITICAL: Default forceUpdate to true if missing from version JSON!
        val forceUpdate = when {
            root.has("forceUpdate") && !root.isNull("forceUpdate") -> parseFlexibleBoolean(root.get("forceUpdate"), default = true)
            root.has("force_update") && !root.isNull("force_update") -> parseFlexibleBoolean(root.get("force_update"), default = true)
            root.has("mandatory") && !root.isNull("mandatory") -> parseFlexibleBoolean(root.get("mandatory"), default = true)
            else -> true
        }

        val changelog = parseChangelog(root)
        val downloadUrl = listOf("downloadUrl", "apkUrl", "apk_url", "download_url", "url")
            .firstNotNullOfOrNull { key ->
                root.optString(key, "").trim().takeIf { it.isNotEmpty() && !root.isNull(key) }
            }.orEmpty()

        val sha256 = listOf("sha256", "checksum", "apkSha256", "sha256Checksum")
            .firstNotNullOfOrNull { key ->
                root.optString(key, "").trim().takeIf { it.isNotEmpty() && !root.isNull(key) }
            }.orEmpty()

        val fileSizeBytes = listOf("fileSizeBytes", "sizeBytes", "apkSize")
            .firstNotNullOfOrNull { key ->
                if (root.has(key) && !root.isNull(key)) root.optLong(key, -1L).takeIf { it > 0L } else null
            } ?: -1L

        val releaseDate = listOf("releaseDate", "updatedAt", "date")
            .firstNotNullOfOrNull { key ->
                root.optString(key, "").trim().takeIf { it.isNotEmpty() && !root.isNull(key) }
            }.orEmpty()

        RemoteVersionInfo(
            latestVersion = latestVersion.ifBlank { latestVersionCode.toString() },
            latestVersionCode = latestVersionCode,
            forceUpdate = forceUpdate,
            changelog = changelog,
            downloadUrl = downloadUrl,
            sha256 = sha256,
            fileSizeBytes = fileSizeBytes,
            releaseDate = releaseDate
        )
    }

    private fun parseFlexibleBoolean(raw: Any?, default: Boolean): Boolean = when (raw) {
        is Boolean -> raw
        is Number -> raw.toInt() != 0
        is String -> when (raw.trim().lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> default
        }
        else -> default
    }

    private fun parseChangelog(root: JSONObject): List<String> {
        val keys = listOf("changelog", "whatsNew", "whats_new", "releaseNotes", "release_notes", "notes")
        for (key in keys) {
            if (!root.has(key) || root.isNull(key)) continue
            val value = root.get(key)
            when (value) {
                is JSONArray -> {
                    val items = buildList {
                        for (i in 0 until value.length()) {
                            val line = value.optString(i, "").trim()
                            if (line.isNotEmpty()) add(line)
                        }
                    }
                    if (items.isNotEmpty()) return items
                }
                is String -> {
                    val items = value.split("\n", "•", ";")
                        .map { it.trim().removePrefix("-").removePrefix("*").trim() }
                        .filter { it.isNotEmpty() }
                    if (items.isNotEmpty()) return items
                }
            }
        }
        return emptyList()
    }

    private data class ParsedSemVer(
        val core: List<Long>,
        val preRelease: List<String>
    )

    private fun parseSemVer(raw: String): ParsedSemVer {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("+") // Strip build metadata per SemVer 2.0.0
        val dashIdx = cleaned.indexOf('-')
        val coreStr = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val preStr = if (dashIdx >= 0) cleaned.substring(dashIdx + 1) else ""

        val core = coreStr.split(".")
            .map { seg ->
                val digits = seg.takeWhile { it.isDigit() }
                digits.toLongOrNull() ?: 0L
            }
            .ifEmpty { listOf(0L) }

        val pre = if (preStr.isBlank()) emptyList() else preStr.split(".").filter { it.isNotBlank() }
        return ParsedSemVer(core = core, preRelease = pre)
    }
}
