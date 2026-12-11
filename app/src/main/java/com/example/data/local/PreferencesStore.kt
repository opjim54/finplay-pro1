package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.backup.BackupPreferencesSnapshot
import com.example.data.backup.BackupScheduleFrequency
import com.example.i18n.AppLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_finance_prefs")

data class UserPreferencesState(
    val currentUserId: Long = -1L,
    val activeProfileId: Long = 1L,
    val rememberSession: Boolean = true,
    val isAdminSession: Boolean = false,
    val language: AppLanguage = AppLanguage.BANGLA,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val currencyCode: String = "BDT",
    val pinEnabled: Boolean = false,
    val pinHash: String = "",
    val pinSalt: String = "",
    val pinLength: Int = 4,
    val biometricEnabled: Boolean = false,
    val connectedGmail: String = "",
    val driveAuthorized: Boolean = false,
    val pendingCloudSync: Boolean = false,
    val lastDriveBackupAt: Long = 0L,
    val lastDriveBackupStatus: String = "",
    val lastBackupSizeBytes: Long = 0L,
    val lastBackupContentHash: String = "",
    val lastBackupFileId: String = "",
    val lastBackupError: String = "",
    val nextScheduledBackupAt: Long = 0L,
    val autoBackupOnNewData: Boolean = true,
    val dailyAutoBackupEnabled: Boolean = true,
    val backupScheduleFrequency: BackupScheduleFrequency = BackupScheduleFrequency.DAILY,
    val backupRetentionCount: Int = 10,
    val backupEncryptionEnabled: Boolean = false,
    val backupPassphraseHint: String = "",
    val cachedDriveHistoryJson: String = "[]",
    val notificationsEnabled: Boolean = true,
    val budgetWarningsEnabled: Boolean = true,
    val savingsRemindersEnabled: Boolean = true,
    val monthlyReportReminderEnabled: Boolean = true,
    val billRemindersEnabled: Boolean = true,
    val aiAutoFailoverEnabled: Boolean = true,
    val taskAlertSoundPath: String = "",
    val taskAlertSoundName: String = "I See You Siren (Default)"
)

class PreferencesStore(context: Context) {
    private val prefsDataStore: DataStore<Preferences> = context.applicationContext.dataStore
    private object Keys {
        val CURRENT_USER_ID = longPreferencesKey("current_user_id")
        val ACTIVE_PROFILE_ID = longPreferencesKey("active_profile_id")
        val REMEMBER_SESSION = booleanPreferencesKey("remember_session")
        val IS_ADMIN_SESSION = booleanPreferencesKey("is_admin_session")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val CURRENCY_CODE = stringPreferencesKey("currency_code")
        val PIN_ENABLED = booleanPreferencesKey("pin_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val PIN_SALT = stringPreferencesKey("pin_salt")
        val PIN_LENGTH = intPreferencesKey("pin_length")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val CONNECTED_GMAIL = stringPreferencesKey("connected_gmail")
        val DRIVE_AUTHORIZED = booleanPreferencesKey("drive_authorized")
        val PENDING_CLOUD_SYNC = booleanPreferencesKey("pending_cloud_sync")
        val LAST_DRIVE_BACKUP_AT = longPreferencesKey("last_drive_backup_at")
        val LAST_DRIVE_BACKUP_STATUS = stringPreferencesKey("last_drive_backup_status")
        val LAST_BACKUP_SIZE_BYTES = longPreferencesKey("last_backup_size_bytes")
        val LAST_BACKUP_CONTENT_HASH = stringPreferencesKey("last_backup_content_hash")
        val LAST_BACKUP_FILE_ID = stringPreferencesKey("last_backup_file_id")
        val LAST_BACKUP_ERROR = stringPreferencesKey("last_backup_error")
        val NEXT_SCHEDULED_BACKUP_AT = longPreferencesKey("next_scheduled_backup_at")
        val AUTO_BACKUP_ON_NEW_DATA = booleanPreferencesKey("auto_backup_on_new_data")
        val DAILY_AUTO_BACKUP = booleanPreferencesKey("daily_auto_backup")
        val BACKUP_SCHEDULE_FREQUENCY = stringPreferencesKey("backup_schedule_frequency")
        val BACKUP_RETENTION_COUNT = intPreferencesKey("backup_retention_count")
        val BACKUP_ENCRYPTION_ENABLED = booleanPreferencesKey("backup_encryption_enabled")
        val BACKUP_PASSPHRASE_HINT = stringPreferencesKey("backup_passphrase_hint")
        val CACHED_DRIVE_HISTORY_JSON = stringPreferencesKey("cached_drive_history_json")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val BUDGET_WARNINGS = booleanPreferencesKey("budget_warnings")
        val SAVINGS_REMINDERS = booleanPreferencesKey("savings_reminders")
        val MONTHLY_REPORT_REMINDER = booleanPreferencesKey("monthly_report_reminder")
        val BILL_REMINDERS = booleanPreferencesKey("bill_reminders")
        val LAST_SAVINGS_REMINDER_DAY = stringPreferencesKey("last_savings_reminder_day")
        val LAST_MONTHLY_REPORT_MONTH = stringPreferencesKey("last_monthly_report_month")
        val AI_AUTO_FAILOVER = booleanPreferencesKey("ai_auto_failover")
        val TASK_ALERT_SOUND_PATH = stringPreferencesKey("task_alert_sound_path")
        val TASK_ALERT_SOUND_NAME = stringPreferencesKey("task_alert_sound_name")
    }

