package com.example

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import com.example.data.backup.BackupScheduler
import com.example.data.repository.FinanceRepository
import com.example.domain.NotificationHelper
import com.example.i18n.LanguageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmartFinanceApp : Application(), Configuration.Provider {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var repository: FinanceRepository
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(Log.WARN)
            .build()

    override fun onCreate() {
        super.onCreate()
        com.example.security.SecurityShield.init(this)
        runCatching { android.webkit.WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG) }
        repository = FinanceRepository(this)
        LanguageManager.bind(repository.prefs)
        NotificationHelper.ensureChannels(this)
        BackupScheduler.ensureRecurringWorker(this)
        com.example.domain.ReminderScheduler.ensurePeriodicWorker(this)

        applicationScope.launch {
            repository.ensureInitialized()
            val prefs = repository.prefs.getSnapshot()
            val taskSoundUri = com.example.domain.TaskAlertSoundManager.resolveNotificationSoundUri(
                this@SmartFinanceApp,
                prefs.taskAlertSoundPath
            )
            NotificationHelper.ensureTaskReminderChannel(this@SmartFinanceApp, taskSoundUri)
            val effectiveSchedule = prefs.backupScheduleFrequency
            BackupScheduler.configureScheduledBackup(this@SmartFinanceApp, effectiveSchedule)
            if (effectiveSchedule != com.example.data.backup.BackupScheduleFrequency.OFF && prefs.nextScheduledBackupAt == 0L) {
                repository.prefs.setNextScheduledBackupAt(
                    BackupScheduler.computeNextScheduledTimestamp(effectiveSchedule)
                )
            }
            repository.processDueRecurringRules()
            com.example.domain.ReminderScheduler.evaluateDueRemindersNow(this@SmartFinanceApp)
            val scheduleIntervalMs = when (effectiveSchedule) {
                com.example.data.backup.BackupScheduleFrequency.DAILY -> 24L * 60L * 60L * 1000L
                com.example.data.backup.BackupScheduleFrequency.WEEKLY -> 7L * 24L * 60L * 60L * 1000L
                com.example.data.backup.BackupScheduleFrequency.OFF -> Long.MAX_VALUE
            }
            val isScheduledOverdue = effectiveSchedule != com.example.data.backup.BackupScheduleFrequency.OFF &&
                (prefs.lastDriveBackupAt == 0L || System.currentTimeMillis() - prefs.lastDriveBackupAt >= scheduleIntervalMs)
            if (repository.isNetworkOnline() &&
                (prefs.connectedGmail.isNotBlank() || prefs.driveAuthorized) &&
                (prefs.pendingCloudSync || isScheduledOverdue)
            ) {
                repository.syncPendingDriveBackupQuietly(
                    forceIfUnchanged = isScheduledOverdue,
                    postNotifications = false
                )
            }
        }
    }
}
