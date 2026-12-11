package com.example.domain

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.R
import java.io.File

enum class AlertPlaybackStream {
    ALARM,
    MEDIA
}

data class AlertVolumeDiagnostics(
    val alarmPercent: Int,
    val mediaPercent: Int,
    val notificationPercent: Int,
    val selectedStream: AlertPlaybackStream,
    val effectivePercent: Int
)

/**
 * Manages Notes & Tasks reminder alert audio:
 * - Ships with the bundled default MP3 alert (`R.raw.task_alert_default`).
 * - Supports importing any audio file from the phone via zero-permission SAF (`OpenDocument`).
 * - Always routes alert sound through the LOUDER of the phone's Alarm (`USAGE_ALARM`) or Media
 *   (`USAGE_MEDIA`) volume channels so alerts remain loud and unmistakable even when Notification
 *   volume is lowered or muted!
 */
object TaskAlertSoundManager {
    const val DEFAULT_SOUND_NAME = "I See You Siren (Default)"

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePlayer: MediaPlayer? = null
    private var autoStopRunnable: Runnable? = null
    private var activeAudioManager: AudioManager? = null
    private var activeFocusRequest: AudioFocusRequest? = null

    fun defaultRawUri(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.task_alert_default}")

    /**
     * Pure helper to pick the loudest audible stream between Alarm and Media.
     * Prefers ALARM on ties so hardware Alarm controls stay authoritative, and switches
     * to MEDIA whenever Media volume is set higher than Alarm volume (ignoring Notification mute).
     */
    fun chooseLoudestStream(alarmPercent: Int, mediaPercent: Int): AlertPlaybackStream {
        val safeAlarm = alarmPercent.coerceIn(0, 100)
        val safeMedia = mediaPercent.coerceIn(0, 100)
        return if (safeMedia > safeAlarm) AlertPlaybackStream.MEDIA else AlertPlaybackStream.ALARM
    }

    fun getVolumeDiagnostics(context: Context): AlertVolumeDiagnostics {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        fun pctFor(stream: Int): Int {
            if (audioManager == null) return 100
            val max = runCatching { audioManager.getStreamMaxVolume(stream) }.getOrDefault(0)
            if (max <= 0) return 0
            val cur = runCatching { audioManager.getStreamVolume(stream) }.getOrDefault(0)
            return ((cur.toFloat() / max.toFloat()) * 100f).toInt().coerceIn(0, 100)
        }
        val alarmPct = pctFor(AudioManager.STREAM_ALARM)
        val mediaPct = pctFor(AudioManager.STREAM_MUSIC)
        val notifPct = pctFor(AudioManager.STREAM_NOTIFICATION)
        val chosen = chooseLoudestStream(alarmPct, mediaPct)
        val effective = if (chosen == AlertPlaybackStream.MEDIA) mediaPct else alarmPct
        return AlertVolumeDiagnostics(
            alarmPercent = alarmPct,
            mediaPercent = mediaPct,
            notificationPercent = notifPct,
            selectedStream = chosen,
            effectivePercent = effective
        )
    }

    fun buildLoudAudioAttributes(stream: AlertPlaybackStream): AudioAttributes {
        val usage = when (stream) {
            AlertPlaybackStream.ALARM -> AudioAttributes.USAGE_ALARM
            AlertPlaybackStream.MEDIA -> AudioAttributes.USAGE_MEDIA
        }
        val contentType = when (stream) {
            AlertPlaybackStream.ALARM -> AudioAttributes.CONTENT_TYPE_SONIFICATION
            AlertPlaybackStream.MEDIA -> AudioAttributes.CONTENT_TYPE_MUSIC
        }
        return AudioAttributes.Builder()
            .setUsage(usage)
            .setContentType(contentType)
            .build()
    }

