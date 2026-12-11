package com.example.update

import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.StatFs
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.NotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed class DownloadServiceEvent {
    data object Idle : DownloadServiceEvent()
    data class Progress(val progress: UpdateDownloadProgress) : DownloadServiceEvent()
    data class Paused(val progress: UpdateDownloadProgress) : DownloadServiceEvent()
    data class Failed(val progress: UpdateDownloadProgress, val reason: String) : DownloadServiceEvent()
    data class Completed(val progress: UpdateDownloadProgress, val apkFilePath: String) : DownloadServiceEvent()
}

/**
 * Shared live event bus between [AppUpdateDownloadService] and [AppUpdateManager] / UI.
 * Also guards against duplicate concurrent downloads of the same update.
 */
object AppUpdateDownloadBus {
    private val _events = MutableStateFlow<DownloadServiceEvent>(DownloadServiceEvent.Idle)
    val events: StateFlow<DownloadServiceEvent> = _events.asStateFlow()

    val isRunning = AtomicBoolean(false)

    @Volatile
    var activeDownloadUrl: String = ""

    @Volatile
    var activeTargetVersion: String = ""

    internal fun emit(event: DownloadServiceEvent) {
        _events.value = event
    }
}

/**
 * Production Android Foreground Service for resilient background APK downloading.
 *
 * Features:
 * - Continues downloading reliably even when the user switches apps or minimizes the app.
 * - Real byte-stream OkHttp download with HTTP `Range` resume support (`206 Partial Content`).
 * - Pre-download `StatFs` storage space check.
 * - Duplicate download prevention via [AppUpdateDownloadBus.isRunning].
 * - Atomic `.part` -> `.apk` rename + full [ApkIntegrityVerifier] validation before completion.
 * - Throttled (~450ms) live Android Notification Bar progress (`Downloading Update...` / `45% Completed`).
 * - Clickable completion notification (`Download Complete!` / `Tap to Install`) launching the installer.
 */
class AppUpdateDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    @Volatile
    private var pauseRequested = false

    @Volatile
    private var cancelRequested = false

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NotificationHelper.ensureChannels(this)
        when (intent?.action) {
            ACTION_PAUSE -> {
                pauseRequested = true
                downloadJob?.cancel()
                return START_NOT_STICKY
            }
            ACTION_CANCEL -> {
                cancelRequested = true
                downloadJob?.cancel()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val downloadUrl = intent.getStringExtra(EXTRA_DOWNLOAD_URL).orEmpty()
                val targetVersion = intent.getStringExtra(EXTRA_TARGET_VERSION).orEmpty()
                val targetVersionCode = intent.getLongExtra(EXTRA_TARGET_VERSION_CODE, 0L)
                val forceUpdate = intent.getBooleanExtra(EXTRA_FORCE_UPDATE, true)
                val expectedSha256 = intent.getStringExtra(EXTRA_SHA256).orEmpty()
                val expectedSizeBytes = intent.getLongExtra(EXTRA_EXPECTED_SIZE_BYTES, -1L)
                val changelog = intent.getStringArrayListExtra(EXTRA_CHANGELOG)?.toList().orEmpty()

                val urlCheck = UpdateUrlValidator.validateHttpsUrl(downloadUrl, "APK Download URL")
                if (!urlCheck.isValid) {
                    val reason = urlCheck.errorMessage ?: "Invalid APK download URL."
                    AppUpdateDownloadBus.emit(
                        DownloadServiceEvent.Failed(
                            UpdateDownloadProgress(targetVersion = targetVersion, statusMessage = reason),
                            reason
                        )
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                // Prevent duplicate simultaneous downloads
                if (!AppUpdateDownloadBus.isRunning.compareAndSet(false, true)) {
                    Log.i(TAG, "Ignoring duplicate download start request while already downloading.")
                    return START_REDELIVER_INTENT
                }

                pauseRequested = false
                cancelRequested = false
                AppUpdateDownloadBus.activeDownloadUrl = urlCheck.normalizedUrl
                AppUpdateDownloadBus.activeTargetVersion = targetVersion

                startForegroundSafe(
                    buildProgressNotification(
                        percent = 0,
                        indeterminate = true,
                        contentText = "Connecting to update server..."
                    )
                )

                downloadJob = serviceScope.launch {
                    executeDownload(
                        downloadUrl = urlCheck.normalizedUrl,
                        targetVersion = targetVersion,
                        targetVersionCode = targetVersionCode,
                        forceUpdate = forceUpdate,
                        expectedSha256 = expectedSha256,
                        expectedSizeBytes = expectedSizeBytes,
                        changelog = changelog
                    )
                }
            }
            else -> {
                if (!AppUpdateDownloadBus.isRunning.get()) {
                    stopSelf()
                }
            }
        }
        return START_REDELIVER_INTENT
    }

    private fun startForegroundSafe(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID_PROGRESS, notification)
        }
    }

    private fun executeDownload(
        downloadUrl: String,
        targetVersion: String,
        targetVersionCode: Long,
        forceUpdate: Boolean,
        expectedSha256: String,
        expectedSizeBytes: Long,
        changelog: List<String>
    ) {
        val stateStore = UpdateStateStore(applicationContext)
        val finalApkFile = ApkInstallerHelper.getTargetApkFile(applicationContext, targetVersion)
        val partFile = ApkInstallerHelper.getPartFile(finalApkFile)

        // Clean unrelated older APKs while preserving current version's .part for resume
        runCatching {
            ApkInstallerHelper.getUpdatesDirectory(applicationContext).listFiles()?.forEach { f ->
                if (f.name != finalApkFile.name && f.name != partFile.name) {
                    f.delete()
                }
            }
        }

        // If already downloaded & verified on disk, short-circuit to completed immediately!
        if (finalApkFile.exists()) {
            val preCheck = ApkIntegrityVerifier.verifyDownloadedApk(
                context = applicationContext,
                apkFile = finalApkFile,
                expectedSha256 = expectedSha256
            )
            if (preCheck.isValid) {
                val doneProgress = UpdateDownloadProgress(
                    downloadedBytes = finalApkFile.length(),
                    totalBytes = finalApkFile.length(),
                    progressPercent = 100,
                    speedBytesPerSec = 0L,
                    filePath = finalApkFile.absolutePath,
                    targetVersion = targetVersion,
                    statusMessage = "Download complete — ready to install"
                )
                persistCheckpoint(
                    stateStore = stateStore,
                    targetVersion = targetVersion,
                    targetVersionCode = targetVersionCode,
                    forceUpdate = forceUpdate,
                    downloadUrl = downloadUrl,
                    expectedSha256 = expectedSha256,
                    apkFilePath = finalApkFile.absolutePath,
                    downloadedBytes = finalApkFile.length(),
                    totalBytes = finalApkFile.length(),
                    status = UpdateStateStore.STATUS_COMPLETED,
                    changelog = changelog
                )
                finishWithCompletionNotification(doneProgress, finalApkFile.absolutePath)
                return
            } else {
                finalApkFile.delete()
            }
        }

        var downloadedBytes = if (partFile.exists()) partFile.length() else 0L
        var totalBytes = expectedSizeBytes

        try {
            // Check available internal storage before opening download stream
            val availableBytes = getAvailableStorageBytes(ApkInstallerHelper.getUpdatesDirectory(applicationContext))
            val minRequired = if (expectedSizeBytes > 0L) expectedSizeBytes + MIN_FREE_BUFFER_BYTES else FALLBACK_MIN_FREE_BYTES
            if (availableBytes < minRequired) {
                throw IOException("Not enough storage space to download update. Please free at least ${minRequired / (1024 * 1024)} MB and retry.")
            }

            val reqBuilder = Request.Builder()
                .url(downloadUrl)
                .header("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                .header("Cache-Control", "no-cache")

            if (downloadedBytes > 0L) {
                reqBuilder.header("Range", "bytes=$downloadedBytes-")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                // If server rejects Range with 416 (file changed or complete), restart cleanly
                if (response.code == 416) {
                    partFile.delete()
                    downloadedBytes = 0L
                    throw RetryFreshDownloadException()
                }
                if (!response.isSuccessful) {
                    throw IOException("Update server returned HTTP ${response.code}. Please try again.")
                }

                val isResumed = response.code == 206 && downloadedBytes > 0L
                val body = response.body ?: throw IOException("Empty response body from update server.")
                val contentLength = body.contentLength()

                totalBytes = when {
                    isResumed && contentLength > 0L -> downloadedBytes + contentLength
                    !isResumed && contentLength > 0L -> contentLength
                    expectedSizeBytes > 0L -> expectedSizeBytes
                    else -> -1L
                }

                if (!isResumed) {
                    downloadedBytes = 0L
                    if (partFile.exists()) partFile.delete()
                }

                // Re-check disk space with exact server Content-Length
                if (totalBytes > 0L) {
                    val remainingNeeded = (totalBytes - downloadedBytes).coerceAtLeast(0L) + MIN_FREE_BUFFER_BYTES
                    val freeNow = getAvailableStorageBytes(ApkInstallerHelper.getUpdatesDirectory(applicationContext))
                    if (freeNow < remainingNeeded) {
                        throw IOException(
                            "Insufficient storage space. Need ${(remainingNeeded / (1024 * 1024)) + 1} MB free to download update."
                        )
                    }
                }

                persistCheckpoint(
                    stateStore = stateStore,
                    targetVersion = targetVersion,
                    targetVersionCode = targetVersionCode,
                    forceUpdate = forceUpdate,
                    downloadUrl = downloadUrl,
                    expectedSha256 = expectedSha256,
                    apkFilePath = finalApkFile.absolutePath,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                    status = UpdateStateStore.STATUS_DOWNLOADING,
                    changelog = changelog
                )

                val buffer = ByteArray(16 * 1024)
                var lastUiUpdateMs = 0L
                var lastCheckpointMs = System.currentTimeMillis()
                var speedWindowStartMs = System.currentTimeMillis()
                var speedWindowBytes = 0L
                var currentSpeedBytesPerSec = 0L

                FileOutputStream(partFile, isResumed).use { output ->
                    body.byteStream().use { input ->
                        while (true) {
                            if (pauseRequested || cancelRequested) {
                                throw CancellationException(if (pauseRequested) "Paused by user" else "Cancelled")
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            speedWindowBytes += read

                            val now = System.currentTimeMillis()
                            val speedElapsed = now - speedWindowStartMs
                            if (speedElapsed >= 500L) {
                                currentSpeedBytesPerSec = (speedWindowBytes * 1000L) / speedElapsed.coerceAtLeast(1L)
                                speedWindowStartMs = now
                                speedWindowBytes = 0L
                            }

                            if (now - lastUiUpdateMs >= 400L) {
                                lastUiUpdateMs = now
                                val pct = computePercent(downloadedBytes, totalBytes)
                                val prog = UpdateDownloadProgress(
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                    progressPercent = pct,
                                    speedBytesPerSec = currentSpeedBytesPerSec,
                                    filePath = partFile.absolutePath,
                                    targetVersion = targetVersion,
                                    statusMessage = formatNotificationProgressText(pct, downloadedBytes, totalBytes, currentSpeedBytesPerSec)
                                )
                                AppUpdateDownloadBus.emit(DownloadServiceEvent.Progress(prog))
                                updateOngoingNotification(
                                    percent = pct,
                                    indeterminate = totalBytes <= 0L,
                                    contentText = prog.statusMessage
                                )
                            }

                            if (now - lastCheckpointMs >= 1500L) {
                                lastCheckpointMs = now
                                persistCheckpoint(
                                    stateStore = stateStore,
                                    targetVersion = targetVersion,
                                    targetVersionCode = targetVersionCode,
                                    forceUpdate = forceUpdate,
                                    downloadUrl = downloadUrl,
                                    expectedSha256 = expectedSha256,
                                    apkFilePath = finalApkFile.absolutePath,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes,
                                    status = UpdateStateStore.STATUS_DOWNLOADING,
                                    changelog = changelog
                                )
                            }
                        }
                        output.flush()
                    }
                }
            }

            // Validate complete byte count if server supplied Content-Length
            if (totalBytes > 0L && downloadedBytes < totalBytes) {
                throw IOException("Download ended unexpectedly at ${computePercent(downloadedBytes, totalBytes)}%. Please resume.")
            }

            // Atomic move `.part` -> `.apk`
            if (finalApkFile.exists()) finalApkFile.delete()
            val renamed = partFile.renameTo(finalApkFile)
            if (!renamed) {
                partFile.copyTo(finalApkFile, overwrite = true)
                partFile.delete()
            }

            // Verify APK integrity, ZIP magic header, optional SHA-256, and packageName match
            val verify = ApkIntegrityVerifier.verifyDownloadedApk(
                context = applicationContext,
                apkFile = finalApkFile,
                expectedSha256 = expectedSha256
            )
            if (!verify.isValid) {
                finalApkFile.delete()
                throw IOException(verify.errorMessage ?: "Downloaded APK failed integrity verification.")
            }

            val finalSize = finalApkFile.length()
            val doneProgress = UpdateDownloadProgress(
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                progressPercent = 100,
                speedBytesPerSec = 0L,
                filePath = finalApkFile.absolutePath,
                targetVersion = targetVersion,
                statusMessage = "Download Complete — Tap to Install"
            )
            persistCheckpoint(
                stateStore = stateStore,
                targetVersion = targetVersion,
                targetVersionCode = targetVersionCode,
                forceUpdate = forceUpdate,
                downloadUrl = downloadUrl,
                expectedSha256 = expectedSha256,
                apkFilePath = finalApkFile.absolutePath,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                status = UpdateStateStore.STATUS_COMPLETED,
                changelog = changelog
            )
            finishWithCompletionNotification(doneProgress, finalApkFile.absolutePath)
        } catch (_: RetryFreshDownloadException) {
            AppUpdateDownloadBus.isRunning.set(false)
            // Restart clean download from byte 0
            startDownload(
                context = applicationContext,
                downloadUrl = downloadUrl,
                targetVersion = targetVersion,
                targetVersionCode = targetVersionCode,
                forceUpdate = forceUpdate,
                expectedSha256 = expectedSha256,
                expectedSizeBytes = expectedSizeBytes,
                changelog = changelog
            )
        } catch (_: CancellationException) {
            val pct = computePercent(downloadedBytes, totalBytes)
            val prog = UpdateDownloadProgress(
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                progressPercent = pct,
                speedBytesPerSec = 0L,
                filePath = partFile.absolutePath,
                targetVersion = targetVersion,
                statusMessage = if (pauseRequested) "Download paused at $pct%" else "Download cancelled"
            )
            if (cancelRequested) {
                partFile.delete()
                stateStore.clearDownloadCheckpoint()
                AppUpdateDownloadBus.emit(DownloadServiceEvent.Idle)
            } else {
                persistCheckpoint(
                    stateStore = stateStore,
                    targetVersion = targetVersion,
                    targetVersionCode = targetVersionCode,
                    forceUpdate = forceUpdate,
                    downloadUrl = downloadUrl,
                    expectedSha256 = expectedSha256,
                    apkFilePath = finalApkFile.absolutePath,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                    status = UpdateStateStore.STATUS_PAUSED,
                    changelog = changelog
                )
                AppUpdateDownloadBus.emit(DownloadServiceEvent.Paused(prog))
            }
            cleanupServiceStop()
        } catch (err: Exception) {
            val reason = err.localizedMessage ?: "Network error while downloading update."
            Log.e(TAG, "APK download failed: $reason", err)
            val pct = computePercent(downloadedBytes, totalBytes)
            val failProgress = UpdateDownloadProgress(
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                progressPercent = pct,
                speedBytesPerSec = 0L,
                filePath = partFile.absolutePath,
                targetVersion = targetVersion,
                statusMessage = reason
            )
            persistCheckpoint(
                stateStore = stateStore,
                targetVersion = targetVersion,
                targetVersionCode = targetVersionCode,
                forceUpdate = forceUpdate,
                downloadUrl = downloadUrl,
                expectedSha256 = expectedSha256,
                apkFilePath = finalApkFile.absolutePath,
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                status = UpdateStateStore.STATUS_FAILED,
                changelog = changelog
            )
            AppUpdateDownloadBus.emit(DownloadServiceEvent.Failed(failProgress, reason))
            cleanupServiceStop()
        }
    }

    private fun finishWithCompletionNotification(
        doneProgress: UpdateDownloadProgress,
        apkFilePath: String
    ) {
        AppUpdateDownloadBus.emit(DownloadServiceEvent.Completed(doneProgress, apkFilePath))
        AppUpdateDownloadBus.isRunning.set(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        postCompletionNotification(doneProgress.targetVersion)
        stopSelf()
    }

    private fun cleanupServiceStop() {
        AppUpdateDownloadBus.isRunning.set(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildProgressNotification(
        percent: Int,
        indeterminate: Boolean,
        contentText: String
    ): android.app.Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID_PROGRESS,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NotificationHelper.CHANNEL_UPDATE_PROGRESS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Downloading Update...")
            .setContentText(contentText)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPending)
            .build()
    }

    private fun updateOngoingNotification(percent: Int, indeterminate: Boolean, contentText: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching {
            NotificationManagerCompat.from(this).notify(
                NOTIFICATION_ID_PROGRESS,
                buildProgressNotification(percent, indeterminate, contentText)
            )
        }
    }

    private fun postCompletionNotification(versionName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val installTapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AppUpdateDefaults.EXTRA_OPEN_UPDATE_INSTALLER, true)
        }
        val pendingInstall = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID_COMPLETE,
            installTapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_UPDATE_COMPLETE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Download Complete!")
            .setContentText("Tap to Install FynPlay Pro v$versionName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingInstall)
            .build()
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID_COMPLETE, notification)
        }
    }

    private fun persistCheckpoint(
        stateStore: UpdateStateStore,
        targetVersion: String,
        targetVersionCode: Long,
        forceUpdate: Boolean,
        downloadUrl: String,
        expectedSha256: String,
        apkFilePath: String,
        downloadedBytes: Long,
        totalBytes: Long,
        status: String,
        changelog: List<String>
    ) {
        stateStore.saveDownloadCheckpoint(
            PersistedDownloadCheckpoint(
                targetVersion = targetVersion,
                targetVersionCode = targetVersionCode,
                forceUpdate = forceUpdate,
                downloadUrl = downloadUrl,
                expectedSha256 = expectedSha256,
                apkFilePath = apkFilePath,
                downloadedBytes = downloadedBytes,
                totalBytes = totalBytes,
                status = status,
                changelog = changelog,
                updatedAtMillis = System.currentTimeMillis()
            )
        )
    }

    private fun getAvailableStorageBytes(dir: File): Long {
        return runCatching {
            val stat = StatFs(dir.absolutePath)
            stat.availableBlocksLong * stat.blockSizeLong
        }.getOrDefault(Long.MAX_VALUE)
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun formatNotificationProgressText(
        percent: Int,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long
    ): String {
        val speedPart = if (speedBytesPerSec > 0L) " • ${formatSpeed(speedBytesPerSec)}" else ""
        return if (totalBytes > 0L) {
            "$percent% Completed • ${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}$speedPart"
        } else {
            "${formatBytes(downloadedBytes)} downloaded$speedPart"
        }
    }

    override fun onDestroy() {
        downloadJob?.cancel()
        serviceScope.cancel()
        AppUpdateDownloadBus.isRunning.set(false)
        super.onDestroy()
    }

    private class RetryFreshDownloadException : Exception()

    companion object {
        private const val TAG = "AppUpdateDownloadSvc"
        const val NOTIFICATION_ID_PROGRESS = 77_101
        const val NOTIFICATION_ID_COMPLETE = 77_102

        const val ACTION_START = "com.example.update.ACTION_START_DOWNLOAD"
        const val ACTION_PAUSE = "com.example.update.ACTION_PAUSE_DOWNLOAD"
        const val ACTION_CANCEL = "com.example.update.ACTION_CANCEL_DOWNLOAD"

        private const val EXTRA_DOWNLOAD_URL = "extra_download_url"
        private const val EXTRA_TARGET_VERSION = "extra_target_version"
        private const val EXTRA_TARGET_VERSION_CODE = "extra_target_version_code"
        private const val EXTRA_FORCE_UPDATE = "extra_force_update"
        private const val EXTRA_SHA256 = "extra_sha256"
        private const val EXTRA_EXPECTED_SIZE_BYTES = "extra_expected_size_bytes"
        private const val EXTRA_CHANGELOG = "extra_changelog"

        private const val MIN_FREE_BUFFER_BYTES = 25L * 1024L * 1024L
        private const val FALLBACK_MIN_FREE_BYTES = 80L * 1024L * 1024L

        fun startDownload(
            context: Context,
            downloadUrl: String,
            targetVersion: String,
            targetVersionCode: Long,
            forceUpdate: Boolean,
            expectedSha256: String,
            expectedSizeBytes: Long,
            changelog: List<String>
        ) {
            val intent = Intent(context, AppUpdateDownloadService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DOWNLOAD_URL, downloadUrl)
                putExtra(EXTRA_TARGET_VERSION, targetVersion)
                putExtra(EXTRA_TARGET_VERSION_CODE, targetVersionCode)
                putExtra(EXTRA_FORCE_UPDATE, forceUpdate)
                putExtra(EXTRA_SHA256, expectedSha256)
                putExtra(EXTRA_EXPECTED_SIZE_BYTES, expectedSizeBytes)
                putStringArrayListExtra(EXTRA_CHANGELOG, ArrayList(changelog))
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun pauseDownload(context: Context) {
            val intent = Intent(context, AppUpdateDownloadService::class.java).apply {
                action = ACTION_PAUSE
            }
            runCatching { context.startService(intent) }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(java.util.Locale.US, "%.1f MB", mb)
            } else {
                val kb = bytes.toDouble() / 1024.0
                String.format(java.util.Locale.US, "%.0f KB", kb)
            }
        }

        fun formatSpeed(bytesPerSec: Long): String {
            if (bytesPerSec <= 0L) return ""
            val mbPerSec = bytesPerSec.toDouble() / (1024.0 * 1024.0)
            return if (mbPerSec >= 1.0) {
                String.format(java.util.Locale.US, "%.2f MB/s", mbPerSec)
            } else {
                val kbPerSec = bytesPerSec.toDouble() / 1024.0
                String.format(java.util.Locale.US, "%.0f KB/s", kbPerSec)
            }
        }
    }
}
