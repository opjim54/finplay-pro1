package com.example.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import com.example.data.local.NotificationEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.RecurringFrequency
import com.example.domain.NotificationHelper
import java.util.Calendar
import java.util.concurrent.TimeUnit

class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = PreferencesStore(applicationContext)
        val state = prefs.getSnapshot()
        val scheduledActive = state.backupScheduleFrequency != BackupScheduleFrequency.OFF ||
            state.dailyAutoBackupEnabled
        if (!state.autoBackupOnNewData && !scheduledActive && !state.pendingCloudSync) {
            return Result.success()
        }

        if (state.currentUserId <= 0L) {
            return Result.success()
        }
        val repo = com.example.data.repository.FinanceRepository(applicationContext)
        // Always refresh sanitized local device mirror safely offline-first (scoped to current user)
        runCatching {
            val snapshot = repo.buildFullDatabaseSnapshot(scope = "USER_BACKUP", ownerUserId = state.currentUserId)
            val encoded = BackupArchiveCodec.encode(
                snapshot = snapshot,
                appVersion = snapshot.appVersion,
                accountEmail = state.connectedGmail,
                passphrase = null,
                isAdminMaster = false
            )
            repo.driveClient.saveLocalMirrorBytes(encoded.archiveBytes)
        }

        val fbEmail = repo.cloudVault.currentFirebaseEmail()?.trim().orEmpty()
        val emailMatchesOrUnset = fbEmail.isBlank() || fbEmail.equals(state.connectedGmail.trim(), ignoreCase = true)
        val hasCloudTarget = state.connectedGmail.isNotBlank() && state.driveAuthorized && emailMatchesOrUnset
        if (!hasCloudTarget) {
            return Result.success()
        }

        val isScheduledRun = tags.contains(BackupScheduler.TAG_SCHEDULED_BACKUP)
        if (!repo.isNetworkOnline()) {
            return Result.retry()
        }
        return try {
            val synced = repo.syncPendingDriveBackupQuietly(
                forceIfUnchanged = isScheduledRun,
                postNotifications = true
            )
            if (isScheduledRun && state.backupScheduleFrequency != BackupScheduleFrequency.OFF) {
                prefs.setNextScheduledBackupAt(
                    BackupScheduler.computeNextScheduledTimestamp(state.backupScheduleFrequency)
                )
            }
            if (synced) {
                Result.success()
            } else {
                val updated = prefs.getSnapshot()
                val errLower = updated.lastBackupError.lowercase()
                val needsUserAction = errLower.contains("passphrase") ||
                    errLower.contains("approve google drive") ||
                    errLower.contains("permission") ||
                    errLower.contains("reconnect")
                if (needsUserAction || runAttemptCount >= 4) {
                    Result.success()
                } else {
                    Result.retry()
                }
            }
        } catch (_: Exception) {
            NotificationHelper.cancelBackupProgressNotification(applicationContext)
            if (runAttemptCount < 4) Result.retry() else Result.success()
        }
    }
}

class RecurringWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = com.example.data.repository.FinanceRepository(applicationContext)
        val db = AppDatabase.getInstance(applicationContext)
        val prefsStore = PreferencesStore(applicationContext)
        val prefs = prefsStore.getSnapshot()
        val now = System.currentTimeMillis()

        // Delegate to repository's atomic, mutex-guarded transactional recurring processor
        val processedCount = repo.processDueRecurringRules()

        if (prefs.notificationsEnabled && prefs.currentUserId > 0L) {
            val isBn = prefs.language == com.example.i18n.AppLanguage.BANGLA
            if (prefs.savingsRemindersEnabled) {
                val dayKey = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(now))
                if (prefsStore.getLastSavingsReminderDay() != dayKey) {
                    val sevenDaysAhead = now + 7L * 24L * 60L * 60L * 1000L
                    val pendingGoals = db.savingsGoalDao().getByUserOnce(prefs.currentUserId)
                        .filter { it.savedAmount < it.targetAmount && it.expectedDate in 1L..sevenDaysAhead }
                    if (pendingGoals.isNotEmpty()) {
                        val firstGoal = pendingGoals.first()
                        val title = if (isBn) "সঞ্চয় লক্ষ্য রিমাইন্ডার" else "Savings Goal Reminder"
                        val message = if (isBn) {
                            "\"${firstGoal.name}\" লক্ষ্যের নির্ধারিত তারিখ নিকটবর্তী (${pendingGoals.size} টি লক্ষ্য সক্রিয়)।"
                        } else {
                            "Target date approaching for \"${firstGoal.name}\" (${pendingGoals.size} goal(s) due soon)."
                        }
                        val notifId = db.notificationDao().insert(
                            NotificationEntity(
                                ownerUserId = prefs.currentUserId,
                                type = "SAVINGS_REMINDER",
                                title = title,
                                message = message
                            )
                        )
                        NotificationHelper.postSystemNotification(
                            applicationContext,
                            NotificationHelper.CHANNEL_REMINDERS,
                            (notifId + 6000).toInt(),
                            title,
                            message
                        )
                        prefsStore.setLastSavingsReminderDay(dayKey)
                    }
                }
            }

            if (prefs.monthlyReportReminderEnabled) {
                val cal = Calendar.getInstance().apply { timeInMillis = now }
                val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
                val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
                val monthKey = com.example.domain.DateTimeUtil.monthKey(now)
                if ((dayOfMonth <= 3 || dayOfMonth >= maxDay - 1) && prefsStore.getLastMonthlyReportMonth() != monthKey) {
                    val title = if (isBn) "মাসিক আর্থিক রিপোর্ট প্রস্তুত" else "Monthly Financial Report Ready"
                    val message = if (isBn) {
                        "আপনার মাসিক আয়, ব্যয় ও সঞ্চয়ের তুলনামূলক রিপোর্ট অ্যানালিটিক্স ট্যাবে দেখুন।"
                    } else {
                        "Review your monthly income, expense, and savings breakdown in Analytics."
                    }
                    val notifId = db.notificationDao().insert(
                        NotificationEntity(
                            ownerUserId = prefs.currentUserId,
                            type = "MONTHLY_REPORT",
                            title = title,
                            message = message
                        )
                    )
                    NotificationHelper.postSystemNotification(
                        applicationContext,
                        NotificationHelper.CHANNEL_REMINDERS,
                        (notifId + 7000).toInt(),
                        title,
                        message
                    )
                    prefsStore.setLastMonthlyReportMonth(monthKey)
                }
            }
        }

        com.example.domain.ReminderScheduler.evaluateDueRemindersNow(applicationContext)

        if (processedCount > 0 && prefs.autoBackupOnNewData) {
            BackupScheduler.enqueueOnChangeAutoBackup(applicationContext)
        }
        return Result.success()
    }

    companion object {
        fun advanceTimestamp(from: Long, frequency: RecurringFrequency): Long {
            val cal = Calendar.getInstance().apply { timeInMillis = from }
            when (frequency) {
                RecurringFrequency.DAILY -> cal.add(Calendar.DAY_OF_YEAR, 1)
                RecurringFrequency.WEEKLY -> cal.add(Calendar.WEEK_OF_YEAR, 1)
                RecurringFrequency.MONTHLY -> cal.add(Calendar.MONTH, 1)
                RecurringFrequency.YEARLY -> cal.add(Calendar.YEAR, 1)
            }
            return cal.timeInMillis
        }
    }
}

object BackupScheduler {
    private const val WORK_ON_CHANGE_DRIVE = "smart_finance_drive_auto_backup"
    private const val WORK_SCHEDULED_DRIVE = "smart_finance_daily_drive_backup"
    private const val WORK_RECURRING = "smart_finance_recurring_processor"
    const val TAG_SCHEDULED_BACKUP = "fynplay_scheduled_drive_backup"
    private const val ON_CHANGE_DEBOUNCE_SECONDS = 3L

    fun enqueueOnChangeAutoBackup(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInitialDelay(ON_CHANGE_DEBOUNCE_SECONDS, TimeUnit.SECONDS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_ON_CHANGE_DRIVE,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelPendingOnChangeBackup(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_ON_CHANGE_DRIVE)
    }

    fun configureScheduledBackup(context: Context, frequency: BackupScheduleFrequency) {
        val wm = WorkManager.getInstance(context)
        if (frequency == BackupScheduleFrequency.OFF) {
            wm.cancelUniqueWork(WORK_SCHEDULED_DRIVE)
            return
        }
        val intervalHours = when (frequency) {
            BackupScheduleFrequency.DAILY -> 24L
            BackupScheduleFrequency.WEEKLY -> 168L
            BackupScheduleFrequency.OFF -> return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(intervalHours, TimeUnit.HOURS)
            .addTag(TAG_SCHEDULED_BACKUP)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK_SCHEDULED_DRIVE,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun configureDailyAutoBackup(context: Context, enabled: Boolean) {
        configureScheduledBackup(
            context = context,
            frequency = if (enabled) BackupScheduleFrequency.DAILY else BackupScheduleFrequency.OFF
        )
    }

    fun computeNextScheduledTimestamp(
        frequency: BackupScheduleFrequency,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        return when (frequency) {
            BackupScheduleFrequency.OFF -> 0L
            BackupScheduleFrequency.DAILY -> nowMillis + 24L * 60L * 60L * 1000L
            BackupScheduleFrequency.WEEKLY -> nowMillis + 7L * 24L * 60L * 60L * 1000L
        }
    }

    fun ensureRecurringWorker(context: Context) {
        val request = PeriodicWorkRequestBuilder<RecurringWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_RECURRING,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
