package com.example.update

import java.net.URI

data class UrlValidationResult(
    val isValid: Boolean,
    val normalizedUrl: String = "",
    val errorMessage: String? = null
)

/**
 * Strict HTTPS URL validator & priority resolver shared across Admin Panel validation,
 * Firestore repository writes, and runtime update checks/downloads.
 */
object UpdateUrlValidator {

    private val SAFE_HTTPS_REGEX = Regex(
        "^https://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(:[0-9]{1,5})?(/.*)?$"
    )
    private val IPV4_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    fun validateHttpsUrl(rawUrl: String, fieldLabel: String = "URL"): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel cannot be empty.")
        }
        if (trimmed.length > AppUpdateDefaults.MAX_URL_LENGTH) {
            return UrlValidationResult(
                false,
                errorMessage = "$fieldLabel exceeds maximum length (${AppUpdateDefaults.MAX_URL_LENGTH} chars)."
            )
        }
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel must not contain spaces or control characters.")
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel is malformed.")
        }

        if (!"https".equals(uri.scheme, ignoreCase = true)) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel must use HTTPS (https://).")
        }
        if (!uri.userInfo.isNullOrEmpty()) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel must not contain embedded credentials.")
        }

        val host = uri.host?.lowercase()
        if (host.isNullOrBlank()) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel must include a valid domain host.")
        }
        if (isDisallowedHost(host)) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel cannot target localhost or private network addresses.")
        }
        if (uri.port != -1 && (uri.port !in 1..65535)) {
            return UrlValidationResult(false, errorMessage = "$fieldLabel specifies an invalid port.")
        }

        // Normalize scheme & host casing to align with Firestore regex
        val normalized = trimmed.replaceFirst(Regex("^https://", RegexOption.IGNORE_CASE), "https://")
        if (!SAFE_HTTPS_REGEX.matches(normalized)) {
            return UrlValidationResult(
                false,
                errorMessage = "$fieldLabel must be a valid public HTTPS URL (e.g., https://example.com/app.apk)."
            )
        }

        return UrlValidationResult(isValid = true, normalizedUrl = normalized)
    }

    private fun isDisallowedHost(host: String): Boolean {
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.contains(":") ||
            host.startsWith(".") ||
            host.endsWith(".") ||
            host.contains("..")
        ) {
            return true
        }
        if (IPV4_REGEX.matches(host)) {
            val parts = host.split(".").mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return true
            val a = parts[0]
            val b = parts[1]
            // Reject loopback, private RFC1918, link-local, metadata, and raw IP hosts
            if (a == 0 || a == 10 || a == 127 ||
                (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168)
            ) {
                return true
            }
            return true // Require DNS domain names with valid TLD
        }
        return false
    }

    /**
     * Authoritative Version Check URL priority:
     * 1. Globally configured Admin Panel Version Check URL (if valid HTTPS)
     * 2. Original Default Version Check URL
     */
    fun resolveVersionCheckUrl(config: GlobalUpdateConfig?): String {
        val adminUrl = config?.versionCheckUrl.orEmpty()
        val adminCheck = validateHttpsUrl(adminUrl, "Version Check URL")
        return if (adminCheck.isValid) adminCheck.normalizedUrl else AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL
    }

    /**
     * Authoritative APK Download URL priority:
     * 1. Globally configured Admin Panel APK Download URL (takes highest priority!)
     * 2. downloadUrl supplied by version.json (fallback if Admin APK URL unavailable)
     * 3. Original Default APK Download URL (final fallback)
     */
    fun resolveApkDownloadUrl(
        config: GlobalUpdateConfig?,
        remoteVersion: RemoteVersionInfo?
    ): String {
        val adminCheck = validateHttpsUrl(config?.apkDownloadUrl.orEmpty(), "APK Download URL")
        if (adminCheck.isValid) {
            return adminCheck.normalizedUrl
        }
        val jsonCheck = validateHttpsUrl(remoteVersion?.downloadUrl.orEmpty(), "JSON Download URL")
        if (jsonCheck.isValid) {
            return jsonCheck.normalizedUrl
        }
        return AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL
    }
}