    fun resolveNotificationSoundUri(context: Context, customPath: String): Uri {
        val trimmed = customPath.trim()
        if (trimmed.isNotEmpty()) {
            val file = File(trimmed)
            if (file.exists() && file.canRead() && file.length() > 0L) {
                return runCatching {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    runCatching {
                        context.grantUriPermission(
                            "com.android.systemui",
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    uri
                }.getOrElse { defaultRawUri(context) }
            }
        }
        return defaultRawUri(context)
    }

    /**
     * Copies a user-picked SAF audio URI into internal storage so it persists offline
     * without requiring broad external storage permissions.
     */
    fun copyCustomSoundToInternalStorage(context: Context, sourceUri: Uri): Pair<String, String>? {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = "Custom Alert Sound"
            resolver.query(sourceUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val rawName = cursor.getString(idx)?.trim().orEmpty()
                        if (rawName.isNotEmpty()) displayName = rawName
                    }
                }
            }
            val ext = displayName.substringAfterLast('.', "mp3")
                .lowercase()
                .filter { it.isLetterOrDigit() }
                .ifBlank { "mp3" }
                .take(5)

            val dir = File(context.filesDir, "alert_sounds").apply { mkdirs() }
            dir.listFiles()?.forEach { old -> runCatching { old.delete() } }

            val targetFile = File(dir, "custom_task_alert_${System.currentTimeMillis()}.$ext")
            resolver.openInputStream(sourceUri)?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null

            if (!targetFile.exists() || targetFile.length() <= 0L) {
                runCatching { targetFile.delete() }
                return null
            }

            val playable = runCatching {
                val testPlayer = MediaPlayer()
                try {
                    testPlayer.setDataSource(targetFile.absolutePath)
                    testPlayer.prepare()
                    true
                } finally {
                    testPlayer.release()
                }
            }.getOrDefault(false)

            if (!playable) {
                runCatching { targetFile.delete() }
                return null
            }

            targetFile.absolutePath to displayName
        }.getOrNull()
    }

    fun clearStoredCustomSounds(context: Context) {
        runCatching {
            val dir = File(context.filesDir, "alert_sounds")
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    fun isPlaying(): Boolean = runCatching { activePlayer?.isPlaying == true }.getOrDefault(false)

    private fun releaseAudioFocus() {
        val am = activeAudioManager
        val req = activeFocusRequest
        activeAudioManager = null
        activeFocusRequest = null
        if (am != null && req != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { am.abandonAudioFocusRequest(req) }
        }
    }

    fun stopPlayback() {
        autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        autoStopRunnable = null
        val player = activePlayer
        activePlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
        releaseAudioFocus()
    }

    fun triggerAlertVibration(context: Context) {
        runCatching {
            val pattern = longArrayOf(0L, 280L, 140L, 320L, 140L, 380L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, -1)
                }
            }
        }
    }

    fun playAlertSound(
        context: Context,
        customPath: String,
        maxDurationMs: Long = 18_000L,
        loopShortClips: Boolean = false,
        vibrate: Boolean = false,
        onFinished: () -> Unit = {}
    ): Boolean {
        stopPlayback()
        return runCatching {
            val diag = getVolumeDiagnostics(context)
            val attrs = buildLoudAudioAttributes(diag.selectedStream)

            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                runCatching { audioManager.requestAudioFocus(focusReq) }
                activeAudioManager = audioManager
                activeFocusRequest = focusReq
            }

            val player = MediaPlayer().apply {
                setAudioAttributes(attrs)
                setVolume(1.0f, 1.0f)
            }
            val customFile = customPath.trim().takeIf { it.isNotEmpty() }?.let { File(it) }
            if (customFile != null && customFile.exists() && customFile.canRead() && customFile.length() > 0L) {
                player.setDataSource(customFile.absolutePath)
            } else {
                val afd = context.resources.openRawResourceFd(R.raw.task_alert_default)
                afd.use {
                    player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
            }
            player.prepare()
            // For real due alerts, loop short audio clips (< 6s) until maxDurationMs or user stops it
            if (loopShortClips && player.duration in 1..6_000) {
                player.isLooping = true
            }
            player.setOnCompletionListener {
                if (!player.isLooping) {
                    stopPlayback()
                    mainHandler.post(onFinished)
                }
            }
            player.setOnErrorListener { _, _, _ ->
                stopPlayback()
                mainHandler.post(onFinished)
                true
            }
            activePlayer = player
            player.start()
            if (vibrate) {
                triggerAlertVibration(context)
            }

            val stopTask = Runnable {
                stopPlayback()
                onFinished()
            }
            autoStopRunnable = stopTask
            mainHandler.postDelayed(stopTask, maxDurationMs)
            true
        }.getOrElse {
            stopPlayback()
            mainHandler.post(onFinished)
            false
        }
    }
}
