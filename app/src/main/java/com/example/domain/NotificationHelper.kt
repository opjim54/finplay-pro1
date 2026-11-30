package com.example.domain

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object NotificationHelper {
    const val CHANNEL_BUDGET = "budget_alerts"
    const val CHANNEL_REMINDERS = "finance_reminders"
    const val CHANNEL_BACKUP = "cloud_backup"
    const val CHANNEL_BROADCAST = "finplay_broadcasts"
    const val CHANNEL_TOURNAMENT_ALERT = "finplay_tournament_room_alerts"
    const val CHANNEL_UPDATE_PROGRESS = "app_update_progress"
    const val CHANNEL_UPDATE_COMPLETE = "app_update_complete"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channels = listOf(
                NotificationChannel(
                    CHANNEL_BUDGET,
                    "Budget Warnings",
                    NotificationManager.IMPORTANCE_HIGH
                ),
                NotificationChannel(
                    CHANNEL_REMINDERS,
                    "Reminders & Overdue Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ),
                NotificationChannel(
                    CHANNEL_BACKUP,
                    "Google Drive Auto Backup",
                    NotificationManager.IMPORTANCE_LOW
                ),
                NotificationChannel(
                    CHANNEL_BROADCAST,
                    "FinPlay Pro Broadcasts & Announcements",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Official Admin announcements, tournament drops, and promo alerts."
                    enableVibration(true)
                },
                NotificationChannel(
                    CHANNEL_TOURNAMENT_ALERT,
                    "Free Fire & Tournament Room Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Urgent Room ID & Password alerts before tournament matches begin."
                    enableVibration(true)
                },
                NotificationChannel(
                    CHANNEL_UPDATE_PROGRESS,
                    "App Update Download Progress",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows live APK download progress in the notification bar."
                    setSound(null, null)
                    enableVibration(false)
                },
                NotificationChannel(
                    CHANNEL_UPDATE_COMPLETE,
                    "App Update Ready to Install",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Notifies you when a downloaded FinPlay Pro update is ready to install."
                    enableVibration(true)
                }
            )
            channels.forEach { manager.createNotificationChannel(it) }
        }
    }

    const val CHANNEL_TASK_DIRECT_ALARM = "task_reminders_direct_alarm_v2"

    /**
     * Configures the high-priority Notes & Tasks reminder notification channel.
     * - When [directPlaybackActive] is true, TaskAlertSoundManager plays directly on the loudest
     *   of the phone's Alarm or Media audio streams (working even when Notification volume is 0),
     *   so the channel stays sound-silent to avoid double-audio echo while showing an urgent
     *   heads-up alert with vibration.
     * - When [directPlaybackActive] is false (fallback), the channel binds [soundUri] with
     *   [AudioAttributes.USAGE_ALARM] so it still uses the Alarm channel rather than Notification.
     */
    fun ensureTaskReminderChannel(
        context: Context,
        soundUri: Uri,
        directPlaybackActive: Boolean = false
    ): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return CHANNEL_REMINDERS
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        if (directPlaybackActive) {
            if (manager.getNotificationChannel(CHANNEL_TASK_DIRECT_ALARM) == null) {
                val directChannel = NotificationChannel(
                    CHANNEL_TASK_DIRECT_ALARM,
                    "Notes & Tasks Exact Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "High-priority exact-time alerts with Alarm/Media loud audio playback."
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0L, 280L, 140L, 320L)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                    setBypassDnd(true)
                    setSound(null, null)
                }
                manager.createNotificationChannel(directChannel)
            }
            return CHANNEL_TASK_DIRECT_ALARM
        }

        val channelId = "task_reminders_alarm_snd_${soundUri.toString().hashCode().toUInt()}"
        if (manager.getNotificationChannel(channelId) == null) {
            // Remove older custom-sound reminder channels to keep Android notification settings clean
            runCatching {
                manager.notificationChannels
                    .filter {
                        (it.id.startsWith("task_reminders_snd_") || it.id.startsWith("task_reminders_alarm_snd_")) &&
                            it.id != channelId
                    }
                    .forEach { manager.deleteNotificationChannel(it.id) }
            }
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val channel = NotificationChannel(
                channelId,
                "Notes & Tasks Alarm Sound",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Plays your default or custom alert sound on the Alarm volume channel."
                enableVibration(true)
                vibrationPattern = longArrayOf(0L, 280L, 140L, 320L)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
                setSound(soundUri, audioAttrs)
            }
            manager.createNotificationChannel(channel)
        }
        return channelId
    }

    fun postBroadcastPushNotification(
        context: Context,
        broadcastId: Long,
        title: String,
        message: String,
        priority: String
    ) {
        val prefix = when (priority.uppercase()) {
            "URGENT" -> "🚨 "
            "TOURNAMENT" -> "🏆 "
            "PROMO" -> "🎁 "
            else -> "📢 "
        }
        postSystemNotification(
            context = context,
            channelId = CHANNEL_BROADCAST,
            notificationId = (40_000 + (broadcastId % 10_000)).toInt(),
            title = "$prefix$title",
            message = message
        )
    }

    fun postTournamentRoomAlert(
        context: Context,
        tournamentId: Long,
        tournamentTitle: String,
        roomId: String,
        roomPassword: String
    ) {
        val msg = if (roomId.isNotBlank()) {
            "Room ID: $roomId | Pass: ${roomPassword.ifBlank { "None" }} — দ্রুত Free Fire লগইন করে কাস্টম রুমে জয়েন করুন! (Log in and join now!)"
        } else {
            "$tournamentTitle ম্যাচ শুরু হতে যাচ্ছে! দ্রুত অ্যাপে Room ID ও Password চেক করে জয়েন করুন!"
        }
        postSystemNotification(
            context = context,
            channelId = CHANNEL_TOURNAMENT_ALERT,
            notificationId = (50_000 + (tournamentId % 10_000)).toInt(),
            title = "🔥 Match Starting Soon: $tournamentTitle",
            message = msg
        )
    }

    fun postSystemNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        message: String,
        actions: List<NotificationCompat.Action> = emptyList(),
        customSoundUri: Uri? = null
    ) {
        runCatching { ensureChannels(context) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = runCatching {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }.getOrDefault(false)
            if (!granted) return
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isTaskAlarmChannel = channelId == CHANNEL_TASK_DIRECT_ALARM ||
            channelId.startsWith("task_reminders_alarm_snd_") ||
            channelId.startsWith("task_reminders_snd_")

        val isHigh = channelId == CHANNEL_BUDGET ||
            channelId == CHANNEL_REMINDERS ||
            isTaskAlarmChannel ||
            channelId == CHANNEL_BROADCAST ||
            channelId == CHANNEL_TOURNAMENT_ALERT

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(contentPending)
            .setPriority(if (isTaskAlarmChannel) NotificationCompat.PRIORITY_MAX else if (isHigh) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)

        if (isTaskAlarmChannel) {
            builder.setCategory(NotificationCompat.CATEGORY_ALARM)
        }

        if (customSoundUri != null) {
            builder.setSound(customSoundUri, android.media.AudioManager.STREAM_ALARM)
            builder.setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
        } else if (channelId == CHANNEL_TASK_DIRECT_ALARM) {
            // Sound is actively playing via TaskAlertSoundManager on Alarm/Media stream
            builder.setSilent(false)
            builder.setSound(null)
            builder.setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
        } else {
            builder.setDefaults(if (isHigh) NotificationCompat.DEFAULT_ALL else 0)
        }

        actions.take(3).forEach { builder.addAction(it) }

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    const val NOTIF_ID_BACKUP_PROGRESS = 9101
    const val NOTIF_ID_BACKUP_RESULT = 9102

    private fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    /**
     * Displays real-time Google Drive upload/backup progress in the Android notification bar:
     * Title: "FinPlay Pro Backup"
     * Text: "Uploading to Google Drive... X% Completed" (with transferred / total bytes).
     */
    fun postBackupProgressNotification(
        context: Context,
        percent: Int,
        bytesTransferred: Long = 0L,
        totalBytes: Long = 0L,
        statusText: String? = null,
        isIndeterminate: Boolean = false
    ) {
        runCatching { ensureChannels(context) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val clampedPct = percent.coerceIn(0, 100)
        val byteDetail = if (totalBytes > 0L) {
            " (${com.example.data.backup.BackupProgressTracker.formatBytes(bytesTransferred)} / ${com.example.data.backup.BackupProgressTracker.formatBytes(totalBytes)})"
        } else {
            ""
        }
        val contentText = statusText?.takeIf { it.isNotBlank() }
            ?: "Uploading to Google Drive... $clampedPct% Completed$byteDetail"

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_BACKUP_PROGRESS,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BACKUP)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("FinPlay Pro Backup")
            .setContentText(contentText)
            .setContentIntent(contentPending)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, clampedPct, isIndeterminate)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_BACKUP_PROGRESS, notification)
        }
    }

    fun cancelBackupProgressNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIF_ID_BACKUP_PROGRESS)
        }
    }

    fun postBackupCompleteNotification(
        context: Context,
        success: Boolean,
        title: String = "FinPlay Pro Backup",
        message: String = if (success) "Google Drive Backup Completed Successfully" else "Google Drive Backup Failed"
    ) {
        cancelBackupProgressNotification(context)
        runCatching { ensureChannels(context) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_BACKUP_RESULT,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BACKUP)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(contentPending)
            .setAutoCancel(true)
            .setPriority(if (success) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_BACKUP_RESULT, notification)
        }
    }
}
