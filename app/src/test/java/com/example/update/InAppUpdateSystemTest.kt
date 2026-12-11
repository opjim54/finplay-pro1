package com.example.update

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InAppUpdateSystemTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        UpdateStateStore(context).clearDownloadCheckpoint()
        ApkInstallerHelper.cleanupObsoleteApks(context)
    }

    @Test
    fun versionComparison_handlesNewerIdenticalAndOlderInstalledVersions() {
        val installed = InstalledAppVersion("2.0.0", 20L)

        // Newer semantic version -> update available
        assertTrue(
            UpdateVersionComparator.isUpdateAvailable(
                installed,
                RemoteVersionInfo(latestVersion = "2.1.0", latestVersionCode = 21L)
            )
        )
        assertTrue(
            UpdateVersionComparator.isUpdateAvailable(
                InstalledAppVersion("1.9.9", 19L),
                RemoteVersionInfo(latestVersion = "1.10.0")
            )
        )

        // Identical version -> NO update
        assertFalse(
            UpdateVersionComparator.isUpdateAvailable(
                installed,
                RemoteVersionInfo(latestVersion = "2.0.0", latestVersionCode = 20L)
            )
        )

        // Same versionName, higher versionCode -> update available
        assertTrue(
            UpdateVersionComparator.isUpdateAvailable(
                installed,
                RemoteVersionInfo(latestVersion = "2.0.0", latestVersionCode = 21L)
            )
        )

        // Installed version NEWER than server -> NO update (never prompt downgrade)
        assertFalse(
            UpdateVersionComparator.isUpdateAvailable(
                InstalledAppVersion("3.0.0", 30L),
                RemoteVersionInfo(latestVersion = "2.9.9", latestVersionCode = 29L)
            )
        )
    }

    @Test
    fun versionJsonParser_supportsForceUpdateTrueFalseAndDefaultsMissingToTrue() {
        val forceTrueJson = """
            {
              "latestVersion": "2.0.0",
              "versionCode": 2,
              "forceUpdate": true,
              "changelog": ["Security patch", "Faster WarLand sync"],
              "downloadUrl": "https://cdn.example.com/finplay-2.0.apk",
              "sha256": "abcdef0123456789"
            }
        """.trimIndent()

        val parsedForce = UpdateVersionComparator.parseVersionJson(forceTrueJson).getOrThrow()
        assertEquals("2.0.0", parsedForce.latestVersion)
        assertEquals(2L, parsedForce.latestVersionCode)
        assertTrue(parsedForce.forceUpdate)
        assertEquals(2, parsedForce.changelog.size)
        assertEquals("https://cdn.example.com/finplay-2.0.apk", parsedForce.downloadUrl)
        assertEquals("abcdef0123456789", parsedForce.sha256)

        val optionalJson = """{"latestVersion": "2.0.1", "forceUpdate": false, "changelog": "Bug fixes\nUI polish"}"""
        val parsedOptional = UpdateVersionComparator.parseVersionJson(optionalJson).getOrThrow()
        assertFalse(parsedOptional.forceUpdate)
        assertEquals(listOf("Bug fixes", "UI polish"), parsedOptional.changelog)

        // CRITICAL: Missing forceUpdate field MUST default to true
        val missingForceJson = """{"latestVersion": "2.2.0"}"""
        val parsedDefaultForce = UpdateVersionComparator.parseVersionJson(missingForceJson).getOrThrow()
        assertTrue(parsedDefaultForce.forceUpdate)

        // Invalid / malformed JSON fails gracefully instead of throwing uncaught crash
        assertTrue(UpdateVersionComparator.parseVersionJson("{broken json").isFailure)
        assertTrue(UpdateVersionComparator.parseVersionJson("{}").isFailure)
    }

    @Test
    fun urlValidator_acceptsValidHttpsAndRejectsHttpLocalhostPrivateAndMalformedUrls() {
        assertTrue(UpdateUrlValidator.validateHttpsUrl(AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL).isValid)
        assertTrue(UpdateUrlValidator.validateHttpsUrl(AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL).isValid)
        assertTrue(UpdateUrlValidator.validateHttpsUrl("https://cdn.my-domain.com:8443/releases/app-v2.apk").isValid)

        // Reject HTTP, localhost, private IP, credentials, spaces, javascript
        assertFalse(UpdateUrlValidator.validateHttpsUrl("http://jtblion.top/app/app.apk").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("https://localhost/app.apk").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("https://127.0.0.1/app.apk").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("https://192.168.1.10/app.apk").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("https://10.0.0.5/app.apk").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("https://user:pass@jtblion.top/app.apk").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("javascript:alert(1)").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("not a url").isValid)
        assertFalse(UpdateUrlValidator.validateHttpsUrl("").isValid)
    }

    @Test
    fun urlPriority_adminApkUrlOverridesJsonDownloadUrlAndFallsBackCleanly() {
        val remoteWithUrl = RemoteVersionInfo(
            latestVersion = "2.0.0",
            downloadUrl = "https://json-mirror.example.com/app.apk"
        )

        // Priority 1: Admin Panel APK Download URL wins over JSON downloadUrl
        val adminConfig = GlobalUpdateConfig(
            apkDownloadUrl = "https://admin-cdn.example.com/custom.apk",
            versionCheckUrl = "https://admin-cdn.example.com/version.json"
        )
        assertEquals(
            "https://admin-cdn.example.com/custom.apk",
            UpdateUrlValidator.resolveApkDownloadUrl(adminConfig, remoteWithUrl)
        )
        assertEquals(
            "https://admin-cdn.example.com/version.json",
            UpdateUrlValidator.resolveVersionCheckUrl(adminConfig)
        )

        // Priority 2: If Admin APK URL is blank/invalid, fallback to JSON downloadUrl
        val emptyAdminApkConfig = GlobalUpdateConfig(apkDownloadUrl = "", versionCheckUrl = "")
        assertEquals(
            "https://json-mirror.example.com/app.apk",
            UpdateUrlValidator.resolveApkDownloadUrl(emptyAdminApkConfig, remoteWithUrl)
        )

        // Priority 3: If neither Admin nor JSON URL is valid, fallback to original default URL
        val remoteNoUrl = RemoteVersionInfo(latestVersion = "2.0.0", downloadUrl = "http://invalid-http.com/a.apk")
        assertEquals(
            AppUpdateDefaults.DEFAULT_APK_DOWNLOAD_URL,
            UpdateUrlValidator.resolveApkDownloadUrl(emptyAdminApkConfig, remoteNoUrl)
        )
        assertEquals(
            AppUpdateDefaults.DEFAULT_VERSION_CHECK_URL,
            UpdateUrlValidator.resolveVersionCheckUrl(emptyAdminApkConfig)
        )
    }

    @Test
    fun mandatoryLockState_enforcesNonDismissibleOverlayForForceUpdates() {
        val mandatoryState = AppUpdateUiState(
            state = AppUpdateState.MANDATORY_UPDATE_REQUIRED,
            remoteVersion = RemoteVersionInfo(latestVersion = "2.0.0", forceUpdate = true),
            optionalDismissed = true // Must still stay visible & locked when forceUpdate == true!
        )
        assertTrue(mandatoryState.isOverlayVisible)
        assertTrue(mandatoryState.isMandatoryLockActive)

        val optionalState = AppUpdateUiState(
            state = AppUpdateState.UPDATE_AVAILABLE,
            remoteVersion = RemoteVersionInfo(latestVersion = "2.0.0", forceUpdate = false),
            optionalDismissed = false
        )
        assertTrue(optionalState.isOverlayVisible)
        assertFalse(optionalState.isMandatoryLockActive)

        val dismissedOptional = optionalState.copy(optionalDismissed = true)
        assertFalse(dismissedOptional.isOverlayVisible)
    }

    @Test
    fun updateStateStore_persistsAndRecoversDownloadCheckpointAndFallbackConfig() {
        val store = UpdateStateStore(context)
        val cfg = GlobalUpdateConfig(
            apkDownloadUrl = "https://cdn.finplay.top/v3/app.apk",
            versionCheckUrl = "https://cdn.finplay.top/v3/version.json",
            updatedByEmail = "admin@example.com",
            configVersion = 4L,
            source = UpdateConfigSource.CLOUD_LIVE
        )
        store.saveFallbackGlobalConfig(cfg)
        val loadedCfg = store.loadFallbackGlobalConfig()
        assertEquals(cfg.apkDownloadUrl, loadedCfg.apkDownloadUrl)
        assertEquals(cfg.versionCheckUrl, loadedCfg.versionCheckUrl)
        assertEquals(UpdateConfigSource.LOCAL_CACHE_FALLBACK, loadedCfg.source)

        val checkpoint = PersistedDownloadCheckpoint(
            targetVersion = "3.0.0",
            targetVersionCode = 30L,
            forceUpdate = true,
            downloadUrl = cfg.apkDownloadUrl,
            expectedSha256 = "deadbeef",
            apkFilePath = "/tmp/finplay_update_3.0.0.apk",
            downloadedBytes = 10_485_760L,
            totalBytes = 20_971_520L,
            status = UpdateStateStore.STATUS_PAUSED,
            changelog = listOf("Major upgrade"),
            updatedAtMillis = 1_750_000_000_000L
        )
        store.saveDownloadCheckpoint(checkpoint)

        val restored = store.loadDownloadCheckpoint()
        assertNotNull(restored)
        assertEquals("3.0.0", restored!!.targetVersion)
        assertEquals(10_485_760L, restored.downloadedBytes)
        assertEquals(UpdateStateStore.STATUS_PAUSED, restored.status)
        assertTrue(restored.forceUpdate)

        store.clearDownloadCheckpoint()
        assertNull(store.loadDownloadCheckpoint())
    }

    @Test
    fun apkIntegrityVerifier_rejectsCorruptHtmlOrEmptyFilesAndValidatesSha256() {
        val dir = ApkInstallerHelper.getUpdatesDirectory(context)

        // 1. Corrupt HTML error page disguised as .apk -> MUST be rejected
        val htmlFakeApk = File(dir, "fake_html.apk")
        htmlFakeApk.writeText("<html><body>404 Not Found</body></html>".repeat(80))
        val htmlRes = ApkIntegrityVerifier.verifyDownloadedApk(context, htmlFakeApk, requirePackageManagerCheck = false)
        assertFalse(htmlRes.isValid)

        // 2. Valid ZIP/PK header + matching SHA-256 passes pre-PM integrity check, mismatched SHA-256 fails
        val zipLikeFile = File(dir, "valid_header.apk")
        val bytes = ByteArray(2048)
        bytes[0] = 0x50
        bytes[1] = 0x4B
        bytes[2] = 0x03
        bytes[3] = 0x04
        zipLikeFile.writeBytes(bytes)

        val actualSha = ApkIntegrityVerifier.computeSha256(zipLikeFile)
        val goodShaRes = ApkIntegrityVerifier.verifyDownloadedApk(
            context = context,
            apkFile = zipLikeFile,
            expectedSha256 = actualSha,
            requirePackageManagerCheck = false
        )
        assertTrue(goodShaRes.isValid)

        val badShaRes = ApkIntegrityVerifier.verifyDownloadedApk(
            context = context,
            apkFile = zipLikeFile,
            expectedSha256 = "0000000000000000000000000000000000000000000000000000000000000000",
            requirePackageManagerCheck = false
        )
        assertFalse(badShaRes.isValid)
    }

    @Test
    fun dynamicInstalledVersion_readsFromPackageManagerWithoutHardcoding() {
        val installed = UpdateVersionComparator.readInstalledAppVersion(context)
        assertTrue(installed.versionName.isNotBlank())
        assertTrue(installed.versionCode >= 1L)
    }
}