    val state: Flow<UserPreferencesState> = prefsDataStore.data.map { prefs ->
        val legacyDaily = prefs[Keys.DAILY_AUTO_BACKUP] ?: true
        val scheduleFreq = BackupScheduleFrequency.fromName(
            prefs[Keys.BACKUP_SCHEDULE_FREQUENCY],
            legacyDailyFallback = legacyDaily
        )
        UserPreferencesState(
            currentUserId = prefs[Keys.CURRENT_USER_ID] ?: -1L,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID] ?: 1L,
            rememberSession = prefs[Keys.REMEMBER_SESSION] ?: true,
            isAdminSession = prefs[Keys.IS_ADMIN_SESSION] ?: false,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            themeMode = runCatching {
                ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name)
            }.getOrDefault(ThemeMode.SYSTEM),
            currencyCode = prefs[Keys.CURRENCY_CODE] ?: "BDT",
            pinEnabled = prefs[Keys.PIN_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: "",
            pinSalt = prefs[Keys.PIN_SALT] ?: "",
            pinLength = (prefs[Keys.PIN_LENGTH] ?: 4).coerceIn(4, 6),
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            connectedGmail = prefs[Keys.CONNECTED_GMAIL] ?: "",
            driveAuthorized = prefs[Keys.DRIVE_AUTHORIZED] ?: false,
            pendingCloudSync = prefs[Keys.PENDING_CLOUD_SYNC] ?: false,
            lastDriveBackupAt = prefs[Keys.LAST_DRIVE_BACKUP_AT] ?: 0L,
            lastDriveBackupStatus = prefs[Keys.LAST_DRIVE_BACKUP_STATUS] ?: "",
            lastBackupSizeBytes = prefs[Keys.LAST_BACKUP_SIZE_BYTES] ?: 0L,
            lastBackupContentHash = prefs[Keys.LAST_BACKUP_CONTENT_HASH] ?: "",
            lastBackupFileId = prefs[Keys.LAST_BACKUP_FILE_ID] ?: "",
            lastBackupError = prefs[Keys.LAST_BACKUP_ERROR] ?: "",
            nextScheduledBackupAt = prefs[Keys.NEXT_SCHEDULED_BACKUP_AT] ?: 0L,
            autoBackupOnNewData = prefs[Keys.AUTO_BACKUP_ON_NEW_DATA] ?: true,
            dailyAutoBackupEnabled = scheduleFreq != BackupScheduleFrequency.OFF,
            backupScheduleFrequency = scheduleFreq,
            backupRetentionCount = (prefs[Keys.BACKUP_RETENTION_COUNT] ?: 10).coerceIn(3, 50),
            backupEncryptionEnabled = prefs[Keys.BACKUP_ENCRYPTION_ENABLED] ?: false,
            backupPassphraseHint = prefs[Keys.BACKUP_PASSPHRASE_HINT] ?: "",
            cachedDriveHistoryJson = prefs[Keys.CACHED_DRIVE_HISTORY_JSON] ?: "[]",
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            budgetWarningsEnabled = prefs[Keys.BUDGET_WARNINGS] ?: true,
            savingsRemindersEnabled = prefs[Keys.SAVINGS_REMINDERS] ?: true,
            monthlyReportReminderEnabled = prefs[Keys.MONTHLY_REPORT_REMINDER] ?: true,
            billRemindersEnabled = prefs[Keys.BILL_REMINDERS] ?: true,
            aiAutoFailoverEnabled = prefs[Keys.AI_AUTO_FAILOVER] ?: true,
            taskAlertSoundPath = prefs[Keys.TASK_ALERT_SOUND_PATH] ?: "",
            taskAlertSoundName = prefs[Keys.TASK_ALERT_SOUND_NAME]
                ?.takeIf { it.isNotBlank() }
                ?: "I See You Siren (Default)"
        )
    }

