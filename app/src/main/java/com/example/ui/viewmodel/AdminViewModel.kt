package com.example.ui.viewmodel

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.DriveAuthState
import com.example.data.backup.DriveRestoreResult
import com.example.data.backup.DriveSyncResult
import com.example.data.backup.ExportManager
import com.example.data.backup.GoogleAccountSignInOutcome
import com.example.data.games.FirestoreMultiplayerRepository
import com.example.data.games.FirestoreTournamentRepository
import com.example.data.local.AdminEarningEntity
import com.example.data.local.AppConfigEntity
import com.example.data.local.BroadcastNotificationEntity
import com.example.data.local.CategoryEntity
import com.example.data.local.ExternalTournamentEntity
import com.example.data.local.GameBotConfigEntity
import com.example.data.local.PlayWalletEntity
import com.example.data.local.PlayWalletRequestEntity
import com.example.data.local.TournamentTierConfigEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.UserEntity
import com.example.data.repository.FinanceRepository
import com.example.data.repository.VoiceProviderRepository
import com.example.domain.games.PlayPaymentConfig
import com.example.domain.voice.VoiceMonthlyUsageRecord
import com.example.domain.voice.VoiceProviderConfig
import com.example.domain.voice.VoiceProviderStatus
import com.example.payment.piprapay.PipraPayApiClient
import com.example.payment.piprapay.PipraPayConfigRepository
import com.example.payment.piprapay.PipraPayConnectionTestResult
import com.example.payment.piprapay.PipraPayDefaults
import com.example.payment.piprapay.PipraPayGlobalConfig
import com.example.security.SecurityAuditReport
import com.example.security.SecurityShield
import com.example.update.AppUpdateManager
import com.example.update.GlobalUpdateConfig
import com.example.update.GlobalUpdateConfigRepository
import com.example.update.InstalledAppVersion
import com.example.update.UpdateConfigHistoryEntry
import com.example.update.UpdateVersionComparator
import com.example.update.VersionUrlDiagnosticResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AdminViewModel(
    private val appContext: Context,
    private val repository: FinanceRepository
) : ViewModel() {

    private val multiplayerRepo = FirestoreMultiplayerRepository(appContext)
    private val cloudTournamentRepo = FirestoreTournamentRepository(appContext)
    private val voiceProviderRepo = VoiceProviderRepository(appContext)
    private val globalUpdateConfigRepo = GlobalUpdateConfigRepository(appContext)
    private val pipraPayRepo = PipraPayConfigRepository(appContext)
    private val pipraPayApi = PipraPayApiClient()

    val isPipraPayApiKeyConfigured: Boolean = pipraPayApi.isApiKeyConfigured()

    val pipraPayConfig: StateFlow<PipraPayGlobalConfig> = pipraPayRepo.observeGlobalConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), pipraPayRepo.loadLocalFallbackConfig())

    private val _pipraPayBusy = MutableStateFlow(false)
    val pipraPayBusy: StateFlow<Boolean> = _pipraPayBusy.asStateFlow()

    private val _pipraPayTestResult = MutableStateFlow<PipraPayConnectionTestResult?>(null)
    val pipraPayTestResult: StateFlow<PipraPayConnectionTestResult?> = _pipraPayTestResult.asStateFlow()

    val voiceProviders: StateFlow<List<VoiceProviderConfig>> = voiceProviderRepo.providers
    val voiceMonthlyHistory: StateFlow<List<VoiceMonthlyUsageRecord>> = voiceProviderRepo.monthlyHistory

    val installedAppVersion: InstalledAppVersion = UpdateVersionComparator.readInstalledAppVersion(appContext)

    val globalUpdateConfig: StateFlow<GlobalUpdateConfig> = globalUpdateConfigRepo.observeGlobalConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), GlobalUpdateConfig())

    private val _updateConfigHistory = MutableStateFlow<List<UpdateConfigHistoryEntry>>(emptyList())
    val updateConfigHistory: StateFlow<List<UpdateConfigHistoryEntry>> = _updateConfigHistory.asStateFlow()

    private val _updateConfigBusy = MutableStateFlow(false)
    val updateConfigBusy: StateFlow<Boolean> = _updateConfigBusy.asStateFlow()

    private val _updateDiagnosticResult = MutableStateFlow<VersionUrlDiagnosticResult?>(null)
    val updateDiagnosticResult: StateFlow<VersionUrlDiagnosticResult?> = _updateDiagnosticResult.asStateFlow()

    private val _adminFirebaseEmail = MutableStateFlow(globalUpdateConfigRepo.currentAdminEmail())
    val adminFirebaseEmail: StateFlow<String?> = _adminFirebaseEmail.asStateFlow()

    val allUsers: StateFlow<List<UserEntity>> = repository.adminObserveAllUsers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTransactions: StateFlow<List<TransactionEntity>> = repository.adminObserveAllTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCategories: StateFlow<List<CategoryEntity>> = repository.adminObserveAllCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val appConfigs: StateFlow<List<AppConfigEntity>> = repository.adminObserveAppConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playWalletRequests: StateFlow<List<PlayWalletRequestEntity>> = repository.playWalletRepo.observeAllRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playPaymentConfig: StateFlow<PlayPaymentConfig> = repository.playWalletRepo.observePaymentConfig()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayPaymentConfig())

    val allPlayWallets: StateFlow<List<PlayWalletEntity>> = repository.playWalletRepo.observeAllWallets()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tournamentTiers: StateFlow<List<TournamentTierConfigEntity>> = repository.playWalletRepo.observeAllTiers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val gameBotConfigs: StateFlow<List<GameBotConfigEntity>> = repository.playWalletRepo.observeAllBotConfigs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val externalTournaments: StateFlow<List<ExternalTournamentEntity>> = repository.playWalletRepo.observeExternalTournaments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val broadcastNotifications: StateFlow<List<BroadcastNotificationEntity>> = repository.playWalletRepo.observeBroadcastNotifications()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val adminEarnings: StateFlow<List<AdminEarningEntity>> = repository.playWalletRepo.observeAdminEarnings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val adminDriveEmail: StateFlow<String> = appConfigs
        .map { list -> list.firstOrNull { it.key == "admin_master_drive_email" }?.value.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val adminAutoDriveSyncEnabled: StateFlow<Boolean> = appConfigs
        .map { list -> list.firstOrNull { it.key == "admin_master_auto_drive_sync" }?.value?.lowercase() != "false" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val adminDriveSyncStatus: StateFlow<String> = appConfigs
        .map { list -> list.firstOrNull { it.key == "admin_master_drive_last_status" }?.value.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val isDefaultAdminRotated: StateFlow<Boolean> = appConfigs
        .map { list ->
            list.firstOrNull { it.key == "secret_admin_rotated" }?.value == "true" ||
                list.firstOrNull { it.key == "admin_key_rotated" }?.value == "true"
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val adminBiometricLockEnabled: StateFlow<Boolean> = appConfigs
        .map { list -> list.firstOrNull { it.key == "admin_biometric_lock_enabled" }?.value == "true" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // Opt-in FLAG_SECURE (defaults to false so Streaming Emulators / screen-mirrored sessions render Admin Panel cleanly;
    // Admin can toggle ON anytime inside System -> Security Shield on physical devices).
    private val _screenShieldEnabled = MutableStateFlow(false)
    val screenShieldEnabled: StateFlow<Boolean> = _screenShieldEnabled.asStateFlow()

    private val _securityAudit = MutableStateFlow(
        SecurityShield.runIntegrityAudit(screenShieldEnabled = false, context = appContext)
    )
    val securityAudit: StateFlow<SecurityAuditReport> = _securityAudit.asStateFlow()

    private val _isDriveBusy = MutableStateFlow(false)
    val isDriveBusy: StateFlow<Boolean> = _isDriveBusy.asStateFlow()

    private val _pendingDriveConsent = MutableStateFlow<PendingIntent?>(null)
    val pendingDriveConsent: StateFlow<PendingIntent?> = _pendingDriveConsent.asStateFlow()

    private val _pendingAdminDriveEmail = MutableStateFlow<String?>(null)

    private val _adminMessage = MutableStateFlow<String?>(null)
    val adminMessage: StateFlow<String?> = _adminMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.playWalletRepo.ensureDefaultGameConfigs()
            refreshSecurityAudit()
            voiceProviderRepo.startRealtimeSync()
            voiceProviderRepo.ensureCloudSeeded()
            _adminFirebaseEmail.value = globalUpdateConfigRepo.currentAdminEmail()
            if (globalUpdateConfigRepo.isFirebaseAuthenticated()) {
                startObservingUpdateHistory()
            }
        }
        viewModelScope.launch {
            appConfigs.collect { list ->
                val rotated = list.firstOrNull { it.key == "secret_admin_rotated" }?.value == "true" ||
                    list.firstOrNull { it.key == "admin_key_rotated" }?.value == "true"
                val bioEnabled = list.firstOrNull { it.key == "admin_biometric_lock_enabled" }?.value == "true"
                _securityAudit.value = SecurityShield.runIntegrityAudit(
                    screenShieldEnabled = _screenShieldEnabled.value,
                    context = appContext,
                    isDefaultAdminRotated = rotated,
                    adminBiometricLockEnabled = bioEnabled
                )
            }
        }
    }

    private var updateHistoryJob: kotlinx.coroutines.Job? = null

    private fun startObservingUpdateHistory() {
        updateHistoryJob?.cancel()
        updateHistoryJob = viewModelScope.launch {
            globalUpdateConfigRepo.observeConfigHistory().collect { entries ->
                _updateConfigHistory.value = entries
            }
        }
    }

    fun signInAdminGoogleForCloud(activity: Activity) {
        viewModelScope.launch {
            _updateConfigBusy.value = true
            try {
                when (val outcome = repository.driveClient.signInWithGoogleAccount(activity)) {
                    is GoogleAccountSignInOutcome.Success -> {
                        _adminFirebaseEmail.value = globalUpdateConfigRepo.currentAdminEmail() ?: outcome.email
                        startObservingUpdateHistory()
                        voiceProviderRepo.startRealtimeSync()
                        _adminMessage.value = "Admin Google session verified (${_adminFirebaseEmail.value})"
                    }
                    is GoogleAccountSignInOutcome.Cancelled -> {
                        _adminMessage.value = "Admin Google sign-in cancelled"
                    }
                    is GoogleAccountSignInOutcome.NoAccount -> {
                        _adminMessage.value = outcome.message
                    }
                    is GoogleAccountSignInOutcome.Error -> {
                        _adminMessage.value = outcome.message
                    }
                }
            } finally {
                _updateConfigBusy.value = false
            }
        }
    }

    fun saveGlobalUpdateUrls(apkDownloadUrl: String, versionCheckUrl: String) {
        viewModelScope.launch {
            _updateConfigBusy.value = true
            try {
                _adminFirebaseEmail.value = globalUpdateConfigRepo.currentAdminEmail()
                globalUpdateConfigRepo.saveGlobalConfig(
                    apkDownloadUrl = apkDownloadUrl,
                    versionCheckUrl = versionCheckUrl
                ).onSuccess { saved ->
                    _adminMessage.value = "Global Update URLs published (Rev #${saved.configVersion}) — active for all users!"
                    startObservingUpdateHistory()
                }.onFailure { err ->
                    _adminMessage.value = err.message ?: "Failed to save Global Update URLs"
                }
            } finally {
                _updateConfigBusy.value = false
            }
        }
    }

    fun refreshGlobalUpdateConfig() {
        viewModelScope.launch {
            _updateConfigBusy.value = true
            try {
                _adminFirebaseEmail.value = globalUpdateConfigRepo.currentAdminEmail()
                val latest = globalUpdateConfigRepo.fetchLatestGlobalConfig(forceServer = true)
                if (globalUpdateConfigRepo.isFirebaseAuthenticated()) {
                    startObservingUpdateHistory()
                }
                _adminMessage.value = "Loaded global update config (${latest.source.name})"
            } finally {
                _updateConfigBusy.value = false
            }
        }
    }

    fun testUpdateVersionUrl(versionCheckUrl: String, apkDownloadUrl: String) {
        viewModelScope.launch {
            _updateConfigBusy.value = true
            try {
                val res = AppUpdateManager.getInstance(appContext).testVersionCheckUrl(
                    candidateVersionUrl = versionCheckUrl,
                    candidateApkUrl = apkDownloadUrl
                )
                _updateDiagnosticResult.value = res
                _adminMessage.value = if (res.success) "Version JSON verified successfully" else res.summary
            } finally {
                _updateConfigBusy.value = false
            }
        }
    }

    fun savePipraPayGlobalConfig(
        autoDepositEnabled: Boolean,
        baseUrl: String,
        currency: String = PipraPayDefaults.DEFAULT_CURRENCY
    ) {
        viewModelScope.launch {
            _pipraPayBusy.value = true
            try {
                _adminFirebaseEmail.value = globalUpdateConfigRepo.currentAdminEmail()
                pipraPayRepo.saveGlobalConfig(
                    autoDepositEnabled = autoDepositEnabled,
                    rawBaseUrl = baseUrl,
                    currency = currency
                ).onSuccess { saved ->
                    val modeLabel = if (saved.autoDepositEnabled) "AUTO DEPOSIT (PipraPay)" else "MANUAL APPROVAL"
                    _adminMessage.value = "Global payment mode updated to $modeLabel (${saved.baseUrl})"
                }.onFailure { err ->
                    _adminMessage.value = err.message ?: "Failed to publish PipraPay global settings"
                }
            } finally {
                _pipraPayBusy.value = false
            }
        }
    }

    fun testPipraPayConnection(baseUrl: String) {
        viewModelScope.launch {
            _pipraPayBusy.value = true
            try {
                val result = pipraPayApi.testGatewayConnection(baseUrl)
                _pipraPayTestResult.value = result
                _adminMessage.value = if (result.success) "PipraPay gateway connection verified!" else result.summary
            } finally {
                _pipraPayBusy.value = false
            }
        }
    }

    fun refundPipraPayDeposit(request: PlayWalletRequestEntity) {
        val ppId = request.transactionId.removePrefix("PP:").trim()
        if (ppId.isBlank()) {
            _adminMessage.value = "Invalid PipraPay transaction ID for refund."
            return
        }
        viewModelScope.launch {
            _pipraPayBusy.value = true
            try {
                val baseUrl = pipraPayConfig.value.baseUrl
                pipraPayApi.refundPayment(baseUrl, ppId)
                    .onSuccess { res ->
                        if (res.refunded) {
                            repository.playWalletRepo.adminMarkPipraPayDepositRefunded(
                                requestId = request.id,
                                refundNote = res.message
                            ).onSuccess {
                                _adminMessage.value = "PipraPay refund completed for $ppId (৳${request.amount.toInt()})"
                            }.onFailure { err ->
                                _adminMessage.value = "Gateway refunded $ppId, local ledger update note: ${err.message}"
                            }
                        } else {
                            _adminMessage.value = res.message
                        }
                    }
                    .onFailure { err ->
                        _adminMessage.value = err.message ?: "PipraPay refund request failed."
                    }
            } finally {
                _pipraPayBusy.value = false
            }
        }
    }

    override fun onCleared() {
        voiceProviderRepo.stopRealtimeSync()
        super.onCleared()
    }

    fun addOrUpdateVoiceProvider(
        accountName: String,
        appId: String,
        secretKeyName: String,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double,
        priority: Int,
        status: VoiceProviderStatus,
        existingProviderId: String? = null
    ) {
        viewModelScope.launch {
            voiceProviderRepo.addOrUpdateProvider(
                accountName = accountName,
                appId = appId,
                secretKeyName = secretKeyName,
                monthlyThresholdMinutes = monthlyThresholdMinutes,
                safetyMarginPercent = safetyMarginPercent,
                priority = priority,
                status = status,
                existingProviderId = existingProviderId
            ).onSuccess { saved ->
                _adminMessage.value = "Saved ${saved.accountName}. Set its certificate via: firebase functions:secrets:set ${saved.secretKeyName}"
            }.onFailure { err ->
                _adminMessage.value = err.message ?: "Failed to save Agora voice provider"
            }
        }
    }

    fun updateVoiceProviderStatus(providerId: String, status: VoiceProviderStatus) {
        viewModelScope.launch {
            voiceProviderRepo.updateProviderStatus(providerId, status)
                .onSuccess { _adminMessage.value = "Voice provider status updated to ${status.name}" }
                .onFailure { _adminMessage.value = it.message ?: "Failed to update provider status" }
        }
    }

    fun reconcileVoiceProviderUsage(
        providerId: String,
        verifiedMinutes: Double,
        monthlyThresholdMinutes: Double,
        safetyMarginPercent: Double
    ) {
        viewModelScope.launch {
            voiceProviderRepo.reconcileProviderUsage(
                providerId = providerId,
                verifiedMinutes = verifiedMinutes,
                monthlyThresholdMinutes = monthlyThresholdMinutes,
                safetyMarginPercent = safetyMarginPercent
            ).onSuccess { updated ->
                _adminMessage.value = "Reconciled ${updated.accountName}: ${updated.monthlyParticipantMinutes.toInt()}m used (cutoff ${updated.effectiveLimitMinutes.toInt()}m)"
            }.onFailure {
                _adminMessage.value = it.message ?: "Failed to reconcile voice usage"
            }
        }
    }

    fun deleteVoiceProvider(providerId: String) {
        viewModelScope.launch {
            voiceProviderRepo.deleteProvider(providerId)
                .onSuccess { _adminMessage.value = "Removed Agora voice provider" }
                .onFailure { _adminMessage.value = it.message ?: "Failed to remove provider" }
        }
    }

    fun syncVoiceProvidersCloudNow() {
        viewModelScope.launch {
            voiceProviderRepo.startRealtimeSync()
            voiceProviderRepo.ensureCloudSeeded()
            _adminMessage.value = "Synced WarLand Agora voice providers with Firebase"
        }
    }

    fun postAdminNotice(msg: String) {
        _adminMessage.value = msg
    }

    fun clearMessage() {
        _adminMessage.value = null
    }

    fun toggleScreenShield(enabled: Boolean) {
        _screenShieldEnabled.value = enabled
        refreshSecurityAudit()
        _adminMessage.value = if (enabled) "Screen-Capture Shield (FLAG_SECURE) Enabled" else "Screen-Capture Shield Disabled"
    }

    fun toggleAdminBiometricLock(enabled: Boolean) {
        viewModelScope.launch {
            repository.adminSetConfig("admin_biometric_lock_enabled", if (enabled) "true" else "false")
            refreshSecurityAudit()
            _adminMessage.value = if (enabled) {
                "Admin Biometric Lock ENABLED (Fingerprint/Face required on entry)"
            } else {
                "Admin Biometric Lock disabled"
            }
        }
    }

    fun refreshSecurityAudit() {
        _securityAudit.value = SecurityShield.runIntegrityAudit(
            screenShieldEnabled = _screenShieldEnabled.value,
            context = appContext,
            isDefaultAdminRotated = isDefaultAdminRotated.value,
            adminBiometricLockEnabled = adminBiometricLockEnabled.value
        )
    }

    fun toggleAdminAutoDriveSync(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAdminAutoDriveSyncEnabled(enabled)
            _adminMessage.value = if (enabled) {
                "Auto-Save All Users Database to Admin Google Drive ENABLED"
            } else {
                "Admin Google Drive Auto-Save paused"
            }
        }
    }

    fun clearPendingDriveConsent() {
        _pendingDriveConsent.value = null
    }

    fun onAdminDriveConsentCancelled() {
        _pendingDriveConsent.value = null
        val fallbackEmail = _pendingAdminDriveEmail.value ?: adminDriveEmail.value.takeIf { it.isNotBlank() }
        if (fallbackEmail != null && repository.cloudVault.currentFirebaseUid() != null) {
            viewModelScope.launch {
                _isDriveBusy.value = true
                try {
                    repository.prefs.setDriveConnection(fallbackEmail, authorized = true)
                    val syncRes = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = null)
                    _adminMessage.value = when (syncRes) {
                        is DriveSyncResult.Success -> "Admin Backup Connected ($fallbackEmail • ${syncRes.channelLabel})"
                        else -> "Admin Google Cloud Vault linked ($fallbackEmail)."
                    }
                } finally {
                    _isDriveBusy.value = false
                }
            }
            return
        }
        _isDriveBusy.value = false
        _adminMessage.value = "Admin Google Drive OAuth permission was cancelled."
    }

    fun onAdminDriveAuthorizationResult(activity: Activity, data: Intent?) {
        viewModelScope.launch {
            _pendingDriveConsent.value = null
            _isDriveBusy.value = true
            try {
                val fallbackEmail = _pendingAdminDriveEmail.value ?: adminDriveEmail.value.takeIf { it.isNotBlank() }
                when (
                    val auth = repository.driveClient.handleAuthorizationIntentResult(
                        data = data,
                        activity = activity,
                        knownEmail = fallbackEmail
                    )
                ) {
                    is DriveAuthState.Authorized -> {
                        val resolved = auth.email ?: fallbackEmail.orEmpty()
                        repository.prefs.setDriveConnection(resolved, authorized = true)
                        repository.recordAdminDriveSyncStatus(resolved, "Authorized Admin Drive ($resolved) — syncing...")
                        val syncRes = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = activity)
                        _adminMessage.value = when (syncRes) {
                            is DriveSyncResult.Success -> "Admin Drive Connected ($resolved) & Full Database Saved!"
                            is DriveSyncResult.Error -> "Connected ($resolved): ${syncRes.message}"
                            else -> "Admin Drive authorized ($resolved)"
                        }
                    }
                    is DriveAuthState.NeedsConsent -> _pendingDriveConsent.value = auth.pendingIntent
                    is DriveAuthState.Error -> {
                        if (fallbackEmail != null && repository.cloudVault.currentFirebaseUid() != null) {
                            repository.prefs.setDriveConnection(fallbackEmail, authorized = true)
                            val syncRes = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = activity)
                            _adminMessage.value = when (syncRes) {
                                is DriveSyncResult.Success -> "Admin Cloud Vault Connected ($fallbackEmail) & Database Saved!"
                                else -> "Admin Google Cloud Vault active ($fallbackEmail)"
                            }
                        } else {
                            _adminMessage.value = auth.message
                        }
                    }
                }
            } finally {
                _isDriveBusy.value = false
            }
        }
    }

    fun connectAdminGoogleDrive(activity: Activity) {
        viewModelScope.launch {
            _isDriveBusy.value = true
            try {
                when (val outcome = repository.driveClient.signInWithGoogleAccount(activity)) {
                    is GoogleAccountSignInOutcome.Success -> {
                        val email = outcome.email
                        val hasCloudSession = outcome.firebaseUid != null || repository.cloudVault.currentFirebaseUid() != null
                        _pendingAdminDriveEmail.value = email
                        repository.prefs.setDriveConnection(email, authorized = hasCloudSession)
                        repository.recordAdminDriveSyncStatus(email, "Linking Admin Backup ($email)...")
                        when (val auth = repository.driveClient.authorizeDrive(activity = activity, knownEmail = email, forceRefresh = false)) {
                            is DriveAuthState.Authorized -> {
                                val resolved = auth.email ?: email
                                repository.prefs.setDriveConnection(resolved, authorized = true)
                                val syncRes = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = activity)
                                _adminMessage.value = when (syncRes) {
                                    is DriveSyncResult.Success -> "Admin Drive Connected ($resolved) & Full Database Saved!"
                                    is DriveSyncResult.NeedsConsent -> "Admin Drive linked ($resolved)"
                                    is DriveSyncResult.Error -> "Connected ($resolved): ${syncRes.message}"
                                    else -> "Admin Drive connected ($resolved)"
                                }
                            }
                            is DriveAuthState.NeedsConsent, is DriveAuthState.Error -> {
                                if (hasCloudSession) {
                                    repository.prefs.setDriveConnection(email, authorized = true)
                                    val syncRes = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = activity)
                                    _adminMessage.value = when (syncRes) {
                                        is DriveSyncResult.Success -> "Admin Connected ($email • ${syncRes.channelLabel}) & Master DB Saved!"
                                        else -> "Admin Google Cloud Vault Connected ($email)"
                                    }
                                } else if (auth is DriveAuthState.NeedsConsent) {
                                    _pendingDriveConsent.value = auth.pendingIntent
                                } else if (auth is DriveAuthState.Error) {
                                    _adminMessage.value = auth.message
                                }
                            }
                        }
                    }
                    is GoogleAccountSignInOutcome.Cancelled -> {
                        _adminMessage.value = "Google Drive connection cancelled"
                    }
                    is GoogleAccountSignInOutcome.NoAccount, is GoogleAccountSignInOutcome.Error -> {
                        when (
                            val directAuth = repository.driveClient.authorizeDrive(
                                activity = activity,
                                knownEmail = null,
                                forceRefresh = true
                            )
                        ) {
                            is DriveAuthState.Authorized -> {
                                val resolved = directAuth.email?.takeIf { it.isNotBlank() } ?: "Admin Google Account"
                                _pendingAdminDriveEmail.value = resolved
                                repository.prefs.setDriveConnection(resolved, authorized = true)
                                repository.recordAdminDriveSyncStatus(resolved, "Admin Drive Connected ($resolved) — syncing...")
                                val syncRes = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = activity)
                                _adminMessage.value = when (syncRes) {
                                    is DriveSyncResult.Success -> "Admin Drive Connected ($resolved) & Full Database Saved!"
                                    else -> "Admin Drive Connected ($resolved)"
                                }
                            }
                            is DriveAuthState.NeedsConsent -> {
                                _pendingAdminDriveEmail.value = directAuth.email
                                _pendingDriveConsent.value = directAuth.pendingIntent
                            }
                            is DriveAuthState.Error -> {
                                _adminMessage.value = directAuth.message
                            }
                        }
                    }
                }
            } finally {
                _isDriveBusy.value = false
            }
        }
    }

    fun syncAdminMasterDriveNow(activity: Activity) {
        viewModelScope.launch {
            _isDriveBusy.value = true
            try {
                if (adminDriveEmail.value.isBlank() || repository.cloudVault.currentFirebaseUid() == null) {
                    when (val outcome = repository.driveClient.signInWithGoogleAccount(activity)) {
                        is GoogleAccountSignInOutcome.Success -> {
                            _pendingAdminDriveEmail.value = outcome.email
                            repository.prefs.setDriveConnection(outcome.email, authorized = true)
                            repository.recordAdminDriveSyncStatus(outcome.email, "Linked Admin Google Account (${outcome.email})")
                        }
                        is GoogleAccountSignInOutcome.Cancelled -> {
                            _adminMessage.value = "Admin Google sign-in cancelled"
                            return@launch
                        }
                        is GoogleAccountSignInOutcome.NoAccount, is GoogleAccountSignInOutcome.Error -> {
                            when (
                                val directAuth = repository.driveClient.authorizeDrive(
                                    activity = activity,
                                    knownEmail = null,
                                    forceRefresh = true
                                )
                            ) {
                                is DriveAuthState.Authorized -> {
                                    val resolved = directAuth.email?.takeIf { it.isNotBlank() } ?: "Admin Google Account"
                                    _pendingAdminDriveEmail.value = resolved
                                    repository.prefs.setDriveConnection(resolved, authorized = true)
                                    repository.recordAdminDriveSyncStatus(resolved, "Linked Admin Google Account ($resolved)")
                                }
                                is DriveAuthState.NeedsConsent -> {
                                    _pendingAdminDriveEmail.value = directAuth.email
                                    _pendingDriveConsent.value = directAuth.pendingIntent
                                    return@launch
                                }
                                is DriveAuthState.Error -> {
                                    _adminMessage.value = directAuth.message
                                    return@launch
                                }
                            }
                        }
                    }
                }
                val res = repository.triggerAdminMasterDriveAutoSync(interactive = false, activity = activity)
                when (res) {
                    is DriveSyncResult.Success -> {
                        _adminMessage.value = "All Users Database Saved (${res.channelLabel})"
                    }
                    is DriveSyncResult.NeedsConsent -> {
                        _pendingAdminDriveEmail.value = res.email
                        _pendingDriveConsent.value = res.pendingIntent
                    }
                    is DriveSyncResult.Error -> {
                        _adminMessage.value = res.message
                    }
                    null -> {
                        _adminMessage.value = "Connect an Admin Google account first to sync Drive"
                    }
                }
            } finally {
                _isDriveBusy.value = false
            }
        }
    }

    fun recoverAdminMasterFromDrive(activity: Activity) {
        viewModelScope.launch {
            _isDriveBusy.value = true
            try {
                if (repository.cloudVault.currentFirebaseUid() == null) {
                    when (val outcome = repository.driveClient.signInWithGoogleAccount(activity)) {
                        is GoogleAccountSignInOutcome.Success -> {
                            _pendingAdminDriveEmail.value = outcome.email
                            repository.prefs.setDriveConnection(outcome.email, authorized = true)
                            repository.recordAdminDriveSyncStatus(outcome.email, "Restoring Admin Master DB for ${outcome.email}...")
                        }
                        is GoogleAccountSignInOutcome.Cancelled -> {
                            _adminMessage.value = "Admin Data Recovery cancelled."
                            return@launch
                        }
                        is GoogleAccountSignInOutcome.NoAccount, is GoogleAccountSignInOutcome.Error -> {
                            when (
                                val directAuth = repository.driveClient.authorizeDrive(
                                    activity = activity,
                                    knownEmail = null,
                                    forceRefresh = true
                                )
                            ) {
                                is DriveAuthState.Authorized -> {
                                    val resolved = directAuth.email?.takeIf { it.isNotBlank() } ?: "Admin Google Account"
                                    _pendingAdminDriveEmail.value = resolved
                                    repository.prefs.setDriveConnection(resolved, authorized = true)
                                    repository.recordAdminDriveSyncStatus(resolved, "Restoring Admin Master DB for $resolved...")
                                }
                                is DriveAuthState.NeedsConsent -> {
                                    _pendingAdminDriveEmail.value = directAuth.email
                                    _pendingDriveConsent.value = directAuth.pendingIntent
                                    return@launch
                                }
                                is DriveAuthState.Error -> {
                                    _adminMessage.value = directAuth.message
                                    return@launch
                                }
                            }
                        }
                    }
                }
                when (
                    val res = repository.restoreFromGoogleDrive(
                        activity = activity,
                        passphrase = repository.getSessionBackupPassphrase(),
                        forceDirectDriveOAuth = false,
                        allowAdminTables = true
                    )
                ) {
                    is DriveRestoreResult.Success -> {
                        val recoveredEmail = res.email ?: adminDriveEmail.value.ifBlank { "Google Cloud Vault" }
                        repository.recordAdminDriveSyncStatus(recoveredEmail, "Master DB recovered (${res.fileName.ifBlank { "Cloud Vault" }})")
                        _adminMessage.value = "Admin Data Recovery complete from ${recoveredEmail}!"
                    }
                    is DriveRestoreResult.NeedsConsent -> {
                        _pendingAdminDriveEmail.value = res.email
                        _pendingDriveConsent.value = res.pendingIntent
                    }
                    is DriveRestoreResult.NotFound -> {
                        _adminMessage.value = "No backup archive found in Google Drive or Cloud Vault."
                    }
                    is DriveRestoreResult.Error -> {
                        _adminMessage.value = res.message
                    }
                }
            } finally {
                _isDriveBusy.value = false
            }
        }
    }

    fun addUser(username: String, password: String, displayName: String, existsMsg: String, addedMsg: String) {
        viewModelScope.launch {
            repository.adminCreateUser(username, password, displayName, "Admin created", "admin")
                .onSuccess {
                    _adminMessage.value = addedMsg
                }
                .onFailure { _adminMessage.value = existsMsg }
        }
    }

    fun toggleUserLock(user: UserEntity) {
        viewModelScope.launch { repository.adminToggleUserLock(user) }
    }

    fun resetUserPassword(user: UserEntity, newPassword: String, msg: String) {
        viewModelScope.launch {
            repository.adminResetUserPassword(user, newPassword)
            _adminMessage.value = msg
        }
    }

    fun deleteUser(userId: Long) {
        viewModelScope.launch { repository.adminDeleteUser(userId) }
    }

    fun adjustUserWallet(
        userId: Long,
        tournamentDelta: Double,
        winningDelta: Double,
        gameDelta: Double,
        note: String
    ) {
        viewModelScope.launch {
            repository.playWalletRepo.adminAdjustUserWallet(userId, tournamentDelta, winningDelta, gameDelta, note)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "User wallet coins updated & auto-saved"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to adjust wallet" }
        }
    }

    fun updateTransaction(tx: TransactionEntity) {
        viewModelScope.launch { repository.saveTransaction(tx) }
    }

    fun deleteTransactionPermanently(txId: Long) {
        viewModelScope.launch { repository.permanentDeleteTransaction(txId) }
    }

    fun saveCategory(cat: CategoryEntity) {
        viewModelScope.launch { repository.saveCategory(cat) }
    }

    fun deleteCategory(catId: Long) {
        viewModelScope.launch { repository.deleteCategory(catId) }
    }

    fun updateConfig(key: String, value: String) {
        viewModelScope.launch {
            repository.adminSetConfig(key, value)
            launch { repository.triggerAdminMasterDriveAutoSync() }
        }
    }

    fun updateSecretAdminCredentials(newUsername: String, newPassword: String) {
        viewModelScope.launch {
            repository.adminUpdateSecretCredentials(newUsername, newPassword)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Secret Admin Login re-encrypted (PBKDF2 120K)!"
                }
                .onFailure { _adminMessage.value = it.message ?: "Invalid credentials" }
        }
    }

    fun updateAdminPortalKey(newAdminKey: String) {
        viewModelScope.launch {
            repository.adminUpdateAdminKey(newAdminKey)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Admin Portal Key re-encrypted (PBKDF2 120K)!"
                }
                .onFailure { _adminMessage.value = it.message ?: "Invalid Admin Key" }
        }
    }

    fun approveDepositRequest(requestId: Long, note: String = "Approved by Admin") {
        viewModelScope.launch {
            repository.playWalletRepo.adminApproveDeposit(requestId, note)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Deposit approved & credited to Tournament Wallet"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to approve deposit" }
        }
    }

    fun rejectDepositRequest(requestId: Long, note: String = "Rejected by Admin") {
        viewModelScope.launch {
            repository.playWalletRepo.adminRejectDeposit(requestId, note)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Deposit request rejected & auto-saved"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to reject deposit" }
        }
    }

    fun markWithdrawalPaid(requestId: Long, note: String = "Paid by Admin") {
        viewModelScope.launch {
            repository.playWalletRepo.adminMarkWithdrawalPaid(requestId, note)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Withdrawal marked as PAID"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to mark paid" }
        }
    }

    fun rejectWithdrawalAndRefund(requestId: Long, note: String = "Refunded by Admin") {
        viewModelScope.launch {
            repository.playWalletRepo.adminRejectWithdrawal(requestId, note)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Withdrawal rejected & refunded to Winning Balance"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to refund withdrawal" }
        }
    }

    fun savePlayPaymentConfig(config: PlayPaymentConfig) {
        viewModelScope.launch {
            repository.playWalletRepo.adminSavePaymentConfig(config)
            launch { repository.triggerAdminMasterDriveAutoSync() }
            _adminMessage.value = "bKash / Nagad / Rocket / Binance settings & toggles saved!"
        }
    }

    fun saveTournamentTier(tier: TournamentTierConfigEntity) {
        viewModelScope.launch {
            repository.playWalletRepo.adminSaveTournamentTier(tier)
                .onSuccess {
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "${tier.gameId} tier (${tier.tierLabel}) saved & auto-synced"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to save tier" }
        }
    }

    fun deleteTournamentTier(tierId: Long) {
        viewModelScope.launch {
            repository.playWalletRepo.adminDeleteTournamentTier(tierId)
            launch { repository.triggerAdminMasterDriveAutoSync() }
            _adminMessage.value = "Tournament entry tier deleted & auto-synced"
        }
    }

    fun saveGameBotConfig(config: GameBotConfigEntity) {
        viewModelScope.launch {
            repository.playWalletRepo.adminSaveGameBotConfig(config)
            launch { repository.triggerAdminMasterDriveAutoSync() }
            _adminMessage.value = "${config.gameId} Bot Accuracy (${config.botAccuracyPercent}%) & Seats (${config.maxConcurrentSeats}) saved"
        }
    }

    fun createExternalTournament(tournament: ExternalTournamentEntity) {
        viewModelScope.launch {
            repository.playWalletRepo.adminCreateExternalTournament(tournament)
                .onSuccess { created ->
                    val cloudRes = cloudTournamentRepo.upsertCloudTournament(created)
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = if (cloudRes.isSuccess) {
                        "New ${created.gameCategory} tournament launched & synced LIVE to Firestore Hub!"
                    } else {
                        "New ${created.gameCategory} tournament launched locally! (Sign in with Admin Google for live cloud sync)"
                    }
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to create tournament" }
        }
    }

    fun updateExternalTournament(tournament: ExternalTournamentEntity) {
        viewModelScope.launch {
            repository.playWalletRepo.adminUpdateExternalTournament(tournament)
                .onSuccess {
                    val cloudRes = cloudTournamentRepo.upsertCloudTournament(tournament)
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = if (cloudRes.isSuccess) {
                        "Tournament updated & synced LIVE to Firestore Hub"
                    } else {
                        "Tournament details updated locally"
                    }
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to update tournament" }
        }
    }

    fun sendRoomAlertToJoinedPlayers(tournamentId: Long) {
        viewModelScope.launch {
            val target = externalTournaments.value.firstOrNull { it.id == tournamentId }
            repository.playWalletRepo.adminDispatchPreMatchRoomAlert(tournamentId, appContext)
                .onSuccess { count ->
                    if (target != null) {
                        val updated = target.copy(roomAlertSent = true)
                        launch { cloudTournamentRepo.upsertCloudTournament(updated) }
                        val msg = if (target.roomIdCode.isNotBlank()) {
                            "Room ID: ${target.roomIdCode} | Pass: ${target.roomPassword.ifBlank { "None" }} — দ্রুত গেমে লগইন করে জয়েন করুন!"
                        } else {
                            "${target.title} ম্যাচ শুরু হতে যাচ্ছে! দ্রুত Room ID/Pass দেখে জয়েন করুন!"
                        }
                        launch { multiplayerRepo.publishCloudBroadcast("🔥 Room Ready: ${target.title}", msg, "URGENT") }
                    }
                    _adminMessage.value = "Room ID & Pass Alert dispatched to $count joined player(s) + Live Cloud Push Sent!"
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to dispatch room alert" }
        }
    }

    fun completeExternalTournament(tournamentId: Long, winnerUsername: String, winnerPrize: Double) {
        viewModelScope.launch {
            val target = externalTournaments.value.firstOrNull { it.id == tournamentId }
            repository.playWalletRepo.adminCompleteExternalTournament(tournamentId, winnerUsername, winnerPrize)
                .onSuccess {
                    if (target != null) {
                        launch {
                            cloudTournamentRepo.upsertCloudTournament(
                                target.copy(
                                    status = "COMPLETED",
                                    winnerName = winnerUsername.trim().ifBlank { target.winnerName }
                                )
                            )
                        }
                    }
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = "Tournament marked COMPLETED & synced to Firestore" +
                        if (winnerUsername.isNotBlank() && winnerPrize > 0.0) " • ৳${winnerPrize.toInt()} Winning Prize credited to $winnerUsername" else ""
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to complete tournament" }
        }
    }

    fun deleteExternalTournament(tournamentId: Long) {
        viewModelScope.launch {
            repository.playWalletRepo.adminDeleteExternalTournament(tournamentId)
            launch {
                cloudTournamentRepo.deleteCloudTournament(
                    FirestoreTournamentRepository.stableDocIdForLocal(tournamentId)
                )
            }
            launch { repository.triggerAdminMasterDriveAutoSync() }
            _adminMessage.value = "Tournament deleted from local & Firestore Hub"
        }
    }

    fun sendBroadcastNotification(title: String, message: String, priority: String) {
        viewModelScope.launch {
            repository.playWalletRepo.adminSendBroadcastNotification(title, message, priority, appContext)
                .onSuccess {
                    val cloudRes = multiplayerRepo.publishCloudBroadcast(title, message, priority)
                    launch { repository.triggerAdminMasterDriveAutoSync() }
                    _adminMessage.value = if (cloudRes.isSuccess) {
                        "Broadcast sent via Android Push + All Users Inbox + Real-Time Cloud Sync!"
                    } else {
                        "Broadcast sent via Android Push + All Registered Users Inbox!"
                    }
                }
                .onFailure { _adminMessage.value = it.message ?: "Failed to send broadcast" }
        }
    }

    fun deleteBroadcastNotification(id: Long) {
        viewModelScope.launch {
            repository.playWalletRepo.adminDeleteBroadcastNotification(id)
        }
    }

    fun clearAllTrash(doneMsg: String) {
        viewModelScope.launch {
            repository.adminClearAllTrash()
            _adminMessage.value = doneMsg
        }
    }

    fun exportEntireDatabase(uri: Uri, format: String, doneMsg: String) {
        viewModelScope.launch {
            val snap = repository.buildFullDatabaseSnapshot("FULL_DATABASE", null)
            val result = ExportManager.writeToUri(appContext, uri) { out ->
                when (format) {
                    "CSV" -> out.write(
                        ExportManager.generateCsv(snap.transactions, snap.categories, snap.accounts)
                            .toByteArray(Charsets.UTF_8)
                    )
                    "PDF" -> ExportManager.writePdfReport(
                        out, snap.transactions, snap.categories, snap.accounts, "BDT"
                    )
                    else -> out.write(ExportManager.snapshotToJson(snap).toByteArray(Charsets.UTF_8))
                }
            }
            result.onSuccess { _adminMessage.value = doneMsg }
                .onFailure { _adminMessage.value = it.localizedMessage }
        }
    }

    fun restoreEntireDatabase(uri: Uri, doneMsg: String) {
        viewModelScope.launch {
            ExportManager.readFromUri(appContext, uri).onSuccess { raw ->
                repository.restoreFromArchivePayload(
                    rawPayload = raw,
                    passphrase = null,
                    sourceLabel = "Admin Backup File",
                    allowAdminTables = true
                ).onSuccess {
                    repository.prefs.setSession(-1L, remember = false, isAdmin = true)
                    _adminMessage.value = doneMsg
                }.onFailure { err ->
                    _adminMessage.value = err.localizedMessage ?: "Invalid backup archive"
                }
            }
        }
    }
}

class AdminViewModelFactory(
    private val context: Context,
    private val repository: FinanceRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return AdminViewModel(context.applicationContext, repository) as T
    }
}
