package com.example.update

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class VersionUrlDiagnosticResult(
    val success: Boolean,
    val testedUrl: String,
    val summary: String,
    val parsedInfo: RemoteVersionInfo? = null
)

/**
 * Central application-scoped orchestrator for the FinPlay Pro In-App Update System.
 *
 * Manages:
 * 1) Launch-time refresh of Global Admin Update URLs from Firestore (`Source.SERVER` first)
 * 2) Fetching & parsing the remote `version.json` with graceful error handling
 * 3) Comparing against actual installed app version via `PackageManager` (never hardcoded)
 * 4) Full 12-state machine synchronized with [AppUpdateDownloadService] & [UpdateStateStore]
 * 5) Unknown Sources permission flow + FileProvider-based Android Package Installer launch
 * 6) Post-update verification & obsolete APK cleanup
 */
class AppUpdateManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val configRepository = GlobalUpdateConfigRepository(appContext)
    private val stateStore = UpdateStateStore(appContext)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _uiState = MutableStateFlow(
        AppUpdateUiState(
            state = AppUpdateState.IDLE,
            installedVersion = UpdateVersionComparator.readInstalledAppVersion(appContext),
            globalConfig = stateStore.loadFallbackGlobalConfig()
        )
    )
    val uiState: StateFlow<AppUpdateUiState> = _uiState.asStateFlow()

    @Volatile
    private var launchCheckInProgress = false

    init {
        observeDownloadServiceEvents()
        restorePersistedCheckpointOnInit()
    }

    private fun observeDownloadServiceEvents() {
        scope.launch {
            AppUpdateDownloadBus.events.collect { event ->
                when (event) {
                    is DownloadServiceEvent.Idle -> Unit
                    is DownloadServiceEvent.Progress -> {
                        _uiState.update { current ->
                            current.copy(
                                state = AppUpdateState.DOWNLOADING,
                                progress = event.progress,
                                errorMessage = null
                            )
                        }
                    }
                    is DownloadServiceEvent.Paused -> {
                        _uiState.update { current ->
                            current.copy(
                                state = AppUpdateState.DOWNLOAD_PAUSED,
                                progress = event.progress,
                                errorMessage = null
                            )
                        }
                    }
                    is DownloadServiceEvent.Failed -> {
                        _uiState.update { current ->
                            current.copy(
                                state = AppUpdateState.DOWNLOAD_FAILED,
                                progress = event.progress,
                                errorMessage = event.reason
                            )
                        }
                    }
                    is DownloadServiceEvent.Completed -> {
                        _uiState.update { current ->
                            current.copy(
                                state = AppUpdateState.DOWNLOAD_COMPLETED,
                                progress = event.progress.copy(filePath = event.apkFilePath),
                                errorMessage = null
                            )
                        }
                    }
                }
            }
        }
    }

    private fun restorePersistedCheckpointOnInit() {
        val installed = UpdateVersionComparator.readInstalledAppVersion(appContext)
        val checkpoint = stateStore.loadDownloadCheckpoint() ?: return

        // If user has successfully installed the updated version, verify & clean up obsolete APKs!
        if (UpdateVersionComparator.isInstalledAtLeastTarget(
                installed = installed,
                targetVersion = checkpoint.targetVersion,
                targetVersionCode = checkpoint.targetVersionCode
            )
        ) {
            stateStore.clearDownloadCheckpoint()
            ApkInstallerHelper.cleanupObsoleteApks(appContext)
            _uiState.update {
                it.copy(
                    state = AppUpdateState.INSTALL_COMPLETED,
                    installedVersion = installed,
                    remoteVersion = null,
                    errorMessage = null
                )
            }
            return
        }

        // Otherwise recover active/completed/paused download state across process restart
        val restoredRemote = RemoteVersionInfo(
            latestVersion = checkpoint.targetVersion,
            latestVersionCode = checkpoint.targetVersionCode,
            forceUpdate = checkpoint.forceUpdate,
            changelog = checkpoint.changelog,
            downloadUrl = checkpoint.downloadUrl,
            sha256 = checkpoint.expectedSha256,
            fileSizeBytes = checkpoint.totalBytes
        )
        val apkFile = File(checkpoint.apkFilePath)
        val pct = if (checkpoint.totalBytes > 0L) {
            ((checkpoint.downloadedBytes * 100L) / checkpoint.totalBytes).toInt().coerceIn(0, 100)
        } else 0

        if (checkpoint.status == UpdateStateStore.STATUS_COMPLETED && apkFile.exists()) {
            val verify = ApkIntegrityVerifier.verifyDownloadedApk(
                context = appContext,
                apkFile = apkFile,
                expectedSha256 = checkpoint.expectedSha256
            )
            if (verify.isValid) {
                _uiState.update {
                    it.copy(
                        state = AppUpdateState.DOWNLOAD_COMPLETED,
                        installedVersion = installed,
                        remoteVersion = restoredRemote,
                        effectiveDownloadUrl = checkpoint.downloadUrl,
                        progress = UpdateDownloadProgress(
                            downloadedBytes = apkFile.length(),
                            totalBytes = apkFile.length(),
                            progressPercent = 100,
                            filePath = apkFile.absolutePath,
                            targetVersion = checkpoint.targetVersion,
                            statusMessage = "Download complete — ready to install"
                        )
                    )
                }
                return
            } else {
                apkFile.delete()
            }
        }

        val recoveredState = when {
            AppUpdateDownloadBus.isRunning.get() -> AppUpdateState.DOWNLOADING
            checkpoint.status == UpdateStateStore.STATUS_PAUSED -> AppUpdateState.DOWNLOAD_PAUSED
            checkpoint.status == UpdateStateStore.STATUS_FAILED -> AppUpdateState.DOWNLOAD_FAILED
            checkpoint.forceUpdate -> AppUpdateState.MANDATORY_UPDATE_REQUIRED
            else -> AppUpdateState.UPDATE_AVAILABLE
        }
        _uiState.update {
            it.copy(
                state = recoveredState,
                installedVersion = installed,
                remoteVersion = restoredRemote,
                effectiveDownloadUrl = checkpoint.downloadUrl,
                progress = UpdateDownloadProgress(
                    downloadedBytes = checkpoint.downloadedBytes,
                    totalBytes = checkpoint.totalBytes,
                    progressPercent = pct,
                    filePath = checkpoint.apkFilePath,
                    targetVersion = checkpoint.targetVersion
                )
            )
        }
    }

    /**
     * Runs on every app launch:
     * 1) Re-reads actual installed app version dynamically
     * 2) Fetches latest Global Admin Update Config from Firestore (`Source.SERVER`)
     * 3) Fetches `version.json` from the authoritative configured Version Check URL
     * 4) Compares versions cleanly; never locks or crashes on network/JSON failure!
     */
    fun checkForUpdatesOnLaunch(forceRefresh: Boolean = true) {
        if (launchCheckInProgress) return
        if (AppUpdateDownloadBus.isRunning.get()) return

        launchCheckInProgress = true
        scope.launch {
            try {
                val installed = UpdateVersionComparator.readInstalledAppVersion(appContext)

                // Re-check if an earlier pending update has since been installed
                val existingCheckpoint = stateStore.loadDownloadCheckpoint()
                if (existingCheckpoint != null && UpdateVersionComparator.isInstalledAtLeastTarget(
                        installed = installed,
                        targetVersion = existingCheckpoint.targetVersion,
                        targetVersionCode = existingCheckpoint.targetVersionCode
                    )
                ) {
                    stateStore.clearDownloadCheckpoint()
                    ApkInstallerHelper.cleanupObsoleteApks(appContext)
                }

                // Preserve active DOWNLOAD_COMPLETED state if user just returned to tap install
                val wasAlreadyDownloaded = _uiState.value.state == AppUpdateState.DOWNLOAD_COMPLETED ||
                    _uiState.value.state == AppUpdateState.INSTALL_PERMISSION_REQUIRED ||
                    _uiState.value.state == AppUpdateState.INSTALL_PENDING

                if (!wasAlreadyDownloaded) {
                    _uiState.update {
                        it.copy(
                            state = AppUpdateState.FETCHING_CONFIG,
                            installedVersion = installed,
                            errorMessage = null
                        )
                    }
                }

                val latestConfig = withContext(Dispatchers.IO) {
                    configRepository.fetchLatestGlobalConfig(forceServer = forceRefresh)
                }

                val versionCheckUrl = UpdateUrlValidator.resolveVersionCheckUrl(latestConfig)

                if (!wasAlreadyDownloaded) {
                    _uiState.update {
                        it.copy(
                            state = AppUpdateState.CHECKING_UPDATE,
                            globalConfig = latestConfig
                        )
                    }
                } else {
                    _uiState.update { it.copy(globalConfig = latestConfig) }
                }

                val remoteResult = withContext(Dispatchers.IO) {
                    fetchRemoteVersionInfo(versionCheckUrl)
                }

                remoteResult.onSuccess { remoteInfo ->
                    val effectiveApkUrl = UpdateUrlValidator.resolveApkDownloadUrl(latestConfig, remoteInfo)
                    val newerAvailable = UpdateVersionComparator.isUpdateAvailable(installed, remoteInfo)

                    if (!newerAvailable) {
                        // Installed version matches or exceeds server latest version -> allow normal access
                        if (existingCheckpoint != null) {
                            stateStore.clearDownloadCheckpoint()
                            ApkInstallerHelper.cleanupObsoleteApks(appContext)
                        }
                        _uiState.update {
                            it.copy(
                                state = AppUpdateState.NO_UPDATE,
                                installedVersion = installed,
                                globalConfig = latestConfig,
                                remoteVersion = remoteInfo,
                                effectiveDownloadUrl = effectiveApkUrl,
                                errorMessage = null
                            )
                        }
                        return@onSuccess
                    }

                    // Check if valid APK for this exact latest version is already downloaded locally!
                    val cachedApk = ApkInstallerHelper.getTargetApkFile(appContext, remoteInfo.latestVersion)
                    if (cachedApk.exists()) {
                        val verification = withContext(Dispatchers.IO) {
                            ApkIntegrityVerifier.verifyDownloadedApk(
                                context = appContext,
                                apkFile = cachedApk,
                                expectedSha256 = remoteInfo.sha256
                            )
                        }
                        if (verification.isValid) {
                            _uiState.update {
                                it.copy(
                                    state = AppUpdateState.DOWNLOAD_COMPLETED,
                                    installedVersion = installed,
                                    globalConfig = latestConfig,
                                    remoteVersion = remoteInfo,
                                    effectiveDownloadUrl = effectiveApkUrl,
                                    progress = UpdateDownloadProgress(
                                        downloadedBytes = cachedApk.length(),
                                        totalBytes = cachedApk.length(),
                                        progressPercent = 100,
                                        filePath = cachedApk.absolutePath,
                                        targetVersion = remoteInfo.latestVersion,
                                        statusMessage = "Download complete — ready to install"
                                    ),
                                    errorMessage = null
                                )
                            }
                            return@onSuccess
                        } else {
                            cachedApk.delete()
                        }
                    }

                    val targetState = if (remoteInfo.forceUpdate) {
                        AppUpdateState.MANDATORY_UPDATE_REQUIRED
                    } else {
                        AppUpdateState.UPDATE_AVAILABLE
                    }

                    _uiState.update {
                        it.copy(
                            state = targetState,
                            installedVersion = installed,
                            globalConfig = latestConfig,
                            remoteVersion = remoteInfo,
                            effectiveDownloadUrl = effectiveApkUrl,
                            optionalDismissed = if (remoteInfo.forceUpdate) false else it.optionalDismissed,
                            errorMessage = null
                        )
                    }
                }.onFailure { err ->
                    // CRITICAL: Never crash or permanently lock the app because of an unverified update check!
                    Log.d(TAG, "Update check skipped safely (server unreachable or invalid JSON): ${err.message}")
                    if (!wasAlreadyDownloaded) {
                        _uiState.update {
                            it.copy(
                                state = AppUpdateState.NO_UPDATE,
                                installedVersion = installed,
                                globalConfig = latestConfig,
                                errorMessage = null
                            )
                        }
                    }
                }
            } finally {
                launchCheckInProgress = false
            }
        }
    }

    /**
     * Used by the Admin Panel "Test Version URL" button to verify a configured Version Check URL live.
     */
    suspend fun testVersionCheckUrl(
        candidateVersionUrl: String,
        candidateApkUrl: String
    ): VersionUrlDiagnosticResult = withContext(Dispatchers.IO) {
        val urlCheck = UpdateUrlValidator.validateHttpsUrl(candidateVersionUrl, "Version Check URL")
        if (!urlCheck.isValid) {
            return@withContext VersionUrlDiagnosticResult(
                success = false,
                testedUrl = candidateVersionUrl,
                summary = urlCheck.errorMessage ?: "Invalid HTTPS URL."
            )
        }
        val installed = UpdateVersionComparator.readInstalledAppVersion(appContext)
        fetchRemoteVersionInfo(urlCheck.normalizedUrl).fold(
            onSuccess = { info ->
                val testConfig = GlobalUpdateConfig(
                    apkDownloadUrl = candidateApkUrl,
                    versionCheckUrl = urlCheck.normalizedUrl
                )
                val resolvedApk = UpdateUrlValidator.resolveApkDownloadUrl(testConfig, info)
                val updateNeeded = UpdateVersionComparator.isUpdateAvailable(installed, info)
                val modeLabel = if (info.forceUpdate) "Mandatory (forceUpdate=true)" else "Optional (forceUpdate=false)"
                val statusLabel = if (updateNeeded) "Update WOULD trigger" else "Up-to-date (no popup)"
                VersionUrlDiagnosticResult(
                    success = true,
                    testedUrl = urlCheck.normalizedUrl,
                    summary = "OK • Server v${info.latestVersion} vs Installed v${installed.versionName} • $statusLabel • $modeLabel • ${info.changelog.size} notes • APK: $resolvedApk",
                    parsedInfo = info
                )
            },
            onFailure = { err ->
                VersionUrlDiagnosticResult(
                    success = false,
                    testedUrl = urlCheck.normalizedUrl,
                    summary = "Failed: ${err.message ?: "Unable to reach or parse version JSON."}"
                )
            }
        )
    }

    private fun fetchRemoteVersionInfo(versionUrl: String): Result<RemoteVersionInfo> = runCatching {
        val urlCheck = UpdateUrlValidator.validateHttpsUrl(versionUrl, "Version Check URL")
        require(urlCheck.isValid) { urlCheck.errorMessage ?: "Invalid Version Check URL" }

        val request = Request.Builder()
            .url(urlCheck.normalizedUrl)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .header("Accept", "application/json")
            .build()

        httpClient.newCall(request).execute().use { response ->
            require(response.isSuccessful) { "Version server returned HTTP ${response.code}" }
            val bodyStr = response.body?.string().orEmpty()
            UpdateVersionComparator.parseVersionJson(bodyStr).getOrThrow()
        }
    }

    fun startOrResumeDownload() {
        val current = _uiState.value
        val remote = current.remoteVersion ?: return
        val downloadUrl = UpdateUrlValidator.resolveApkDownloadUrl(current.globalConfig, remote)

        if (AppUpdateDownloadBus.isRunning.get()) {
            _uiState.update { it.copy(state = AppUpdateState.DOWNLOADING, errorMessage = null) }
            return
        }

        _uiState.update {
            it.copy(
                state = AppUpdateState.DOWNLOADING,
                effectiveDownloadUrl = downloadUrl,
                errorMessage = null,
                progress = it.progress.copy(
                    targetVersion = remote.latestVersion,
                    statusMessage = "Starting download..."
                )
            )
        }

        AppUpdateDownloadService.startDownload(
            context = appContext,
            downloadUrl = downloadUrl,
            targetVersion = remote.latestVersion,
            targetVersionCode = remote.latestVersionCode,
            forceUpdate = remote.forceUpdate,
            expectedSha256 = remote.sha256,
            expectedSizeBytes = remote.fileSizeBytes,
            changelog = remote.changelog
        )
    }

    fun pauseDownload() {
        if (AppUpdateDownloadBus.isRunning.get()) {
            AppUpdateDownloadService.pauseDownload(appContext)
        }
    }

    fun retryDownload() {
        startOrResumeDownload()
    }

    fun dismissOptionalUpdate() {
        val current = _uiState.value
        // Strictly refuse dismissal for mandatory updates
        if (current.isForceUpdate) return
        _uiState.update { it.copy(optionalDismissed = true) }
    }

    /**
     * Play Store compliant update handoff: opens the verified HTTPS update/store link
     * via the system browser or Google Play (`Intent.ACTION_VIEW`) without requiring
     * the restricted `REQUEST_INSTALL_PACKAGES` permission.
     */
    fun triggerInstallFlow(activity: Activity, fromAutoTrigger: Boolean = false) {
        val current = _uiState.value
        val targetVersion = current.remoteVersion?.latestVersion?.takeIf { it.isNotBlank() }
            ?: current.progress.targetVersion.takeIf { it.isNotBlank() }
            ?: return

        if (fromAutoTrigger && current.autoInstallTriggeredForVersion == targetVersion) {
            return
        }

        val candidateUrl = current.effectiveDownloadUrl.takeIf { it.isNotBlank() }
            ?: current.remoteVersion?.let { UpdateUrlValidator.resolveApkDownloadUrl(current.globalConfig, it) }
            ?: current.globalConfig.apkDownloadUrl

        val urlCheck = UpdateUrlValidator.validateHttpsUrl(candidateUrl, "Update URL")
        if (!urlCheck.isValid) {
            _uiState.update {
                it.copy(
                    state = AppUpdateState.DOWNLOAD_FAILED,
                    errorMessage = urlCheck.errorMessage ?: "Invalid HTTPS update link."
                )
            }
            return
        }

        runCatching {
            val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(urlCheck.normalizedUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(viewIntent)
            _uiState.update {
                it.copy(
                    state = AppUpdateState.INSTALL_PENDING,
                    autoInstallTriggeredForVersion = targetVersion,
                    errorMessage = null
                )
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to open external update URL: ${err.message}", err)
            _uiState.update {
                it.copy(
                    state = AppUpdateState.DOWNLOAD_COMPLETED,
                    errorMessage = "Could not open update link (${err.localizedMessage}). Tap Install Update to try again."
                )
            }
        }
    }

    fun openUnknownSourcesSettings(activity: Activity) {
        triggerInstallFlow(activity, fromAutoTrigger = false)
    }

    /**
     * Called on Activity `ON_RESUME`:
     * - If user returned from Unknown Sources settings and granted permission -> auto-launch installer!
     * - If user cancelled the Android installer -> keep update screen active (`DOWNLOAD_COMPLETED`)
     *   so they can immediately tap "Install Update" again without re-downloading!
     * - If installed version is now >= targetVersion -> mark `INSTALL_COMPLETED` and clean up!
     */
    fun onHostResumed(activity: Activity) {
        val current = _uiState.value
        val installed = UpdateVersionComparator.readInstalledAppVersion(appContext)
        val remote = current.remoteVersion

        if (remote != null && UpdateVersionComparator.isInstalledAtLeastTarget(
                installed = installed,
                targetVersion = remote.latestVersion,
                targetVersionCode = remote.latestVersionCode
            )
        ) {
            stateStore.clearDownloadCheckpoint()
            ApkInstallerHelper.cleanupObsoleteApks(appContext)
            _uiState.update {
                it.copy(
                    state = AppUpdateState.INSTALL_COMPLETED,
                    installedVersion = installed,
                    remoteVersion = null,
                    errorMessage = null
                )
            }
            return
        }

        if (current.state == AppUpdateState.INSTALL_PERMISSION_REQUIRED &&
            ApkInstallerHelper.canRequestPackageInstalls(appContext)
        ) {
            // Permission granted! Automatically launch the APK installer.
            triggerInstallFlow(activity, fromAutoTrigger = false)
            return
        }

        if (current.state == AppUpdateState.INSTALL_PENDING) {
            // User returned from installer (likely cancelled) while still on older version:
            // keep update overlay active and ready for instant retry without re-downloading!
            _uiState.update {
                it.copy(
                    state = AppUpdateState.DOWNLOAD_COMPLETED,
                    installedVersion = installed,
                    errorMessage = if (it.isForceUpdate) {
                        "Installation was not completed. Tap Install Update to continue using FinPlay Pro."
                    } else null
                )
            }
        }
    }

    /**
     * Handles notification tap (`Download Complete! / Tap to Install`).
     */
    fun handleInstallNotificationTap(activity: Activity) {
        val current = _uiState.value
        val apkFile = resolveDownloadedApkFile(current)
        if (apkFile != null && apkFile.exists()) {
            triggerInstallFlow(activity, fromAutoTrigger = false)
        } else {
            checkForUpdatesOnLaunch(forceRefresh = true)
        }
    }

    private fun resolveDownloadedApkFile(state: AppUpdateUiState): File? {
        if (state.progress.filePath.isNotBlank()) {
            val f = File(state.progress.filePath)
            if (f.exists() && f.name.endsWith(".apk")) return f
        }
        val ver = state.remoteVersion?.latestVersion ?: state.progress.targetVersion
        if (ver.isNotBlank()) {
            val candidate = ApkInstallerHelper.getTargetApkFile(appContext, ver)
            if (candidate.exists()) return candidate
        }
        val checkpoint = stateStore.loadDownloadCheckpoint()
        if (checkpoint != null && checkpoint.apkFilePath.isNotBlank()) {
            val f = File(checkpoint.apkFilePath)
            if (f.exists() && f.name.endsWith(".apk")) return f
        }
        return null
    }

    companion object {
        private const val TAG = "AppUpdateManager"

        @Volatile
        private var INSTANCE: AppUpdateManager? = null

        fun getInstance(context: Context): AppUpdateManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppUpdateManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