    suspend fun getSnapshot(): UserPreferencesState = state.first()

    private fun saveUserScopeLocked(prefs: androidx.datastore.preferences.core.MutablePreferences, userId: Long) {
        if (userId <= 0L) return
        val u = userId.toString()
        prefs[stringPreferencesKey("connected_gmail_u_$u")] = prefs[Keys.CONNECTED_GMAIL] ?: ""
        prefs[booleanPreferencesKey("drive_authorized_u_$u")] = prefs[Keys.DRIVE_AUTHORIZED] ?: false
        prefs[longPreferencesKey("active_profile_u_$u")] = prefs[Keys.ACTIVE_PROFILE_ID] ?: 1L
        prefs[booleanPreferencesKey("pending_cloud_sync_u_$u")] = prefs[Keys.PENDING_CLOUD_SYNC] ?: false
        prefs[longPreferencesKey("last_drive_backup_at_u_$u")] = prefs[Keys.LAST_DRIVE_BACKUP_AT] ?: 0L
        prefs[stringPreferencesKey("last_drive_backup_status_u_$u")] = prefs[Keys.LAST_DRIVE_BACKUP_STATUS] ?: ""
        prefs[longPreferencesKey("last_backup_size_u_$u")] = prefs[Keys.LAST_BACKUP_SIZE_BYTES] ?: 0L
        prefs[stringPreferencesKey("last_backup_hash_u_$u")] = prefs[Keys.LAST_BACKUP_CONTENT_HASH] ?: ""
        prefs[stringPreferencesKey("last_backup_file_u_$u")] = prefs[Keys.LAST_BACKUP_FILE_ID] ?: ""
        prefs[stringPreferencesKey("last_backup_err_u_$u")] = prefs[Keys.LAST_BACKUP_ERROR] ?: ""
        prefs[stringPreferencesKey("cached_drive_history_u_$u")] = prefs[Keys.CACHED_DRIVE_HISTORY_JSON] ?: "[]"
        prefs[booleanPreferencesKey("pin_enabled_u_$u")] = prefs[Keys.PIN_ENABLED] ?: false
        prefs[stringPreferencesKey("pin_hash_u_$u")] = prefs[Keys.PIN_HASH] ?: ""
        prefs[stringPreferencesKey("pin_salt_u_$u")] = prefs[Keys.PIN_SALT] ?: ""
        prefs[intPreferencesKey("pin_length_u_$u")] = prefs[Keys.PIN_LENGTH] ?: 4
        prefs[booleanPreferencesKey("biometric_enabled_u_$u")] = prefs[Keys.BIOMETRIC_ENABLED] ?: false
    }

    private fun clearActiveUserScopeLocked(prefs: androidx.datastore.preferences.core.MutablePreferences) {
        prefs[Keys.CONNECTED_GMAIL] = ""
        prefs[Keys.DRIVE_AUTHORIZED] = false
        prefs[Keys.ACTIVE_PROFILE_ID] = 1L
        prefs[Keys.PENDING_CLOUD_SYNC] = false
        prefs[Keys.LAST_DRIVE_BACKUP_AT] = 0L
        prefs[Keys.LAST_DRIVE_BACKUP_STATUS] = ""
        prefs[Keys.LAST_BACKUP_SIZE_BYTES] = 0L
        prefs[Keys.LAST_BACKUP_CONTENT_HASH] = ""
        prefs[Keys.LAST_BACKUP_FILE_ID] = ""
        prefs[Keys.LAST_BACKUP_ERROR] = ""
        prefs[Keys.CACHED_DRIVE_HISTORY_JSON] = "[]"
        prefs[Keys.PIN_ENABLED] = false
        prefs[Keys.PIN_HASH] = ""
        prefs[Keys.PIN_SALT] = ""
        prefs[Keys.PIN_LENGTH] = 4
        prefs[Keys.BIOMETRIC_ENABLED] = false
    }

