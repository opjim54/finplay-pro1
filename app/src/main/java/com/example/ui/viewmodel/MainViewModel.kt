package com.example.ui.viewmodel

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.AiChatClient
import com.example.data.ai.AiFailoverOrchestrator
import com.example.data.ai.NoteAiAssistantEngine
import com.example.data.ai.NoteAiToolAction
import com.example.data.backup.BackupArchiveCodec
import com.example.data.backup.BackupArchiveException
import com.example.data.backup.BackupProgressState
import com.example.data.backup.BackupProgressTracker
import com.example.data.backup.BackupScheduleFrequency
import com.example.data.backup.BackupScheduler
import com.example.data.backup.DriveAuthState
import com.example.data.backup.DriveBackupHistoryItem
import com.example.data.backup.DriveBackupPreview
import com.example.data.backup.DriveConnectionDiagnostics
import com.example.data.backup.DriveDeleteResult
import com.example.data.backup.DriveHistoryResult
import com.example.data.backup.DriveRestoreResult
import com.example.data.backup.DriveSyncResult
import com.example.data.backup.EncryptedRestorePrompt
import com.example.data.backup.ExportManager
import com.example.data.backup.GoogleAccountSignInOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.local.AccountEntity
import com.example.data.local.AiChatMessageEntity
import com.example.data.local.AiProviderEntity
import com.example.data.local.allModelsList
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
import com.example.data.local.QuickTodoEntity
import com.example.data.local.RecurringRuleEntity
import com.example.data.local.SavingsGoalEntity
import com.example.data.local.TaskItemEntity
import com.example.data.local.TaskListEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.UserEntity
import com.example.data.local.UserPreferencesState
import com.example.data.local.WishlistEntity
import com.example.data.repository.FinanceRepository
import com.example.domain.AnalyticsEngine
import com.example.domain.DashboardMetrics
import com.example.domain.DeepAnalyticsSummary
import com.example.domain.ObligationKind
import com.example.domain.ReportPeriod
import com.example.domain.ReportSummary
import com.example.domain.UpcomingObligation
import com.example.i18n.AppLanguage
import com.example.i18n.LanguageManager
import com.example.security.CryptoUtil
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val appContext: Context,
    val repository: FinanceRepository
) : ViewModel() {

    val prefsState: StateFlow<UserPreferencesState> = repository.prefsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferencesState())

    private val _sessionUnlocked = MutableStateFlow(false)
    val sessionUnlocked: StateFlow<Boolean> = _sessionUnlocked.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _authBusy = MutableStateFlow(false)
    val authBusy: StateFlow<Boolean> = _authBusy.asStateFlow()

    private val _uiMessage = MutableStateFlow<String?>(null)
    val uiMessage: StateFlow<String?> = _uiMessage.asStateFlow()

    private val _driveBusy = MutableStateFlow(false)
    val driveBusy: StateFlow<Boolean> = _driveBusy.asStateFlow()

    private val _pendingDriveConsent = MutableStateFlow<PendingIntent?>(null)
    val pendingDriveConsent: StateFlow<PendingIntent?> = _pendingDriveConsent.asStateFlow()

    val backupProgress: StateFlow<BackupProgressState> = BackupProgressTracker.state

    private val _pendingDriveAction = MutableStateFlow<String?>(null)
    private val _pendingSignedInEmail = MutableStateFlow<String?>(null)
    private var pendingHistoryItemForAction: DriveBackupHistoryItem? = null

    private val _driveBackupPreview = MutableStateFlow<DriveBackupPreview?>(null)
    val driveBackupPreview: StateFlow<DriveBackupPreview?> = _driveBackupPreview.asStateFlow()

    private val _encryptedRestorePrompt = MutableStateFlow<EncryptedRestorePrompt?>(null)
    val encryptedRestorePrompt: StateFlow<EncryptedRestorePrompt?> = _encryptedRestorePrompt.asStateFlow()

    private val _driveBackups = MutableStateFlow<List<DriveBackupHistoryItem>>(emptyList())
    val driveBackups: StateFlow<List<DriveBackupHistoryItem>> = _driveBackups.asStateFlow()

    private val _driveHistoryLoading = MutableStateFlow(false)
    val driveHistoryLoading: StateFlow<Boolean> = _driveHistoryLoading.asStateFlow()

    private val _driveDiagnostics = MutableStateFlow<DriveConnectionDiagnostics?>(null)
    val driveDiagnostics: StateFlow<DriveConnectionDiagnostics?> = _driveDiagnostics.asStateFlow()

    private val _hasActiveEncryptionPassphrase = MutableStateFlow(false)
    val hasActiveEncryptionPassphrase: StateFlow<Boolean> = _hasActiveEncryptionPassphrase.asStateFlow()

    private val _workspaceSyncStatus = MutableStateFlow("Offline Ready")
    val workspaceSyncStatus: StateFlow<String> = _workspaceSyncStatus.asStateFlow()

    init {
        // Hydrate cached Drive backup history list & resume any pending auto-backup on startup
        viewModelScope.launch {
            prefsState
                .map { it.cachedDriveHistoryJson }
                .distinctUntilChanged()
                .collect { json ->
                    if (json.isNotBlank() && _driveBackups.value.isEmpty()) {
                        _driveBackups.value = repository.parseCachedDriveBackupHistory(json)
                    }
                }
        }
        viewModelScope.launch {
            delay(1500L)
            val snap = prefsState.value
            val hasCloud = snap.currentUserId > 0L && snap.connectedGmail.isNotBlank() && snap.driveAuthorized
            if (hasCloud && (snap.pendingCloudSync || snap.autoBackupOnNewData)) {
                BackupScheduler.enqueueOnChangeAutoBackup(appContext)
            }
        }
    }

    private val activeUserIdFlow = prefsState.map { it.currentUserId }.distinctUntilChanged()
    private val activeProfileIdFlow = prefsState.map { it.activeProfileId }.distinctUntilChanged()
    private val connectedGmailFlow = prefsState.map { it.connectedGmail }.distinctUntilChanged()

    val currentUser: StateFlow<UserEntity?> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeUser(uid) else flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val profiles: StateFlow<List<FinanceProfileEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeProfiles(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfile: StateFlow<FinanceProfileEntity?> = combine(profiles, activeProfileIdFlow) { list, pid ->
        list.firstOrNull { it.id == pid } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val resolvedProfileIdFlow = combine(profiles, activeProfileIdFlow) { list, pid ->
        list.firstOrNull { it.id == pid }?.id ?: list.firstOrNull()?.id ?: pid
    }.distinctUntilChanged()

    private val activeScopeFlow = combine(activeUserIdFlow, resolvedProfileIdFlow) { uid, pid ->
        uid to pid
    }.distinctUntilChanged()

    private fun isCloudWorkspaceAllowedForCurrentUser(
        firebaseUid: String?,
        localUserId: Long,
        connectedGmail: String
    ): Boolean {
        if (firebaseUid.isNullOrBlank() || localUserId <= 0L || connectedGmail.isBlank()) return false
        val fbEmail = repository.cloudVault.currentFirebaseEmail()?.trim().orEmpty()
        return fbEmail.isBlank() || fbEmail.equals(connectedGmail.trim(), ignoreCase = true)
    }

    init {
        // Real-time Firebase Firestore profile sync (strictly gated by active user's connected Gmail)
        viewModelScope.launch {
            combine(
                repository.profileWorkspaceSync.observeFirebaseUid(),
                activeUserIdFlow,
                connectedGmailFlow
            ) { firebaseUid, localUserId, connectedGmail -> Triple(firebaseUid, localUserId, connectedGmail) }
                .distinctUntilChanged()
                .collectLatest { (firebaseUid, localUserId, connectedGmail) ->
                    if (!isCloudWorkspaceAllowedForCurrentUser(firebaseUid, localUserId, connectedGmail)) {
                        _workspaceSyncStatus.value = "Offline Ready"
                        return@collectLatest
                    }
                    _workspaceSyncStatus.value = "Syncing Profiles..."
                    repository.profileWorkspaceSync.observeProfiles(firebaseUid!!).collect { remoteProfiles ->
                        repository.mergeRemoteProfiles(localUserId, remoteProfiles)
                        _workspaceSyncStatus.value = "Live Cloud Synced"
                    }
                }
        }

        // Real-time Firebase Firestore profile-segregated Notes, Task Lists & Task Items sync
        // Uses collectLatest on (firebaseUid, localUserId, profileId, connectedGmail) so account or profile switches
        // immediately tear down old snapshot listeners and never leak data across accounts!
        viewModelScope.launch {
            combine(
                repository.profileWorkspaceSync.observeFirebaseUid(),
                activeUserIdFlow,
                resolvedProfileIdFlow,
                connectedGmailFlow
            ) { firebaseUid, localUserId, profileId, connectedGmail ->
                listOf(firebaseUid, localUserId, profileId, connectedGmail)
            }.distinctUntilChanged().collectLatest { tuple ->
                val firebaseUid = tuple[0] as String?
                val localUserId = tuple[1] as Long
                val profileId = tuple[2] as Long
                val connectedGmail = tuple[3] as String
                if (!isCloudWorkspaceAllowedForCurrentUser(firebaseUid, localUserId, connectedGmail) || profileId <= 0L) {
                    return@collectLatest
                }
                // Push any offline-created records for this profile first
                runCatching {
                    repository.pushLocalWorkspaceSnapshotToFirestore(localUserId, profileId)
                }
                kotlinx.coroutines.coroutineScope {
                    launch {
                        repository.profileWorkspaceSync
                            .observeProfileNotes(firebaseUid!!, profileId)
                            .collect { remoteNotes ->
                                repository.mergeRemoteProfileNotes(localUserId, profileId, remoteNotes)
                            }
                    }
                    launch {
                        repository.profileWorkspaceSync
                            .observeProfileTaskLists(firebaseUid!!, profileId)
                            .collect { remoteLists ->
                                repository.mergeRemoteProfileTaskLists(localUserId, profileId, remoteLists)
                            }
                    }
                    launch {
                        repository.profileWorkspaceSync
                            .observeProfileTaskItems(firebaseUid!!, profileId)
                            .collect { remoteTasks ->
                                repository.mergeRemoteProfileTaskItems(localUserId, profileId, remoteTasks)
                            }
                    }
                }
            }
        }
    }

    val allUserAccounts: StateFlow<List<AccountEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeAllAccountsByUser(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allUserTransactions: StateFlow<List<TransactionEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeAllTransactionsByUser(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val accounts: StateFlow<List<AccountEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeAccounts(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeCategories(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeTransactions(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashTransactions: StateFlow<List<TransactionEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeTrash(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val budgets: StateFlow<List<BudgetEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeBudgets(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savingsGoals: StateFlow<List<SavingsGoalEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeSavingsGoals(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recurringRules: StateFlow<List<RecurringRuleEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeRecurringRules(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val loans: StateFlow<List<LoanDebtEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeLoans(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val wishlist: StateFlow<List<WishlistEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeWishlist(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val investments: StateFlow<List<InvestmentEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeInvestments(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<FinancialNoteEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L) repository.observeNotes(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notifications: StateFlow<List<NotificationEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeNotifications(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- Profile-Segregated Keep Notes, Good Tasks, AI Assistant & Quick To-Do ---
    val keepNotes: StateFlow<List<KeepNoteEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L && pid > 0L) repository.observeKeepNotes(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedKeepNotes: StateFlow<List<KeepNoteEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L && pid > 0L) repository.observeArchivedKeepNotes(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedKeepNotes: StateFlow<List<KeepNoteEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L && pid > 0L) repository.observeTrashedKeepNotes(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val taskLists: StateFlow<List<TaskListEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L && pid > 0L) repository.observeTaskLists(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val taskItems: StateFlow<List<TaskItemEntity>> = activeScopeFlow.flatMapLatest { (uid, pid) ->
        if (uid > 0L && pid > 0L) repository.observeTaskItems(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeReminders: StateFlow<List<ItemReminderEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeActiveReminders(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allReminders: StateFlow<List<ItemReminderEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeAllReminders(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val quickTodos: StateFlow<List<QuickTodoEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeQuickTodos(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val aiProviders: StateFlow<List<AiProviderEntity>> = activeUserIdFlow.flatMapLatest { uid ->
        if (uid > 0L) repository.observeAiProviders(uid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedAiProviderId = MutableStateFlow<Long?>(null)
    val selectedAiProviderId: StateFlow<Long?> = _selectedAiProviderId.asStateFlow()

    val activeAiProvider: StateFlow<AiProviderEntity?> = combine(aiProviders, _selectedAiProviderId) { list, selId ->
        list.firstOrNull { it.id == selId } ?: list.firstOrNull { it.isDefault } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val aiChatMessages: StateFlow<List<AiChatMessageEntity>> = combine(activeUserIdFlow, activeAiProvider) { uid, prov ->
        uid to prov?.id
    }.distinctUntilChanged().flatMapLatest { (uid, pid) ->
        if (uid > 0L && pid != null) repository.observeAiChatMessages(uid, pid) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _aiChatBusy = MutableStateFlow(false)
    val aiChatBusy: StateFlow<Boolean> = _aiChatBusy.asStateFlow()

    private val _aiChatError = MutableStateFlow<String?>(null)
    val aiChatError: StateFlow<String?> = _aiChatError.asStateFlow()

    val gameLeaderboard: StateFlow<List<GameLeaderboardEntity>> = repository.observeGameLeaderboard()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dashboardMetrics: StateFlow<DashboardMetrics> = combine(
        accounts,
        categories,
        transactions,
        budgets,
        savingsGoals,
        recurringRules,
        loans
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val accs = values[0] as List<AccountEntity>
        @Suppress("UNCHECKED_CAST")
        val cats = values[1] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val txs = values[2] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val bgs = values[3] as List<BudgetEntity>
        @Suppress("UNCHECKED_CAST")
        val goals = values[4] as List<SavingsGoalEntity>
        @Suppress("UNCHECKED_CAST")
        val rules = values[5] as List<RecurringRuleEntity>
        @Suppress("UNCHECKED_CAST")
        val lns = values[6] as List<LoanDebtEntity>
        AnalyticsEngine.computeDashboard(
            accounts = accs,
            categories = cats,
            transactions = txs,
            budgets = bgs,
            savingsGoals = goals,
            recurringRules = rules,
            loans = lns
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AnalyticsEngine.computeDashboard(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    )

    val deepAnalytics: StateFlow<DeepAnalyticsSummary> = combine(
        transactions,
        categories,
        budgets,
        savingsGoals,
        loans,
        prefsState
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val txs = values[0] as List<TransactionEntity>
        @Suppress("UNCHECKED_CAST")
        val cats = values[1] as List<CategoryEntity>
        @Suppress("UNCHECKED_CAST")
        val bgs = values[2] as List<BudgetEntity>
        @Suppress("UNCHECKED_CAST")
        val goals = values[3] as List<SavingsGoalEntity>
        @Suppress("UNCHECKED_CAST")
        val ln = values[4] as List<LoanDebtEntity>
        val prefs = values[5] as UserPreferencesState
        AnalyticsEngine.computeDeepAnalytics(
            txs, cats, bgs, goals, ln, prefs.currencyCode, prefs.language
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AnalyticsEngine.computeDeepAnalytics(
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "BDT", AppLanguage.BANGLA
        )
    )

    fun computeReport(period: ReportPeriod, customStart: Long?, customEnd: Long?): ReportSummary {
        return AnalyticsEngine.computeReport(
            period = period,
            transactions = transactions.value,
            categories = categories.value,
            customStart = customStart,
            customEnd = customEnd
        )
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun clearUiMessage() {
        _uiMessage.value = null
    }

    fun showMessage(message: String) {
        _uiMessage.value = message
    }

    fun clearPendingDriveConsent() {
        _pendingDriveConsent.value = null
    }

    fun login(username: String, password: String, remember: Boolean, invalidMsg: String, lockedMsg: String) {
        if (_authBusy.value) return
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            try {
                repository.authenticateUserOrSecretAdmin(username, password, remember)
                    .onSuccess {
                        _sessionUnlocked.value = true
                    }
                    .onFailure { err ->
                        _authError.value = if (err.message == "LOCKED") lockedMsg else invalidMsg
                    }
            } catch (e: Exception) {
                _authError.value = e.localizedMessage ?: invalidMsg
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun register(
        username: String,
        password: String,
        displayName: String,
        securityQuestion: String,
        securityAnswer: String,
        existsMsg: String
    ) {
        if (_authBusy.value) return
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            try {
                repository.registerUser(username, password, displayName, securityQuestion, securityAnswer)
                    .onSuccess {
                        _sessionUnlocked.value = true
                    }
                    .onFailure {
                        _authError.value = existsMsg
                    }
            } catch (e: Exception) {
                _authError.value = e.localizedMessage ?: existsMsg
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun resetForgottenPassword(
        username: String,
        answer: String,
        newPass: String,
        successMsg: String,
        wrongAnsMsg: String,
        notFoundMsg: String
    ) {
        viewModelScope.launch {
            repository.resetForgottenPassword(username, answer, newPass)
                .onSuccess { _uiMessage.value = successMsg }
                .onFailure { err ->
                    _authError.value = if (err.message == "WRONG_ANSWER") wrongAnsMsg else notFoundMsg
                }
        }
    }

    fun loginAdmin(key: String, invalidMsg: String) {
        if (_authBusy.value) return
        viewModelScope.launch {
            _authBusy.value = true
            _authError.value = null
            try {
                when (val result = repository.authenticateAdminDetailed(key)) {
                    is FinanceRepository.AdminAuthResult.Success -> {
                        _sessionUnlocked.value = true
                    }
                    is FinanceRepository.AdminAuthResult.LockedOut -> {
                        _authError.value = "Too many failed attempts. Try again in ${result.remainingSeconds}s."
                    }
                    is FinanceRepository.AdminAuthResult.InvalidKey -> {
                        _authError.value = invalidMsg
                    }
                }
            } catch (e: Exception) {
                _authError.value = e.localizedMessage ?: invalidMsg
            } finally {
                _authBusy.value = false
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repository.logout()
            _sessionUnlocked.value = false
        }
    }

    fun unlockWithBiometric() {
        _sessionUnlocked.value = true
    }

    fun verifyPinAsync(pin: String, wrongMsg: String, onResult: (Boolean) -> Unit = {}) {
        val state = prefsState.value
        viewModelScope.launch {
            val ok = withContext(Dispatchers.Default) {
                CryptoUtil.verifySecret(pin, state.pinSalt, state.pinHash)
            }
            if (ok) {
                _authError.value = null
                _sessionUnlocked.value = true
            } else {
                _authError.value = wrongMsg
            }
            onResult(ok)
        }
    }

    fun verifyPin(pin: String, wrongMsg: String): Boolean {
        val state = prefsState.value
        val ok = CryptoUtil.verifySecret(pin, state.pinSalt, state.pinHash)
        if (ok) {
            _sessionUnlocked.value = true
        } else {
            _authError.value = wrongMsg
        }
        return ok
    }

    fun checkPinMatch(pin: String): Boolean {
        val state = prefsState.value
        return CryptoUtil.verifySecret(pin, state.pinSalt, state.pinHash)
    }

    fun setPin(enabled: Boolean, newPin: String) {
        viewModelScope.launch {
            if (enabled && newPin.length in 4..6) {
                val (salt, hash) = withContext(Dispatchers.Default) {
                    val s = CryptoUtil.generateSalt()
                    s to CryptoUtil.hashSecretWithOwnSalt(newPin)
                }
                repository.prefs.setPin(
                    enabled = true,
                    hash = hash,
                    salt = salt,
                    pinLength = newPin.length
                )
            } else {
                repository.prefs.setPin(false)
            }
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.prefs.setBiometricEnabled(enabled) }
    }

    fun setLanguage(lang: AppLanguage) {
        LanguageManager.setLanguage(lang)
        viewModelScope.launch { repository.prefs.setLanguage(lang) }
    }

    fun toggleLanguage() {
        val next = LanguageManager.toggleLanguage()
        viewModelScope.launch { repository.prefs.setLanguage(next) }
    }

    fun recordGameMatch(
        gameId: String,
        outcome: GameMatchResult,
        score: Int,
        vsBot: Boolean,
        botAccuracy: Int
    ) {
        viewModelScope.launch {
            repository.recordGameResult(
                gameId = gameId,
                outcome = outcome,
                score = score,
                vsBot = vsBot,
                botAccuracy = botAccuracy
            )
        }
    }

    fun resetGameLeaderboard() {
        viewModelScope.launch { repository.resetGameLeaderboard() }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.prefs.setThemeMode(mode) }
    }

    fun setCurrencyCode(code: String) {
        viewModelScope.launch { repository.prefs.setCurrencyCode(code) }
    }

    fun changePassword(current: String, newPass: String, successMsg: String, invalidMsg: String) {
        val uid = prefsState.value.currentUserId
        if (uid <= 0L) return
        viewModelScope.launch {
            repository.changePassword(uid, current, newPass)
                .onSuccess { _uiMessage.value = successMsg }
                .onFailure { _uiMessage.value = invalidMsg }
        }
    }

    // --- Ledger Mutations ---
    fun saveTransaction(tx: TransactionEntity) {
        viewModelScope.launch { repository.saveTransaction(tx) }
    }

    fun softDeleteTransaction(txId: Long) {
        viewModelScope.launch { repository.softDeleteTransaction(txId) }
    }

    fun restoreTransaction(txId: Long) {
        viewModelScope.launch { repository.restoreTransaction(txId) }
    }

    fun permanentDeleteTransaction(txId: Long) {
        viewModelScope.launch { repository.permanentDeleteTransaction(txId) }
    }

    fun toggleFavorite(tx: TransactionEntity) {
        viewModelScope.launch { repository.toggleFavorite(tx) }
    }

    fun duplicateTransaction(tx: TransactionEntity) {
        viewModelScope.launch { repository.duplicateTransaction(tx) }
    }

    fun saveAccount(account: AccountEntity) {
        viewModelScope.launch { repository.saveAccount(account) }
    }

    fun deleteAccount(id: Long) {
        viewModelScope.launch {
            val ok = runCatching { repository.deleteAccount(id) }.getOrDefault(false)
            if (!ok) {
                val isBn = prefsState.value.language == com.example.i18n.AppLanguage.BANGLA
                _uiMessage.value = if (isBn) "শেষ অ্যাকাউন্টটি মুছা যাবে না" else "You can't delete the last account"
            }
        }
    }

    fun saveCategory(category: CategoryEntity) {
        viewModelScope.launch { repository.saveCategory(category) }
    }

    fun deleteCategory(id: Long) {
        viewModelScope.launch { repository.deleteCategory(id) }
    }

    fun saveBudget(budget: BudgetEntity) {
        viewModelScope.launch { repository.saveBudget(budget) }
    }

    fun deleteBudget(id: Long) {
        viewModelScope.launch { repository.deleteBudget(id) }
    }

    fun saveSavingsGoal(goal: SavingsGoalEntity) {
        viewModelScope.launch { repository.saveSavingsGoal(goal) }
    }

    fun depositSavings(goal: SavingsGoalEntity, amount: Double, accountId: Long?) {
        viewModelScope.launch { repository.addSavingsContribution(goal, amount, accountId) }
    }

    fun deleteSavingsGoal(id: Long) {
        viewModelScope.launch { repository.deleteSavingsGoal(id) }
    }

    fun saveRecurringRule(rule: RecurringRuleEntity) {
        viewModelScope.launch { repository.saveRecurringRule(rule) }
    }

    fun deleteRecurringRule(id: Long) {
        viewModelScope.launch { repository.deleteRecurringRule(id) }
    }

    fun processDueRecurringNow() {
        viewModelScope.launch {
            val count = repository.processDueRecurringRules()
            if (count > 0) _uiMessage.value = "Processed $count recurring entries"
        }
    }

    fun payUpcomingObligation(obligation: UpcomingObligation, doneMsg: String) {
        viewModelScope.launch {
            when (obligation.kind) {
                ObligationKind.RECURRING_RULE -> {
                    val rule = recurringRules.value.firstOrNull { it.id == obligation.id } ?: return@launch
                    repository.executeRecurringRuleNow(rule)
                }
                ObligationKind.LOAN_EMI -> {
                    val loan = loans.value.firstOrNull { it.id == obligation.id } ?: return@launch
                    repository.recordLoanPayment(loan, obligation.amount)
                }
                ObligationKind.SAVINGS_GOAL -> {
                    val goal = savingsGoals.value.firstOrNull { it.id == obligation.id } ?: return@launch
                    val profileAccountIds = accounts.value.map { it.id }.toSet()
                    val defaultAccId = goal.linkedAccountId?.takeIf { it in profileAccountIds }
                        ?: accounts.value.firstOrNull()?.id
                    val deposit = obligation.amount.coerceAtLeast(100.0)
                    repository.addSavingsContribution(goal, deposit, defaultAccId)
                }
            }
            _uiMessage.value = doneMsg
        }
    }

    fun saveLoan(loan: LoanDebtEntity) {
        viewModelScope.launch { repository.saveLoan(loan) }
    }

    fun payLoan(loan: LoanDebtEntity, amount: Double) {
        viewModelScope.launch { repository.recordLoanPayment(loan, amount) }
    }

    fun deleteLoan(id: Long) {
        viewModelScope.launch { repository.deleteLoan(id) }
    }

    fun saveWishlist(item: WishlistEntity) {
        viewModelScope.launch { repository.saveWishlist(item) }
    }

    fun deleteWishlist(id: Long) {
        viewModelScope.launch { repository.deleteWishlist(id) }
    }

    fun saveInvestment(inv: InvestmentEntity) {
        viewModelScope.launch { repository.saveInvestment(inv) }
    }

    fun deleteInvestment(id: Long) {
        viewModelScope.launch { repository.deleteInvestment(id) }
    }

    fun saveNote(note: FinancialNoteEntity) {
        val activePid = activeProfile.value?.id ?: prefsState.value.activeProfileId
        val scoped = if (note.profileId <= 0L) note.copy(profileId = activePid) else note
        viewModelScope.launch { repository.saveNote(scoped) }
    }

    fun deleteNote(id: Long) {
        viewModelScope.launch { repository.deleteNote(id) }
    }

    // --- Multi-Profile Finance Actions ---
    fun switchProfile(profileId: Long) {
        viewModelScope.launch { repository.switchProfile(profileId) }
    }

    fun createProfile(name: String, iconKey: String, colorHex: Long, description: String, createdMsg: String) {
        val uid = prefsState.value.currentUserId
        if (uid <= 0L || name.isBlank()) return
        viewModelScope.launch {
            repository.createFinanceProfile(uid, name, iconKey, colorHex, description)
            _uiMessage.value = "$createdMsg: ${name.trim()}"
        }
    }

    fun updateProfile(profile: FinanceProfileEntity) {
        viewModelScope.launch { repository.updateFinanceProfile(profile) }
    }

    fun deleteProfile(profileId: Long) {
        val uid = prefsState.value.currentUserId
        if (uid <= 0L) return
        viewModelScope.launch {
            val isBn = prefsState.value.language == com.example.i18n.AppLanguage.BANGLA
            val deleted = runCatching { repository.deleteFinanceProfile(uid, profileId) }.getOrDefault(false)
            _uiMessage.value = when {
                deleted && isBn -> "প্রোফাইল সফলভাবে মুছে ফেলা হয়েছে"
                deleted -> "Profile deleted"
                isBn -> "প্রোফাইল মুছা যায়নি — অন্তত একটি প্রোফাইল থাকতে হবে"
                else -> "Couldn't delete — at least one profile must remain"
            }
        }
    }

    // --- Keep Notes, Versions, Good Tasks, Lists & Reminders Actions ---
    fun observeNoteVersions(noteId: Long) = repository.observeNoteVersions(noteId)

    private fun currentResolvedProfileId(): Long =
        activeProfile.value?.id ?: prefsState.value.activeProfileId.coerceAtLeast(1L)

    fun saveKeepNote(
        note: KeepNoteEntity,
        saveVersionSnapshot: Boolean = true,
        pendingReminders: List<ItemReminderEntity> = emptyList()
    ) {
        val scopedProfileId = currentResolvedProfileId()
        viewModelScope.launch {
            val scopedNote = if (note.id == 0L) note.copy(profileId = scopedProfileId) else note
            val savedId = repository.saveKeepNote(scopedNote, saveVersionSnapshot)
            pendingReminders.forEach { rem ->
                repository.saveItemReminder(rem.copy(targetId = savedId))
            }
        }
    }

    fun restoreNoteVersion(noteId: Long, version: NoteVersionEntity) {
        viewModelScope.launch { repository.restoreNoteVersion(noteId, version) }
    }

    fun bulkUpdateNotes(notes: List<KeepNoteEntity>) {
        viewModelScope.launch { repository.bulkUpdateNotes(notes) }
    }

    fun deleteKeepNotePermanently(noteId: Long) {
        viewModelScope.launch { repository.deleteKeepNotePermanently(noteId) }
    }

    fun saveTaskList(list: TaskListEntity) {
        val scopedProfileId = currentResolvedProfileId()
        viewModelScope.launch {
            val scopedList = if (list.id == 0L) list.copy(profileId = scopedProfileId) else list
            repository.saveTaskList(scopedList)
        }
    }

    fun deleteTaskList(listId: Long) {
        viewModelScope.launch { repository.deleteTaskList(listId) }
    }

    fun saveTaskItem(
        task: TaskItemEntity,
        pendingReminders: List<ItemReminderEntity> = emptyList()
    ) {
        val scopedProfileId = currentResolvedProfileId()
        viewModelScope.launch {
            val scopedTask = if (task.id == 0L) task.copy(profileId = scopedProfileId) else task
            val savedId = repository.saveTaskItem(scopedTask)
            pendingReminders.forEach { rem ->
                repository.saveItemReminder(rem.copy(targetId = savedId))
            }
        }
    }

    fun toggleTaskCompleted(task: TaskItemEntity) {
        viewModelScope.launch { repository.toggleTaskCompleted(task) }
    }

    fun reorderTasks(tasks: List<TaskItemEntity>) {
        viewModelScope.launch { repository.reorderTasks(tasks) }
    }

    fun deleteTaskItem(taskId: Long) {
        viewModelScope.launch { repository.deleteTaskItem(taskId) }
    }

    fun saveItemReminder(reminder: ItemReminderEntity) {
        viewModelScope.launch { repository.saveItemReminder(reminder) }
    }

    fun snoozeReminder(reminderId: Long, minutes: Int) {
        viewModelScope.launch { repository.snoozeReminder(reminderId, minutes) }
    }

    fun rescheduleReminder1Day(reminderId: Long) {
        viewModelScope.launch { repository.rescheduleReminder1Day(reminderId) }
    }

    fun dismissReminder(reminderId: Long) {
        viewModelScope.launch { repository.dismissReminder(reminderId) }
    }

    fun deleteItemReminder(reminderId: Long) {
        viewModelScope.launch { repository.deleteItemReminder(reminderId) }
    }

    fun pickCustomTaskAlertSound(uri: Uri, successPrefix: String, failMsg: String) {
        viewModelScope.launch {
            repository.setCustomTaskAlertSound(uri)
                .onSuccess { displayName ->
                    _uiMessage.value = "$successPrefix: $displayName"
                }
                .onFailure {
                    _uiMessage.value = failMsg
                }
        }
    }

    fun resetTaskAlertSoundToDefault(successMsg: String) {
        viewModelScope.launch {
            repository.resetTaskAlertSoundToDefault()
            _uiMessage.value = successMsg
        }
    }

    fun evaluateDueRemindersNow() {
        viewModelScope.launch {
            com.example.domain.ReminderScheduler.evaluateDueRemindersNow(appContext)
        }
    }

    fun createTasksBatchFromAi(lines: List<String>, listId: Long, listName: String) {
        val uid = prefsState.value.currentUserId
        if (uid <= 0L) return
        val scopedProfileId = currentResolvedProfileId()
        viewModelScope.launch {
            lines.map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { idx, title ->
                repository.saveTaskItem(
                    TaskItemEntity(
                        ownerUserId = uid,
                        profileId = scopedProfileId,
                        title = title,
                        listId = listId,
                        categoryLabel = listName,
                        manualOrder = idx
                    )
                )
            }
            _uiMessage.value = "Added ${lines.size} task(s) from note"
        }
    }

    suspend fun runNoteAiAction(
        action: NoteAiToolAction,
        noteTitle: String,
        noteContent: String,
        userPromptOrLang: String
    ): Pair<String, String?> {
        return NoteAiAssistantEngine.execute(
            action = action,
            noteTitle = noteTitle,
            noteContent = noteContent,
            userPromptOrLang = userPromptOrLang,
            allNotes = keepNotes.value,
            preferredProvider = activeAiProvider.value,
            allProviders = aiProviders.value,
            autoFailoverEnabled = prefsState.value.aiAutoFailoverEnabled
        )
    }

    // --- Quick To-Do Actions ---
    fun saveQuickTodo(item: QuickTodoEntity) {
        viewModelScope.launch { repository.saveQuickTodo(item) }
    }

    fun deleteQuickTodo(id: Long) {
        viewModelScope.launch { repository.deleteQuickTodo(id) }
    }

    // --- AI Provider & Multimodal Chat Actions ---
    fun setAiAutoFailoverEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.prefs.setAiAutoFailoverEnabled(enabled) }
    }

    fun selectAiProvider(providerId: Long) {
        _selectedAiProviderId.value = providerId
        _aiChatError.value = null
    }

    fun selectAiProviderModel(provider: AiProviderEntity, modelId: String) {
        val cleanModel = modelId.trim()
        if (cleanModel.isEmpty()) return
        viewModelScope.launch {
            val models = (provider.allModelsList() + cleanModel).distinct().joinToString(",")
            repository.saveAiProvider(
                provider.copy(
                    modelName = cleanModel,
                    availableModelsCsv = models
                )
            )
            _selectedAiProviderId.value = provider.id
            _aiChatError.value = null
        }
    }

    fun saveAiProvider(provider: AiProviderEntity) {
        viewModelScope.launch {
            val savedId = repository.saveAiProvider(provider)
            _selectedAiProviderId.value = savedId
            _aiChatError.value = null
        }
    }

    fun deleteAiProvider(providerId: Long) {
        viewModelScope.launch {
            repository.deleteAiProvider(providerId)
            if (_selectedAiProviderId.value == providerId) {
                _selectedAiProviderId.value = null
            }
        }
    }

    fun clearAiChatError() {
        _aiChatError.value = null
    }

    fun clearAiConversation() {
        val uid = prefsState.value.currentUserId
        val provId = activeAiProvider.value?.id ?: return
        if (uid <= 0L) return
        viewModelScope.launch {
            repository.clearAiChatConversation(uid, provId)
        }
    }

    fun sendAiMessage(promptText: String, imageUri: Uri?) {
        val uid = prefsState.value.currentUserId
        val provider = activeAiProvider.value ?: return
        if (uid <= 0L) return
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isEmpty() && imageUri == null) return

        viewModelScope.launch {
            _aiChatBusy.value = true
            _aiChatError.value = null
            try {
                val base64Image = if (imageUri != null) {
                    AiChatClient.downscaleUriToBase64(appContext, imageUri, maxDim = 640, quality = 75)
                } else null
                val smallThumb = if (imageUri != null) {
                    AiChatClient.downscaleUriToBase64(appContext, imageUri, maxDim = 220, quality = 60)
                } else null

                val historySnapshot = aiChatMessages.value
                val userMsg = AiChatMessageEntity(
                    ownerUserId = uid,
                    providerId = provider.id,
                    role = "USER",
                    textContent = cleanPrompt.ifBlank { "Image attached" },
                    imageBase64Thumb = smallThumb
                )
                repository.saveAiChatMessage(userMsg)

                val result = AiFailoverOrchestrator.sendWithFailover(
                    preferredProvider = provider,
                    allProviders = aiProviders.value,
                    autoFailoverEnabled = prefsState.value.aiAutoFailoverEnabled,
                    history = historySnapshot,
                    promptText = cleanPrompt,
                    imageBase64 = base64Image
                )
                result.onSuccess { ok ->
                    repository.saveAiChatMessage(
                        AiChatMessageEntity(
                            ownerUserId = uid,
                            providerId = provider.id,
                            role = "ASSISTANT",
                            textContent = ok.text,
                            servedByProviderName = ok.providerName,
                            wasAutoSwitched = ok.wasAutoSwitched
                        )
                    )
                }.onFailure { err ->
                    _aiChatError.value = err.localizedMessage ?: "Failed to get response from ${provider.name}."
                }
            } finally {
                _aiChatBusy.value = false
            }
        }
    }

    fun markAllNotificationsRead() {
        val uid = prefsState.value.currentUserId
        if (uid > 0L) {
            viewModelScope.launch { repository.markAllNotificationsRead(uid) }
        }
    }

    fun setNotificationSettings(
        enabled: Boolean? = null,
        budgetWarnings: Boolean? = null,
        savingsReminders: Boolean? = null,
        monthlyReport: Boolean? = null,
        billReminders: Boolean? = null
    ) {
        viewModelScope.launch {
            repository.prefs.setNotificationSettings(
                enabled, budgetWarnings, savingsReminders, monthlyReport, billReminders
            )
        }
    }

    fun verifyAndResetUserData(secret: String, doneMsg: String, onResult: (Boolean) -> Unit) {
        val uid = prefsState.value.currentUserId
        if (uid <= 0L) {
            onResult(false)
            return
        }
        val pid = activeProfile.value?.id ?: prefsState.value.activeProfileId
        val pName = activeProfile.value?.name ?: "Active Profile"
        viewModelScope.launch {
            val valid = repository.verifyResetSecret(uid, secret)
            if (!valid) {
                onResult(false)
                return@launch
            }
            repository.resetProfileFinanceData(uid, pid)
            _uiMessage.value = "$pName: $doneMsg"
            onResult(true)
        }
    }

    // --- Real Google Drive Automatic Backup & Safe Recovery ---
    fun connectGmailDrive(
        activity: Activity,
        connectedMsg: String,
        switchAccount: Boolean = false
    ) {
        viewModelScope.launch {
            _driveBusy.value = true
            _pendingDriveAction.value = "CONNECT"
            try {
                if (switchAccount) {
                    repository.driveClient.signOutGoogleAccount()
                    repository.prefs.clearDriveConnection()
                    _driveBackups.value = emptyList()
                    _pendingSignedInEmail.value = null
                }

                when (val signIn = repository.driveClient.signInWithGoogleAccount(activity)) {
                    is GoogleAccountSignInOutcome.Success -> {
                        val email = signIn.email
                        val hasCloudSession = signIn.firebaseUid != null || repository.cloudVault.currentFirebaseUid() != null
                        _pendingSignedInEmail.value = email
                        repository.prefs.setDriveConnection(email, authorized = hasCloudSession)
                        repository.prefs.setLastBackupError("")

                        val auth = repository.driveClient.authorizeDrive(
                            activity = activity,
                            knownEmail = email,
                            forceRefresh = false
                        )
                        when (auth) {
                            is DriveAuthState.Authorized -> {
                                val resolvedEmail = auth.email?.takeIf { it.isNotBlank() } ?: email
                                repository.prefs.setDriveConnection(resolvedEmail, authorized = true)
                                repository.prefs.setLastBackupError("")
                                _pendingDriveAction.value = null
                                val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                                val existingItems = if (listRes is DriveHistoryResult.Success) {
                                    _driveBackups.value = listRes.items
                                    listRes.items
                                } else {
                                    emptyList()
                                }
                                if (existingItems.isNotEmpty()) {
                                    _uiMessage.value = "$connectedMsg: $resolvedEmail (${existingItems.size} backup found — tap Restore to load data)"
                                } else {
                                    val syncRes = repository.backupNowToGoogleDrive(
                                        interactive = true,
                                        activity = activity,
                                        forceDirectDriveOAuth = false,
                                        forceIfUnchanged = true,
                                        postNotifications = true
                                    )
                                    val refreshed = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                                    if (refreshed is DriveHistoryResult.Success) _driveBackups.value = refreshed.items
                                    _uiMessage.value = when (syncRes) {
                                        is DriveSyncResult.Success -> "$connectedMsg: $resolvedEmail (${syncRes.channelLabel})"
                                        is DriveSyncResult.Error -> "$connectedMsg: $resolvedEmail"
                                        is DriveSyncResult.NeedsConsent -> "$connectedMsg: $resolvedEmail (Google Cloud Vault)"
                                    }
                                }
                            }
                            is DriveAuthState.NeedsConsent, is DriveAuthState.Error -> {
                                if (hasCloudSession) {
                                    repository.prefs.setDriveConnection(email, authorized = true)
                                    repository.prefs.setLastBackupError("")
                                    _pendingDriveAction.value = null
                                    val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                                    val existingItems = if (listRes is DriveHistoryResult.Success) {
                                        _driveBackups.value = listRes.items
                                        listRes.items
                                    } else {
                                        emptyList()
                                    }
                                    if (existingItems.isNotEmpty()) {
                                        _uiMessage.value = "$connectedMsg: $email (${existingItems.size} cloud backup found — tap Restore)"
                                    } else {
                                        val syncRes = repository.backupNowToGoogleDrive(
                                            interactive = false,
                                            activity = activity,
                                            forceDirectDriveOAuth = false,
                                            forceIfUnchanged = true,
                                            postNotifications = true
                                        )
                                        val refreshed = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                                        if (refreshed is DriveHistoryResult.Success) _driveBackups.value = refreshed.items
                                        _uiMessage.value = when (syncRes) {
                                            is DriveSyncResult.Success -> "$connectedMsg: $email (${syncRes.channelLabel})"
                                            else -> "$connectedMsg: $email (Google Cloud Vault active)"
                                        }
                                    }
                                } else if (auth is DriveAuthState.NeedsConsent) {
                                    _pendingSignedInEmail.value = auth.email ?: email
                                    _pendingDriveConsent.value = auth.pendingIntent
                                } else if (auth is DriveAuthState.Error) {
                                    _pendingDriveAction.value = null
                                    repository.prefs.setLastBackupError(auth.message)
                                    _uiMessage.value = auth.message
                                }
                            }
                        }
                    }
                    is GoogleAccountSignInOutcome.Cancelled -> {
                        _pendingDriveAction.value = null
                        val msg = "Google Sign-In was cancelled."
                        repository.prefs.setLastBackupError(msg)
                        _uiMessage.value = msg
                    }
                    is GoogleAccountSignInOutcome.NoAccount, is GoogleAccountSignInOutcome.Error -> {
                        val signInMsg = when (signIn) {
                            is GoogleAccountSignInOutcome.NoAccount -> signIn.message
                            is GoogleAccountSignInOutcome.Error -> signIn.message
                            else -> "Google Sign-In unavailable"
                        }
                        when (
                            val directAuth = repository.driveClient.authorizeDrive(
                                activity = activity,
                                knownEmail = null,
                                forceRefresh = true
                            )
                        ) {
                            is DriveAuthState.Authorized -> {
                                val resolvedEmail = directAuth.email?.takeIf { it.isNotBlank() } ?: "Google Account"
                                _pendingSignedInEmail.value = resolvedEmail
                                repository.prefs.setDriveConnection(resolvedEmail, authorized = true)
                                repository.prefs.setLastBackupError("")
                                _pendingDriveAction.value = null
                                val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                                val existingItems = if (listRes is DriveHistoryResult.Success) {
                                    _driveBackups.value = listRes.items
                                    listRes.items
                                } else {
                                    emptyList()
                                }
                                if (existingItems.isNotEmpty()) {
                                    _uiMessage.value = "$connectedMsg: $resolvedEmail (${existingItems.size} backup found — tap Restore to load data)"
                                } else {
                                    val syncRes = repository.backupNowToGoogleDrive(
                                        interactive = true,
                                        activity = activity,
                                        forceDirectDriveOAuth = false,
                                        forceIfUnchanged = true,
                                        postNotifications = true
                                    )
                                    val refreshed = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                                    if (refreshed is DriveHistoryResult.Success) _driveBackups.value = refreshed.items
                                    _uiMessage.value = when (syncRes) {
                                        is DriveSyncResult.Success -> "$connectedMsg: $resolvedEmail (${syncRes.channelLabel})"
                                        else -> "$connectedMsg: $resolvedEmail"
                                    }
                                }
                            }
                            is DriveAuthState.NeedsConsent -> {
                                _pendingSignedInEmail.value = directAuth.email
                                _pendingDriveConsent.value = directAuth.pendingIntent
                            }
                            is DriveAuthState.Error -> {
                                _pendingDriveAction.value = null
                                val friendly = if (directAuth.message.contains("No matching Google", ignoreCase = true) ||
                                    signInMsg.contains("No Google account", ignoreCase = true)
                                ) {
                                    "Use 'Gmail Cloud Vault' below to connect your Gmail directly, or add a Google account in Android Settings."
                                } else {
                                    directAuth.message.ifBlank { signInMsg }
                                }
                                repository.prefs.setLastBackupError(friendly)
                                _uiMessage.value = friendly
                            }
                        }
                    }
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun connectGmailWithEmailVault(
        email: String,
        password: String,
        connectedMsg: String
    ) {
        viewModelScope.launch {
            _driveBusy.value = true
            try {
                when (val outcome = repository.driveClient.connectWithFirebaseEmail(email, password)) {
                    is GoogleAccountSignInOutcome.Success -> {
                        _pendingSignedInEmail.value = outcome.email
                        repository.prefs.setDriveConnection(outcome.email, authorized = true)
                        repository.prefs.setLastBackupError("")
                        val listRes = repository.listGoogleDriveBackups(interactive = false, activity = null)
                        val existingItems = if (listRes is DriveHistoryResult.Success) {
                            _driveBackups.value = listRes.items
                            listRes.items
                        } else {
                            emptyList()
                        }
                        if (existingItems.isNotEmpty()) {
                            _uiMessage.value = "$connectedMsg: ${outcome.email} (${existingItems.size} backup found — tap Restore to load data)"
                        } else {
                            val syncRes = repository.backupNowToGoogleDrive(
                                interactive = false,
                                activity = null,
                                forceDirectDriveOAuth = false,
                                forceIfUnchanged = true,
                                postNotifications = true
                            )
                            val refreshed = repository.listGoogleDriveBackups(interactive = false, activity = null)
                            if (refreshed is DriveHistoryResult.Success) {
                                _driveBackups.value = refreshed.items
                            }
                            _uiMessage.value = when (syncRes) {
                                is DriveSyncResult.Success -> "$connectedMsg: ${outcome.email} (${syncRes.channelLabel})"
                                else -> "$connectedMsg: ${outcome.email} (Cloud Vault)"
                            }
                        }
                    }
                    is GoogleAccountSignInOutcome.Error -> {
                        repository.prefs.setLastBackupError(outcome.message)
                        _uiMessage.value = outcome.message
                    }
                    else -> Unit
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun reconnectGoogleDrive(activity: Activity, connectedMsg: String) {
        viewModelScope.launch {
            val email = prefsState.value.connectedGmail.takeIf { it.isNotBlank() }
            if (email == null) {
                connectGmailDrive(activity, connectedMsg, switchAccount = false)
                return@launch
            }
            _driveBusy.value = true
            _pendingDriveAction.value = "CONNECT"
            _pendingSignedInEmail.value = email
            try {
                if (repository.cloudVault.currentFirebaseUid() == null) {
                    repository.driveClient.signInWithGoogleAccount(activity)
                }
                val hasCloudSession = repository.cloudVault.currentFirebaseUid() != null
                when (val auth = repository.driveClient.authorizeDrive(activity = activity, knownEmail = email, forceRefresh = true)) {
                    is DriveAuthState.Authorized -> {
                        val finalEmail = auth.email?.takeIf { it.isNotBlank() } ?: email
                        repository.prefs.setDriveConnection(finalEmail, authorized = true)
                        repository.prefs.setLastBackupError("")
                        _pendingDriveAction.value = null
                        val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                        if (listRes is DriveHistoryResult.Success) {
                            _driveBackups.value = listRes.items
                        }
                        _uiMessage.value = "$connectedMsg: $finalEmail"
                    }
                    is DriveAuthState.NeedsConsent -> {
                        if (hasCloudSession) {
                            repository.prefs.setDriveConnection(email, authorized = true)
                            repository.prefs.setLastBackupError("")
                        }
                        _pendingDriveConsent.value = auth.pendingIntent
                    }
                    is DriveAuthState.Error -> {
                        _pendingDriveAction.value = null
                        if (hasCloudSession) {
                            repository.prefs.setDriveConnection(email, authorized = true)
                            repository.prefs.setLastBackupError("")
                            val syncRes = repository.backupNowToGoogleDrive(
                                interactive = false,
                                activity = activity,
                                forceDirectDriveOAuth = false,
                                forceIfUnchanged = true,
                                postNotifications = true
                            )
                            val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                            if (listRes is DriveHistoryResult.Success) {
                                _driveBackups.value = listRes.items
                            }
                            _uiMessage.value = when (syncRes) {
                                is DriveSyncResult.Success -> "$connectedMsg: $email (${syncRes.channelLabel})"
                                else -> "$connectedMsg: $email (Google Cloud Vault active)"
                            }
                        } else {
                            repository.prefs.setLastBackupError(auth.message)
                            _uiMessage.value = auth.message
                        }
                    }
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun disconnectGmailDrive(disconnectedMsg: String) {
        viewModelScope.launch {
            _driveBusy.value = true
            repository.driveClient.signOutGoogleAccount()
            repository.prefs.clearDriveConnection()
            _driveBackups.value = emptyList()
            _driveDiagnostics.value = null
            _pendingSignedInEmail.value = null
            _pendingDriveAction.value = null
            BackupProgressTracker.reset()
            _uiMessage.value = disconnectedMsg
            _driveBusy.value = false
        }
    }

    fun backupNowToDrive(
        activity: Activity,
        successMsg: String,
        forceDirectDriveOAuth: Boolean = false
    ) {
        viewModelScope.launch {
            _driveBusy.value = true
            _pendingDriveAction.value = "BACKUP"
            try {
                val state = prefsState.value
                if (state.backupEncryptionEnabled && repository.getSessionBackupPassphrase().isNullOrBlank()) {
                    _pendingDriveAction.value = null
                    _uiMessage.value = "Enter your backup encryption passphrase in Backup Encryption settings before backing up."
                    return@launch
                }
                var knownEmail = state.connectedGmail.takeIf { it.isNotBlank() } ?: _pendingSignedInEmail.value
                if (knownEmail == null || repository.cloudVault.currentFirebaseUid() == null) {
                    when (val signIn = repository.driveClient.signInWithGoogleAccount(activity)) {
                        is GoogleAccountSignInOutcome.Success -> {
                            knownEmail = signIn.email
                            _pendingSignedInEmail.value = signIn.email
                            repository.prefs.setDriveConnection(
                                signIn.email,
                                authorized = signIn.firebaseUid != null || repository.cloudVault.currentFirebaseUid() != null
                            )
                        }
                        is GoogleAccountSignInOutcome.Cancelled -> {
                            if (knownEmail == null) {
                                _pendingDriveAction.value = null
                                return@launch
                            }
                        }
                        is GoogleAccountSignInOutcome.NoAccount, is GoogleAccountSignInOutcome.Error -> {
                            if (knownEmail == null) {
                                when (
                                    val directAuth = repository.driveClient.authorizeDrive(
                                        activity = activity,
                                        knownEmail = null,
                                        forceRefresh = true
                                    )
                                ) {
                                    is DriveAuthState.Authorized -> {
                                        val finalEmail = directAuth.email?.takeIf { it.isNotBlank() } ?: "Google Account"
                                        knownEmail = finalEmail
                                        _pendingSignedInEmail.value = finalEmail
                                        repository.prefs.setDriveConnection(finalEmail, authorized = true)
                                    }
                                    is DriveAuthState.NeedsConsent -> {
                                        _pendingSignedInEmail.value = directAuth.email
                                        _pendingDriveConsent.value = directAuth.pendingIntent
                                        return@launch
                                    }
                                    is DriveAuthState.Error -> {
                                        _pendingDriveAction.value = null
                                        repository.prefs.setLastBackupError(directAuth.message)
                                        _uiMessage.value = directAuth.message
                                        return@launch
                                    }
                                }
                            }
                        }
                    }
                }
                when (
                    val res = repository.backupNowToGoogleDrive(
                        interactive = forceDirectDriveOAuth,
                        activity = activity,
                        forceDirectDriveOAuth = forceDirectDriveOAuth,
                        forceIfUnchanged = true,
                        postNotifications = true
                    )
                ) {
                    is DriveSyncResult.Success -> {
                        _pendingDriveAction.value = null
                        val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                        if (listRes is DriveHistoryResult.Success) {
                            _driveBackups.value = listRes.items
                        }
                        _uiMessage.value = "$successMsg (${res.channelLabel})"
                    }
                    is DriveSyncResult.NeedsConsent -> {
                        _pendingSignedInEmail.value = res.email ?: knownEmail
                        _pendingDriveConsent.value = res.pendingIntent
                    }
                    is DriveSyncResult.Error -> {
                        _pendingDriveAction.value = null
                        _uiMessage.value = res.message
                    }
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun refreshDriveBackupHistory(activity: Activity? = null, interactive: Boolean = false) {
        viewModelScope.launch {
            _driveHistoryLoading.value = true
            try {
                when (val res = repository.listGoogleDriveBackups(interactive = interactive && repository.cloudVault.currentFirebaseUid() == null, activity = activity)) {
                    is DriveHistoryResult.Success -> {
                        _driveBackups.value = res.items
                    }
                    is DriveHistoryResult.NeedsConsent -> {
                        if (interactive) {
                            _pendingDriveAction.value = "LIST_BACKUPS"
                            _pendingSignedInEmail.value = res.email
                            _pendingDriveConsent.value = res.pendingIntent
                        }
                    }
                    is DriveHistoryResult.Error -> {
                        if (interactive) {
                            _uiMessage.value = res.message
                        }
                    }
                }
            } finally {
                _driveHistoryLoading.value = false
            }
        }
    }

    fun inspectSelectedDriveBackup(activity: Activity, item: DriveBackupHistoryItem) {
        viewModelScope.launch {
            _driveBusy.value = true
            _pendingDriveAction.value = "INSPECT_ITEM"
            pendingHistoryItemForAction = item
            try {
                when (
                    val outcome = repository.inspectDriveBackupById(
                        fileId = item.fileId,
                        fileName = item.fileName,
                        modifiedTimeIso = item.modifiedTimeIso.takeIf { it.isNotBlank() },
                        activity = activity,
                        forceDirectDriveOAuth = false
                    )
                ) {
                    is FinanceRepository.DriveInspectOutcome.Ready -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        _driveBackupPreview.value = outcome.preview
                    }
                    is FinanceRepository.DriveInspectOutcome.PassphraseRequired -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        _encryptedRestorePrompt.value = outcome.prompt
                    }
                    is FinanceRepository.DriveInspectOutcome.NeedsConsent -> {
                        _pendingSignedInEmail.value = outcome.email
                        _pendingDriveConsent.value = outcome.pendingIntent
                    }
                    is FinanceRepository.DriveInspectOutcome.NotFound -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        _uiMessage.value = "Selected backup file is no longer available."
                    }
                    is FinanceRepository.DriveInspectOutcome.Error -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        _uiMessage.value = outcome.message
                    }
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun submitRestorePassphrase(passphrase: String) {
        val prompt = _encryptedRestorePrompt.value ?: return
        viewModelScope.launch {
            _driveBusy.value = true
            try {
                val decoded = withContext(Dispatchers.Default) {
                    BackupArchiveCodec.decode(prompt.rawPayload, passphrase)
                }
                decoded.onSuccess { archive ->
                    repository.setSessionBackupPassphrase(passphrase)
                    _hasActiveEncryptionPassphrase.value = true
                    _encryptedRestorePrompt.value = null
                    _driveBackupPreview.value = DriveBackupPreview(
                        email = prompt.email,
                        fileId = prompt.fileId,
                        fileName = prompt.fileName,
                        modifiedTime = prompt.modifiedTime,
                        sizeBytes = prompt.rawPayload.toByteArray(Charsets.UTF_8).size.toLong(),
                        encrypted = archive.manifest.encrypted,
                        checksumVerified = archive.checksumVerified,
                        sha256Short = archive.manifest.sha256Checksum.take(12),
                        formatVersion = archive.manifest.formatVersion,
                        jsonPayload = prompt.rawPayload,
                        snapshot = archive.snapshot,
                        decryptionPassphrase = passphrase
                    )
                }.onFailure { err ->
                    _encryptedRestorePrompt.value = prompt.copy(
                        errorMessage = err.localizedMessage ?: "Incorrect passphrase. Try again."
                    )
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun dismissEncryptedRestorePrompt() {
        _encryptedRestorePrompt.value = null
    }

    fun deleteDriveBackup(activity: Activity, item: DriveBackupHistoryItem) {
        viewModelScope.launch {
            _driveBusy.value = true
            _pendingDriveAction.value = "DELETE_ITEM"
            pendingHistoryItemForAction = item
            try {
                when (val res = repository.deleteGoogleDriveBackup(item.fileId, activity = activity)) {
                    is DriveDeleteResult.Success -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        _driveBackups.value = _driveBackups.value.filterNot { it.fileId == item.fileId }
                        _uiMessage.value = "Deleted backup ${item.fileName}."
                    }
                    is DriveDeleteResult.NeedsConsent -> {
                        _pendingSignedInEmail.value = res.email
                        _pendingDriveConsent.value = res.pendingIntent
                    }
                    is DriveDeleteResult.Error -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        _uiMessage.value = res.message
                    }
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun restoreFromDrive(
        activity: Activity,
        successMsg: String,
        previewFirst: Boolean = true,
        forceDirectDriveOAuth: Boolean = false
    ) {
        viewModelScope.launch {
            _driveBusy.value = true
            _pendingDriveAction.value = if (previewFirst) "RESTORE_PREVIEW" else "RESTORE"
            try {
                val state = prefsState.value
                var knownEmail = state.connectedGmail.takeIf { it.isNotBlank() } ?: _pendingSignedInEmail.value
                if (knownEmail == null || repository.cloudVault.currentFirebaseUid() == null) {
                    when (val signIn = repository.driveClient.signInWithGoogleAccount(activity)) {
                        is GoogleAccountSignInOutcome.Success -> {
                            knownEmail = signIn.email
                            _pendingSignedInEmail.value = signIn.email
                            repository.prefs.setDriveConnection(
                                signIn.email,
                                authorized = signIn.firebaseUid != null || repository.cloudVault.currentFirebaseUid() != null
                            )
                        }
                        is GoogleAccountSignInOutcome.Cancelled -> {
                            if (knownEmail == null) {
                                _pendingDriveAction.value = null
                                return@launch
                            }
                        }
                        is GoogleAccountSignInOutcome.NoAccount, is GoogleAccountSignInOutcome.Error -> {
                            if (knownEmail == null) {
                                when (
                                    val directAuth = repository.driveClient.authorizeDrive(
                                        activity = activity,
                                        knownEmail = null,
                                        forceRefresh = true
                                    )
                                ) {
                                    is DriveAuthState.Authorized -> {
                                        val finalEmail = directAuth.email?.takeIf { it.isNotBlank() } ?: "Google Account"
                                        knownEmail = finalEmail
                                        _pendingSignedInEmail.value = finalEmail
                                        repository.prefs.setDriveConnection(finalEmail, authorized = true)
                                    }
                                    is DriveAuthState.NeedsConsent -> {
                                        _pendingSignedInEmail.value = directAuth.email
                                        _pendingDriveConsent.value = directAuth.pendingIntent
                                        return@launch
                                    }
                                    is DriveAuthState.Error -> {
                                        _pendingDriveAction.value = null
                                        repository.prefs.setLastBackupError(directAuth.message)
                                        _uiMessage.value = directAuth.message
                                        return@launch
                                    }
                                }
                            }
                        }
                    }
                }

                when (val listRes = repository.listGoogleDriveBackups(interactive = forceDirectDriveOAuth, activity = activity)) {
                    is DriveHistoryResult.NeedsConsent -> {
                        _pendingSignedInEmail.value = listRes.email ?: knownEmail
                        _pendingDriveConsent.value = listRes.pendingIntent
                    }
                    is DriveHistoryResult.Error -> {
                        _pendingDriveAction.value = null
                        _uiMessage.value = listRes.message
                    }
                    is DriveHistoryResult.Success -> {
                        _driveBackups.value = listRes.items
                        val newest = listRes.items.firstOrNull()
                        if (newest == null) {
                            _pendingDriveAction.value = null
                            _uiMessage.value = "No backups found for ${listRes.email ?: knownEmail.orEmpty()}. Tap 'Backup Now' first."
                            return@launch
                        }
                        if (previewFirst) {
                            _driveBusy.value = false
                            inspectSelectedDriveBackup(activity, newest)
                            return@launch
                        }
                        when (
                            val outcome = repository.inspectDriveBackupById(
                                fileId = newest.fileId,
                                fileName = newest.fileName,
                                modifiedTimeIso = newest.modifiedTimeIso,
                                activity = activity,
                                forceDirectDriveOAuth = false
                            )
                        ) {
                            is FinanceRepository.DriveInspectOutcome.Ready -> {
                                repository.restoreFromArchivePayload(
                                    rawPayload = outcome.preview.jsonPayload,
                                    passphrase = repository.getSessionBackupPassphrase(),
                                    sourceLabel = "Google Backup (${newest.fileName})",
                                    allowAdminTables = false
                                ).onSuccess {
                                    _sessionUnlocked.value = true
                                    _uiMessage.value = successMsg
                                }.onFailure { err ->
                                    _uiMessage.value = err.localizedMessage ?: "Restore failed"
                                }
                                _pendingDriveAction.value = null
                            }
                            is FinanceRepository.DriveInspectOutcome.PassphraseRequired -> {
                                _pendingDriveAction.value = null
                                _encryptedRestorePrompt.value = outcome.prompt
                            }
                            is FinanceRepository.DriveInspectOutcome.NeedsConsent -> {
                                _pendingDriveConsent.value = outcome.pendingIntent
                            }
                            is FinanceRepository.DriveInspectOutcome.NotFound -> {
                                _pendingDriveAction.value = null
                                _uiMessage.value = "Backup not found in your Google account."
                            }
                            is FinanceRepository.DriveInspectOutcome.Error -> {
                                _pendingDriveAction.value = null
                                _uiMessage.value = outcome.message
                            }
                        }
                    }
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun confirmRestorePreview(successMsg: String) {
        val preview = _driveBackupPreview.value ?: return
        viewModelScope.launch {
            _driveBusy.value = true
            _driveBackupPreview.value = null
            try {
                repository.restoreFromArchivePayload(
                    rawPayload = preview.jsonPayload,
                    passphrase = preview.decryptionPassphrase ?: repository.getSessionBackupPassphrase(),
                    sourceLabel = preview.fileName.ifBlank { preview.email ?: "Google Backup" },
                    allowAdminTables = false
                ).onSuccess {
                    _sessionUnlocked.value = true
                    _uiMessage.value = successMsg
                }.onFailure { err ->
                    _uiMessage.value = err.localizedMessage ?: "Restore failed — your existing data was preserved."
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun dismissRestorePreview() {
        _driveBackupPreview.value = null
    }

    fun onDriveConsentCancelled(cancelMsg: String) {
        _pendingDriveConsent.value = null
        val pendingAction = _pendingDriveAction.value
        val signedEmail = _pendingSignedInEmail.value ?: prefsState.value.connectedGmail.takeIf { it.isNotBlank() }
        val targetItem = pendingHistoryItemForAction
        _pendingDriveAction.value = null
        pendingHistoryItemForAction = null

        if (signedEmail != null && repository.cloudVault.currentFirebaseUid() != null) {
            viewModelScope.launch {
                _driveBusy.value = true
                try {
                    repository.prefs.setDriveConnection(signedEmail, authorized = true)
                    repository.prefs.setLastBackupError("")
                    when (pendingAction) {
                        "RESTORE_PREVIEW", "RESTORE" -> {
                            val listRes = repository.listGoogleDriveBackups(interactive = false, activity = null)
                            if (listRes is DriveHistoryResult.Success) {
                                _driveBackups.value = listRes.items
                                val newest = listRes.items.firstOrNull()
                                if (newest == null) {
                                    _uiMessage.value = "No cloud backups found for $signedEmail."
                                } else {
                                    when (
                                        val outcome = repository.inspectDriveBackupById(
                                            fileId = newest.fileId,
                                            fileName = newest.fileName,
                                            modifiedTimeIso = newest.modifiedTimeIso,
                                            activity = null,
                                            forceDirectDriveOAuth = false
                                        )
                                    ) {
                                        is FinanceRepository.DriveInspectOutcome.Ready -> _driveBackupPreview.value = outcome.preview
                                        is FinanceRepository.DriveInspectOutcome.PassphraseRequired -> _encryptedRestorePrompt.value = outcome.prompt
                                        is FinanceRepository.DriveInspectOutcome.Error -> _uiMessage.value = outcome.message
                                        else -> _uiMessage.value = cancelMsg
                                    }
                                }
                            } else {
                                _uiMessage.value = cancelMsg
                            }
                        }
                        "INSPECT_ITEM" -> {
                            if (targetItem != null) {
                                when (
                                    val outcome = repository.inspectDriveBackupById(
                                        fileId = targetItem.fileId,
                                        fileName = targetItem.fileName,
                                        modifiedTimeIso = targetItem.modifiedTimeIso,
                                        activity = null,
                                        forceDirectDriveOAuth = false
                                    )
                                ) {
                                    is FinanceRepository.DriveInspectOutcome.Ready -> _driveBackupPreview.value = outcome.preview
                                    is FinanceRepository.DriveInspectOutcome.PassphraseRequired -> _encryptedRestorePrompt.value = outcome.prompt
                                    is FinanceRepository.DriveInspectOutcome.Error -> _uiMessage.value = outcome.message
                                    else -> _uiMessage.value = cancelMsg
                                }
                            }
                        }
                        "LIST_BACKUPS" -> {
                            val listRes = repository.listGoogleDriveBackups(interactive = false, activity = null)
                            if (listRes is DriveHistoryResult.Success) {
                                _driveBackups.value = listRes.items
                            }
                        }
                        else -> {
                            val syncRes = repository.backupNowToGoogleDrive(
                                interactive = false,
                                activity = null,
                                forceDirectDriveOAuth = false,
                                forceIfUnchanged = true,
                                postNotifications = true
                            )
                            val listRes = repository.listGoogleDriveBackups(interactive = false, activity = null)
                            if (listRes is DriveHistoryResult.Success) {
                                _driveBackups.value = listRes.items
                            }
                            _uiMessage.value = when (syncRes) {
                                is DriveSyncResult.Success -> "Connected ($signedEmail) via ${syncRes.channelLabel}"
                                else -> cancelMsg
                            }
                        }
                    }
                } finally {
                    _driveBusy.value = false
                }
            }
            return
        }
        _driveBusy.value = false
        _uiMessage.value = cancelMsg
    }

    fun onDriveAuthorizationResult(
        activity: Activity,
        data: Intent?,
        backupSuccessMsg: String,
        restoreSuccessMsg: String
    ) {
        viewModelScope.launch {
            _pendingDriveConsent.value = null
            _driveBusy.value = true
            try {
                val fallbackEmail = _pendingSignedInEmail.value ?: prefsState.value.connectedGmail.takeIf { it.isNotBlank() }
                when (
                    val auth = repository.driveClient.handleAuthorizationIntentResult(
                        data = data,
                        activity = activity,
                        knownEmail = fallbackEmail
                    )
                ) {
                    is DriveAuthState.Authorized -> {
                        val finalEmail = auth.email ?: fallbackEmail.orEmpty()
                        repository.prefs.setDriveConnection(finalEmail, authorized = true)
                        repository.prefs.setLastBackupError("")
                        val action = _pendingDriveAction.value
                        val targetItem = pendingHistoryItemForAction
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        when (action) {
                            "RESTORE_PREVIEW" -> restoreFromDrive(activity, restoreSuccessMsg, previewFirst = true, forceDirectDriveOAuth = false)
                            "RESTORE" -> restoreFromDrive(activity, restoreSuccessMsg, previewFirst = false, forceDirectDriveOAuth = false)
                            "LIST_BACKUPS" -> refreshDriveBackupHistory(activity, interactive = false)
                            "INSPECT_ITEM" -> if (targetItem != null) inspectSelectedDriveBackup(activity, targetItem)
                            "DELETE_ITEM" -> if (targetItem != null) deleteDriveBackup(activity, targetItem)
                            else -> backupNowToDrive(activity, backupSuccessMsg, forceDirectDriveOAuth = false)
                        }
                    }
                    is DriveAuthState.Error -> {
                        _pendingDriveAction.value = null
                        pendingHistoryItemForAction = null
                        if (fallbackEmail != null && repository.cloudVault.currentFirebaseUid() != null) {
                            repository.prefs.setDriveConnection(fallbackEmail, authorized = true)
                            repository.prefs.setLastBackupError("")
                            val syncRes = repository.backupNowToGoogleDrive(
                                interactive = false,
                                activity = activity,
                                forceDirectDriveOAuth = false,
                                forceIfUnchanged = true,
                                postNotifications = true
                            )
                            val listRes = repository.listGoogleDriveBackups(interactive = false, activity = activity)
                            if (listRes is DriveHistoryResult.Success) {
                                _driveBackups.value = listRes.items
                            }
                            if (syncRes is DriveSyncResult.Success) {
                                _uiMessage.value = "$backupSuccessMsg (${syncRes.channelLabel})"
                                return@launch
                            }
                        }
                        repository.prefs.setLastBackupError(auth.message)
                        _uiMessage.value = auth.message
                    }
                    is DriveAuthState.NeedsConsent -> _pendingDriveConsent.value = auth.pendingIntent
                }
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun setAutoBackupOnNewData(enabled: Boolean) {
        viewModelScope.launch {
            repository.prefs.setAutoBackupOnNewData(enabled)
            val snap = prefsState.value
            val hasCloud = snap.currentUserId > 0L && snap.connectedGmail.isNotBlank() && snap.driveAuthorized
            if (enabled && hasCloud) {
                repository.prefs.setPendingCloudSync(true)
                BackupScheduler.enqueueOnChangeAutoBackup(appContext)
            }
        }
    }

    fun setDailyAutoBackup(enabled: Boolean) {
        setBackupSchedule(if (enabled) BackupScheduleFrequency.DAILY else BackupScheduleFrequency.OFF)
    }

    fun setBackupSchedule(frequency: BackupScheduleFrequency) {
        viewModelScope.launch {
            repository.prefs.setBackupScheduleFrequency(frequency)
            BackupScheduler.configureScheduledBackup(appContext, frequency)
            val nextAt = BackupScheduler.computeNextScheduledTimestamp(frequency)
            repository.prefs.setNextScheduledBackupAt(nextAt)
        }
    }

    fun setBackupRetentionCount(count: Int) {
        viewModelScope.launch {
            repository.prefs.setBackupRetentionCount(count)
        }
    }

    fun configureBackupEncryption(enabled: Boolean, passphrase: String, hint: String) {
        viewModelScope.launch {
            if (enabled) {
                val cleanPass = passphrase.trim()
                if (cleanPass.length < 6) {
                    _uiMessage.value = "Encryption passphrase must be at least 6 characters."
                    return@launch
                }
                repository.setSessionBackupPassphrase(cleanPass)
                _hasActiveEncryptionPassphrase.value = true
                repository.prefs.setBackupEncryptionConfig(enabled = true, passphraseHint = hint)
                _uiMessage.value = "AES-256-GCM backup encryption enabled for upcoming backups."
            } else {
                repository.setSessionBackupPassphrase(null)
                _hasActiveEncryptionPassphrase.value = false
                repository.prefs.setBackupEncryptionConfig(enabled = false, passphraseHint = "")
                _uiMessage.value = "Backup encryption disabled."
            }
        }
    }

    fun unlockSessionBackupPassphrase(passphrase: String) {
        val clean = passphrase.trim()
        if (clean.length < 6) {
            _uiMessage.value = "Passphrase must be at least 6 characters."
            return
        }
        repository.setSessionBackupPassphrase(clean)
        _hasActiveEncryptionPassphrase.value = true
        _uiMessage.value = "Backup encryption passphrase unlocked for this session."
    }

    fun runDriveDiagnostics() {
        viewModelScope.launch {
            _driveBusy.value = true
            try {
                _driveDiagnostics.value = repository.runDriveDiagnostics()
            } finally {
                _driveBusy.value = false
            }
        }
    }

    fun dismissDriveDiagnostics() {
        _driveDiagnostics.value = null
    }

    fun restoreDefaultBackupSettings(doneMsg: String) {
        viewModelScope.launch {
            repository.restoreDefaultBackupSettings()
            _hasActiveEncryptionPassphrase.value = false
            _uiMessage.value = doneMsg
        }
    }

    // --- Local Export & Restore ---
    fun exportToUri(uri: Uri, format: String, successMsg: String) {
        viewModelScope.launch {
            val state = prefsState.value
            val jsonPayload = if (format == "JSON") {
                repository.exportFullBackupJsonString(
                    passphrase = if (state.backupEncryptionEnabled) repository.getSessionBackupPassphrase() else null
                )
            } else null

            val result = ExportManager.writeToUri(appContext, uri) { out ->
                when (format) {
                    "CSV" -> out.write(
                        ExportManager.generateCsv(
                            transactions.value, categories.value, accounts.value
                        ).toByteArray(Charsets.UTF_8)
                    )
                    "XLS" -> out.write(
                        ExportManager.generateExcelXml(
                            transactions.value, categories.value, accounts.value, state.currencyCode
                        ).toByteArray(Charsets.UTF_8)
                    )
                    "PDF" -> ExportManager.writePdfReport(
                        out, transactions.value, categories.value, accounts.value, state.currencyCode
                    )
                    "JSON" -> out.write((jsonPayload ?: "{}").toByteArray(Charsets.UTF_8))
                }
            }
            result.onSuccess { _uiMessage.value = successMsg }
                .onFailure { _uiMessage.value = it.localizedMessage }
        }
    }

    fun restoreFromJsonUri(uri: Uri, successMsg: String) {
        viewModelScope.launch {
            ExportManager.readFromUri(appContext, uri).onSuccess { raw ->
                repository.restoreFromArchivePayload(
                    rawPayload = raw,
                    passphrase = repository.getSessionBackupPassphrase(),
                    sourceLabel = "Local Backup File",
                    allowAdminTables = false
                ).onSuccess {
                    _sessionUnlocked.value = true
                    _uiMessage.value = successMsg
                }.onFailure { err ->
                    if (err is BackupArchiveException &&
                        (err.code == "PASSPHRASE_REQUIRED" || err.code == "INVALID_PASSPHRASE")
                    ) {
                        _encryptedRestorePrompt.value = EncryptedRestorePrompt(
                            fileId = "local_uri",
                            fileName = "Local Backup File",
                            modifiedTime = null,
                            email = null,
                            rawPayload = raw,
                            errorMessage = if (err.code == "INVALID_PASSPHRASE") err.message else ""
                        )
                    } else {
                        _uiMessage.value = err.localizedMessage ?: "Invalid or corrupted backup file"
                    }
                }
            }.onFailure { _uiMessage.value = it.localizedMessage }
        }
    }
}

class MainViewModelFactory(
    private val context: Context,
    private val repository: FinanceRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return MainViewModel(context.applicationContext, repository) as T
    }
}
