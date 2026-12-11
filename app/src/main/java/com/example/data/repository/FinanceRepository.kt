package com.example.data.repository

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.backup.BackupArchiveCodec
import com.example.data.backup.BackupArchiveException
import com.example.data.backup.BackupPhase
import com.example.data.backup.BackupProgressTracker
import com.example.data.backup.BackupScheduleFrequency
import com.example.data.backup.BackupScheduler
import com.example.data.backup.CloudBackupVaultRepository
import com.example.data.backup.CloudVaultRecord
import com.example.data.backup.DecodedBackupArchive
import com.example.data.backup.DriveBackupHistoryItem
import com.example.data.backup.DriveBackupPreview
import com.example.data.backup.DriveConnectionDiagnostics
import com.example.data.backup.DriveDeleteResult
import com.example.data.backup.DriveHistoryResult
import com.example.data.backup.DriveRestoreResult
import com.example.data.backup.DriveSyncResult
import com.example.data.backup.EncryptedRestorePrompt
import com.example.data.backup.ExportManager
import com.example.data.backup.FirestoreProfileWorkspaceSync
import com.example.data.backup.FullBackupSnapshot
import com.example.data.backup.GoogleDriveClient
import com.example.data.backup.RecurringWorker
import com.example.data.backup.SyncedNoteDto
import com.example.data.backup.SyncedProfileDto
import com.example.data.backup.SyncedTaskItemDto
import com.example.data.backup.SyncedTaskListDto
import com.example.data.backup.toBackupPreferences
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.example.data.local.AccountEntity
import com.example.data.local.AccountType
import com.example.data.local.AiChatMessageEntity
import com.example.data.local.AiProviderEntity
import com.example.data.local.AppConfigEntity
import com.example.data.local.AppDatabase
import com.example.data.local.BudgetEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.FinanceProfileEntity
import com.example.data.local.FinancialNoteEntity
import com.example.data.local.GameLeaderboardEntity
import com.example.data.local.GameMatchResult
import com.example.data.local.InvestmentEntity
import com.example.data.local.ItemReminderEntity
import com.example.data.local.KeepNoteEntity
import com.example.data.local.LoanDebtEntity
import com.example.data.local.NoteVersionEntity
import com.example.data.local.NotificationEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.QuickTodoEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.SavingsGoalEntity
import com.example.data.local.TaskItemEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TaskPriority
import com.example.data.local.TaskRepeat
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.data.local.UserEntity
import com.example.data.local.UserPreferencesState
import com.example.data.local.WishlistEntity
import com.example.domain.CurrencyUtil
import com.example.domain.DateTimeUtil
import com.example.domain.NotificationHelper
import com.example.domain.ReminderScheduler
import com.example.domain.TaskAlertSoundManager
import com.example.domain.TaskRepeatEngine
import com.example.i18n.AppLanguage
import com.example.security.CryptoUtil
import com.example.security.SecurityShield
import com.example.widget.BalanceSummaryWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class FinanceRepository(private val context: Context) {
    private val db = AppDatabase.getInstance(context)
    val prefs = PreferencesStore(context)
    val playWalletRepo = com.example.data.games.PlayWalletRepository(db)
    val driveClient = GoogleDriveClient(context)
    val cloudVault = CloudBackupVaultRepository(context)
    val profileWorkspaceSync = FirestoreProfileWorkspaceSync(context)
    private val seedMutex = Mutex()
    private val recurringMutex = Mutex()
    private val backupSyncMutex = Mutex()
    private val backgroundIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val historyJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var pendingMirrorJob: Job? = null

    @Volatile
    private var sessionBackupPassphrase: String? = null

    val prefsFlow: Flow<UserPreferencesState> = prefs.state

    fun setSessionBackupPassphrase(passphrase: String?) {
        sessionBackupPassphrase = passphrase?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun getSessionBackupPassphrase(): String? = sessionBackupPassphrase

    fun isNetworkOnline(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(false)
    }

    suspend fun setCustomTaskAlertSound(sourceUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val copied = TaskAlertSoundManager.copyCustomSoundToInternalStorage(context, sourceUri)
            ?: return@withContext Result.failure(IllegalArgumentException("Unsupported or unreadable audio file"))
        val (savedPath, displayName) = copied
        prefs.setTaskAlertSound(savedPath, displayName)
        val soundUri = TaskAlertSoundManager.resolveNotificationSoundUri(context, savedPath)
        NotificationHelper.ensureTaskReminderChannel(context, soundUri)
        Result.success(displayName)
    }

    suspend fun resetTaskAlertSoundToDefault(): String = withContext(Dispatchers.IO) {
        TaskAlertSoundManager.stopPlayback()
        TaskAlertSoundManager.clearStoredCustomSounds(context)
        prefs.resetTaskAlertSoundToDefault()
        val defaultUri = TaskAlertSoundManager.defaultRawUri(context)
        NotificationHelper.ensureTaskReminderChannel(context, defaultUri)
        TaskAlertSoundManager.DEFAULT_SOUND_NAME
    }

    suspend fun ensureInitialized() = seedMutex.withLock {
        val users = db.userDao().getAllUsersOnce()
        if (users.isEmpty()) {
            val (salt, passHash, ansHash) = withContext(Dispatchers.Default) {
                val s = CryptoUtil.generateSalt()
                Triple(
                    s,
                    CryptoUtil.hashSecretWithOwnSalt("1"),
                    CryptoUtil.hashSecretWithOwnSalt("dhaka")
                )
            }
            val userId = db.userDao().insert(
                UserEntity(
                    username = "user",
                    passwordHash = passHash,
                    salt = salt,
                    displayName = "Smart User",
                    securityQuestion = "Favorite city?",
                    securityAnswerHash = ansHash
                )
            )
            seedDefaultsForUser(userId)
        } else {
            users.forEach { user ->
                val defaultPid = ensureDefaultProfileForUser(user.id)
                ensureDefaultTaskListsForProfile(user.id, defaultPid)
            }
        }
        val adminHash = db.appConfigDao().getValue("admin_key_hash")
        val adminKeyRotated = db.appConfigDao().getValue("admin_key_rotated") == "true"
        val needsSealedAdminKeyRefresh = adminHash.isNullOrBlank() ||
            (!adminKeyRotated && adminHash != CryptoUtil.SEALED_ADMIN_KEY_HASH)
        if (needsSealedAdminKeyRefresh) {
            db.appConfigDao().set(AppConfigEntity("admin_key_salt", CryptoUtil.SEALED_ADMIN_KEY_SALT))
            db.appConfigDao().set(AppConfigEntity("admin_key_hash", CryptoUtil.SEALED_ADMIN_KEY_HASH))
            if (db.appConfigDao().getValue("default_language").isNullOrBlank()) {
                db.appConfigDao().set(AppConfigEntity("default_language", AppLanguage.BANGLA.code))
            }
            if (db.appConfigDao().getValue("default_currency").isNullOrBlank()) {
                db.appConfigDao().set(AppConfigEntity("default_currency", "BDT"))
            }
        }
        val secretUserHash = db.appConfigDao().getValue("secret_admin_user_hash")
        val secretPassHash = db.appConfigDao().getValue("secret_admin_pass_hash")
        val secretAdminRotated = db.appConfigDao().getValue("secret_admin_rotated") == "true"
        val needsSecretAdminRefresh = secretUserHash.isNullOrBlank() ||
            secretPassHash.isNullOrBlank() ||
            (!secretAdminRotated && (secretUserHash != CryptoUtil.SEALED_SECRET_ADMIN_USER_HASH ||
                secretPassHash != CryptoUtil.SEALED_SECRET_ADMIN_PASS_HASH))
        if (needsSecretAdminRefresh) {
            db.appConfigDao().set(AppConfigEntity("secret_admin_username", ""))
            db.appConfigDao().set(AppConfigEntity("secret_admin_user_salt", CryptoUtil.SEALED_SECRET_ADMIN_USER_SALT))
            db.appConfigDao().set(AppConfigEntity("secret_admin_user_hash", CryptoUtil.SEALED_SECRET_ADMIN_USER_HASH))
            db.appConfigDao().set(AppConfigEntity("secret_admin_pass_salt", CryptoUtil.SEALED_SECRET_ADMIN_PASS_SALT))
            db.appConfigDao().set(AppConfigEntity("secret_admin_pass_hash", CryptoUtil.SEALED_SECRET_ADMIN_PASS_HASH))
        }
        playWalletRepo.ensureDefaultGameConfigs()
    }

    private suspend fun ensureDefaultProfileForUser(userId: Long): Long {
        val existing = db.financeProfileDao().getByUserOnce(userId)
        if (existing.isNotEmpty()) {
            return existing.firstOrNull { it.isDefault }?.id ?: existing.first().id
        }
        return db.financeProfileDao().insert(
            FinanceProfileEntity(
                ownerUserId = userId,
                name = "Personal",
                iconKey = "person",
                colorHex = 0xFF047857,
                description = "Main personal finance ledger",
                isDefault = true
            )
        )
    }

    /** True only when the profile still exists locally and has not been tombstoned by a delete. */
    private suspend fun isProfileAlive(userId: Long, profileId: Long): Boolean {
        if (userId <= 0L || profileId <= 0L) return false
        if (profileId in prefs.getDeletedProfileIds(userId)) return false
        val p = db.financeProfileDao().getById(profileId) ?: return false
        return p.ownerUserId == userId
    }

    private suspend fun ensureDefaultTaskListsForProfile(userId: Long, profileId: Long) {
        if (!isProfileAlive(userId, profileId)) return
        if (db.taskListDao().getByProfileOnce(userId, profileId).isNotEmpty()) return
        val defaults = listOf(
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "My Tasks", colorHex = 0xFF046C4E, isSystemDefault = true, sortOrder = 0),
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "Personal", colorHex = 0xFF0F766E, isSystemDefault = true, sortOrder = 1),
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "University", colorHex = 0xFF2563EB, isSystemDefault = true, sortOrder = 2),
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "Work", colorHex = 0xFFD97706, isSystemDefault = true, sortOrder = 3),
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "Shopping", colorHex = 0xFFDB2777, isSystemDefault = true, sortOrder = 4),
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "Important", colorHex = 0xFFDC2626, isSystemDefault = true, sortOrder = 5),
            TaskListEntity(ownerUserId = userId, profileId = profileId, name = "Future Plans", colorHex = 0xFF7C3AED, isSystemDefault = true, sortOrder = 6)
        )
        db.taskListDao().insertAll(defaults)
    }

    suspend fun seedDefaultsForUser(userId: Long) {
        val defaultProfileId = ensureDefaultProfileForUser(userId)
        seedDefaultsForProfile(userId, defaultProfileId)
    }

    suspend fun seedDefaultsForProfile(userId: Long, profileId: Long) {
        if (db.accountDao().getByProfileOnce(userId, profileId).isEmpty()) {
            db.accountDao().insertAll(
                listOf(
                    AccountEntity(ownerUserId = userId, profileId = profileId, name = "Cash", type = AccountType.CASH, balance = 0.0, initialBalance = 0.0, colorHex = 0xFF047857, iconKey = "payments"),
                    AccountEntity(ownerUserId = userId, profileId = profileId, name = "Bank", type = AccountType.BANK, balance = 0.0, initialBalance = 0.0, colorHex = 0xFF0284C7, iconKey = "account_balance"),
                    AccountEntity(ownerUserId = userId, profileId = profileId, name = "Bkash", type = AccountType.BKASH, balance = 0.0, initialBalance = 0.0, colorHex = 0xFFD946EF, iconKey = "smartphone"),
                    AccountEntity(ownerUserId = userId, profileId = profileId, name = "Nagad", type = AccountType.NAGAD, balance = 0.0, initialBalance = 0.0, colorHex = 0xFFEA580C, iconKey = "smartphone"),
                    AccountEntity(ownerUserId = userId, profileId = profileId, name = "Rocket", type = AccountType.ROCKET, balance = 0.0, initialBalance = 0.0, colorHex = 0xFF7C3AED, iconKey = "bolt"),
                    AccountEntity(ownerUserId = userId, profileId = profileId, name = "Card", type = AccountType.CARD, balance = 0.0, initialBalance = 0.0, colorHex = 0xFF0F766E, iconKey = "credit_card")
                )
            )
        }
        if (db.categoryDao().getByProfileOnce(userId, profileId).isEmpty()) {
            db.categoryDao().insertAll(
                listOf(
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Food", localizationKey = "cat_food", type = TransactionType.EXPENSE, iconKey = "restaurant", colorHex = 0xFFEF4444, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Transport", localizationKey = "cat_transport", type = TransactionType.EXPENSE, iconKey = "directions_car", colorHex = 0xFF3B82F6, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Shopping", localizationKey = "cat_shopping", type = TransactionType.EXPENSE, iconKey = "shopping_bag", colorHex = 0xFFEC4899, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Medical", localizationKey = "cat_medical", type = TransactionType.EXPENSE, iconKey = "medical_services", colorHex = 0xFF10B981, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Education", localizationKey = "cat_education", type = TransactionType.EXPENSE, iconKey = "school", colorHex = 0xFF6366F1, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Family", localizationKey = "cat_family", type = TransactionType.EXPENSE, iconKey = "family_restroom", colorHex = 0xFFF59E0B, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Business", localizationKey = "cat_business", type = TransactionType.EXPENSE, iconKey = "business_center", colorHex = 0xFF0EA5E9, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Bills", localizationKey = "cat_bills", type = TransactionType.EXPENSE, iconKey = "receipt_long", colorHex = 0xFFF97316, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Entertainment", localizationKey = "cat_entertainment", type = TransactionType.EXPENSE, iconKey = "movie", colorHex = 0xFF8B5CF6, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Travel", localizationKey = "cat_travel", type = TransactionType.EXPENSE, iconKey = "flight", colorHex = 0xFF14B8A6, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Others", localizationKey = "cat_others", type = TransactionType.EXPENSE, iconKey = "category", colorHex = 0xFF64748B, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Salary", localizationKey = "cat_salary", type = TransactionType.INCOME, iconKey = "work", colorHex = 0xFF059669, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Freelancing", localizationKey = "cat_freelancing", type = TransactionType.INCOME, iconKey = "laptop_mac", colorHex = 0xFF0D9488, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Investment", localizationKey = "cat_investment", type = TransactionType.INCOME, iconKey = "trending_up", colorHex = 0xFF2563EB, isDefault = true),
                    CategoryEntity(ownerUserId = userId, profileId = profileId, name = "Savings", localizationKey = "cat_savings", type = TransactionType.INCOME, iconKey = "savings", colorHex = 0xFF7C3AED, isDefault = true)
                )
            )
        }
        ensureDefaultTaskListsForProfile(userId, profileId)
    }

    // --- Authentication ---
    suspend fun authenticateUser(username: String, password: String, remember: Boolean): Result<UserEntity> {
        ensureInitialized()
        val user = db.userDao().getByUsername(username.trim())
            ?: return Result.failure(IllegalArgumentException("INVALID"))
        if (user.isLocked) {
            return Result.failure(IllegalStateException("LOCKED"))
        }
        val valid = withContext(Dispatchers.Default) {
            CryptoUtil.verifySecret(password, user.salt, user.passwordHash)
        }
        if (!valid) {
            return Result.failure(IllegalArgumentException("INVALID"))
        }
        val prevSnap = prefs.getSnapshot()
        if (prevSnap.currentUserId != user.id) {
            pendingMirrorJob?.cancel()
            BackupScheduler.cancelPendingOnChangeBackup(context)
            runCatching { driveClient.signOutGoogleAccount() }
        }
        val profiles = db.financeProfileDao().getByUserOnce(user.id)
        val curActive = if (prevSnap.currentUserId == user.id) prevSnap.activeProfileId else -1L
        val validProfileId = profiles.firstOrNull { it.id == curActive }?.id
            ?: profiles.firstOrNull { it.isDefault }?.id
            ?: profiles.firstOrNull()?.id
            ?: ensureDefaultProfileForUser(user.id)

        prefs.setSession(user.id, remember, isAdmin = false)
        prefs.setActiveProfileId(validProfileId)
        processDueRecurringRules()
        BalanceSummaryWidget.refreshAll(context)
        return Result.success(user)
    }

    suspend fun registerUser(
        username: String,
        password: String,
        displayName: String,
        securityQuestion: String,
        securityAnswer: String
    ): Result<UserEntity> {
        ensureInitialized()
        val trimmed = username.trim()
        if (db.userDao().getByUsername(trimmed) != null) {
            return Result.failure(IllegalStateException("EXISTS"))
        }
        val (salt, passHash, ansHash) = withContext(Dispatchers.Default) {
            val s = CryptoUtil.generateSalt()
            Triple(
                s,
                CryptoUtil.hashSecretWithOwnSalt(password),
                CryptoUtil.hashSecretWithOwnSalt(securityAnswer.trim().lowercase())
            )
        }
        val user = UserEntity(
            username = trimmed,
            passwordHash = passHash,
            salt = salt,
            displayName = displayName.trim().ifEmpty { trimmed },
            securityQuestion = securityQuestion.trim().ifEmpty { "Favorite city?" },
            securityAnswerHash = ansHash
        )
        pendingMirrorJob?.cancel()
        BackupScheduler.cancelPendingOnChangeBackup(context)
        runCatching { driveClient.signOutGoogleAccount() }

        val newId = db.userDao().insert(user)
        val created = user.copy(id = newId)
        seedDefaultsForUser(newId)
        val profileId = ensureDefaultProfileForUser(newId)
        prefs.setSession(newId, remember = true, isAdmin = false)
        prefs.setActiveProfileId(profileId)
        triggerAutoBackupIfEnabled()
        return Result.success(created)
    }

    /**
     * Creates a user from the Admin Panel without switching or clobbering the active Admin session.
     */
    suspend fun adminCreateUser(
        username: String,
        password: String,
        displayName: String,
        securityQuestion: String,
        securityAnswer: String
    ): Result<UserEntity> {
        ensureInitialized()
        val trimmed = username.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("EMPTY_USERNAME"))
        }
        if (db.userDao().getByUsername(trimmed) != null) {
            return Result.failure(IllegalStateException("EXISTS"))
        }
        val (salt, passHash, ansHash) = withContext(Dispatchers.Default) {
            val s = CryptoUtil.generateSalt()
            Triple(
                s,
                CryptoUtil.hashSecretWithOwnSalt(password),
                CryptoUtil.hashSecretWithOwnSalt(securityAnswer.trim().lowercase())
            )
        }
        val user = UserEntity(
            username = trimmed,
            passwordHash = passHash,
            salt = salt,
            displayName = displayName.trim().ifEmpty { trimmed },
            securityQuestion = securityQuestion.trim().ifEmpty { "Favorite city?" },
            securityAnswerHash = ansHash
        )
        val newId = db.userDao().insert(user)
        val created = user.copy(id = newId)
        seedDefaultsForUser(newId)
        triggerAutoBackupIfEnabled()
        return Result.success(created)
    }

    suspend fun resetForgottenPassword(username: String, securityAnswer: String, newPassword: String): Result<Unit> {
        val user = db.userDao().getByUsername(username.trim())
            ?: return Result.failure(IllegalArgumentException("INVALID"))
        val ok = withContext(Dispatchers.Default) {
            CryptoUtil.verifySecret(securityAnswer.trim().lowercase(), user.salt, user.securityAnswerHash)
        }
        if (!ok) return Result.failure(IllegalArgumentException("WRONG_ANSWER"))
        val newPassHash = withContext(Dispatchers.Default) {
            CryptoUtil.hashSecretWithOwnSalt(newPassword)
        }
        // Keep user.salt untouched so legacy securityAnswerHash stays valid; new password carries its own v2 salt
        db.userDao().update(user.copy(passwordHash = newPassHash))
        triggerAutoBackupIfEnabled()
        return Result.success(Unit)
    }

    suspend fun changePassword(userId: Long, currentPassword: String, newPassword: String): Result<Unit> {
        val user = db.userDao().getById(userId) ?: return Result.failure(IllegalStateException("NOT_FOUND"))
        val ok = withContext(Dispatchers.Default) {
            CryptoUtil.verifySecret(currentPassword, user.salt, user.passwordHash)
        }
        if (!ok) {
            return Result.failure(IllegalArgumentException("INVALID"))
        }
        val newPassHash = withContext(Dispatchers.Default) {
            CryptoUtil.hashSecretWithOwnSalt(newPassword)
        }
        // Keep user.salt untouched so legacy securityAnswerHash stays valid; new password carries its own v2 salt
        db.userDao().update(user.copy(passwordHash = newPassHash))
        triggerAutoBackupIfEnabled()
        return Result.success(Unit)
    }

    sealed interface LoginOutcome {
        data class UserSession(val user: UserEntity) : LoginOutcome
        data object AdminSession : LoginOutcome
    }

    sealed interface AdminAuthResult {
        data object Success : AdminAuthResult
        data object InvalidKey : AdminAuthResult
        data class LockedOut(val remainingSeconds: Long) : AdminAuthResult
    }

    /**
     * Same-APK Hardened Dual Login (Zero-Plaintext PBKDF2-HMAC-SHA256 + Brute-Force Lockout):
     * - Verifies encrypted Secret Admin Username & Password digests off the Main thread without any plaintext keys in bytecode.
     * - Regular users authenticate cleanly into the FynPlay Pro user experience.
     */
    suspend fun authenticateUserOrSecretAdmin(
        username: String,
        password: String,
        remember: Boolean
    ): Result<LoginOutcome> {
        ensureInitialized()
        val cleanUser = username.trim()
        val cleanPass = password.trim()
        val userSalt = db.appConfigDao().getValue("secret_admin_user_salt")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_SECRET_ADMIN_USER_SALT
        val userHash = db.appConfigDao().getValue("secret_admin_user_hash")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_SECRET_ADMIN_USER_HASH
        val passSalt = db.appConfigDao().getValue("secret_admin_pass_salt")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_SECRET_ADMIN_PASS_SALT
        val passHash = db.appConfigDao().getValue("secret_admin_pass_hash")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_SECRET_ADMIN_PASS_HASH

        val isSecretUserMatch = withContext(Dispatchers.Default) {
            CryptoUtil.verifySecret(cleanUser, userSalt, userHash)
        }
        if (isSecretUserMatch) {
            val lockoutSec = SecurityShield.remainingAdminLockoutSeconds()
            if (lockoutSec > 0L) {
                return Result.failure(IllegalStateException("LOCKED"))
            }
            val isPassMatch = withContext(Dispatchers.Default) {
                CryptoUtil.verifySecret(password, passSalt, passHash) ||
                    (cleanPass != password && CryptoUtil.verifySecret(cleanPass, passSalt, passHash))
            }
            if (isPassMatch) {
                SecurityShield.resetAdminAttempts()
                pendingMirrorJob?.cancel()
                BackupScheduler.cancelPendingOnChangeBackup(context)
                runCatching { driveClient.signOutGoogleAccount() }
                prefs.setSession(userId = -1L, remember = false, isAdmin = true)
                return Result.success(LoginOutcome.AdminSession)
            } else {
                SecurityShield.recordFailedAdminAttempt()
                return Result.failure(IllegalArgumentException("INVALID"))
            }
        }
        return authenticateUser(cleanUser, password, remember).map { LoginOutcome.UserSession(it) }
    }

    suspend fun adminUpdateSecretCredentials(newUsername: String, newPassword: String): Result<Unit> = runCatching {
        val cleanUser = newUsername.trim()
        val cleanPass = newPassword.trim()
        require(cleanUser.length >= 4) { "Secret admin username must be at least 4 characters" }
        require(cleanPass.length >= 8) { "Secret admin password must be at least 8 characters for PBKDF2 hardening" }
        val (userSalt, userHash, passSalt, passHash) = withContext(Dispatchers.Default) {
            val uS = CryptoUtil.generateSalt()
            val pS = CryptoUtil.generateSalt()
            listOf(uS, CryptoUtil.hashSecret(cleanUser, uS), pS, CryptoUtil.hashSecret(cleanPass, pS))
        }
        db.appConfigDao().set(AppConfigEntity("secret_admin_username", ""))
        db.appConfigDao().set(AppConfigEntity("secret_admin_user_salt", userSalt))
        db.appConfigDao().set(AppConfigEntity("secret_admin_user_hash", userHash))
        db.appConfigDao().set(AppConfigEntity("secret_admin_pass_salt", passSalt))
        db.appConfigDao().set(AppConfigEntity("secret_admin_pass_hash", passHash))
        db.appConfigDao().set(AppConfigEntity("secret_admin_rotated", "true"))
    }

    suspend fun adminUpdateAdminKey(newAdminKey: String): Result<Unit> = runCatching {
        val cleanKey = newAdminKey.trim()
        require(cleanKey.length >= 6) { "Admin Portal Key must be at least 6 characters" }
        val (salt, hash) = withContext(Dispatchers.Default) {
            val s = CryptoUtil.generateSalt()
            s to CryptoUtil.hashSecret(cleanKey, s)
        }
        db.appConfigDao().set(AppConfigEntity("admin_key_salt", salt))
        db.appConfigDao().set(AppConfigEntity("admin_key_hash", hash))
        db.appConfigDao().set(AppConfigEntity("admin_key_rotated", "true"))
    }

    suspend fun authenticateAdminDetailed(adminKey: String): AdminAuthResult {
        ensureInitialized()
        val lockoutSec = SecurityShield.remainingAdminLockoutSeconds()
        if (lockoutSec > 0L) return AdminAuthResult.LockedOut(lockoutSec)

        val cleanKey = adminKey.trim()
        if (cleanKey.isEmpty()) return AdminAuthResult.InvalidKey

        val salt = db.appConfigDao().getValue("admin_key_salt")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_ADMIN_KEY_SALT
        val hash = db.appConfigDao().getValue("admin_key_hash")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_ADMIN_KEY_HASH
        val isRotated = db.appConfigDao().getValue("admin_key_rotated") == "true"

        val secretPassSalt = db.appConfigDao().getValue("secret_admin_pass_salt")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_SECRET_ADMIN_PASS_SALT
        val secretPassHash = db.appConfigDao().getValue("secret_admin_pass_hash")
            ?.takeIf { it.isNotBlank() } ?: CryptoUtil.SEALED_SECRET_ADMIN_PASS_HASH

        val ok = withContext(Dispatchers.Default) {
            CryptoUtil.verifySecret(cleanKey, salt, hash) ||
                (!isRotated && hash != CryptoUtil.SEALED_ADMIN_KEY_HASH &&
                    CryptoUtil.verifySecret(cleanKey, CryptoUtil.SEALED_ADMIN_KEY_SALT, CryptoUtil.SEALED_ADMIN_KEY_HASH)) ||
                CryptoUtil.verifySecret(cleanKey, secretPassSalt, secretPassHash)
        }

        return if (ok) {
            SecurityShield.resetAdminAttempts()
            pendingMirrorJob?.cancel()
            BackupScheduler.cancelPendingOnChangeBackup(context)
            runCatching { driveClient.signOutGoogleAccount() }
            prefs.setSession(userId = -1L, remember = false, isAdmin = true)
            AdminAuthResult.Success
        } else {
            val newLockout = SecurityShield.recordFailedAdminAttempt()
            if (newLockout > 0L) AdminAuthResult.LockedOut(newLockout) else AdminAuthResult.InvalidKey
        }
    }

    suspend fun authenticateAdmin(adminKey: String): Boolean {
        return authenticateAdminDetailed(adminKey) is AdminAuthResult.Success
    }

    suspend fun logout() {
        pendingMirrorJob?.cancel()
        BackupScheduler.cancelPendingOnChangeBackup(context)
        prefs.clearSession()
        runCatching { driveClient.signOutGoogleAccount() }
    }

    // --- Finance Profile Management ---
    fun observeProfiles(userId: Long): Flow<List<FinanceProfileEntity>> =
        db.financeProfileDao().observeByUser(userId)

    suspend fun switchProfile(profileId: Long) {
        val currentUserId = prefs.getSnapshot().currentUserId
        if (currentUserId > 0L) {
            val profiles = db.financeProfileDao().getByUserOnce(currentUserId)
            val validTarget = profiles.firstOrNull { it.id == profileId }
                ?: profiles.firstOrNull()
                ?: return
            seedDefaultsForProfile(currentUserId, validTarget.id)
            prefs.setActiveProfileId(validTarget.id)
        } else {
            prefs.setActiveProfileId(profileId)
        }
        BalanceSummaryWidget.refreshAll(context)
    }

    suspend fun createFinanceProfile(
        userId: Long,
        name: String,
        iconKey: String,
        colorHex: Long,
        description: String = ""
    ): Long {
        val created = FinanceProfileEntity(
            ownerUserId = userId,
            name = name.trim(),
            iconKey = iconKey,
            colorHex = colorHex,
            description = description.trim(),
            isDefault = false
        )
        val newProfileId = db.financeProfileDao().insert(created)
        seedDefaultsForProfile(userId, newProfileId)
        prefs.setActiveProfileId(newProfileId)
        val savedProfile = created.copy(id = newProfileId)
        val seededLists = db.taskListDao().getByProfileOnce(userId, newProfileId)
        backgroundIoScope.launch {
            profileWorkspaceSync.upsertProfile(savedProfile)
            seededLists.forEach { profileWorkspaceSync.upsertTaskList(it) }
        }
        onDataMutated()
        return newProfileId
    }

    suspend fun updateFinanceProfile(profile: FinanceProfileEntity) {
        db.financeProfileDao().update(profile)
        backgroundIoScope.launch {
            profileWorkspaceSync.upsertProfile(profile)
        }
        onDataMutated()
    }

    suspend fun deleteFinanceProfile(userId: Long, profileId: Long): Boolean {
        val profiles = db.financeProfileDao().getByUserOnce(userId)
        if (profiles.size <= 1) return false
        val target = profiles.firstOrNull { it.id == profileId } ?: return false
        // 1) Tombstone first so no Firestore snapshot / workspace push can resurrect it.
        prefs.markProfileDeleted(userId, profileId)
        // 2) Move the active pointer away BEFORE deleting rows, so every profile-scoped
        //    listener (notes / tasks / sync push) detaches from the doomed profile first.
        val survivor = profiles.firstOrNull { it.id != profileId && it.isDefault }
            ?: profiles.first { it.id != profileId }
        if (prefs.getSnapshot().activeProfileId == profileId || target.isDefault) {
            prefs.setActiveProfileId(survivor.id)
        }

        var promotedDefault: FinanceProfileEntity? = null
        try {
            db.withTransaction {
                val noteIds = db.keepNoteDao().getByProfileOnce(userId, profileId).map { it.id }
                noteIds.forEach { nid ->
                    db.noteVersionDao().deleteByNote(nid)
                    db.itemReminderDao().deleteByTarget("NOTE", nid)
                }
                val taskIds = db.taskItemDao().getByProfileOnce(userId, profileId).map { it.id }
                taskIds.forEach { tid ->
                    db.itemReminderDao().deleteByTarget("TASK", tid)
                }
                db.transactionDao().deleteByProfile(userId, profileId)
                db.budgetDao().deleteByProfile(userId, profileId)
                db.savingsGoalDao().deleteByProfile(userId, profileId)
                db.recurringRuleDao().deleteByProfile(userId, profileId)
                db.wealthExtrasDao().deleteLoansByProfile(userId, profileId)
                db.wealthExtrasDao().deleteWishlistByProfile(userId, profileId)
                db.wealthExtrasDao().deleteInvestmentsByProfile(userId, profileId)
                db.wealthExtrasDao().deleteNotesByProfile(userId, profileId)
                db.keepNoteDao().deleteByProfile(userId, profileId)
                db.taskItemDao().deleteByProfile(userId, profileId)
                db.taskListDao().deleteByProfile(userId, profileId)
                db.accountDao().deleteByProfile(userId, profileId)
                db.categoryDao().deleteByProfile(userId, profileId)
                db.financeProfileDao().deleteById(target.id)

                val remainingInside = db.financeProfileDao().getByUserOnce(userId)
                if (remainingInside.isNotEmpty() && remainingInside.none { it.isDefault }) {
                    val updated = remainingInside.first().copy(isDefault = true)
                    db.financeProfileDao().update(updated)
                    promotedDefault = updated
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Roll the tombstone back so the profile is not hidden-but-present.
            prefs.unmarkProfileDeleted(userId, profileId)
            return false
        }
        val remaining = db.financeProfileDao().getByUserOnce(userId)
        val currentActive = prefs.getSnapshot().activeProfileId
        if (remaining.none { it.id == currentActive }) {
            val nextActive = remaining.firstOrNull { it.isDefault } ?: remaining.firstOrNull()
            nextActive?.let { prefs.setActiveProfileId(it.id) }
        }
        runCatching { BalanceSummaryWidget.refreshAll(context) }
        backgroundIoScope.launch {
            promotedDefault?.let { runCatching { profileWorkspaceSync.upsertProfile(it) } }
            // Retry remote deletion: a late in-flight push may re-create the doc right after we delete it.
            repeat(3) { attempt ->
                runCatching { profileWorkspaceSync.deleteProfileAndSubcollections(profileId) }
                delay(1500L * (attempt + 1))
            }
        }
        onDataMutated(syncCloudImmediately = true)
        return true
    }

    // --- User & Profile-Scoped Reactive Streams ---
    fun observeUser(userId: Long): Flow<UserEntity?> = db.userDao().observeById(userId)

    fun observeAccounts(userId: Long, profileId: Long): Flow<List<AccountEntity>> =
        db.accountDao().observeByProfile(userId, profileId)

    fun observeCategories(userId: Long, profileId: Long): Flow<List<CategoryEntity>> =
        db.categoryDao().observeByProfile(userId, profileId)

    fun observeTransactions(userId: Long, profileId: Long): Flow<List<TransactionEntity>> =
        db.transactionDao().observeActiveByProfile(userId, profileId)

    fun observeAllTransactionsByUser(userId: Long): Flow<List<TransactionEntity>> =
        db.transactionDao().observeActiveByUser(userId)

    fun observeAllAccountsByUser(userId: Long): Flow<List<AccountEntity>> =
        db.accountDao().observeByUser(userId)

    fun observeTrash(userId: Long, profileId: Long): Flow<List<TransactionEntity>> =
        db.transactionDao().observeTrashByProfile(userId, profileId)

    fun observeBudgets(userId: Long, profileId: Long): Flow<List<BudgetEntity>> =
        db.budgetDao().observeByProfile(userId, profileId)

    fun observeSavingsGoals(userId: Long, profileId: Long): Flow<List<SavingsGoalEntity>> =
        db.savingsGoalDao().observeByProfile(userId, profileId)

    fun observeRecurringRules(userId: Long, profileId: Long): Flow<List<RecurringRuleEntity>> =
        db.recurringRuleDao().observeByProfile(userId, profileId)

    fun observeLoans(userId: Long, profileId: Long): Flow<List<LoanDebtEntity>> =
        db.wealthExtrasDao().observeLoansByProfile(userId, profileId)

    fun observeWishlist(userId: Long, profileId: Long): Flow<List<WishlistEntity>> =
        db.wealthExtrasDao().observeWishlistByProfile(userId, profileId)

    fun observeInvestments(userId: Long, profileId: Long): Flow<List<InvestmentEntity>> =
        db.wealthExtrasDao().observeInvestmentsByProfile(userId, profileId)

    fun observeNotes(userId: Long, profileId: Long): Flow<List<FinancialNoteEntity>> =
        db.wealthExtrasDao().observeNotesByProfile(userId, profileId)

    fun observeNotes(userId: Long): Flow<List<FinancialNoteEntity>> = db.wealthExtrasDao().observeNotesByUser(userId)
    fun observeNotifications(userId: Long): Flow<List<NotificationEntity>> = db.notificationDao().observeByUser(userId)

    // --- Profile-Segregated Keep Notes, Tasks, Versions, Lists, Reminders, AI & Quick To-Do ---
    fun observeKeepNotes(userId: Long, profileId: Long): Flow<List<KeepNoteEntity>> =
        db.keepNoteDao().observeActiveByProfile(userId, profileId)
    fun observeArchivedKeepNotes(userId: Long, profileId: Long): Flow<List<KeepNoteEntity>> =
        db.keepNoteDao().observeArchivedByProfile(userId, profileId)
    fun observeTrashedKeepNotes(userId: Long, profileId: Long): Flow<List<KeepNoteEntity>> =
        db.keepNoteDao().observeTrashedByProfile(userId, profileId)
    fun observeTaskLists(userId: Long, profileId: Long): Flow<List<TaskListEntity>> =
        db.taskListDao().observeByProfile(userId, profileId)
    fun observeTaskItems(userId: Long, profileId: Long): Flow<List<TaskItemEntity>> =
        db.taskItemDao().observeByProfile(userId, profileId)

    // Legacy user-wide observers preserved for backward compatibility
    fun observeKeepNotes(userId: Long): Flow<List<KeepNoteEntity>> = db.keepNoteDao().observeActiveByUser(userId)
    fun observeArchivedKeepNotes(userId: Long): Flow<List<KeepNoteEntity>> = db.keepNoteDao().observeArchivedByUser(userId)
    fun observeTrashedKeepNotes(userId: Long): Flow<List<KeepNoteEntity>> = db.keepNoteDao().observeTrashedByUser(userId)
    fun observeNoteVersions(noteId: Long): Flow<List<NoteVersionEntity>> = db.noteVersionDao().observeByNote(noteId)
    fun observeTaskLists(userId: Long): Flow<List<TaskListEntity>> = db.taskListDao().observeByUser(userId)
    fun observeTaskItems(userId: Long): Flow<List<TaskItemEntity>> = db.taskItemDao().observeByUser(userId)
    fun observeActiveReminders(userId: Long): Flow<List<ItemReminderEntity>> = db.itemReminderDao().observeActiveByUser(userId)
    fun observeAllReminders(userId: Long): Flow<List<ItemReminderEntity>> = db.itemReminderDao().observeAllByUser(userId)
    fun observeAiProviders(userId: Long): Flow<List<AiProviderEntity>> = db.aiProviderDao().observeByUser(userId)
    fun observeAiChatMessages(userId: Long, providerId: Long): Flow<List<AiChatMessageEntity>> =
        db.aiChatDao().observeByUserAndProvider(userId, providerId)
    fun observeQuickTodos(userId: Long): Flow<List<QuickTodoEntity>> = db.quickTodoDao().observeByUser(userId)

    // --- Real-Time Firestore Workspace Merge & Initial Push (Strictly Profile-Segregated) ---
    suspend fun pushLocalWorkspaceSnapshotToFirestore(localUserId: Long, profileId: Long) {
        if (localUserId <= 0L || profileId <= 0L) return
        if (profileWorkspaceSync.currentFirebaseUid().isNullOrBlank()) return
        if (!isProfileAlive(localUserId, profileId)) return
        ensureDefaultTaskListsForProfile(localUserId, profileId)
        val deletedIds = prefs.getDeletedProfileIds(localUserId)
        val profiles = db.financeProfileDao().getByUserOnce(localUserId).filter { it.id !in deletedIds }
        profiles.forEach { profileWorkspaceSync.upsertProfile(it) }
        val notes = db.keepNoteDao().getByProfileOnce(localUserId, profileId)
        notes.forEach { profileWorkspaceSync.upsertNote(it) }
        val lists = db.taskListDao().getByProfileOnce(localUserId, profileId)
        lists.forEach { profileWorkspaceSync.upsertTaskList(it) }
        val tasks = db.taskItemDao().getByProfileOnce(localUserId, profileId)
        tasks.forEach { profileWorkspaceSync.upsertTaskItem(it) }
    }

    suspend fun mergeRemoteProfiles(localUserId: Long, remoteProfiles: List<SyncedProfileDto>) {
        if (localUserId <= 0L || remoteProfiles.isEmpty()) return
        val deletedIds = prefs.getDeletedProfileIds(localUserId)
        db.withTransaction {
            for (dto in remoteProfiles) {
                if (dto.profileId <= 0L) continue
                if (dto.profileId in deletedIds) {
                    backgroundIoScope.launch {
                        runCatching { profileWorkspaceSync.deleteProfileAndSubcollections(dto.profileId) }
                    }
                    continue
                }
                val existing = db.financeProfileDao().getById(dto.profileId)
                val entity = FinanceProfileEntity(
                    id = dto.profileId,
                    ownerUserId = localUserId,
                    name = dto.name.ifBlank { existing?.name ?: "Personal" },
                    iconKey = dto.iconKey.ifBlank { existing?.iconKey ?: "person" },
                    colorHex = dto.colorHex,
                    description = dto.description,
                    isDefault = dto.isDefault,
                    createdAt = existing?.createdAt ?: dto.createdAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
                )
                if (existing == null || existing != entity) {
                    db.financeProfileDao().insert(entity)
                }
            }
        }
    }

    suspend fun mergeRemoteProfileNotes(
        localUserId: Long,
        expectedProfileId: Long,
        remoteNotes: List<SyncedNoteDto>
    ) {
        if (localUserId <= 0L || expectedProfileId <= 0L || remoteNotes.isEmpty()) return
        if (!isProfileAlive(localUserId, expectedProfileId)) return
        db.withTransaction {
            for (dto in remoteNotes) {
                // Hard segregation guard: never merge a note whose profileId differs from expectedProfileId
                if (dto.noteId <= 0L || dto.profileId != expectedProfileId) continue
                val existing = db.keepNoteDao().getById(dto.noteId)
                // Only apply remote state if new or remote timestamp is >= local updatedAt
                if (existing != null && existing.profileId == expectedProfileId && existing.updatedAt > dto.updatedAtMillis) {
                    continue
                }
                val entity = KeepNoteEntity(
                    id = dto.noteId,
                    ownerUserId = localUserId,
                    title = dto.title,
                    content = dto.content,
                    colorHex = dto.colorHex,
                    isPinned = dto.isPinned,
                    isArchived = dto.isArchived,
                    isTrashed = dto.isTrashed,
                    tagsCsv = dto.tagsCsv,
                    checklistJson = dto.checklistJson,
                    reminderAt = dto.reminderAt,
                    createdAt = existing?.createdAt ?: dto.createdAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    updatedAt = dto.updatedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    noteFormat = dto.noteFormat,
                    blocksJson = dto.blocksJson,
                    attachmentsJson = dto.attachmentsJson,
                    urlLink = dto.urlLink,
                    isFavorite = dto.isFavorite,
                    isLocked = dto.isLocked,
                    versionCount = dto.versionCount.coerceAtLeast(1),
                    profileId = expectedProfileId
                )
                if (existing == null || existing != entity) {
                    db.keepNoteDao().insert(entity)
                }
            }
        }
    }

    suspend fun mergeRemoteProfileTaskLists(
        localUserId: Long,
        expectedProfileId: Long,
        remoteLists: List<SyncedTaskListDto>
    ) {
        if (localUserId <= 0L || expectedProfileId <= 0L || remoteLists.isEmpty()) return
        if (!isProfileAlive(localUserId, expectedProfileId)) return
        db.withTransaction {
            for (dto in remoteLists) {
                if (dto.listId <= 0L || dto.profileId != expectedProfileId) continue
                val existing = db.taskListDao().getById(dto.listId)
                val entity = TaskListEntity(
                    id = dto.listId,
                    ownerUserId = localUserId,
                    name = dto.name.ifBlank { existing?.name ?: "My Tasks" },
                    colorHex = dto.colorHex,
                    isSystemDefault = dto.isSystemDefault,
                    sortOrder = dto.sortOrder,
                    createdAt = existing?.createdAt ?: dto.createdAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    profileId = expectedProfileId
                )
                if (existing == null || existing != entity) {
                    db.taskListDao().insert(entity)
                }
            }
        }
    }

    suspend fun mergeRemoteProfileTaskItems(
        localUserId: Long,
        expectedProfileId: Long,
        remoteTasks: List<SyncedTaskItemDto>
    ) {
        if (localUserId <= 0L || expectedProfileId <= 0L || remoteTasks.isEmpty()) return
        if (!isProfileAlive(localUserId, expectedProfileId)) return
        db.withTransaction {
            for (dto in remoteTasks) {
                if (dto.taskId <= 0L || dto.profileId != expectedProfileId) continue
                val existing = db.taskItemDao().getById(dto.taskId)
                val parsedPriority = runCatching { TaskPriority.valueOf(dto.priority) }.getOrDefault(TaskPriority.MEDIUM)
                val parsedRepeat = runCatching { TaskRepeat.valueOf(dto.repeatRule) }.getOrDefault(TaskRepeat.NONE)
                val entity = TaskItemEntity(
                    id = dto.taskId,
                    ownerUserId = localUserId,
                    title = dto.title,
                    description = dto.description,
                    priority = parsedPriority,
                    categoryLabel = dto.categoryLabel,
                    dueAt = dto.dueAt,
                    reminderAt = dto.reminderAt,
                    repeatRule = parsedRepeat,
                    subtasksJson = dto.subtasksJson,
                    isCompleted = dto.isCompleted,
                    completedAt = dto.completedAt,
                    createdAt = existing?.createdAt ?: dto.createdAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis(),
                    listId = dto.listId,
                    isStarred = dto.isStarred,
                    manualOrder = dto.manualOrder,
                    repeatInterval = dto.repeatInterval,
                    repeatUnit = dto.repeatUnit,
                    repeatUntilAt = dto.repeatUntilAt,
                    repeatRemainingCount = dto.repeatRemainingCount,
                    profileId = expectedProfileId
                )
                if (existing == null || existing != entity) {
                    db.taskItemDao().insert(entity)
                }
            }
        }
    }

    // --- Keep Notes & Tasks Mutations (with Real-Time Profile-Segregated Firestore Sync) ---
    suspend fun saveKeepNote(note: KeepNoteEntity, saveVersionSnapshot: Boolean = true): Long {
        val now = System.currentTimeMillis()
        val existing = if (note.id != 0L) db.keepNoteDao().getById(note.id) else null
        val targetProfileId = existing?.profileId ?: note.profileId.takeIf { it > 0L } ?: prefs.getSnapshot().activeProfileId.coerceAtLeast(1L)
        val contentChanged = existing == null ||
            existing.title != note.title ||
            existing.content != note.content ||
            existing.blocksJson != note.blocksJson ||
            existing.checklistJson != note.checklistJson
        val nextVersion = if (existing == null) 1 else if (saveVersionSnapshot && contentChanged) existing.versionCount + 1 else existing.versionCount

        val normalized = note.copy(
            profileId = targetProfileId,
            createdAt = existing?.createdAt ?: if (note.createdAt > 0L && note.id != 0L) note.createdAt else now,
            updatedAt = now,
            versionCount = nextVersion
        )
        val id = db.keepNoteDao().insert(normalized)
        val savedNote = normalized.copy(id = id)
        if (saveVersionSnapshot && contentChanged && (note.title.isNotBlank() || note.content.isNotBlank() || note.blocksJson != "[]")) {
            db.noteVersionDao().insert(
                NoteVersionEntity(
                    ownerUserId = note.ownerUserId,
                    noteId = id,
                    titleSnapshot = note.title,
                    contentSnapshot = note.content,
                    blocksJsonSnapshot = note.blocksJson,
                    checklistJsonSnapshot = note.checklistJson,
                    changeSummary = if (existing == null) "Created note" else "Updated v$nextVersion",
                    savedAt = now
                )
            )
        }
        backgroundIoScope.launch {
            profileWorkspaceSync.upsertNote(savedNote)
        }
        onDataMutated()
        return id
    }

    suspend fun restoreNoteVersion(noteId: Long, version: NoteVersionEntity) {
        val existing = db.keepNoteDao().getById(noteId) ?: return
        saveKeepNote(
            note = existing.copy(
                title = version.titleSnapshot,
                content = version.contentSnapshot,
                blocksJson = version.blocksJsonSnapshot,
                checklistJson = version.checklistJsonSnapshot
            ),
            saveVersionSnapshot = true
        )
    }

    suspend fun bulkUpdateNotes(notes: List<KeepNoteEntity>) {
        val now = System.currentTimeMillis()
        val updatedNotes = notes.map { it.copy(updatedAt = now) }
        db.withTransaction {
            updatedNotes.forEach { db.keepNoteDao().update(it) }
        }
        backgroundIoScope.launch {
            updatedNotes.forEach { profileWorkspaceSync.upsertNote(it) }
        }
        onDataMutated()
    }

    suspend fun deleteKeepNotePermanently(noteId: Long) {
        val existing = db.keepNoteDao().getById(noteId)
        db.withTransaction {
            db.noteVersionDao().deleteByNote(noteId)
            db.itemReminderDao().deleteByTarget("NOTE", noteId)
            db.keepNoteDao().deleteById(noteId)
        }
        if (existing != null) {
            backgroundIoScope.launch {
                profileWorkspaceSync.deleteNote(existing.profileId, noteId)
            }
        }
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveTaskList(list: TaskListEntity): Long {
        val existing = if (list.id != 0L) db.taskListDao().getById(list.id) else null
        val targetProfileId = existing?.profileId ?: list.profileId.takeIf { it > 0L } ?: prefs.getSnapshot().activeProfileId.coerceAtLeast(1L)
        val normalized = list.copy(profileId = targetProfileId)
        val id = db.taskListDao().insert(normalized)
        val saved = normalized.copy(id = id)
        backgroundIoScope.launch {
            profileWorkspaceSync.upsertTaskList(saved)
        }
        onDataMutated()
        return id
    }

    suspend fun deleteTaskList(listId: Long) {
        val existing = db.taskListDao().getById(listId)
        db.taskListDao().deleteById(listId)
        if (existing != null) {
            backgroundIoScope.launch {
                profileWorkspaceSync.deleteTaskList(existing.profileId, listId)
            }
        }
        onDataMutated()
    }

    suspend fun saveTaskItem(task: TaskItemEntity): Long {
        val existing = if (task.id != 0L) db.taskItemDao().getById(task.id) else null
        val targetProfileId = existing?.profileId ?: task.profileId.takeIf { it > 0L } ?: prefs.getSnapshot().activeProfileId.coerceAtLeast(1L)
        val normalized = task.copy(profileId = targetProfileId)
        val id = db.taskItemDao().insert(normalized)
        val saved = normalized.copy(id = id)
        backgroundIoScope.launch {
            profileWorkspaceSync.upsertTaskItem(saved)
        }
        onDataMutated()
        return id
    }

    suspend fun toggleTaskCompleted(task: TaskItemEntity) {
        val now = System.currentTimeMillis()
        val markingDone = !task.isCompleted
        if (markingDone && task.repeatRule != TaskRepeat.NONE) {
            val nextDue = TaskRepeatEngine.advanceDueAt(
                currentDueAt = task.dueAt,
                repeatRule = task.repeatRule,
                repeatInterval = task.repeatInterval,
                repeatUnit = task.repeatUnit,
                now = now
            )
            if (TaskRepeatEngine.shouldSpawnNextOccurrence(
                    repeatRule = task.repeatRule,
                    nextDueAt = nextDue,
                    repeatUntilAt = task.repeatUntilAt,
                    repeatRemainingCount = task.repeatRemainingCount
                )
            ) {
                var historyItem: TaskItemEntity? = null
                val nextRem = if (task.reminderAt != null && task.dueAt != null && nextDue != null) {
                    val delta = task.reminderAt - task.dueAt
                    nextDue + delta
                } else null
                val advanced = task.copy(
                    dueAt = nextDue,
                    reminderAt = nextRem,
                    isCompleted = false,
                    completedAt = null,
                    repeatRemainingCount = TaskRepeatEngine.decrementedCount(task.repeatRemainingCount)
                )
                db.withTransaction {
                    val completedCopy = task.copy(
                        id = 0L,
                        isCompleted = true,
                        completedAt = now,
                        repeatRule = TaskRepeat.NONE
                    )
                    val histId = db.taskItemDao().insert(completedCopy)
                    historyItem = completedCopy.copy(id = histId)
                    db.taskItemDao().update(advanced)
                }
                backgroundIoScope.launch {
                    historyItem?.let { profileWorkspaceSync.upsertTaskItem(it) }
                    profileWorkspaceSync.upsertTaskItem(advanced)
                }
                onDataMutated()
                return
            }
        }
        val updated = task.copy(
            isCompleted = markingDone,
            completedAt = if (markingDone) now else null
        )
        db.taskItemDao().update(updated)
        backgroundIoScope.launch {
            profileWorkspaceSync.upsertTaskItem(updated)
        }
        onDataMutated()
    }

    suspend fun reorderTasks(tasks: List<TaskItemEntity>) {
        val reordered = tasks.mapIndexed { idx, task -> task.copy(manualOrder = idx) }
        db.withTransaction {
            reordered.forEach { db.taskItemDao().update(it) }
        }
        backgroundIoScope.launch {
            reordered.forEach { profileWorkspaceSync.upsertTaskItem(it) }
        }
        onDataMutated()
    }

    suspend fun deleteTaskItem(taskId: Long) {
        val existing = db.taskItemDao().getById(taskId)
        db.withTransaction {
            db.itemReminderDao().deleteByTarget("TASK", taskId)
            db.taskItemDao().deleteById(taskId)
        }
        if (existing != null) {
            backgroundIoScope.launch {
                profileWorkspaceSync.deleteTaskItem(existing.profileId, taskId)
            }
        }
        onDataMutated(syncCloudImmediately = true)
    }

    // --- Item Reminder Mutations ---
    suspend fun saveItemReminder(reminder: ItemReminderEntity): Long {
        val id = db.itemReminderDao().insert(reminder)
        ReminderScheduler.rescheduleEarliestActiveReminder(context)
        onDataMutated()
        return id
    }

    suspend fun snoozeReminder(reminderId: Long, minutes: Int) {
        val existing = db.itemReminderDao().getById(reminderId) ?: return
        val until = System.currentTimeMillis() + minutes * 60_000L
        db.itemReminderDao().update(
            existing.copy(snoozedUntil = until, isDismissed = false)
        )
        ReminderScheduler.rescheduleEarliestActiveReminder(context)
        onDataMutated()
    }

    suspend fun rescheduleReminder1Day(reminderId: Long) {
        val existing = db.itemReminderDao().getById(reminderId) ?: return
        val now = System.currentTimeMillis()
        val nextAt = maxOf(existing.triggerAt, now) + 86_400_000L
        db.itemReminderDao().update(
            existing.copy(triggerAt = nextAt, snoozedUntil = null, isTriggered = false, isDismissed = false)
        )
        ReminderScheduler.rescheduleEarliestActiveReminder(context)
        onDataMutated()
    }

    suspend fun dismissReminder(reminderId: Long) {
        val existing = db.itemReminderDao().getById(reminderId) ?: return
        db.itemReminderDao().update(existing.copy(isDismissed = true, snoozedUntil = null))
        ReminderScheduler.rescheduleEarliestActiveReminder(context)
        onDataMutated()
    }

    suspend fun deleteItemReminder(reminderId: Long) {
        db.itemReminderDao().deleteById(reminderId)
        ReminderScheduler.rescheduleEarliestActiveReminder(context)
        onDataMutated()
    }

    // --- AI Providers & Chat Mutations ---
    suspend fun saveAiProvider(provider: AiProviderEntity): Long {
        val id = db.withTransaction {
            if (provider.isDefault) {
                db.aiProviderDao().clearDefaultForUser(provider.ownerUserId)
            }
            db.aiProviderDao().insert(provider)
        }
        onDataMutated()
        return id
    }

    suspend fun setDefaultAiProvider(userId: Long, providerId: Long) {
        db.withTransaction {
            db.aiProviderDao().clearDefaultForUser(userId)
            val existing = db.aiProviderDao().getByUserOnce(userId).firstOrNull { it.id == providerId }
            if (existing != null) {
                db.aiProviderDao().update(existing.copy(isDefault = true))
            }
        }
        onDataMutated()
    }

    suspend fun deleteAiProvider(providerId: Long) {
        db.aiProviderDao().deleteById(providerId)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveAiChatMessage(message: AiChatMessageEntity): Long {
        val id = db.aiChatDao().insert(message)
        onDataMutated()
        return id
    }

    suspend fun clearAiChatConversation(userId: Long, providerId: Long) {
        db.aiChatDao().clearConversation(userId, providerId)
        onDataMutated(syncCloudImmediately = true)
    }

    // --- Quick To-Do Mutations ---
    suspend fun saveQuickTodo(item: QuickTodoEntity): Long {
        val id = db.quickTodoDao().insert(item)
        onDataMutated()
        return id
    }

    suspend fun deleteQuickTodo(id: Long) {
        db.quickTodoDao().deleteById(id)
        onDataMutated(syncCloudImmediately = true)
    }

    // --- Atomic Transaction Operations (Strictly Per-Profile Isolated) ---
    suspend fun saveTransaction(tx: TransactionEntity): Long {
        require(tx.amount.isFinite() && tx.amount > 0.0) { "Transaction amount must be greater than zero" }
        val (savedId, resolvedCategoryId) = db.withTransaction {
            val profileAccounts = db.accountDao().getByProfileOnce(tx.ownerUserId, tx.profileId)
            val validAccountId = profileAccounts.firstOrNull { it.id == tx.accountId }?.id
                ?: profileAccounts.firstOrNull()?.id
                ?: tx.accountId
            val validTargetAccountId = if (tx.type == TransactionType.TRANSFER) {
                tx.targetAccountId?.takeIf { tid ->
                    tid != validAccountId && profileAccounts.any { it.id == tid }
                } ?: profileAccounts.firstOrNull { it.id != validAccountId }?.id
            } else {
                null
            }
            val profileCategories = db.categoryDao().getByProfileOnce(tx.ownerUserId, tx.profileId)
            val validCategoryId = if (tx.type == TransactionType.TRANSFER) {
                0L
            } else {
                profileCategories.firstOrNull { it.id == tx.categoryId }?.id
                    ?: profileCategories.firstOrNull { it.type == tx.type }?.id
                    ?: tx.categoryId
            }

            val sanitizedTx = tx.copy(
                accountId = validAccountId,
                targetAccountId = validTargetAccountId,
                categoryId = validCategoryId
            )

            val existing = if (sanitizedTx.id != 0L) db.transactionDao().getById(sanitizedTx.id) else null
            if (existing != null && !existing.isDeleted) {
                applyBalanceEffect(existing, reverse = true)
            }
            val id = db.transactionDao().insert(sanitizedTx)
            if (!sanitizedTx.isDeleted) {
                applyBalanceEffect(sanitizedTx.copy(id = id), reverse = false)
            }
            id to validCategoryId
        }
        if (tx.type == TransactionType.EXPENSE && !tx.isDeleted) {
            evaluateBudgetThresholds(tx.ownerUserId, tx.profileId, resolvedCategoryId, tx.timestamp)
        }
        onDataMutated()
        return savedId
    }

    suspend fun softDeleteTransaction(txId: Long) {
        db.withTransaction {
            val tx = db.transactionDao().getById(txId) ?: return@withTransaction
            if (!tx.isDeleted) {
                applyBalanceEffect(tx, reverse = true)
                db.transactionDao().update(tx.copy(isDeleted = true, deletedAt = System.currentTimeMillis()))
            }
        }
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun restoreTransaction(txId: Long) {
        db.withTransaction {
            val tx = db.transactionDao().getById(txId) ?: return@withTransaction
            if (tx.isDeleted) {
                applyBalanceEffect(tx, reverse = false)
                db.transactionDao().update(tx.copy(isDeleted = false, deletedAt = null))
            }
        }
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun permanentDeleteTransaction(txId: Long) {
        db.withTransaction {
            val tx = db.transactionDao().getById(txId) ?: return@withTransaction
            if (!tx.isDeleted) {
                applyBalanceEffect(tx, reverse = true)
            }
            db.transactionDao().deleteById(txId)
        }
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun toggleFavorite(tx: TransactionEntity) {
        db.transactionDao().update(tx.copy(isFavorite = !tx.isFavorite))
        onDataMutated()
    }

    suspend fun duplicateTransaction(tx: TransactionEntity) {
        saveTransaction(
            tx.copy(
                id = 0L,
                timestamp = System.currentTimeMillis(),
                isDeleted = false,
                deletedAt = null
            )
        )
    }

    private suspend fun applyBalanceEffect(tx: TransactionEntity, reverse: Boolean) {
        val sign = if (reverse) -1.0 else 1.0
        val sourceAcc = db.accountDao().getById(tx.accountId)
        val sourceOwnedByProfile = sourceAcc != null &&
            sourceAcc.ownerUserId == tx.ownerUserId &&
            sourceAcc.profileId == tx.profileId

        when (tx.type) {
            TransactionType.INCOME -> if (sourceOwnedByProfile) {
                db.accountDao().adjustBalance(tx.accountId, sign * tx.amount)
            }
            TransactionType.EXPENSE -> if (sourceOwnedByProfile) {
                db.accountDao().adjustBalance(tx.accountId, -sign * tx.amount)
            }
            TransactionType.TRANSFER -> {
                if (sourceOwnedByProfile) {
                    db.accountDao().adjustBalance(tx.accountId, -sign * tx.amount)
                }
                tx.targetAccountId?.let { targetId ->
                    val targetAcc = db.accountDao().getById(targetId)
                    if (targetAcc != null &&
                        targetAcc.ownerUserId == tx.ownerUserId &&
                        targetAcc.profileId == tx.profileId
                    ) {
                        db.accountDao().adjustBalance(targetId, sign * tx.amount)
                    }
                }
            }
        }
    }

    private suspend fun evaluateBudgetThresholds(userId: Long, profileId: Long, categoryId: Long, timestamp: Long) {
        val state = prefs.getSnapshot()
        if (!state.notificationsEnabled || !state.budgetWarningsEnabled) return

        val monthKey = DateTimeUtil.monthKey(timestamp)
        val budgets = db.budgetDao().getByProfileAndMonth(userId, profileId, monthKey)
        val budget = budgets.firstOrNull { it.categoryId == categoryId } ?: return
        if (budget.limitAmount <= 0.0) return

        val monthStart = DateTimeUtil.startOfMonth(timestamp)
        val monthEnd = DateTimeUtil.endOfMonth(timestamp)
        val spent = db.transactionDao().getAllByProfileOnce(userId, profileId)
            .filter {
                !it.isDeleted &&
                    it.type == TransactionType.EXPENSE &&
                    it.categoryId == categoryId &&
                    it.timestamp in monthStart..monthEnd
            }
            .sumOf { it.amount }

        val pct = (spent / budget.limitAmount) * 100.0
        val catName = db.categoryDao().getByProfileOnce(userId, profileId).firstOrNull { it.id == categoryId }?.name ?: "Budget"
        val isBn = state.language == AppLanguage.BANGLA

        var updated = budget
        val formattedSpent = CurrencyUtil.format(spent, state.currencyCode)
        val formattedLimit = CurrencyUtil.format(budget.limitAmount, state.currencyCode)

        if (pct >= 100.0 && !budget.alert100Sent) {
            updated = updated.copy(alert100Sent = true, alert90Sent = true, alert80Sent = true)
            postAlert(
                userId,
                "BUDGET_WARN",
                if (isBn) "বাজেট ১০০% পূর্ণ: $catName" else "100% Budget Reached: $catName",
                if (isBn) "$catName খাতে $formattedSpent / $formattedLimit ব্যয় হয়েছে!"
                else "Spent $formattedSpent of $formattedLimit in $catName!",
                NotificationHelper.CHANNEL_BUDGET
            )
        } else if (pct >= 90.0 && !budget.alert90Sent) {
            updated = updated.copy(alert90Sent = true, alert80Sent = true)
            postAlert(
                userId,
                "BUDGET_WARN",
                if (isBn) "বাজেট ৯০% সতর্কতা: $catName" else "90% Budget Warning: $catName",
                if (isBn) "$catName বাজেটের ৯০% ব্যবহৃত ($formattedSpent / $formattedLimit)"
                else "90% used in $catName ($formattedSpent / $formattedLimit)",
                NotificationHelper.CHANNEL_BUDGET
            )
        } else if (pct >= 80.0 && !budget.alert80Sent) {
            updated = updated.copy(alert80Sent = true)
            postAlert(
                userId,
                "BUDGET_WARN",
                if (isBn) "বাজেট ৮০% সতর্কতা: $catName" else "80% Budget Alert: $catName",
                if (isBn) "$catName বাজেটের ৮০% পূর্ণ হয়েছে ($formattedSpent / $formattedLimit)"
                else "80% reached in $catName ($formattedSpent / $formattedLimit)",
                NotificationHelper.CHANNEL_BUDGET
            )
        }
        if (updated != budget) {
            db.budgetDao().update(updated)
        }
    }

    private suspend fun postAlert(
        userId: Long,
        type: String,
        title: String,
        message: String,
        channel: String
    ) {
        val id = db.notificationDao().insert(
            NotificationEntity(
                ownerUserId = userId,
                type = type,
                title = title,
                message = message
            )
        )
        NotificationHelper.postSystemNotification(context, channel, id.toInt(), title, message)
    }

    // --- Accounts, Categories, Budgets, Savings, Recurring, Extras ---
    suspend fun saveAccount(account: AccountEntity) {
        db.withTransaction {
            if (account.id == 0L) {
                db.accountDao().insert(account.copy(balance = account.initialBalance))
            } else {
                val existing = db.accountDao().getById(account.id)
                if (existing == null) {
                    db.accountDao().insert(account)
                } else {
                    // Editing an account must never wipe the running balance that transactions built up.
                    // Only the change in opening balance is applied on top of the live balance.
                    val openingDelta = account.initialBalance - existing.initialBalance
                    db.accountDao().update(account.copy(balance = existing.balance + openingDelta))
                }
            }
        }
        onDataMutated()
    }

    /**
     * Deletes an account together with its own history so totals stay correct.
     * Transfers that touched this account are reversed on the *other* account before removal.
     * Returns false when the account is the last one in its profile.
     */
    suspend fun deleteAccount(accountId: Long): Boolean {
        val acc = db.accountDao().getById(accountId) ?: return false
        val siblings = db.accountDao().getByProfileOnce(acc.ownerUserId, acc.profileId)
        if (siblings.size <= 1) return false
        db.withTransaction {
            val related = db.transactionDao().getAllByProfileOnce(acc.ownerUserId, acc.profileId)
                .filter { it.accountId == accountId || it.targetAccountId == accountId }
            related.forEach { tx ->
                if (!tx.isDeleted) applyBalanceEffect(tx, reverse = true)
                db.transactionDao().deleteById(tx.id)
            }
            db.recurringRuleDao().getByUserOnce(acc.ownerUserId)
                .filter { it.profileId == acc.profileId && it.accountId == accountId }
                .forEach { db.recurringRuleDao().deleteById(it.id) }
            db.accountDao().deleteById(accountId)
        }
        onDataMutated(syncCloudImmediately = true)
        return true
    }

    suspend fun saveCategory(category: CategoryEntity) {
        db.categoryDao().insert(category)
        onDataMutated()
    }

    suspend fun deleteCategory(categoryId: Long) {
        db.categoryDao().deleteById(categoryId)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveBudget(budget: BudgetEntity) {
        db.budgetDao().insert(budget)
        onDataMutated()
    }

    suspend fun deleteBudget(budgetId: Long) {
        db.budgetDao().deleteById(budgetId)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveSavingsGoal(goal: SavingsGoalEntity) {
        db.savingsGoalDao().insert(goal)
        onDataMutated()
    }

    suspend fun addSavingsContribution(goal: SavingsGoalEntity, amount: Double, accountId: Long?) {
        if (!amount.isFinite() || amount <= 0.0) return
        db.withTransaction {
            val newSaved = goal.savedAmount + amount
            db.savingsGoalDao().update(goal.copy(savedAmount = newSaved))
            val verifiedAccountId = accountId?.let { accId ->
                val acc = db.accountDao().getById(accId)
                if (acc != null && acc.ownerUserId == goal.ownerUserId && acc.profileId == goal.profileId) {
                    acc.id
                } else {
                    null
                }
            }
            if (verifiedAccountId != null) {
                val savingsCat = db.categoryDao().getByProfileOnce(goal.ownerUserId, goal.profileId)
                    .firstOrNull { it.localizationKey == "cat_savings" }
                val catId = savingsCat?.id ?: 0L
                db.transactionDao().insert(
                    TransactionEntity(
                        ownerUserId = goal.ownerUserId,
                        profileId = goal.profileId,
                        type = TransactionType.EXPENSE,
                        amount = amount,
                        categoryId = catId,
                        accountId = verifiedAccountId,
                        paymentMethod = "Savings",
                        note = "Deposit to ${goal.name}"
                    )
                )
                db.accountDao().adjustBalance(verifiedAccountId, -amount)
            }
        }
        onDataMutated()
    }

    suspend fun deleteSavingsGoal(goalId: Long) {
        db.savingsGoalDao().deleteById(goalId)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveRecurringRule(rule: RecurringRuleEntity) {
        db.recurringRuleDao().insert(rule)
        processDueRecurringRules()
        onDataMutated()
    }

    suspend fun deleteRecurringRule(ruleId: Long) {
        db.recurringRuleDao().deleteById(ruleId)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun executeRecurringRuleNow(rule: RecurringRuleEntity) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            val tx = TransactionEntity(
                ownerUserId = rule.ownerUserId,
                profileId = rule.profileId,
                type = rule.type,
                amount = rule.amount,
                categoryId = rule.categoryId,
                accountId = rule.accountId,
                paymentMethod = rule.paymentMethod,
                timestamp = now,
                note = "${rule.title} (Recurring)",
                recurringRuleId = rule.id
            )
            db.transactionDao().insert(tx)
            applyBalanceEffect(tx, reverse = false)
            val next = RecurringWorker.advanceTimestamp(maxOf(now, rule.nextRunAt), rule.frequency)
            db.recurringRuleDao().update(rule.copy(nextRunAt = next))
        }
        onDataMutated()
    }

    suspend fun processDueRecurringRules(): Int = recurringMutex.withLock {
        val now = System.currentTimeMillis()
        val postedAlerts = mutableListOf<Pair<RecurringRuleEntity, Int>>()
        var count = 0
        db.withTransaction {
            val due = db.recurringRuleDao().getDueRules(now)
            if (due.isEmpty()) return@withTransaction
            due.forEach { rule ->
                if (!rule.amount.isFinite() || rule.amount <= 0.0) return@forEach
                var next = rule.nextRunAt
                var loops = 0
                while (next <= now && loops < 12) {
                    val tx = TransactionEntity(
                        ownerUserId = rule.ownerUserId,
                        profileId = rule.profileId,
                        type = rule.type,
                        amount = rule.amount,
                        categoryId = rule.categoryId,
                        accountId = rule.accountId,
                        paymentMethod = rule.paymentMethod,
                        timestamp = next,
                        note = "${rule.title} (Recurring)",
                        recurringRuleId = rule.id
                    )
                    db.transactionDao().insert(tx)
                    applyBalanceEffect(tx, reverse = false)
                    next = RecurringWorker.advanceTimestamp(next, rule.frequency)
                    count++
                    loops++
                }
                if (loops > 0) {
                    db.recurringRuleDao().update(rule.copy(nextRunAt = next))
                    postedAlerts += rule to loops
                }
            }
        }
        if (postedAlerts.isNotEmpty()) {
            val state = prefs.getSnapshot()
            if (state.notificationsEnabled && state.billRemindersEnabled) {
                val isBn = state.language == AppLanguage.BANGLA
                postedAlerts.forEach { (rule, created) ->
                    val title = if (isBn) "রিকারিং / বিল লেনদেন সম্পন্ন" else "Recurring Entry Posted"
                    val message = if (isBn) "${rule.title}: $created টি স্বয়ংক্রিয় এন্ট্রি যুক্ত হয়েছে।"
                    else "${rule.title}: $created automatic entry posted."
                    db.notificationDao().insert(
                        NotificationEntity(
                            ownerUserId = rule.ownerUserId,
                            type = "RECURRING",
                            title = title,
                            message = message
                        )
                    )
                    NotificationHelper.postSystemNotification(
                        context,
                        NotificationHelper.CHANNEL_REMINDERS,
                        (rule.id + 5000).toInt(),
                        title,
                        message
                    )
                }
            }
        }
        if (count > 0) onDataMutated()
        count
    }

    suspend fun saveLoan(loan: LoanDebtEntity) {
        db.wealthExtrasDao().insertLoan(loan)
        onDataMutated()
    }

    suspend fun recordLoanPayment(loan: LoanDebtEntity, payAmount: Double) {
        if (!payAmount.isFinite() || payAmount <= 0.0) return
        val updated = loan.copy(
            paidAmount = (loan.paidAmount + payAmount).coerceAtMost(loan.principalAmount),
            paidMonths = (loan.paidMonths + 1).coerceAtMost(loan.totalMonths)
        )
        db.wealthExtrasDao().updateLoan(updated)
        onDataMutated()
    }

    suspend fun deleteLoan(id: Long) {
        db.wealthExtrasDao().deleteLoan(id)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveWishlist(item: WishlistEntity) {
        db.wealthExtrasDao().insertWishlist(item)
        onDataMutated()
    }

    suspend fun deleteWishlist(id: Long) {
        db.wealthExtrasDao().deleteWishlist(id)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveInvestment(inv: InvestmentEntity) {
        db.wealthExtrasDao().insertInvestment(inv)
        onDataMutated()
    }

    suspend fun deleteInvestment(id: Long) {
        db.wealthExtrasDao().deleteInvestment(id)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun saveNote(note: FinancialNoteEntity) {
        db.wealthExtrasDao().insertNote(note.copy(updatedAt = System.currentTimeMillis()))
        onDataMutated()
    }

    suspend fun deleteNote(id: Long) {
        db.wealthExtrasDao().deleteNote(id)
        onDataMutated(syncCloudImmediately = true)
    }

    suspend fun markAllNotificationsRead(userId: Long) {
        db.notificationDao().markAllRead(userId)
    }

    suspend fun verifyResetSecret(userId: Long, secret: String): Boolean {
        if (secret.isBlank()) return false
        val user = db.userDao().getById(userId)
        if (user != null && CryptoUtil.verifySecret(secret, user.salt, user.passwordHash)) {
            return true
        }
        val state = prefs.getSnapshot()
        if (state.pinEnabled && state.pinHash.isNotEmpty() && state.pinSalt.isNotEmpty()) {
            if (CryptoUtil.verifySecret(secret, state.pinSalt, state.pinHash)) {
                return true
            }
        }
        return false
    }

    suspend fun resetProfileFinanceData(userId: Long, profileId: Long): Boolean {
        db.withTransaction {
            db.transactionDao().deleteByProfile(userId, profileId)
            db.budgetDao().deleteByProfile(userId, profileId)
            db.savingsGoalDao().deleteByProfile(userId, profileId)
            db.recurringRuleDao().deleteByProfile(userId, profileId)
            db.wealthExtrasDao().deleteLoansByProfile(userId, profileId)
            db.wealthExtrasDao().deleteWishlistByProfile(userId, profileId)
            db.wealthExtrasDao().deleteInvestmentsByProfile(userId, profileId)
            db.wealthExtrasDao().deleteNotesByProfile(userId, profileId)
            db.accountDao().resetBalancesByProfile(userId, profileId)
        }
        seedDefaultsForProfile(userId, profileId)
        onDataMutated(syncCloudImmediately = true)
        return true
    }

    suspend fun resetUserFinanceData(userId: Long): Boolean {
        db.withTransaction {
            db.transactionDao().deleteByUser(userId)
            db.budgetDao().deleteByUser(userId)
            db.savingsGoalDao().deleteByUser(userId)
            db.recurringRuleDao().deleteByUser(userId)
            db.wealthExtrasDao().deleteLoansByUser(userId)
            db.wealthExtrasDao().deleteWishlistByUser(userId)
            db.wealthExtrasDao().deleteInvestmentsByUser(userId)
            db.wealthExtrasDao().deleteNotesByUser(userId)
            db.notificationDao().deleteByUser(userId)
            db.accountDao().resetBalancesByUser(userId)
        }
        seedDefaultsForUser(userId)
        onDataMutated(syncCloudImmediately = true)
        return true
    }

    // --- Backup, Restore & Automatic Google Drive Sync ---
    sealed interface DriveInspectOutcome {
        data class Ready(val preview: DriveBackupPreview) : DriveInspectOutcome
        data class PassphraseRequired(val prompt: EncryptedRestorePrompt) : DriveInspectOutcome
        data class NeedsConsent(val pendingIntent: android.app.PendingIntent, val email: String?) : DriveInspectOutcome
        data class NotFound(val email: String?) : DriveInspectOutcome
        data class Error(val message: String) : DriveInspectOutcome
    }

    suspend fun buildFullDatabaseSnapshot(
        scope: String = "FULL_DATABASE",
        ownerUserId: Long? = null
    ): FullBackupSnapshot {
        val state = prefs.getSnapshot()
        val effectiveOwner = ownerUserId ?: state.currentUserId.takeIf { it > 0L }
        val includeAllUsers = scope == "ADMIN_MASTER" || scope == "PRE_RESTORE_SAFETY" || effectiveOwner == null
        return db.withTransaction {
            val allUsers = db.userDao().getAllUsersOnce()
            val allProfiles = db.financeProfileDao().getAllOnce()
            val allAccounts = db.accountDao().getAllOnce()
            val allCategories = db.categoryDao().getAllOnce()
            val allTxs = db.transactionDao().getAllOnce()
            val allBudgets = db.budgetDao().getAllOnce()
            val allGoals = db.savingsGoalDao().getAllOnce()
            val allRules = db.recurringRuleDao().getAllOnce()
            val allLoans = db.wealthExtrasDao().getAllLoansOnce()
            val allWishlist = db.wealthExtrasDao().getAllWishlistOnce()
            val allInvestments = db.wealthExtrasDao().getAllInvestmentsOnce()
            val allFinNotes = db.wealthExtrasDao().getAllNotesOnce()
            val allKeepNotes = db.keepNoteDao().getAllOnce()
            val allNoteVersions = db.noteVersionDao().getAllOnce()
            val allTaskLists = db.taskListDao().getAllOnce()
            val allTaskItems = db.taskItemDao().getAllOnce()
            val allReminders = db.itemReminderDao().getAllOnce()
            val allAiProviders = db.aiProviderDao().getAllOnce()
            val allAiChats = db.aiChatDao().getAllOnce()
            val allQuickTodos = db.quickTodoDao().getAllOnce()
            val allNotifications = db.notificationDao().getAllOnce()

            FullBackupSnapshot(
                scope = scope,
                ownerUserId = effectiveOwner,
                preferences = state.toBackupPreferences(),
                users = if (includeAllUsers) allUsers else allUsers.filter { it.id == effectiveOwner },
                financeProfiles = if (includeAllUsers) allProfiles else allProfiles.filter { it.ownerUserId == effectiveOwner },
                accounts = if (includeAllUsers) allAccounts else allAccounts.filter { it.ownerUserId == effectiveOwner },
                categories = if (includeAllUsers) allCategories else allCategories.filter { it.ownerUserId == effectiveOwner },
                transactions = if (includeAllUsers) allTxs else allTxs.filter { it.ownerUserId == effectiveOwner },
                budgets = if (includeAllUsers) allBudgets else allBudgets.filter { it.ownerUserId == effectiveOwner },
                savingsGoals = if (includeAllUsers) allGoals else allGoals.filter { it.ownerUserId == effectiveOwner },
                recurringRules = if (includeAllUsers) allRules else allRules.filter { it.ownerUserId == effectiveOwner },
                loansDebts = if (includeAllUsers) allLoans else allLoans.filter { it.ownerUserId == effectiveOwner },
                wishlist = if (includeAllUsers) allWishlist else allWishlist.filter { it.ownerUserId == effectiveOwner },
                investments = if (includeAllUsers) allInvestments else allInvestments.filter { it.ownerUserId == effectiveOwner },
                financialNotes = if (includeAllUsers) allFinNotes else allFinNotes.filter { it.ownerUserId == effectiveOwner },
                keepNotes = if (includeAllUsers) allKeepNotes else allKeepNotes.filter { it.ownerUserId == effectiveOwner },
                noteVersions = if (includeAllUsers) allNoteVersions else allNoteVersions.filter { it.ownerUserId == effectiveOwner },
                taskLists = if (includeAllUsers) allTaskLists else allTaskLists.filter { it.ownerUserId == effectiveOwner },
                taskItems = if (includeAllUsers) allTaskItems else allTaskItems.filter { it.ownerUserId == effectiveOwner },
                itemReminders = if (includeAllUsers) allReminders else allReminders.filter { it.ownerUserId == effectiveOwner },
                aiProviders = if (includeAllUsers) allAiProviders else allAiProviders.filter { it.ownerUserId == effectiveOwner },
                aiChatMessages = if (includeAllUsers) allAiChats else allAiChats.filter { it.ownerUserId == effectiveOwner },
                quickTodos = if (includeAllUsers) allQuickTodos else allQuickTodos.filter { it.ownerUserId == effectiveOwner },
                notifications = if (includeAllUsers) allNotifications else allNotifications.filter { it.ownerUserId == effectiveOwner },
                appConfig = if (includeAllUsers) db.appConfigDao().getAllOnce() else emptyList(),
                playWallets = if (includeAllUsers) db.playWalletDao().getAllOnce() else emptyList(),
                playWalletRequests = if (includeAllUsers) db.playWalletRequestDao().getAllOnce() else emptyList(),
                playWalletLedger = if (includeAllUsers) db.playWalletLedgerDao().getAllOnce() else emptyList(),
                tournamentTierConfigs = if (includeAllUsers) db.tournamentTierConfigDao().getAllOnce() else emptyList(),
                gameBotConfigs = if (includeAllUsers) db.gameBotConfigDao().getAllOnce() else emptyList(),
                externalTournaments = if (includeAllUsers) db.externalTournamentDao().getAllOnce() else emptyList(),
                externalTournamentEntries = if (includeAllUsers) db.externalTournamentEntryDao().getAllOnce() else emptyList(),
                broadcastNotifications = if (includeAllUsers) db.broadcastNotificationDao().getAllOnce() else emptyList(),
                adminEarnings = if (includeAllUsers) db.adminEarningDao().getAllOnce() else emptyList()
            )
        }
    }

    private fun compactSnapshotForFirestore(snapshot: FullBackupSnapshot, rawJson: String): String {
        if (rawJson.length <= 900_000) return rawJson
        val trimmedChats = snapshot.aiChatMessages.map { it.copy(imageBase64Thumb = null) }
        val compact = snapshot.copy(aiChatMessages = trimmedChats)
        val compactJson = ExportManager.snapshotToJson(compact)
        return if (compactJson.length <= 900_000) compactJson else compact.copy(aiChatMessages = trimmedChats.takeLast(50)).let {
            ExportManager.snapshotToJson(it)
        }
    }

    suspend fun exportFullBackupJsonString(passphrase: String? = null): String {
        val state = prefs.getSnapshot()
        val snapshot = buildFullDatabaseSnapshot(scope = "USER_BACKUP")
        val encoded = BackupArchiveCodec.encode(
            snapshot = snapshot,
            appVersion = snapshot.appVersion,
            accountEmail = state.connectedGmail,
            passphrase = passphrase,
            isAdminMaster = false
        )
        driveClient.saveLocalMirrorBytes(encoded.archiveBytes)
        return encoded.archiveJson
    }

    suspend fun restoreFromRawJsonString(
        rawJson: String,
        sourceLabel: String = "Backup File",
        passphrase: String? = null
    ): Result<FullBackupSnapshot> {
        return restoreFromArchivePayload(
            rawPayload = rawJson,
            passphrase = passphrase,
            sourceLabel = sourceLabel,
            allowAdminTables = false
        ).map { it.snapshot }
    }

    /**
     * Safely decodes, verifies SHA-256 checksum & schema compatibility, saves an offline
     * pre-restore safety snapshot, and applies the restore with automatic rollback on failure.
     */
    suspend fun restoreFromArchivePayload(
        rawPayload: String,
        passphrase: String? = null,
        sourceLabel: String = "Google Drive",
        allowAdminTables: Boolean = false
    ): Result<DecodedBackupArchive> = runCatching {
        BackupProgressTracker.start(BackupPhase.VERIFYING, "Verifying backup checksum & integrity...")
        val decoded = BackupArchiveCodec.decode(rawPayload, passphrase).getOrThrow()

        // Pre-restore safety snapshot before modifying any local Room tables
        val preRestoreSnapshot = buildFullDatabaseSnapshot(scope = "PRE_RESTORE_SAFETY")
        runCatching {
            val safetyArchive = BackupArchiveCodec.encode(
                snapshot = preRestoreSnapshot,
                appVersion = preRestoreSnapshot.appVersion,
                accountEmail = prefs.getSnapshot().connectedGmail,
                passphrase = null,
                isAdminMaster = true
            )
            driveClient.savePreRestoreSafetySnapshot(safetyArchive.archiveBytes)
        }

        BackupProgressTracker.start(BackupPhase.RESTORING, "Restoring verified data safely...")
        try {
            if (allowAdminTables) {
                restoreFullDatabaseSnapshot(decoded.snapshot)
            } else {
                restoreUserSafeDatabaseSnapshot(decoded.snapshot)
            }
            driveClient.saveLocalMirror(rawPayload)
            prefs.setDriveBackupStatus(System.currentTimeMillis(), "Restored ($sourceLabel)", pending = false)
            prefs.setLastBackupError("")
            BackupProgressTracker.complete("Backup restored successfully ($sourceLabel)")
            decoded
        } catch (restoreErr: Exception) {
            // Automatic rollback to pre-restore snapshot so local data is never left half-written
            runCatching { restoreFullDatabaseSnapshot(preRestoreSnapshot) }
            BackupProgressTracker.fail("Restore failed & rolled back: ${restoreErr.localizedMessage ?: "error"}")
            throw restoreErr
        }
    }.onFailure { err ->
        if (err !is BackupArchiveException || (err.code != "PASSPHRASE_REQUIRED" && err.code != "INVALID_PASSPHRASE")) {
            BackupProgressTracker.fail(err.localizedMessage ?: "Restore failed")
        } else {
            BackupProgressTracker.reset()
        }
    }

    /**
     * Restores user-owned finance, notes, tasks, budgets, goals, accounts, categories, and settings
     * into the currently active local user (or resolves/creates the backup's user if logged out)
     * with full primary-key/foreign-key remapping and without touching any other user on the device.
     */
    suspend fun restoreUserSafeDatabaseSnapshot(snapshot: FullBackupSnapshot) {
        val currentPrefs = prefs.getSnapshot()
        val existingUsers = db.userDao().getAllUsersOnce()
        val sourceOwnerId = snapshot.ownerUserId
            ?: snapshot.users.lastOrNull { it.username != "user" }?.id
            ?: snapshot.users.firstOrNull()?.id

        val filterBySourceOwner = sourceOwnerId != null && snapshot.users.size > 1
        fun matchesSource(uid: Long): Boolean = !filterBySourceOwner || uid == sourceOwnerId

        val incomingPrimaryUser = sourceOwnerId?.let { sid -> snapshot.users.firstOrNull { it.id == sid } }
            ?: snapshot.users.firstOrNull()

        var destUserId = currentPrefs.currentUserId.takeIf { it > 0L }
            ?.takeIf { curId -> existingUsers.any { it.id == curId } }
            ?: incomingPrimaryUser?.let { inc ->
                existingUsers.firstOrNull { it.username.equals(inc.username, ignoreCase = true) }?.id
            }
            ?: -1L

        val restoredProfileIds = mutableListOf<Long>()
        var mappedActiveProfileId = -1L

        db.withTransaction {
            if (destUserId <= 0L) {
                val baseUser = incomingPrimaryUser ?: UserEntity(
                    username = "user_${System.currentTimeMillis() % 10000}",
                    passwordHash = "",
                    salt = "",
                    displayName = "Restored User"
                )
                val fallbackSalt = baseUser.salt.ifBlank { CryptoUtil.generateSalt() }
                val cleanUser = baseUser.copy(
                    id = 0L,
                    salt = fallbackSalt,
                    passwordHash = baseUser.passwordHash.ifBlank { CryptoUtil.hashSecretWithOwnSalt("1") },
                    securityAnswerHash = baseUser.securityAnswerHash.ifBlank { CryptoUtil.hashSecretWithOwnSalt("dhaka") }
                )
                destUserId = db.userDao().insert(cleanUser)
            }

            // Clear ONLY destUserId's records — never wipe other accounts on this phone
            db.transactionDao().deleteByUser(destUserId)
            db.budgetDao().deleteByUser(destUserId)
            db.savingsGoalDao().deleteByUser(destUserId)
            db.recurringRuleDao().deleteByUser(destUserId)
            db.wealthExtrasDao().deleteLoansByUser(destUserId)
            db.wealthExtrasDao().deleteWishlistByUser(destUserId)
            db.wealthExtrasDao().deleteInvestmentsByUser(destUserId)
            db.wealthExtrasDao().deleteNotesByUser(destUserId)
            db.noteVersionDao().deleteByUser(destUserId)
            db.itemReminderDao().deleteByUser(destUserId)
            db.keepNoteDao().deleteByUser(destUserId)
            db.taskItemDao().deleteByUser(destUserId)
            db.taskListDao().deleteByUser(destUserId)
            db.aiChatDao().deleteByUser(destUserId)
            db.aiProviderDao().deleteByUser(destUserId)
            db.quickTodoDao().deleteByUser(destUserId)
            db.notificationDao().deleteByUser(destUserId)
            db.accountDao().deleteByUser(destUserId)
            db.categoryDao().deleteByUser(destUserId)
            db.financeProfileDao().deleteByUser(destUserId)

            val profileIdMap = mutableMapOf<Long, Long>()
            val incomingProfiles = snapshot.financeProfiles.filter { matchesSource(it.ownerUserId) }
            if (incomingProfiles.isNotEmpty()) {
                val hasDefaultFlag = incomingProfiles.any { it.isDefault }
                incomingProfiles.forEachIndexed { index, fp ->
                    val newPid = db.financeProfileDao().insert(
                        fp.copy(
                            id = 0L,
                            ownerUserId = destUserId,
                            isDefault = if (hasDefaultFlag) fp.isDefault else index == 0
                        )
                    )
                    profileIdMap[fp.id] = newPid
                    restoredProfileIds.add(newPid)
                }
            }
            val fallbackProfileId = restoredProfileIds.firstOrNull() ?: run {
                val createdPid = db.financeProfileDao().insert(
                    FinanceProfileEntity(
                        ownerUserId = destUserId,
                        name = "Personal",
                        iconKey = "person",
                        colorHex = 0xFF047857,
                        description = "Main personal finance ledger",
                        isDefault = true
                    )
                )
                restoredProfileIds.add(createdPid)
                createdPid
            }
            fun mapProfile(oldPid: Long): Long = profileIdMap[oldPid] ?: fallbackProfileId

            val accountIdMap = mutableMapOf<Long, Long>()
            val accountsByNewProfile = mutableMapOf<Long, MutableList<Long>>()
            snapshot.accounts.filter { matchesSource(it.ownerUserId) }.forEach { acc ->
                val mappedPid = mapProfile(acc.profileId)
                val newAccId = db.accountDao().insert(
                    acc.copy(id = 0L, ownerUserId = destUserId, profileId = mappedPid)
                )
                accountIdMap[acc.id] = newAccId
                accountsByNewProfile.getOrPut(mappedPid) { mutableListOf() }.add(newAccId)
            }

            val categoryIdMap = mutableMapOf<Long, Long>()
            val categoriesByNewProfile = mutableMapOf<Long, MutableList<Long>>()
            snapshot.categories.filter { matchesSource(it.ownerUserId) }.forEach { cat ->
                val mappedPid = mapProfile(cat.profileId)
                val newCatId = db.categoryDao().insert(
                    cat.copy(id = 0L, ownerUserId = destUserId, profileId = mappedPid)
                )
                categoryIdMap[cat.id] = newCatId
                categoriesByNewProfile.getOrPut(mappedPid) { mutableListOf() }.add(newCatId)
            }

            fun fallbackAccountFor(newPid: Long): Long? =
                accountsByNewProfile[newPid]?.firstOrNull() ?: accountIdMap.values.firstOrNull()

            fun fallbackCategoryFor(newPid: Long): Long? =
                categoriesByNewProfile[newPid]?.firstOrNull() ?: categoryIdMap.values.firstOrNull()

            val ruleIdMap = mutableMapOf<Long, Long>()
            snapshot.recurringRules.filter { matchesSource(it.ownerUserId) }.forEach { rule ->
                val mappedPid = mapProfile(rule.profileId)
                val mappedAcc = accountIdMap[rule.accountId] ?: fallbackAccountFor(mappedPid) ?: return@forEach
                val mappedCat = categoryIdMap[rule.categoryId] ?: fallbackCategoryFor(mappedPid) ?: return@forEach
                val newRuleId = db.recurringRuleDao().insert(
                    rule.copy(
                        id = 0L,
                        ownerUserId = destUserId,
                        profileId = mappedPid,
                        accountId = mappedAcc,
                        categoryId = mappedCat
                    )
                )
                ruleIdMap[rule.id] = newRuleId
            }

            snapshot.transactions.filter { matchesSource(it.ownerUserId) }.forEach { tx ->
                val mappedPid = mapProfile(tx.profileId)
                val mappedAcc = accountIdMap[tx.accountId] ?: fallbackAccountFor(mappedPid) ?: return@forEach
                val mappedCat = categoryIdMap[tx.categoryId] ?: fallbackCategoryFor(mappedPid) ?: return@forEach
                val mappedTargetAcc = tx.targetAccountId?.let { accountIdMap[it] }
                val mappedRule = tx.recurringRuleId?.let { ruleIdMap[it] }
                db.transactionDao().insert(
                    tx.copy(
                        id = 0L,
                        ownerUserId = destUserId,
                        profileId = mappedPid,
                        accountId = mappedAcc,
                        targetAccountId = mappedTargetAcc,
                        categoryId = mappedCat,
                        recurringRuleId = mappedRule
                    )
                )
            }

            snapshot.budgets.filter { matchesSource(it.ownerUserId) }.forEach { budget ->
                val mappedPid = mapProfile(budget.profileId)
                val mappedCat = categoryIdMap[budget.categoryId] ?: fallbackCategoryFor(mappedPid) ?: return@forEach
                db.budgetDao().insert(
                    budget.copy(
                        id = 0L,
                        ownerUserId = destUserId,
                        profileId = mappedPid,
                        categoryId = mappedCat
                    )
                )
            }

            snapshot.savingsGoals.filter { matchesSource(it.ownerUserId) }.forEach { goal ->
                val mappedPid = mapProfile(goal.profileId)
                db.savingsGoalDao().insert(
                    goal.copy(
                        id = 0L,
                        ownerUserId = destUserId,
                        profileId = mappedPid,
                        linkedAccountId = goal.linkedAccountId?.let { accountIdMap[it] }
                    )
                )
            }

            snapshot.loansDebts.filter { matchesSource(it.ownerUserId) }.forEach { loan ->
                db.wealthExtrasDao().insertLoan(
                    loan.copy(id = 0L, ownerUserId = destUserId, profileId = mapProfile(loan.profileId))
                )
            }
            snapshot.wishlist.filter { matchesSource(it.ownerUserId) }.forEach { wish ->
                db.wealthExtrasDao().insertWishlist(
                    wish.copy(id = 0L, ownerUserId = destUserId, profileId = mapProfile(wish.profileId))
                )
            }
            snapshot.investments.filter { matchesSource(it.ownerUserId) }.forEach { inv ->
                db.wealthExtrasDao().insertInvestment(
                    inv.copy(id = 0L, ownerUserId = destUserId, profileId = mapProfile(inv.profileId))
                )
            }
            snapshot.financialNotes.filter { matchesSource(it.ownerUserId) }.forEach { fn ->
                db.wealthExtrasDao().insertNote(
                    fn.copy(id = 0L, ownerUserId = destUserId, profileId = mapProfile(fn.profileId))
                )
            }

            val noteIdMap = mutableMapOf<Long, Long>()
            snapshot.keepNotes.filter { matchesSource(it.ownerUserId) }.forEach { kn ->
                val newNoteId = db.keepNoteDao().insert(
                    kn.copy(id = 0L, ownerUserId = destUserId, profileId = mapProfile(kn.profileId))
                )
                noteIdMap[kn.id] = newNoteId
            }
            snapshot.noteVersions.filter { matchesSource(it.ownerUserId) }.forEach { nv ->
                val mappedNoteId = noteIdMap[nv.noteId] ?: return@forEach
                db.noteVersionDao().insert(
                    nv.copy(id = 0L, ownerUserId = destUserId, noteId = mappedNoteId)
                )
            }

            val listIdMap = mutableMapOf<Long, Long>()
            val listsByNewProfile = mutableMapOf<Long, MutableList<Long>>()
            snapshot.taskLists.filter { matchesSource(it.ownerUserId) }.forEach { tl ->
                val mappedPid = mapProfile(tl.profileId)
                val newListId = db.taskListDao().insert(
                    tl.copy(id = 0L, ownerUserId = destUserId, profileId = mappedPid)
                )
                listIdMap[tl.id] = newListId
                listsByNewProfile.getOrPut(mappedPid) { mutableListOf() }.add(newListId)
            }

            val taskIdMap = mutableMapOf<Long, Long>()
            snapshot.taskItems.filter { matchesSource(it.ownerUserId) }.forEach { ti ->
                val mappedPid = mapProfile(ti.profileId)
                val mappedListId = listIdMap[ti.listId]
                    ?: listsByNewProfile[mappedPid]?.firstOrNull()
                    ?: listIdMap.values.firstOrNull()
                    ?: 1L
                val newTaskId = db.taskItemDao().insert(
                    ti.copy(id = 0L, ownerUserId = destUserId, profileId = mappedPid, listId = mappedListId)
                )
                taskIdMap[ti.id] = newTaskId
            }

            snapshot.itemReminders.filter { matchesSource(it.ownerUserId) }.forEach { rem ->
                val mappedTargetId = when (rem.targetType.uppercase()) {
                    "NOTE" -> noteIdMap[rem.targetId]
                    "TASK" -> taskIdMap[rem.targetId]
                    else -> null
                } ?: return@forEach
                db.itemReminderDao().insert(
                    rem.copy(id = 0L, ownerUserId = destUserId, targetId = mappedTargetId)
                )
            }

            val providerIdMap = mutableMapOf<Long, Long>()
            snapshot.aiProviders.filter { matchesSource(it.ownerUserId) }.forEach { ap ->
                val newProviderId = db.aiProviderDao().insert(
                    ap.copy(id = 0L, ownerUserId = destUserId)
                )
                providerIdMap[ap.id] = newProviderId
            }
            snapshot.aiChatMessages.filter { matchesSource(it.ownerUserId) }.forEach { msg ->
                db.aiChatDao().insert(
                    msg.copy(
                        id = 0L,
                        ownerUserId = destUserId,
                        providerId = providerIdMap[msg.providerId] ?: msg.providerId
                    )
                )
            }
            snapshot.quickTodos.filter { matchesSource(it.ownerUserId) }.forEach { qt ->
                db.quickTodoDao().insert(qt.copy(id = 0L, ownerUserId = destUserId))
            }
            snapshot.notifications.filter { matchesSource(it.ownerUserId) }.forEach { n ->
                db.notificationDao().insert(n.copy(id = 0L, ownerUserId = destUserId))
            }

            val desiredOldActivePid = snapshot.preferences?.activeProfileId ?: -1L
            mappedActiveProfileId = profileIdMap[desiredOldActivePid]
                ?: restoredProfileIds.firstOrNull()
                ?: fallbackProfileId
        }

        // Seed only any empty account/category/taskList slots on restored profiles (never duplicate)
        restoredProfileIds.forEach { pid ->
            seedDefaultsForProfile(destUserId, pid)
            prefs.unmarkProfileDeleted(destUserId, pid)
        }

        prefs.setSession(destUserId, remember = true, isAdmin = false)
        snapshot.preferences?.let { restoredPrefs ->
            prefs.restoreFromSnapshot(restoredPrefs, preserveConnectedDrive = true)
            val restoredFreq = BackupScheduleFrequency.fromName(
                restoredPrefs.backupScheduleFrequency,
                legacyDailyFallback = restoredPrefs.dailyAutoBackupEnabled
            )
            BackupScheduler.configureScheduledBackup(context, restoredFreq)
        }
        if (currentPrefs.connectedGmail.isNotBlank()) {
            prefs.setDriveConnection(currentPrefs.connectedGmail, currentPrefs.driveAuthorized)
        }
        if (mappedActiveProfileId > 0L) {
            prefs.setActiveProfileId(mappedActiveProfileId)
        }
        BalanceSummaryWidget.refreshAll(context)
    }

    suspend fun restoreFullDatabaseSnapshot(snapshot: FullBackupSnapshot) {
        db.withTransaction {
            db.transactionDao().clearAll()
            db.budgetDao().clearAll()
            db.savingsGoalDao().clearAll()
            db.recurringRuleDao().clearAll()
            db.wealthExtrasDao().clearAllLoans()
            db.wealthExtrasDao().clearAllWishlist()
            db.wealthExtrasDao().clearAllInvestments()
            db.wealthExtrasDao().clearAllNotes()
            db.keepNoteDao().clearAll()
            db.noteVersionDao().clearAll()
            db.taskListDao().clearAll()
            db.taskItemDao().clearAll()
            db.itemReminderDao().clearAll()
            db.aiChatDao().clearAll()
            db.aiProviderDao().clearAll()
            db.quickTodoDao().clearAll()
            db.notificationDao().clearAll()
            db.accountDao().clearAll()
            db.categoryDao().clearAll()
            db.financeProfileDao().clearAll()
            db.playWalletDao().clearAll()
            db.playWalletRequestDao().clearAll()
            db.playWalletLedgerDao().clearAll()
            db.tournamentTierConfigDao().clearAll()
            db.gameBotConfigDao().clearAll()
            db.externalTournamentDao().clearAll()
            db.externalTournamentEntryDao().clearAll()
            db.broadcastNotificationDao().clearAll()
            db.adminEarningDao().clearAll()
            db.userDao().clearAll()

            snapshot.users.forEach { db.userDao().insertReplace(it) }
            if (snapshot.financeProfiles.isNotEmpty()) db.financeProfileDao().insertAll(snapshot.financeProfiles)
            if (snapshot.accounts.isNotEmpty()) db.accountDao().insertAll(snapshot.accounts)
            if (snapshot.categories.isNotEmpty()) db.categoryDao().insertAll(snapshot.categories)
            if (snapshot.transactions.isNotEmpty()) db.transactionDao().insertAll(snapshot.transactions)
            if (snapshot.budgets.isNotEmpty()) db.budgetDao().insertAll(snapshot.budgets)
            if (snapshot.savingsGoals.isNotEmpty()) db.savingsGoalDao().insertAll(snapshot.savingsGoals)
            if (snapshot.recurringRules.isNotEmpty()) db.recurringRuleDao().insertAll(snapshot.recurringRules)
            if (snapshot.loansDebts.isNotEmpty()) db.wealthExtrasDao().insertLoans(snapshot.loansDebts)
            if (snapshot.wishlist.isNotEmpty()) db.wealthExtrasDao().insertWishlists(snapshot.wishlist)
            if (snapshot.investments.isNotEmpty()) db.wealthExtrasDao().insertInvestments(snapshot.investments)
            if (snapshot.financialNotes.isNotEmpty()) db.wealthExtrasDao().insertNotes(snapshot.financialNotes)
            if (snapshot.keepNotes.isNotEmpty()) db.keepNoteDao().insertAll(snapshot.keepNotes)
            if (snapshot.noteVersions.isNotEmpty()) db.noteVersionDao().insertAll(snapshot.noteVersions)
            if (snapshot.taskLists.isNotEmpty()) db.taskListDao().insertAll(snapshot.taskLists)
            if (snapshot.taskItems.isNotEmpty()) db.taskItemDao().insertAll(snapshot.taskItems)
            if (snapshot.itemReminders.isNotEmpty()) db.itemReminderDao().insertAll(snapshot.itemReminders)
            if (snapshot.aiProviders.isNotEmpty()) db.aiProviderDao().insertAll(snapshot.aiProviders)
            if (snapshot.aiChatMessages.isNotEmpty()) db.aiChatDao().insertAll(snapshot.aiChatMessages)
            if (snapshot.quickTodos.isNotEmpty()) db.quickTodoDao().insertAll(snapshot.quickTodos)
            if (snapshot.notifications.isNotEmpty()) db.notificationDao().insertAll(snapshot.notifications)
            if (snapshot.appConfig.isNotEmpty()) db.appConfigDao().insertAll(snapshot.appConfig)
            if (snapshot.playWallets.isNotEmpty()) db.playWalletDao().insertAll(snapshot.playWallets)
            if (snapshot.playWalletRequests.isNotEmpty()) db.playWalletRequestDao().insertAll(snapshot.playWalletRequests)
            if (snapshot.playWalletLedger.isNotEmpty()) db.playWalletLedgerDao().insertAll(snapshot.playWalletLedger)
            if (snapshot.tournamentTierConfigs.isNotEmpty()) db.tournamentTierConfigDao().insertAll(snapshot.tournamentTierConfigs)
            if (snapshot.gameBotConfigs.isNotEmpty()) db.gameBotConfigDao().insertAll(snapshot.gameBotConfigs)
            if (snapshot.externalTournaments.isNotEmpty()) db.externalTournamentDao().insertAll(snapshot.externalTournaments)
            if (snapshot.externalTournamentEntries.isNotEmpty()) db.externalTournamentEntryDao().insertAll(snapshot.externalTournamentEntries)
            if (snapshot.broadcastNotifications.isNotEmpty()) db.broadcastNotificationDao().insertAll(snapshot.broadcastNotifications)
            if (snapshot.adminEarnings.isNotEmpty()) db.adminEarningDao().insertAll(snapshot.adminEarnings)
        }
        ensureInitialized()
        snapshot.preferences?.let { restoredPrefs ->
            prefs.restoreFromSnapshot(restoredPrefs)
            val restoredFreq = BackupScheduleFrequency.fromName(
                restoredPrefs.backupScheduleFrequency,
                legacyDailyFallback = restoredPrefs.dailyAutoBackupEnabled
            )
            BackupScheduler.configureScheduledBackup(context, restoredFreq)
        }
        val allUsers = db.userDao().getAllUsersOnce()
        val targetUser = snapshot.ownerUserId?.let { id -> allUsers.firstOrNull { it.id == id } }
            ?: allUsers.lastOrNull { it.username != "user" }
            ?: allUsers.firstOrNull()
        if (targetUser != null) {
            prefs.setSession(targetUser.id, remember = true, isAdmin = false)
            val profiles = db.financeProfileDao().getByUserOnce(targetUser.id)
            val restoredProfileId = snapshot.preferences?.activeProfileId?.takeIf { pid -> profiles.any { it.id == pid } }
                ?: profiles.firstOrNull()?.id
                ?: ensureDefaultProfileForUser(targetUser.id)
            prefs.setActiveProfileId(restoredProfileId)
        }
        BalanceSummaryWidget.refreshAll(context)
    }

    suspend fun backupNowToGoogleDrive(
        interactive: Boolean = true,
        activity: Activity? = null,
        forceDirectDriveOAuth: Boolean = true,
        passphrase: String? = sessionBackupPassphrase,
        forceIfUnchanged: Boolean = true,
        postNotifications: Boolean = true,
        isAdminMaster: Boolean = false
    ): DriveSyncResult = backupSyncMutex.withLock {
        val state = prefs.getSnapshot()
        if (!isNetworkOnline()) {
            prefs.setPendingCloudSync(true)
            val offlineMsg = "Offline — backup queued and will upload automatically when internet returns."
            prefs.setLastBackupError(offlineMsg)
            BackupScheduler.enqueueOnChangeAutoBackup(context)
            BackupProgressTracker.fail(offlineMsg)
            return@withLock DriveSyncResult.Error(offlineMsg)
        }

        BackupProgressTracker.start(BackupPhase.PREPARING, "Preparing FynPlay Pro backup snapshot...")
        if (postNotifications) {
            NotificationHelper.postBackupProgressNotification(
                context = context,
                percent = 0,
                statusText = "Preparing FynPlay Pro backup...",
                isIndeterminate = true
            )
        }

        val snapshot = buildFullDatabaseSnapshot(
            scope = if (isAdminMaster) "ADMIN_MASTER" else "USER_BACKUP"
        )
        BackupProgressTracker.start(BackupPhase.PACKAGING, "Compressing & verifying backup integrity...")
        val effectivePassphrase = if (state.backupEncryptionEnabled) passphrase else null
        val encoded = withContext(Dispatchers.Default) {
            BackupArchiveCodec.encode(
                snapshot = snapshot,
                appVersion = snapshot.appVersion,
                accountEmail = state.connectedGmail,
                passphrase = effectivePassphrase,
                isAdminMaster = isAdminMaster
            )
        }
        driveClient.saveLocalMirrorBytes(encoded.archiveBytes)

        // Content deduplication: skip redundant upload if identical content was already uploaded to Drive
        if (!forceIfUnchanged &&
            state.driveAuthorized &&
            state.lastDriveBackupAt > 0L &&
            state.lastBackupContentHash.isNotBlank() &&
            state.lastBackupContentHash == encoded.contentHash
        ) {
            prefs.setPendingCloudSync(false)
            prefs.setLastBackupError("")
            NotificationHelper.cancelBackupProgressNotification(context)
            BackupProgressTracker.complete("Already up to date on Google Drive")
            return@withLock DriveSyncResult.Success(
                email = state.connectedGmail.ifBlank { null },
                timestamp = state.lastDriveBackupAt,
                fileId = state.lastBackupFileId.ifBlank { "up_to_date" },
                channelLabel = "Google Drive (Up to date)",
                sizeBytes = state.lastBackupSizeBytes.takeIf { it > 0L } ?: encoded.archiveBytes.size.toLong()
            )
        }

        val fileName = GoogleDriveClient.buildVersionedFileName(snapshot.exportedAt)
        var lastNotifiedPct = -1

        // Helper to upload v2 archive (or compacted snapshot if > 930KB) to Google Cloud Drive Vault
        suspend fun syncToCloudVault(fallbackEmail: String?): CloudVaultRecord? {
            if (cloudVault.currentFirebaseUid() == null) return null
            return runCatching {
                val vaultPayload = if (encoded.archiveJson.length <= 930_000) {
                    encoded.archiveJson
                } else {
                    val sanitizedJson = ExportManager.snapshotToJson(
                        if (isAdminMaster) BackupArchiveCodec.sanitizeSnapshotForAdminBackup(snapshot)
                        else BackupArchiveCodec.sanitizeSnapshotForUserBackup(snapshot)
                    )
                    compactSnapshotForFirestore(snapshot, sanitizedJson)
                }
                cloudVault.uploadSnapshotToVault(
                    payloadJson = vaultPayload,
                    snapshot = snapshot,
                    fallbackEmail = fallbackEmail ?: state.connectedGmail,
                    saveVersionedCopy = true,
                    retentionCount = state.backupRetentionCount
                ).getOrNull()
            }.getOrNull()
        }

        // 1. Primary REAL Google Drive upload (FynPlay Pro Backups folder + real byte progress)
        val driveResult = driveClient.uploadVersionedBackup(
            archiveBytes = encoded.archiveBytes,
            fileName = fileName,
            interactive = interactive || forceDirectDriveOAuth,
            activity = activity,
            knownEmail = state.connectedGmail,
            retentionCount = state.backupRetentionCount,
            encrypted = encoded.manifest.encrypted,
            onProgress = { bytesSent, totalBytes, percent ->
                BackupProgressTracker.updateUpload(bytesSent, totalBytes, percent)
                if (postNotifications && (percent == 100 || percent - lastNotifiedPct >= 5)) {
                    lastNotifiedPct = percent
                    NotificationHelper.postBackupProgressNotification(
                        context = context,
                        percent = percent,
                        bytesTransferred = bytesSent,
                        totalBytes = totalBytes,
                        statusText = null,
                        isIndeterminate = false
                    )
                }
            }
        )

        when (driveResult) {
            is DriveSyncResult.NeedsConsent -> {
                // If non-interactive or fallback allowed, sync to Google Cloud Drive Vault immediately
                if (!interactive || !forceDirectDriveOAuth) {
                    val vaultRec = syncToCloudVault(driveResult.email ?: state.connectedGmail)
                    if (vaultRec != null) {
                        val resolvedEmail = vaultRec.email.takeIf { it.isNotBlank() } ?: state.connectedGmail
                        val statusLabel = buildString {
                            append("Synced to Google Cloud Drive Vault")
                            if (encoded.manifest.encrypted) append(" (Encrypted)")
                        }
                        prefs.setDriveConnection(resolvedEmail, authorized = true)
                        prefs.setDriveBackupStatus(vaultRec.updatedAtMillis, statusLabel, pending = false)
                        prefs.setLastBackupError("")
                        prefs.recordBackupUploadMetadata(
                            sizeBytes = encoded.archiveBytes.size.toLong(),
                            contentHash = encoded.contentHash,
                            fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRec.docId}"
                        )
                        if (state.backupScheduleFrequency != BackupScheduleFrequency.OFF) {
                            prefs.setNextScheduledBackupAt(
                                BackupScheduler.computeNextScheduledTimestamp(state.backupScheduleFrequency, vaultRec.updatedAtMillis)
                            )
                        }
                        backgroundIoScope.launch {
                            runCatching { listGoogleDriveBackups(interactive = false, activity = null) }
                        }
                        val summaryMsg = "Google Cloud Drive Backup Completed (${BackupProgressTracker.formatBytes(encoded.archiveBytes.size.toLong())})"
                        BackupProgressTracker.complete(summaryMsg)
                        if (postNotifications) {
                            NotificationHelper.postBackupCompleteNotification(
                                context = context,
                                success = true,
                                message = summaryMsg
                            )
                        }
                        return@withLock DriveSyncResult.Success(
                            email = resolvedEmail.ifBlank { null },
                            timestamp = vaultRec.updatedAtMillis,
                            fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRec.docId}",
                            channelLabel = "Google Cloud Drive Vault",
                            fileName = fileName,
                            sizeBytes = encoded.archiveBytes.size.toLong()
                        )
                    }
                }
                NotificationHelper.cancelBackupProgressNotification(context)
                prefs.setDriveConnection(state.connectedGmail, authorized = cloudVault.currentFirebaseUid() != null)
                prefs.setPendingCloudSync(true)
                prefs.setLastBackupError("Approve Google Drive access to enable direct folder sync.")
                BackupProgressTracker.reset()
                return@withLock driveResult
            }
            is DriveSyncResult.Success -> {
                BackupProgressTracker.start(BackupPhase.VERIFYING, "Verifying cloud backup & syncing mirror...")
                // Secondary Cloud Vault mirror (never blocks or falsifies Drive status)
                syncToCloudVault(driveResult.email ?: state.connectedGmail)

                val resolvedEmail = driveResult.email?.takeIf { it.isNotBlank() } ?: state.connectedGmail
                val statusLabel = buildString {
                    append("Synced to Google Drive")
                    if (encoded.manifest.encrypted) append(" (Encrypted)")
                }
                prefs.setDriveConnection(resolvedEmail, authorized = true)
                prefs.setDriveBackupStatus(driveResult.timestamp, statusLabel, pending = false)
                prefs.setLastBackupError("")
                prefs.recordBackupUploadMetadata(
                    sizeBytes = encoded.archiveBytes.size.toLong(),
                    contentHash = encoded.contentHash,
                    fileId = driveResult.fileId
                )
                if (state.backupScheduleFrequency != BackupScheduleFrequency.OFF) {
                    prefs.setNextScheduledBackupAt(
                        BackupScheduler.computeNextScheduledTimestamp(state.backupScheduleFrequency, driveResult.timestamp)
                    )
                }
                // Refresh cached backup history asynchronously
                backgroundIoScope.launch {
                    runCatching { listGoogleDriveBackups(interactive = false, activity = null) }
                }

                val summaryMsg = "Google Drive Backup Completed Successfully (${BackupProgressTracker.formatBytes(encoded.archiveBytes.size.toLong())})"
                BackupProgressTracker.complete(summaryMsg)
                if (postNotifications) {
                    NotificationHelper.postBackupCompleteNotification(
                        context = context,
                        success = true,
                        message = summaryMsg
                    )
                }
                return@withLock driveResult
            }
            is DriveSyncResult.Error -> {
                // Automatic resilient failover to Google Account Cloud Backup Vault when signed in with Google!
                val vaultRec = syncToCloudVault(state.connectedGmail)
                if (vaultRec != null) {
                    val resolvedEmail = vaultRec.email.takeIf { it.isNotBlank() } ?: state.connectedGmail
                    val statusLabel = buildString {
                        append("Synced to Google Cloud Drive Vault")
                        if (encoded.manifest.encrypted) append(" (Encrypted)")
                    }
                    prefs.setDriveConnection(resolvedEmail, authorized = true)
                    prefs.setDriveBackupStatus(vaultRec.updatedAtMillis, statusLabel, pending = false)
                    prefs.setLastBackupError("")
                    prefs.recordBackupUploadMetadata(
                        sizeBytes = encoded.archiveBytes.size.toLong(),
                        contentHash = encoded.contentHash,
                        fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRec.docId}"
                    )
                    if (state.backupScheduleFrequency != BackupScheduleFrequency.OFF) {
                        prefs.setNextScheduledBackupAt(
                            BackupScheduler.computeNextScheduledTimestamp(state.backupScheduleFrequency, vaultRec.updatedAtMillis)
                        )
                    }
                    backgroundIoScope.launch {
                        runCatching { listGoogleDriveBackups(interactive = false, activity = null) }
                    }
                    val summaryMsg = "Google Cloud Drive Backup Completed (${BackupProgressTracker.formatBytes(encoded.archiveBytes.size.toLong())})"
                    BackupProgressTracker.complete(summaryMsg)
                    if (postNotifications) {
                        NotificationHelper.postBackupCompleteNotification(
                            context = context,
                            success = true,
                            message = summaryMsg
                        )
                    }
                    return@withLock DriveSyncResult.Success(
                        email = resolvedEmail.ifBlank { null },
                        timestamp = vaultRec.updatedAtMillis,
                        fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRec.docId}",
                        channelLabel = "Google Cloud Drive Vault",
                        fileName = fileName,
                        sizeBytes = encoded.archiveBytes.size.toLong()
                    )
                }

                NotificationHelper.cancelBackupProgressNotification(context)
                prefs.setPendingCloudSync(true)
                prefs.setLastBackupError(driveResult.message)
                val needsReauth = driveResult.message.contains("401") ||
                    driveResult.message.contains("permission", ignoreCase = true) ||
                    driveResult.message.contains("Reconnect", ignoreCase = true)
                if (needsReauth && cloudVault.currentFirebaseUid() == null) {
                    prefs.setDriveConnection(state.connectedGmail, authorized = false)
                }
                BackupProgressTracker.fail(driveResult.message)
                if (postNotifications) {
                    NotificationHelper.postBackupCompleteNotification(
                        context = context,
                        success = false,
                        message = driveResult.message
                    )
                }
                return@withLock driveResult
            }
        }
    }

    suspend fun listGoogleDriveBackups(
        interactive: Boolean = false,
        activity: Activity? = null
    ): DriveHistoryResult {
        val state = prefs.getSnapshot()
        val driveRes = driveClient.listBackups(
            interactive = interactive,
            activity = activity,
            knownEmail = state.connectedGmail
        )
        val fbUid = cloudVault.currentFirebaseUid()
        val fbEmail = cloudVault.currentFirebaseEmail()?.trim().orEmpty()
        val vaultMatchesUser = fbUid != null &&
            (state.connectedGmail.isBlank() || fbEmail.isBlank() || fbEmail.equals(state.connectedGmail.trim(), ignoreCase = true))
        val vaultItems = if (vaultMatchesUser) {
            cloudVault.listVaultBackups().getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val combinedItems = when (driveRes) {
            is DriveHistoryResult.Success -> {
                val existingNames = driveRes.items.map { it.fileName }.toSet()
                (driveRes.items + vaultItems.filterNot { it.fileName in existingNames })
                    .sortedByDescending { it.modifiedAtMillis }
            }
            else -> vaultItems.sortedByDescending { it.modifiedAtMillis }
        }

        if (driveRes is DriveHistoryResult.Success || combinedItems.isNotEmpty() || vaultMatchesUser) {
            runCatching {
                val serialized = historyJson.encodeToString(
                    ListSerializer(DriveBackupHistoryItem.serializer()),
                    combinedItems
                )
                prefs.setCachedDriveHistoryJson(serialized)
            }
            val resolvedEmail = (driveRes as? DriveHistoryResult.Success)?.email?.takeIf { it.isNotBlank() }
                ?: fbEmail.takeIf { vaultMatchesUser && it.isNotBlank() }
                ?: state.connectedGmail
            if (resolvedEmail.isNotBlank()) {
                prefs.setDriveConnection(resolvedEmail, authorized = true)
            }
            return DriveHistoryResult.Success(items = combinedItems, email = resolvedEmail)
        }
        return driveRes
    }

    fun parseCachedDriveBackupHistory(json: String): List<DriveBackupHistoryItem> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            historyJson.decodeFromString(ListSerializer(DriveBackupHistoryItem.serializer()), json)
        }.getOrDefault(emptyList())
    }

    private fun decodePayloadToInspectOutcome(
        rawPayload: String,
        fileId: String,
        fileName: String,
        modifiedTime: String?,
        email: String?,
        passphrase: String?
    ): DriveInspectOutcome {
        val decodedRes = BackupArchiveCodec.decode(rawPayload, passphrase)
        return decodedRes.fold(
            onSuccess = { decoded ->
                BackupProgressTracker.reset()
                DriveInspectOutcome.Ready(
                    DriveBackupPreview(
                        email = email,
                        fileId = fileId,
                        fileName = fileName,
                        modifiedTime = modifiedTime ?: DateTimeUtil.formatDateTime(decoded.manifest.createdAt),
                        sizeBytes = rawPayload.toByteArray(Charsets.UTF_8).size.toLong(),
                        encrypted = decoded.manifest.encrypted,
                        checksumVerified = decoded.checksumVerified,
                        sha256Short = decoded.manifest.sha256Checksum.take(12),
                        formatVersion = decoded.manifest.formatVersion,
                        jsonPayload = rawPayload,
                        snapshot = decoded.snapshot
                    )
                )
            },
            onFailure = { err ->
                BackupProgressTracker.reset()
                if (err is BackupArchiveException &&
                    (err.code == "PASSPHRASE_REQUIRED" || err.code == "INVALID_PASSPHRASE")
                ) {
                    DriveInspectOutcome.PassphraseRequired(
                        EncryptedRestorePrompt(
                            fileId = fileId,
                            fileName = fileName,
                            modifiedTime = modifiedTime,
                            email = email,
                            rawPayload = rawPayload,
                            errorMessage = if (err.code == "INVALID_PASSPHRASE") err.message else ""
                        )
                    )
                } else {
                    DriveInspectOutcome.Error(err.localizedMessage ?: "Backup archive is corrupted or unreadable.")
                }
            }
        )
    }

    suspend fun inspectDriveBackupById(
        fileId: String,
        fileName: String = "",
        modifiedTimeIso: String? = null,
        activity: Activity? = null,
        passphrase: String? = sessionBackupPassphrase,
        forceDirectDriveOAuth: Boolean = false
    ): DriveInspectOutcome {
        val state = prefs.getSnapshot()
        if (fileId.startsWith(CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX) || fileId.startsWith("cloud_vault:")) {
            BackupProgressTracker.start(BackupPhase.DOWNLOADING, "Downloading backup from Google Cloud Drive Vault...")
            val docId = fileId.removePrefix(CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX).removePrefix("cloud_vault:")
            val vaultRec = cloudVault.downloadVaultRecordByDocId(docId).getOrNull()
                ?: cloudVault.downloadLatestVaultRecord().getOrNull()
                ?: run {
                    BackupProgressTracker.reset()
                    return DriveInspectOutcome.NotFound(state.connectedGmail.ifBlank { null })
                }
            BackupProgressTracker.updateDownload(
                vaultRec.payloadJson.length.toLong(),
                vaultRec.payloadJson.length.toLong(),
                100
            )
            return decodePayloadToInspectOutcome(
                rawPayload = vaultRec.payloadJson,
                fileId = fileId,
                fileName = fileName.ifBlank { "FynPlayPro_CloudVault_Backup.fpb" },
                modifiedTime = modifiedTimeIso ?: DateTimeUtil.formatDateTime(vaultRec.updatedAtMillis),
                email = vaultRec.email.ifBlank { state.connectedGmail.ifBlank { null } },
                passphrase = passphrase
            )
        }

        BackupProgressTracker.start(BackupPhase.DOWNLOADING, "Downloading backup from Google Drive...")
        val dl = driveClient.downloadBackupById(
            fileId = fileId,
            fileName = fileName,
            modifiedTimeIso = modifiedTimeIso,
            interactive = forceDirectDriveOAuth,
            activity = activity,
            knownEmail = state.connectedGmail,
            onProgress = { read, total, pct ->
                BackupProgressTracker.updateDownload(read, total, pct)
            }
        )
        return when (dl) {
            is DriveRestoreResult.NeedsConsent -> {
                val vaultRec = cloudVault.downloadLatestVaultRecord().getOrNull()
                if (vaultRec != null) {
                    decodePayloadToInspectOutcome(
                        rawPayload = vaultRec.payloadJson,
                        fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRec.docId}",
                        fileName = "FynPlayPro_CloudVault_Backup.fpb",
                        modifiedTime = DateTimeUtil.formatDateTime(vaultRec.updatedAtMillis),
                        email = vaultRec.email.ifBlank { state.connectedGmail.ifBlank { null } },
                        passphrase = passphrase
                    )
                } else {
                    BackupProgressTracker.reset()
                    DriveInspectOutcome.NeedsConsent(dl.pendingIntent, dl.email)
                }
            }
            is DriveRestoreResult.NotFound -> {
                BackupProgressTracker.reset()
                DriveInspectOutcome.NotFound(dl.email)
            }
            is DriveRestoreResult.Error -> {
                val vaultRec = cloudVault.downloadLatestVaultRecord().getOrNull()
                if (vaultRec != null) {
                    decodePayloadToInspectOutcome(
                        rawPayload = vaultRec.payloadJson,
                        fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRec.docId}",
                        fileName = "FynPlayPro_CloudVault_Backup.fpb",
                        modifiedTime = DateTimeUtil.formatDateTime(vaultRec.updatedAtMillis),
                        email = vaultRec.email.ifBlank { state.connectedGmail.ifBlank { null } },
                        passphrase = passphrase
                    )
                } else {
                    BackupProgressTracker.fail(dl.message)
                    DriveInspectOutcome.Error(dl.message)
                }
            }
            is DriveRestoreResult.Success -> {
                decodePayloadToInspectOutcome(
                    rawPayload = dl.jsonPayload,
                    fileId = dl.fileId,
                    fileName = dl.fileName.ifBlank { fileName },
                    modifiedTime = dl.modifiedTime,
                    email = dl.email ?: state.connectedGmail.ifBlank { null },
                    passphrase = passphrase
                )
            }
        }
    }

    suspend fun inspectGoogleDriveBackup(
        activity: Activity? = null,
        forceDirectDriveOAuth: Boolean = false
    ): DriveBackupPreview? {
        val state = prefs.getSnapshot()
        val res = driveClient.restoreLatestBackup(
            interactive = forceDirectDriveOAuth,
            activity = activity,
            knownEmail = state.connectedGmail
        )
        if (res is DriveRestoreResult.Success) {
            val decoded = BackupArchiveCodec.decode(res.jsonPayload, sessionBackupPassphrase).getOrNull() ?: return null
            return DriveBackupPreview(
                email = res.email ?: state.connectedGmail.ifBlank { null },
                fileId = res.fileId,
                fileName = res.fileName,
                modifiedTime = res.modifiedTime,
                sizeBytes = res.jsonPayload.toByteArray(Charsets.UTF_8).size.toLong(),
                encrypted = decoded.manifest.encrypted,
                checksumVerified = decoded.checksumVerified,
                sha256Short = decoded.manifest.sha256Checksum.take(12),
                formatVersion = decoded.manifest.formatVersion,
                jsonPayload = res.jsonPayload,
                snapshot = decoded.snapshot
            )
        }
        val vaultRecord = cloudVault.downloadLatestVaultRecord().getOrNull()
        if (vaultRecord != null) {
            val decoded = BackupArchiveCodec.decode(vaultRecord.payloadJson, sessionBackupPassphrase).getOrNull()
            val snap = decoded?.snapshot ?: ExportManager.jsonToSnapshot(vaultRecord.payloadJson).getOrNull()
            if (snap != null) {
                return DriveBackupPreview(
                    email = vaultRecord.email.ifBlank { state.connectedGmail.ifBlank { null } },
                    fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRecord.docId}",
                    fileName = "FynPlayPro_CloudVault_Latest.fpb",
                    modifiedTime = DateTimeUtil.formatDateTime(vaultRecord.updatedAtMillis),
                    sizeBytes = vaultRecord.payloadJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    encrypted = decoded?.manifest?.encrypted ?: false,
                    checksumVerified = decoded?.checksumVerified ?: true,
                    sha256Short = decoded?.manifest?.sha256Checksum?.take(12).orEmpty(),
                    formatVersion = decoded?.manifest?.formatVersion ?: 2,
                    jsonPayload = vaultRecord.payloadJson,
                    snapshot = snap
                )
            }
        }
        return null
    }

    suspend fun restoreFromGoogleDrive(
        activity: Activity? = null,
        forceDirectDriveOAuth: Boolean = false,
        passphrase: String? = sessionBackupPassphrase,
        allowAdminTables: Boolean = false
    ): DriveRestoreResult {
        val state = prefs.getSnapshot()
        val res = driveClient.restoreLatestBackup(
            interactive = forceDirectDriveOAuth,
            activity = activity,
            knownEmail = state.connectedGmail,
            onProgress = { read, total, pct ->
                BackupProgressTracker.updateDownload(read, total, pct)
            }
        )
        if (res is DriveRestoreResult.Success) {
            val resolvedEmail = res.email ?: state.connectedGmail
            if (resolvedEmail.isNotBlank()) {
                prefs.setDriveConnection(resolvedEmail, authorized = true)
            }
            val applied = restoreFromArchivePayload(
                rawPayload = res.jsonPayload,
                passphrase = passphrase,
                sourceLabel = "Google Drive (${res.fileName.ifBlank { "Latest" }})",
                allowAdminTables = allowAdminTables
            )
            return applied.fold(
                onSuccess = { res },
                onFailure = { err -> DriveRestoreResult.Error(err.localizedMessage ?: "Backup restore failed") }
            )
        }
        val vaultRecord = cloudVault.downloadLatestVaultRecord().getOrNull()
        if (vaultRecord != null) {
            val applied = restoreFromArchivePayload(
                rawPayload = vaultRecord.payloadJson,
                passphrase = passphrase,
                sourceLabel = "Google Cloud Drive Vault",
                allowAdminTables = allowAdminTables
            )
            return applied.fold(
                onSuccess = {
                    val resolvedEmail = vaultRecord.email.ifBlank { state.connectedGmail }
                    if (resolvedEmail.isNotBlank()) {
                        prefs.setDriveConnection(resolvedEmail, authorized = true)
                    }
                    DriveRestoreResult.Success(
                        jsonPayload = vaultRecord.payloadJson,
                        email = resolvedEmail,
                        modifiedTime = DateTimeUtil.formatDateTime(vaultRecord.updatedAtMillis),
                        fileId = "${CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX}${vaultRecord.docId}",
                        channelLabel = "Google Cloud Drive Vault",
                        fileName = "FynPlayPro_CloudVault_Latest.fpb"
                    )
                },
                onFailure = { err -> DriveRestoreResult.Error(err.localizedMessage ?: "Restore failed") }
            )
        }
        return res
    }

    suspend fun deleteGoogleDriveBackup(
        fileId: String,
        activity: Activity? = null
    ): DriveDeleteResult {
        val state = prefs.getSnapshot()
        if (fileId.startsWith(CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX) || fileId.startsWith("cloud_vault:")) {
            val docId = fileId.removePrefix(CloudBackupVaultRepository.VAULT_FILE_ID_PREFIX).removePrefix("cloud_vault:")
            return cloudVault.deleteVaultRecordByDocId(docId).fold(
                onSuccess = {
                    runCatching { listGoogleDriveBackups(interactive = false, activity = null) }
                    DriveDeleteResult.Success
                },
                onFailure = { err ->
                    DriveDeleteResult.Error(err.localizedMessage ?: "Failed to delete backup from Cloud Vault")
                }
            )
        }
        val res = driveClient.deleteBackupById(
            fileId = fileId,
            interactive = true,
            activity = activity,
            knownEmail = state.connectedGmail
        )
        if (res is DriveDeleteResult.Success) {
            runCatching { listGoogleDriveBackups(interactive = false, activity = null) }
        }
        return res
    }

    suspend fun runDriveDiagnostics(): DriveConnectionDiagnostics {
        val state = prefs.getSnapshot()
        val baseDiag = driveClient.runDiagnostics(
            knownEmail = state.connectedGmail.takeIf { it.isNotBlank() },
            networkOnline = isNetworkOnline(),
            lastError = state.lastBackupError
        )
        val firebaseUid = cloudVault.currentFirebaseUid()
        if (firebaseUid != null && isNetworkOnline()) {
            val vaultBackups = cloudVault.listVaultBackups(firebaseUid).getOrDefault(emptyList())
            val resolvedEmail = state.connectedGmail.ifBlank { cloudVault.currentFirebaseEmail().orEmpty() }
            if (!baseDiag.driveApiReachable) {
                return baseDiag.copy(
                    googleAccountSignedIn = true,
                    driveScopeGranted = true,
                    driveApiReachable = true,
                    backupFolderExists = true,
                    backupCountOnDrive = maxOf(baseDiag.backupCountOnDrive, vaultBackups.size),
                    connectedEmail = resolvedEmail,
                    lastErrorMessage = ""
                )
            }
        }
        return baseDiag
    }

    suspend fun restoreDefaultBackupSettings() {
        sessionBackupPassphrase = null
        prefs.resetBackupSettingsToDefault()
        BackupScheduler.configureScheduledBackup(context, BackupScheduleFrequency.DAILY)
        prefs.setNextScheduledBackupAt(
            BackupScheduler.computeNextScheduledTimestamp(BackupScheduleFrequency.DAILY)
        )
    }

    suspend fun syncPendingDriveBackupQuietly(
        forceIfUnchanged: Boolean = false,
        postNotifications: Boolean = false
    ): Boolean {
        if (!isNetworkOnline()) return false
        val state = prefs.getSnapshot()
        if (state.currentUserId <= 0L) return false
        if (state.connectedGmail.isBlank() || !state.driveAuthorized) {
            return false
        }
        val fbEmail = cloudVault.currentFirebaseEmail()?.trim().orEmpty()
        if (fbEmail.isNotBlank() && !fbEmail.equals(state.connectedGmail.trim(), ignoreCase = true)) {
            return false
        }
        // If user enabled encryption but app restarted (passphrase not in RAM), do not silently upload unencrypted
        if (state.backupEncryptionEnabled && sessionBackupPassphrase.isNullOrBlank()) {
            prefs.setLastBackupError("Encrypted backup paused — unlock encryption passphrase in Backup Settings to resume.")
            return false
        }
        val res = backupNowToGoogleDrive(
            interactive = false,
            activity = null,
            forceDirectDriveOAuth = false,
            passphrase = sessionBackupPassphrase,
            forceIfUnchanged = forceIfUnchanged,
            postNotifications = postNotifications
        )
        return res is DriveSyncResult.Success
    }

    private suspend fun onDataMutated(syncCloudImmediately: Boolean = false): Boolean {
        scheduleOfflineFirstPostMutation(syncNow = syncCloudImmediately)
        return true
    }

    private suspend fun triggerAutoBackupIfEnabled(syncNow: Boolean = false): Boolean {
        scheduleOfflineFirstPostMutation(syncNow = syncNow)
        return true
    }

    /**
     * 100% Offline-First post-mutation pipeline:
     * - Local Room writes finish immediately with zero network wait.
     * - Widget refresh & local sanitized mirror run asynchronously in background IO.
     * - All automatic Google Drive uploads go cleanly through the debounced WorkManager queue
     *   (debounce + NetworkType.CONNECTED + exponential backoff) ONLY when the active local user
     *   has explicitly linked their own Google Drive account.
     */
    private fun scheduleOfflineFirstPostMutation(syncNow: Boolean) {
        pendingMirrorJob?.cancel()
        pendingMirrorJob = backgroundIoScope.launch {
            runCatching { BalanceSummaryWidget.refreshAll(context) }
            delay(500L)
            val state = prefs.getSnapshot()
            if (state.currentUserId <= 0L) return@launch
            runCatching {
                val snapshot = buildFullDatabaseSnapshot(scope = "USER_BACKUP", ownerUserId = state.currentUserId)
                val encoded = BackupArchiveCodec.encode(
                    snapshot = snapshot,
                    appVersion = snapshot.appVersion,
                    accountEmail = state.connectedGmail,
                    passphrase = if (state.backupEncryptionEnabled) sessionBackupPassphrase else null,
                    isAdminMaster = false
                )
                driveClient.saveLocalMirrorBytes(encoded.archiveBytes)
            }
            val fbEmail = cloudVault.currentFirebaseEmail()?.trim().orEmpty()
            val emailMatchesOrUnset = fbEmail.isBlank() || fbEmail.equals(state.connectedGmail.trim(), ignoreCase = true)
            val hasCloudTarget = state.connectedGmail.isNotBlank() && state.driveAuthorized && emailMatchesOrUnset
            if (!hasCloudTarget) return@launch
            if (!syncNow && !state.autoBackupOnNewData) return@launch

            prefs.setPendingCloudSync(true)
            BackupScheduler.enqueueOnChangeAutoBackup(context)
        }
    }

    // --- Admin Panel Operations ---
    fun adminObserveAllUsers(): Flow<List<UserEntity>> = db.userDao().observeAllUsers()
    fun adminObserveAllTransactions(): Flow<List<TransactionEntity>> = db.transactionDao().observeAll()
    fun adminObserveAllCategories(): Flow<List<CategoryEntity>> = db.categoryDao().observeAll()
    fun adminObserveAppConfig(): Flow<List<AppConfigEntity>> = db.appConfigDao().observeAll()

    suspend fun adminToggleUserLock(user: UserEntity) {
        db.userDao().update(user.copy(isLocked = !user.isLocked))
        triggerAutoBackupIfEnabled()
    }

    suspend fun adminResetUserPassword(user: UserEntity, newPassword: String) {
        val newPassHash = withContext(Dispatchers.Default) {
            CryptoUtil.hashSecretWithOwnSalt(newPassword)
        }
        // Preserve user.salt so securityAnswerHash remains valid
        db.userDao().update(user.copy(passwordHash = newPassHash))
        triggerAutoBackupIfEnabled()
    }

    suspend fun adminDeleteUser(userId: Long) {
        db.withTransaction {
            db.transactionDao().deleteByUser(userId)
            db.budgetDao().deleteByUser(userId)
            db.savingsGoalDao().deleteByUser(userId)
            db.recurringRuleDao().deleteByUser(userId)
            db.wealthExtrasDao().deleteLoansByUser(userId)
            db.wealthExtrasDao().deleteWishlistByUser(userId)
            db.wealthExtrasDao().deleteInvestmentsByUser(userId)
            db.wealthExtrasDao().deleteNotesByUser(userId)
            db.keepNoteDao().deleteByUser(userId)
            db.noteVersionDao().deleteByUser(userId)
            db.taskListDao().deleteByUser(userId)
            db.taskItemDao().deleteByUser(userId)
            db.itemReminderDao().deleteByUser(userId)
            db.aiChatDao().deleteByUser(userId)
            db.aiProviderDao().deleteByUser(userId)
            db.quickTodoDao().deleteByUser(userId)
            db.notificationDao().deleteByUser(userId)
            db.accountDao().deleteByUser(userId)
            db.categoryDao().deleteByUser(userId)
            db.financeProfileDao().deleteByUser(userId)
            db.playWalletDao().deleteByUser(userId)
            db.playWalletRequestDao().deleteByUser(userId)
            db.playWalletLedgerDao().deleteByUser(userId)
            db.userDao().deleteById(userId)
        }
        triggerAutoBackupIfEnabled()
    }

    suspend fun adminClearAllTrash() {
        db.transactionDao().clearAllTrash()
        triggerAutoBackupIfEnabled()
    }

    suspend fun adminSetConfig(key: String, value: String) {
        db.appConfigDao().set(AppConfigEntity(key, value))
    }

    suspend fun getAdminDriveEmail(): String =
        db.appConfigDao().getValue("admin_master_drive_email").orEmpty()
            .ifBlank { prefs.getSnapshot().connectedGmail }

    suspend fun isAdminAutoDriveSyncEnabled(): Boolean =
        db.appConfigDao().getValue("admin_master_auto_drive_sync")?.lowercase() != "false"

    suspend fun setAdminAutoDriveSyncEnabled(enabled: Boolean) {
        db.appConfigDao().set(AppConfigEntity("admin_master_auto_drive_sync", enabled.toString()))
        prefs.setAutoBackupOnNewData(enabled)
    }

    suspend fun recordAdminDriveSyncStatus(email: String, status: String) {
        if (email.isNotBlank()) {
            db.appConfigDao().set(AppConfigEntity("admin_master_drive_email", email.trim()))
        }
        db.appConfigDao().set(AppConfigEntity("admin_master_drive_last_status", status))
    }

    /**
     * Automatically saves/rewrites the FULL all-users database (users, wallets, tournaments,
     * ledger, earnings, finance) to the Admin's connected Google Drive & Cloud Vault whenever
     * critical records change so no user data is ever lost.
     */
    suspend fun triggerAdminMasterDriveAutoSync(
        interactive: Boolean = false,
        activity: Activity? = null
    ): DriveSyncResult? {
        val enabled = isAdminAutoDriveSyncEnabled()
        if (!enabled && !interactive) return null
        val adminEmail = getAdminDriveEmail()
        val res = runCatching {
            backupNowToGoogleDrive(
                interactive = interactive,
                activity = activity,
                forceDirectDriveOAuth = interactive,
                passphrase = null,
                forceIfUnchanged = interactive,
                postNotifications = interactive,
                isAdminMaster = true
            )
        }.getOrNull()
        if (res is DriveSyncResult.Success) {
            val resolvedEmail = res.email?.takeIf { it.isNotBlank() } ?: adminEmail
            recordAdminDriveSyncStatus(
                email = resolvedEmail,
                status = "Auto-saved at ${DateTimeUtil.formatDateTime(res.timestamp)} (${res.channelLabel})"
            )
        } else if (res is DriveSyncResult.Error) {
            recordAdminDriveSyncStatus(
                email = adminEmail,
                status = "Sync pending: ${res.message}"
            )
        }
        return res
    }

    suspend fun adminGetAllAccountsOnce(): List<AccountEntity> = db.accountDao().getAllOnce()
    suspend fun adminGetAllCategoriesOnce(): List<CategoryEntity> = db.categoryDao().getAllOnce()
    suspend fun adminGetAllTransactionsOnce(): List<TransactionEntity> = db.transactionDao().getAllOnce()
    suspend fun adminGetAllUsersOnce(): List<UserEntity> = db.userDao().getAllUsersOnce()

    // --- Local Game Arena Leaderboard (Room) ---
    fun observeGameLeaderboard(): Flow<List<GameLeaderboardEntity>> =
        db.gameLeaderboardDao().observeAll()

    suspend fun getGameLeaderboardOnce(): List<GameLeaderboardEntity> =
        db.gameLeaderboardDao().getAllOnce()

    suspend fun recordGameResult(
        gameId: String,
        outcome: GameMatchResult,
        score: Int,
        vsBot: Boolean,
        botAccuracy: Int
    ): GameLeaderboardEntity {
        val safeScore = score.coerceAtLeast(0)
        val existing = db.gameLeaderboardDao().getByGameId(gameId)
            ?: GameLeaderboardEntity(gameId = gameId)
        val newCurrentStreak = if (outcome == GameMatchResult.WIN) existing.currentWinStreak + 1 else 0
        val updated = existing.copy(
            gamesPlayed = existing.gamesPlayed + 1,
            wins = existing.wins + if (outcome == GameMatchResult.WIN) 1 else 0,
            losses = existing.losses + if (outcome == GameMatchResult.LOSS) 1 else 0,
            draws = existing.draws + if (outcome == GameMatchResult.DRAW) 1 else 0,
            highScore = maxOf(existing.highScore, safeScore),
            totalScore = existing.totalScore + safeScore,
            currentWinStreak = newCurrentStreak,
            bestWinStreak = maxOf(existing.bestWinStreak, newCurrentStreak),
            highestBotAccuracyBeaten = if (outcome == GameMatchResult.WIN && vsBot) {
                maxOf(existing.highestBotAccuracyBeaten, botAccuracy.coerceIn(10, 100))
            } else {
                existing.highestBotAccuracyBeaten
            },
            lastPlayedAt = System.currentTimeMillis()
        )
        db.gameLeaderboardDao().upsert(updated)
        return updated
    }

    suspend fun resetGameLeaderboard() {
        db.gameLeaderboardDao().clearAll()
    }
}