    private fun loadUserScopeLocked(prefs: androidx.datastore.preferences.core.MutablePreferences, userId: Long) {
        clearActiveUserScopeLocked(prefs)
        if (userId <= 0L) return
        val u = userId.toString()
        prefs[Keys.CONNECTED_GMAIL] = prefs[stringPreferencesKey("connected_gmail_u_$u")] ?: ""
        prefs[Keys.DRIVE_AUTHORIZED] = prefs[booleanPreferencesKey("drive_authorized_u_$u")] ?: false
        prefs[Keys.ACTIVE_PROFILE_ID] = prefs[longPreferencesKey("active_profile_u_$u")] ?: 1L
        prefs[Keys.PENDING_CLOUD_SYNC] = prefs[booleanPreferencesKey("pending_cloud_sync_u_$u")] ?: false
        prefs[Keys.LAST_DRIVE_BACKUP_AT] = prefs[longPreferencesKey("last_drive_backup_at_u_$u")] ?: 0L
        prefs[Keys.LAST_DRIVE_BACKUP_STATUS] = prefs[stringPreferencesKey("last_drive_backup_status_u_$u")] ?: ""
        prefs[Keys.LAST_BACKUP_SIZE_BYTES] = prefs[longPreferencesKey("last_backup_size_u_$u")] ?: 0L
        prefs[Keys.LAST_BACKUP_CONTENT_HASH] = prefs[stringPreferencesKey("last_backup_hash_u_$u")] ?: ""
        prefs[Keys.LAST_BACKUP_FILE_ID] = prefs[stringPreferencesKey("last_backup_file_u_$u")] ?: ""
        prefs[Keys.LAST_BACKUP_ERROR] = prefs[stringPreferencesKey("last_backup_err_u_$u")] ?: ""
        prefs[Keys.CACHED_DRIVE_HISTORY_JSON] = prefs[stringPreferencesKey("cached_drive_history_u_$u")] ?: "[]"
        prefs[Keys.PIN_ENABLED] = prefs[booleanPreferencesKey("pin_enabled_u_$u")] ?: false
        prefs[Keys.PIN_HASH] = prefs[stringPreferencesKey("pin_hash_u_$u")] ?: ""
        prefs[Keys.PIN_SALT] = prefs[stringPreferencesKey("pin_salt_u_$u")] ?: ""
        prefs[Keys.PIN_LENGTH] = prefs[intPreferencesKey("pin_length_u_$u")] ?: 4
        prefs[Keys.BIOMETRIC_ENABLED] = prefs[booleanPreferencesKey("biometric_enabled_u_$u")] ?: false
    }

    suspend fun setSession(userId: Long, remember: Boolean, isAdmin: Boolean = false) {
        prefsDataStore.edit {
            val prevUserId = it[Keys.CURRENT_USER_ID] ?: -1L
            val prevIsAdmin = it[Keys.IS_ADMIN_SESSION] ?: false
            if (prevUserId > 0L && !prevIsAdmin) {
                saveUserScopeLocked(it, prevUserId)
            }
            if (isAdmin || userId != prevUserId) {
                if (isAdmin || userId <= 0L) {
                    clearActiveUserScopeLocked(it)
                } else {
                    loadUserScopeLocked(it, userId)
                }
            }
            it[Keys.CURRENT_USER_ID] = userId
            it[Keys.REMEMBER_SESSION] = remember
            it[Keys.IS_ADMIN_SESSION] = isAdmin
        }
    }

    suspend fun setActiveProfileId(profileId: Long) {
        prefsDataStore.edit {
            it[Keys.ACTIVE_PROFILE_ID] = profileId
            val uid = it[Keys.CURRENT_USER_ID] ?: -1L
            if (uid > 0L) {
                it[longPreferencesKey("active_profile_u_$uid")] = profileId
            }
        }
    }

    suspend fun clearSession() {
        prefsDataStore.edit {
            val prevUserId = it[Keys.CURRENT_USER_ID] ?: -1L
            val prevIsAdmin = it[Keys.IS_ADMIN_SESSION] ?: false
            if (prevUserId > 0L && !prevIsAdmin) {
                saveUserScopeLocked(it, prevUserId)
            }
            clearActiveUserScopeLocked(it)
            it[Keys.CURRENT_USER_ID] = -1L
            it[Keys.IS_ADMIN_SESSION] = false
        }
    }

