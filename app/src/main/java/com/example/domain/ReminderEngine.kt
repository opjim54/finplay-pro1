package com.example.domain

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.ItemReminderEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.PreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

object ReminderActions {
    const val ACTION_EXACT_ALARM_TRIGGER = "com.example.REMINDER_EXACT_ALARM_TRIGGER"
    const val ACTION_STOP_SOUND = "com.example.REMINDER_STOP_SOUND"
    const val ACTION_SNOOZE_10M = "com.example.REMINDER_SNOOZE_10M"
    const val ACTION_SNOOZE_30M = "com.example.REMINDER_SNOOZE_30M"
    const val ACTION_RESCHEDULE_1D = "com.example.REMINDER_RESCHEDULE_1D"
    const val ACTION_MARK_DONE = "com.example.REMINDER_MARK_DONE"
    const val EXTRA_REMINDER_ID = "extra_reminder_id"
    const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
}

object ReminderScheduler {
    private const val WORK_REMINDER_POLL = "smart_finance_reminder_poller"
    private const val WORK_REMINDER_NEXT = "smart_finance_reminder_next_exact"
    private const val EXACT_ALARM_REQUEST_CODE = 77_201
    private const val ALARM_SHOW_REQUEST_CODE = 77_202

    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
    }

    fun buildExactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun ensurePeriodicWorker(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReminderCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_REMINDER_POLL,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderActions.ACTION_EXACT_ALARM_TRIGGER
        }
        return PendingIntent.getBroadcast(
            context,
            EXACT_ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildAlarmShowPendingIntent(context: Context): PendingIntent {
        val showIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            ALARM_SHOW_REQUEST_CODE,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun cancelScheduledExactAlarm(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (am != null) {
            runCatching { am.cancel(buildAlarmPendingIntent(context)) }
        }
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(WORK_REMINDER_NEXT) }
    }

    /**
     * Schedules an exact-second alarm via Android AlarmManager (preferring `setAlarmClock`
     * which is Doze-exempt and delivers zero-drift exact-time alerts), plus a WorkManager
     * backup in case the process was force-stopped.
     */
    fun scheduleNextExactCheck(context: Context, triggerAtMillis: Long) {
        val now = System.currentTimeMillis()
        val exactAt = triggerAtMillis.coerceAtLeast(now + 1_000L)
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

        if (am != null) {
            val triggerPi = buildAlarmPendingIntent(context)
            runCatching { am.cancel(triggerPi) }

            val scheduledExact = if (canScheduleExactAlarms(context)) {
                runCatching {
                    val info = AlarmManager.AlarmClockInfo(exactAt, buildAlarmShowPendingIntent(context))
                    am.setAlarmClock(info, triggerPi)
                    true
                }.getOrElse {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, exactAt, triggerPi)
                        } else {
                            am.setExact(AlarmManager.RTC_WAKEUP, exactAt, triggerPi)
                        }
                        true
                    }.getOrDefault(false)
                }
            } else {
                false
            }

            if (!scheduledExact) {
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, exactAt, triggerPi)
                    } else {
                        am.set(AlarmManager.RTC_WAKEUP, exactAt, triggerPi)
                    }
                }
            }
        }

        // Redundant WorkManager safety net (does not interfere with exact AlarmManager trigger)
        val delayMs = (exactAt - now).coerceAtLeast(1_000L)
        val req = OneTimeWorkRequestBuilder<ReminderCheckWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_REMINDER_NEXT,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }
    }

    /**
     * Always schedules the earliest upcoming pending reminder across the whole database
     * so creating a later reminder never overwrites an earlier scheduled reminder.
     */
    suspend fun rescheduleEarliestActiveReminder(context: Context) {
        val db = AppDatabase.getInstance(context)
        val now = System.currentTimeMillis()
        val nextAt = db.itemReminderDao().getNextPendingTriggerAt(now)
        if (nextAt != null) {
            scheduleNextExactCheck(context, nextAt)
        } else {
            cancelScheduledExactAlarm(context)
        }
    }

    suspend fun evaluateDueRemindersNow(context: Context): Int {
        val db = AppDatabase.getInstance(context)
        val prefs = PreferencesStore(context).getSnapshot()
        if (!prefs.notificationsEnabled) return 0

        val now = System.currentTimeMillis()
        val dueList = db.itemReminderDao().getDueReminders(now)
        val toNotify = mutableListOf<Pair<ItemReminderEntity, Boolean>>()

        dueList.forEach { rem ->
            val effectiveAt = rem.snoozedUntil ?: rem.triggerAt
            if (!rem.isTriggered || (rem.snoozedUntil != null && now >= rem.snoozedUntil)) {
                toNotify += rem to false
                db.itemReminderDao().update(
                    rem.copy(
                        isTriggered = true,
                        snoozedUntil = null
                    )
                )
            } else {
                // Overdue escalation if > 3 hours past trigger and still undismissed
                val hoursLate = (now - effectiveAt) / 3_600_000L
                val nextEsc = when {
                    hoursLate >= 24L && rem.escalationLevel < 2 -> 2
                    hoursLate >= 3L && rem.escalationLevel < 1 -> 1
                    else -> rem.escalationLevel
                }
                if (nextEsc > rem.escalationLevel) {
                    val escalated = rem.copy(escalationLevel = nextEsc)
                    toNotify += escalated to true
                    db.itemReminderDao().update(escalated)
                }
            }
        }

        if (toNotify.isNotEmpty()) {
            // Play loud alert immediately via the higher of phone Alarm or Media volume streams
            // (so it is clearly audible even when Notification volume is lowered/muted!).
            val directPlayed = TaskAlertSoundManager.playAlertSound(
                context = context,
                customPath = prefs.taskAlertSoundPath,
                maxDurationMs = 20_000L,
                loopShortClips = true,
                vibrate = true
            )
            toNotify.forEach { (rem, overdueNotice) ->
                fireNotificationForReminder(
                    context = context,
                    db = db,
                    rem = rem,
                    overdueNotice = overdueNotice,
                    customSoundPath = prefs.taskAlertSoundPath,
                    directPlaybackActive = directPlayed
                )
            }
        }

        rescheduleEarliestActiveReminder(context)
        return toNotify.size
    }

    private suspend fun fireNotificationForReminder(
        context: Context,
        db: AppDatabase,
        rem: ItemReminderEntity,
        overdueNotice: Boolean,
        customSoundPath: String,
        directPlaybackActive: Boolean
    ) {
        val notifDbId = db.notificationDao().insert(
            NotificationEntity(
                ownerUserId = rem.ownerUserId,
                type = if (overdueNotice) "REMINDER_ESCALATED" else "ITEM_REMINDER",
                title = if (overdueNotice) "Overdue Escalation: ${rem.titleSnapshot}" else "Reminder: ${rem.titleSnapshot}",
                message = "${rem.targetType} alert • ${DateTimeUtil.formatDateTime(rem.triggerAt)}"
            )
        )
        val systemNotifId = (rem.id.toInt() + 9000)

        fun buildAction(action: String, label: String): NotificationCompat.Action {
            val intent = Intent(context, ReminderActionReceiver::class.java).apply {
                this.action = action
                putExtra(ReminderActions.EXTRA_REMINDER_ID, rem.id)
                putExtra(ReminderActions.EXTRA_NOTIFICATION_ID, systemNotifId)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                (rem.id.toInt() * 10 + action.hashCode()).and(0x7FFFFFFF),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return NotificationCompat.Action.Builder(R.mipmap.ic_launcher, label, pi).build()
        }

        val soundUri = TaskAlertSoundManager.resolveNotificationSoundUri(context, customSoundPath)
        val channelId = NotificationHelper.ensureTaskReminderChannel(
            context = context,
            soundUri = soundUri,
            directPlaybackActive = directPlaybackActive
        )

        val actions = listOf(
            buildAction(ReminderActions.ACTION_STOP_SOUND, "Stop Sound"),
            buildAction(ReminderActions.ACTION_SNOOZE_10M, "Snooze 10m"),
            buildAction(ReminderActions.ACTION_MARK_DONE, "Done")
        )
        NotificationHelper.postSystemNotification(
            context = context,
            channelId = channelId,
            notificationId = systemNotifId.coerceAtLeast(notifDbId.toInt()),
            title = if (overdueNotice) "Overdue Alert: ${rem.titleSnapshot}" else rem.titleSnapshot.ifBlank { "Task Reminder" },
            message = if (overdueNotice) {
                "This ${rem.targetType.lowercase()} reminder is overdue — tap Stop Sound, Snooze 10m, or Done."
            } else {
                "Exact ${rem.targetType.lowercase()} alert (${DateTimeUtil.formatDateTime(rem.triggerAt)})"
            },
            actions = actions,
            customSoundUri = if (directPlaybackActive) null else soundUri
        )
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val pendingResult = goAsync()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FinPlayPro:ExactReminderAlarm")?.apply {
                setReferenceCounted(false)
                acquire(25_000L)
            }
        }.getOrNull()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                        ReminderScheduler.ensurePeriodicWorker(context)
                        ReminderScheduler.evaluateDueRemindersNow(context)
                    }
                    else -> {
                        ReminderScheduler.evaluateDueRemindersNow(context)
                    }
                }
            } finally {
                runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
                pendingResult.finish()
            }
        }
    }
}

class ReminderCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ReminderScheduler.evaluateDueRemindersNow(applicationContext)
        return Result.success()
    }
}

class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Any tap on Stop Sound / Snooze / +1 Day / Done immediately silences the active alert audio
        TaskAlertSoundManager.stopPlayback()

        val remId = intent.getLongExtra(ReminderActions.EXTRA_REMINDER_ID, -1L)
        val notifId = intent.getIntExtra(ReminderActions.EXTRA_NOTIFICATION_ID, -1)
        if (notifId != -1) {
            runCatching { NotificationManagerCompat.from(context).cancel(notifId) }
        }
        if (intent.action == ReminderActions.ACTION_STOP_SOUND || remId <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDatabase.getInstance(context)
                val existing = db.itemReminderDao().getById(remId) ?: return@launch
                val now = System.currentTimeMillis()
                when (intent.action) {
                    ReminderActions.ACTION_SNOOZE_10M -> {
                        val until = now + 10L * 60L * 1000L
                        db.itemReminderDao().update(existing.copy(snoozedUntil = until, isDismissed = false))
                        ReminderScheduler.rescheduleEarliestActiveReminder(context)
                    }
                    ReminderActions.ACTION_SNOOZE_30M -> {
                        val until = now + 30L * 60L * 1000L
                        db.itemReminderDao().update(existing.copy(snoozedUntil = until, isDismissed = false))
                        ReminderScheduler.rescheduleEarliestActiveReminder(context)
                    }
                    ReminderActions.ACTION_RESCHEDULE_1D -> {
                        val nextDay = existing.triggerAt.coerceAtLeast(now) + 24L * 60L * 60L * 1000L
                        db.itemReminderDao().update(
                            existing.copy(triggerAt = nextDay, snoozedUntil = null, isTriggered = false, isDismissed = false)
                        )
                        ReminderScheduler.rescheduleEarliestActiveReminder(context)
                    }
                    ReminderActions.ACTION_MARK_DONE -> {
                        if (existing.repeatType == "NONE") {
                            db.itemReminderDao().update(existing.copy(isDismissed = true, snoozedUntil = null))
                        } else {
                            val stepDays = when (existing.repeatType) {
                                "DAILY" -> 1L
                                "WEEKLY" -> 7L
                                "MONTHLY" -> 30L
                                "YEARLY" -> 365L
                                else -> existing.repeatIntervalDays.coerceAtLeast(1).toLong()
                            }
                            val nextAt = maxOf(existing.triggerAt, now) + stepDays * 86_400_000L
                            db.itemReminderDao().update(
                                existing.copy(triggerAt = nextAt, snoozedUntil = null, isTriggered = false, isDismissed = false)
                            )
                        }
                        ReminderScheduler.rescheduleEarliestActiveReminder(context)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