    suspend fun getDeletedProfileIds(userId: Long): Set<Long> {
        if (userId <= 0L) return emptySet()
        val raw = prefsDataStore.data.map {
            it[stringPreferencesKey("deleted_profiles_u_$userId")] ?: ""
        }.first()
        return raw.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
    }

    suspend fun markProfileDeleted(userId: Long, profileId: Long) {
        if (userId <= 0L || profileId <= 0L) return
        val key = stringPreferencesKey("deleted_profiles_u_$userId")
        prefsDataStore.edit {
            val cur = (it[key] ?: "").split(',').mapNotNull { t -> t.trim().toLongOrNull() }.toMutableSet()
            cur.add(profileId)
            it[key] = cur.joinToString(",")
        }
    }

    suspend fun unmarkProfileDeleted(userId: Long, profileId: Long) {
        if (userId <= 0L || profileId <= 0L) return
        val key = stringPreferencesKey("deleted_profiles_u_$userId")
        prefsDataStore.edit {
            val cur = (it[key] ?: "").split(',').mapNotNull { t -> t.trim().toLongOrNull() }.toMutableSet()
            cur.remove(profileId)
            it[key] = cur.joinToString(",")
        }
    }

    suspend fun setLanguage(language: AppLanguage) {
        prefsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        prefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setCurrencyCode(code: String) {
        prefsDataStore.edit { it[Keys.CURRENCY_CODE] = code }
    }

    suspend fun setPin(enabled: Boolean, hash: String = "", salt: String = "", pinLength: Int = 4) {
        prefsDataStore.edit {
            it[Keys.PIN_ENABLED] = enabled
            if (hash.isNotEmpty()) {
                it[Keys.PIN_HASH] = hash
                it[Keys.PIN_SALT] = salt
                it[Keys.PIN_LENGTH] = pinLength.coerceIn(4, 6)
            }
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        prefsDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setConnectedGmail(email: String) {
        prefsDataStore.edit {
            if (email.isNotBlank()) {
                it[Keys.CONNECTED_GMAIL] = email
            }
        }
    }

    suspend fun setDriveConnection(email: String, authorized: Boolean) {
        prefsDataStore.edit {
            if (email.isNotBlank()) it[Keys.CONNECTED_GMAIL] = email
            it[Keys.DRIVE_AUTHORIZED] = authorized
            if (authorized) {
                it[Keys.LAST_BACKUP_ERROR] = ""
            }
            val uid = it[Keys.CURRENT_USER_ID] ?: -1L
            if (uid > 0L) saveUserScopeLocked(it, uid)
        }
    }

    suspend fun clearDriveConnection() {
        prefsDataStore.edit {
            it[Keys.CONNECTED_GMAIL] = ""
            it[Keys.DRIVE_AUTHORIZED] = false
            it[Keys.PENDING_CLOUD_SYNC] = false
            it[Keys.LAST_DRIVE_BACKUP_STATUS] = ""
            it[Keys.LAST_BACKUP_CONTENT_HASH] = ""
            it[Keys.LAST_BACKUP_FILE_ID] = ""
            it[Keys.LAST_BACKUP_ERROR] = ""
            it[Keys.CACHED_DRIVE_HISTORY_JSON] = "[]"
            val uid = it[Keys.CURRENT_USER_ID] ?: -1L
            if (uid > 0L) saveUserScopeLocked(it, uid)
        }
    }

    suspend fun setPendingCloudSync(pending: Boolean) {
        prefsDataStore.edit { it[Keys.PENDING_CLOUD_SYNC] = pending }
    }

    suspend fun setDriveBackupStatus(
        timestamp: Long,
        status: String,
        pending: Boolean? = null,
        sizeBytes: Long? = null,
        contentHash: String? = null,
        fileId: String? = null,
        errorMessage: String? = null
    ) {
        prefsDataStore.edit {
            if (timestamp > 0L) it[Keys.LAST_DRIVE_BACKUP_AT] = timestamp
            it[Keys.LAST_DRIVE_BACKUP_STATUS] = status
            pending?.let { p -> it[Keys.PENDING_CLOUD_SYNC] = p }
            sizeBytes?.let { sz -> it[Keys.LAST_BACKUP_SIZE_BYTES] = sz.coerceAtLeast(0L) }
            contentHash?.let { h -> it[Keys.LAST_BACKUP_CONTENT_HASH] = h }
            fileId?.let { fid -> it[Keys.LAST_BACKUP_FILE_ID] = fid }
            if (errorMessage != null) {
                it[Keys.LAST_BACKUP_ERROR] = errorMessage
            } else if (timestamp > 0L && pending == false) {
                it[Keys.LAST_BACKUP_ERROR] = ""
            }
        }
    }

    suspend fun setLastBackupError(errorMessage: String) {
        prefsDataStore.edit { it[Keys.LAST_BACKUP_ERROR] = errorMessage }
    }

    suspend fun recordBackupUploadMetadata(
        sizeBytes: Long,
        contentHash: String,
        fileId: String
    ) {
        prefsDataStore.edit {
            it[Keys.LAST_BACKUP_SIZE_BYTES] = sizeBytes.coerceAtLeast(0L)
            it[Keys.LAST_BACKUP_CONTENT_HASH] = contentHash
            it[Keys.LAST_BACKUP_FILE_ID] = fileId
            it[Keys.LAST_BACKUP_ERROR] = ""
        }
    }

    suspend fun setAutoBackupOnNewData(enabled: Boolean) {
        prefsDataStore.edit { it[Keys.AUTO_BACKUP_ON_NEW_DATA] = enabled }
    }

    suspend fun setDailyAutoBackupEnabled(enabled: Boolean) {
        setBackupScheduleFrequency(
            if (enabled) BackupScheduleFrequency.DAILY else BackupScheduleFrequency.OFF
        )
    }

    suspend fun setBackupScheduleFrequency(frequency: BackupScheduleFrequency, nextRunAt: Long? = null) {
        prefsDataStore.edit {
            it[Keys.BACKUP_SCHEDULE_FREQUENCY] = frequency.name
            it[Keys.DAILY_AUTO_BACKUP] = frequency != BackupScheduleFrequency.OFF
            val computedNext = nextRunAt ?: when (frequency) {
                BackupScheduleFrequency.OFF -> 0L
                BackupScheduleFrequency.DAILY -> System.currentTimeMillis() + 24L * 60L * 60L * 1000L
                BackupScheduleFrequency.WEEKLY -> System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
            }
            it[Keys.NEXT_SCHEDULED_BACKUP_AT] = computedNext
        }
    }

    suspend fun setNextScheduledBackupAt(timestamp: Long) {
        prefsDataStore.edit { it[Keys.NEXT_SCHEDULED_BACKUP_AT] = timestamp.coerceAtLeast(0L) }
    }

    suspend fun setBackupRetentionCount(count: Int) {
        prefsDataStore.edit { it[Keys.BACKUP_RETENTION_COUNT] = count.coerceIn(3, 50) }
    }

    suspend fun setBackupEncryptionConfig(enabled: Boolean, passphraseHint: String = "") {
        prefsDataStore.edit {
            it[Keys.BACKUP_ENCRYPTION_ENABLED] = enabled
            it[Keys.BACKUP_PASSPHRASE_HINT] = if (enabled) passphraseHint.trim().take(80) else ""
        }
    }

    suspend fun setCachedDriveHistoryJson(historyJson: String) {
        prefsDataStore.edit { it[Keys.CACHED_DRIVE_HISTORY_JSON] = historyJson }
    }

    suspend fun resetBackupSettingsToDefault() {
        val nextDaily = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
        prefsDataStore.edit {
            it[Keys.AUTO_BACKUP_ON_NEW_DATA] = true
            it[Keys.DAILY_AUTO_BACKUP] = true
            it[Keys.BACKUP_SCHEDULE_FREQUENCY] = BackupScheduleFrequency.DAILY.name
            it[Keys.NEXT_SCHEDULED_BACKUP_AT] = nextDaily
            it[Keys.BACKUP_RETENTION_COUNT] = 10
            it[Keys.BACKUP_ENCRYPTION_ENABLED] = false
            it[Keys.BACKUP_PASSPHRASE_HINT] = ""
            it[Keys.LAST_BACKUP_ERROR] = ""
        }
    }

    suspend fun setNotificationSettings(
        enabled: Boolean? = null,
        budgetWarnings: Boolean? = null,
        savingsReminders: Boolean? = null,
        monthlyReport: Boolean? = null,
        billReminders: Boolean? = null
    ) {
        prefsDataStore.edit { prefs ->
            enabled?.let { prefs[Keys.NOTIFICATIONS_ENABLED] = it }
            budgetWarnings?.let { prefs[Keys.BUDGET_WARNINGS] = it }
            savingsReminders?.let { prefs[Keys.SAVINGS_REMINDERS] = it }
            monthlyReport?.let { prefs[Keys.MONTHLY_REPORT_REMINDER] = it }
            billReminders?.let { prefs[Keys.BILL_REMINDERS] = it }
        }
    }

    suspend fun getLastSavingsReminderDay(): String =
        prefsDataStore.data.map { it[Keys.LAST_SAVINGS_REMINDER_DAY] ?: "" }.first()

    suspend fun setLastSavingsReminderDay(dayKey: String) {
        prefsDataStore.edit { it[Keys.LAST_SAVINGS_REMINDER_DAY] = dayKey }
    }

    suspend fun getLastMonthlyReportMonth(): String =
        prefsDataStore.data.map { it[Keys.LAST_MONTHLY_REPORT_MONTH] ?: "" }.first()

    suspend fun setLastMonthlyReportMonth(monthKey: String) {
        prefsDataStore.edit { it[Keys.LAST_MONTHLY_REPORT_MONTH] = monthKey }
    }

    suspend fun setAiAutoFailoverEnabled(enabled: Boolean) {
        prefsDataStore.edit { it[Keys.AI_AUTO_FAILOVER] = enabled }
    }

    suspend fun setTaskAlertSound(path: String, displayName: String) {
        prefsDataStore.edit {
            it[Keys.TASK_ALERT_SOUND_PATH] = path
            it[Keys.TASK_ALERT_SOUND_NAME] = displayName.ifBlank { "I See You Siren (Default)" }
        }
    }

    suspend fun resetTaskAlertSoundToDefault() {
        prefsDataStore.edit {
            it[Keys.TASK_ALERT_SOUND_PATH] = ""
            it[Keys.TASK_ALERT_SOUND_NAME] = "I See You Siren (Default)"
        }
    }

    suspend fun restoreFromSnapshot(
        snapshot: BackupPreferencesSnapshot,
        preserveConnectedDrive: Boolean = true
    ) {
        val freq = BackupScheduleFrequency.fromName(
            snapshot.backupScheduleFrequency,
            legacyDailyFallback = snapshot.dailyAutoBackupEnabled
        )
        prefsDataStore.edit { prefs ->
            prefs[Keys.LANGUAGE] = snapshot.languageCode
            prefs[Keys.THEME_MODE] = runCatching {
                ThemeMode.valueOf(snapshot.themeMode).name
            }.getOrDefault(ThemeMode.SYSTEM.name)
            prefs[Keys.CURRENCY_CODE] = snapshot.currencyCode
            if (snapshot.activeProfileId > 0L) {
                prefs[Keys.ACTIVE_PROFILE_ID] = snapshot.activeProfileId
            }
            if (!preserveConnectedDrive && snapshot.connectedGmail.isNotBlank()) {
                prefs[Keys.CONNECTED_GMAIL] = snapshot.connectedGmail
            }
            prefs[Keys.AUTO_BACKUP_ON_NEW_DATA] = snapshot.autoBackupOnNewData
            prefs[Keys.DAILY_AUTO_BACKUP] = freq != BackupScheduleFrequency.OFF
            prefs[Keys.BACKUP_SCHEDULE_FREQUENCY] = freq.name
            prefs[Keys.BACKUP_RETENTION_COUNT] = snapshot.backupRetentionCount.coerceIn(3, 50)
            prefs[Keys.NOTIFICATIONS_ENABLED] = snapshot.notificationsEnabled
            prefs[Keys.BUDGET_WARNINGS] = snapshot.budgetWarningsEnabled
            prefs[Keys.SAVINGS_REMINDERS] = snapshot.savingsRemindersEnabled
            prefs[Keys.MONTHLY_REPORT_REMINDER] = snapshot.monthlyReportReminderEnabled
            prefs[Keys.BILL_REMINDERS] = snapshot.billRemindersEnabled
            prefs[Keys.AI_AUTO_FAILOVER] = snapshot.aiAutoFailoverEnabled
            prefs[Keys.PENDING_CLOUD_SYNC] = false
            val uid = prefs[Keys.CURRENT_USER_ID] ?: -1L
            if (uid > 0L) saveUserScopeLocked(prefs, uid)
        }
    }
}
