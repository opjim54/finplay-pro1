package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.NoteAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.NoteAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import com.example.data.backup.BackupProgressTracker
import com.example.data.backup.DriveBackupPreview
import com.example.data.backup.EncryptedRestorePrompt
import com.example.data.local.KeepNoteEntity
import com.example.data.local.TransactionEntity
import com.example.data.local.TransactionType
import com.example.domain.DateTimeUtil
import com.example.i18n.AppLanguage
import com.example.i18n.LanguageManager
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalStrings
import com.example.security.BiometricHelper
import com.example.security.SecurityShield
import com.example.ui.theme.LocalMidnightRoyalColors
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AnalyticsReportsScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BackupSettingsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.LockScreen
import com.example.ui.screens.NotesAndTasksScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.ProfileSwitcherSheet
import com.example.ui.screens.QuickCalculatorSheet
import com.example.ui.screens.SmartToolsScreen
import com.example.ui.screens.TransactionFormSheet
import com.example.ui.screens.TransactionsScreen
import com.example.ui.screens.WealthHubScreen
import com.example.ui.screens.WealthSection
import com.example.ui.screens.games.GamesArenaScreen
import com.example.ui.theme.SmartFinanceTheme
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.AdminViewModelFactory
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.MainViewModelFactory
import com.example.ui.viewmodel.PlayEarnViewModel
import com.example.ui.viewmodel.PlayEarnViewModelFactory
import com.example.ui.update.AppUpdateOverlay
import com.example.update.AppUpdateDefaults
import com.example.update.AppUpdateManager
import com.example.widget.BalanceSummaryWidget
import kotlinx.coroutines.launch

private enum class MainTab {
    DASHBOARD, LEDGER, NOTES_TASKS, TOOLS, SETTINGS
}

class MainActivity : FragmentActivity() {
    private var pendingWidgetAction by mutableStateOf<String?>(null)
    private var pendingOpenUpdateInstaller by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingWidgetAction = intent?.getStringExtra(BalanceSummaryWidget.EXTRA_WIDGET_ACTION)
        pendingOpenUpdateInstaller = intent?.getBooleanExtra(AppUpdateDefaults.EXTRA_OPEN_UPDATE_INSTALLER, false) == true
        val app = application as SmartFinanceApp
        val updateManager = AppUpdateManager.getInstance(applicationContext)

        setContent {
            val mainVm: MainViewModel = viewModel(
                factory = MainViewModelFactory(applicationContext, app.repository)
            )
            val adminVm: AdminViewModel = viewModel(
                factory = AdminViewModelFactory(applicationContext, app.repository)
            )
            val playEarnVm: PlayEarnViewModel = viewModel(
                factory = PlayEarnViewModelFactory(applicationContext, app.repository)
            )

            val prefs by mainVm.prefsState.collectAsStateWithLifecycle()
            val activeLanguage by LanguageManager.currentLanguage.collectAsStateWithLifecycle()
            val strings by LanguageManager.appStrings.collectAsStateWithLifecycle()
            val updateUiState by updateManager.uiState.collectAsStateWithLifecycle()

            // Automatic launch-time global config refresh + update check
            LaunchedEffect(Unit) {
                updateManager.checkForUpdatesOnLaunch(forceRefresh = true)
            }

            // Handle tap on "Download Complete! / Tap to Install" notification
            LaunchedEffect(pendingOpenUpdateInstaller) {
                if (pendingOpenUpdateInstaller) {
                    pendingOpenUpdateInstaller = false
                    updateManager.handleInstallNotificationTap(this@MainActivity)
                }
            }

            SmartFinanceTheme(themeMode = prefs.themeMode) {
                CompositionLocalProvider(
                    LocalStrings provides strings,
                    LocalAppLanguage provides activeLanguage
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        SmartFinanceRoot(
                            activity = this@MainActivity,
                            mainVm = mainVm,
                            adminVm = adminVm,
                            playEarnVm = playEarnVm,
                            pendingWidgetAction = pendingWidgetAction,
                            onConsumeWidgetAction = { pendingWidgetAction = null }
                        )

                        // Top-level Update Overlay / Mandatory Lock above all user screens
                        // (Never locks out an active Admin Portal session so admins can update URLs)
                        if (!prefs.isAdminSession) {
                            AppUpdateOverlay(
                                uiState = updateUiState,
                                onStartOrResumeDownload = updateManager::startOrResumeDownload,
                                onPauseDownload = updateManager::pauseDownload,
                                onRetryDownload = updateManager::retryDownload,
                                onDismissOptional = updateManager::dismissOptionalUpdate,
                                onTriggerInstall = { auto ->
                                    updateManager.triggerInstallFlow(this@MainActivity, fromAutoTrigger = auto)
                                },
                                onOpenInstallPermissionSettings = {
                                    updateManager.openUnknownSourcesSettings(this@MainActivity)
                                }
                            )
                        }

                        // Runtime Root / Hooking / APK Tampering Warning & Restriction Dialog
                        val liveSecurityAudit by playEarnVm.securityAudit.collectAsStateWithLifecycle()
                        val restrictionAlert by playEarnVm.securityRestrictionAlert.collectAsStateWithLifecycle()
                        var integrityWarningDismissed by remember { mutableStateOf(false) }
                        val activeIntegrityReport = restrictionAlert ?: liveSecurityAudit.takeIf {
                            it.shouldShowRuntimeWarning && !integrityWarningDismissed
                        }
                        if (activeIntegrityReport != null) {
                            com.example.ui.components.RuntimeIntegrityWarningDialog(
                                report = activeIntegrityReport,
                                onAcknowledge = {
                                    integrityWarningDismissed = true
                                    playEarnVm.dismissSecurityRestrictionAlert()
                                },
                                onRecheck = {
                                    val updated = playEarnVm.refreshSecurityAudit()
                                    if (!updated.restrictCriticalOperations) {
                                        integrityWarningDismissed = true
                                        playEarnVm.dismissSecurityRestrictionAlert()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppUpdateManager.getInstance(applicationContext).onHostResumed(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWidgetAction = intent.getStringExtra(BalanceSummaryWidget.EXTRA_WIDGET_ACTION)
        if (intent.getBooleanExtra(AppUpdateDefaults.EXTRA_OPEN_UPDATE_INSTALLER, false)) {
            pendingOpenUpdateInstaller = true
        }
    }
}

@Composable
private fun SmartFinanceRoot(
    activity: FragmentActivity,
    mainVm: MainViewModel,
    adminVm: AdminViewModel,
    playEarnVm: PlayEarnViewModel,
    pendingWidgetAction: String?,
    onConsumeWidgetAction: () -> Unit
) {
    val strings = LocalStrings.current
    val prefs by mainVm.prefsState.collectAsStateWithLifecycle()
    val sessionUnlocked by mainVm.sessionUnlocked.collectAsStateWithLifecycle()
    val authError by mainVm.authError.collectAsStateWithLifecycle()
    val authBusy by mainVm.authBusy.collectAsStateWithLifecycle()
    val uiMessage by mainVm.uiMessage.collectAsStateWithLifecycle()
    val driveBusy by mainVm.driveBusy.collectAsStateWithLifecycle()
    val pendingDriveConsent by mainVm.pendingDriveConsent.collectAsStateWithLifecycle()

    val currentUser by mainVm.currentUser.collectAsStateWithLifecycle()
    val profiles by mainVm.profiles.collectAsStateWithLifecycle()
    val activeProfile by mainVm.activeProfile.collectAsStateWithLifecycle()
    val allUserAccounts by mainVm.allUserAccounts.collectAsStateWithLifecycle()
    val allUserTransactions by mainVm.allUserTransactions.collectAsStateWithLifecycle()
    val accounts by mainVm.accounts.collectAsStateWithLifecycle()
    val categories by mainVm.categories.collectAsStateWithLifecycle()
    val transactions by mainVm.transactions.collectAsStateWithLifecycle()
    val trashTransactions by mainVm.trashTransactions.collectAsStateWithLifecycle()
    val budgets by mainVm.budgets.collectAsStateWithLifecycle()
    val savingsGoals by mainVm.savingsGoals.collectAsStateWithLifecycle()
    val recurringRules by mainVm.recurringRules.collectAsStateWithLifecycle()
    val loans by mainVm.loans.collectAsStateWithLifecycle()
    val wishlist by mainVm.wishlist.collectAsStateWithLifecycle()
    val investments by mainVm.investments.collectAsStateWithLifecycle()
    val notes by mainVm.notes.collectAsStateWithLifecycle()
    val notifications by mainVm.notifications.collectAsStateWithLifecycle()
    val keepNotes by mainVm.keepNotes.collectAsStateWithLifecycle()
    val archivedKeepNotes by mainVm.archivedKeepNotes.collectAsStateWithLifecycle()
    val trashedKeepNotes by mainVm.trashedKeepNotes.collectAsStateWithLifecycle()
    val taskLists by mainVm.taskLists.collectAsStateWithLifecycle()
    val taskItems by mainVm.taskItems.collectAsStateWithLifecycle()
    val allReminders by mainVm.allReminders.collectAsStateWithLifecycle()
    val quickTodos by mainVm.quickTodos.collectAsStateWithLifecycle()
    val aiProviders by mainVm.aiProviders.collectAsStateWithLifecycle()
    val activeAiProvider by mainVm.activeAiProvider.collectAsStateWithLifecycle()
    val aiChatMessages by mainVm.aiChatMessages.collectAsStateWithLifecycle()
    val aiChatBusy by mainVm.aiChatBusy.collectAsStateWithLifecycle()
    val aiChatError by mainVm.aiChatError.collectAsStateWithLifecycle()
    val dashboardMetrics by mainVm.dashboardMetrics.collectAsStateWithLifecycle()
    val deepAnalytics by mainVm.deepAnalytics.collectAsStateWithLifecycle()
    val gameLeaderboard by mainVm.gameLeaderboard.collectAsStateWithLifecycle()
    val playWallet by playEarnVm.playWallet.collectAsStateWithLifecycle()
    val playWalletRequests by playEarnVm.walletRequests.collectAsStateWithLifecycle()
    val playWalletLedger by playEarnVm.walletLedger.collectAsStateWithLifecycle()
    val cloudWalletSummary by playEarnVm.cloudWalletSummary.collectAsStateWithLifecycle()
    val cloudWalletLedger by playEarnVm.cloudWalletLedger.collectAsStateWithLifecycle()
    val playPaymentConfig by playEarnVm.paymentConfig.collectAsStateWithLifecycle()
    val pipraPayConfig by playEarnVm.pipraPayConfig.collectAsStateWithLifecycle()
    val pipraPayUiState by playEarnVm.pipraPayUiState.collectAsStateWithLifecycle()
    val tournamentTiers by playEarnVm.tournamentTiers.collectAsStateWithLifecycle()
    val gameBotConfigs by playEarnVm.gameBotConfigs.collectAsStateWithLifecycle()
    val externalTournaments by playEarnVm.externalTournaments.collectAsStateWithLifecycle()
    val cloudTournaments by playEarnVm.cloudTournaments.collectAsStateWithLifecycle()
    val myExternalEntries by playEarnVm.myExternalEntries.collectAsStateWithLifecycle()
    val allExternalEntries by playEarnVm.allExternalEntries.collectAsStateWithLifecycle()
    val joinedCloudEntries by playEarnVm.joinedCloudEntries.collectAsStateWithLifecycle()
    val inspectedCloudRoster by playEarnVm.inspectedCloudRoster.collectAsStateWithLifecycle()
    val broadcastNotifications by playEarnVm.broadcastNotifications.collectAsStateWithLifecycle()
    val liveSeatStatuses by playEarnVm.liveSeatStatuses.collectAsStateWithLifecycle()
    val matchmakingScanState by playEarnVm.matchmakingScanState.collectAsStateWithLifecycle()
    val onlineAuth by playEarnVm.onlineAuth.collectAsStateWithLifecycle()
    val customPlayerName by playEarnVm.customPlayerName.collectAsStateWithLifecycle()
    val activeOnlineRoom by playEarnVm.activeRoom.collectAsStateWithLifecycle()
    val activeRoomEmojiReactions by playEarnVm.activeRoomEmojiReactions.collectAsStateWithLifecycle()
    val recentOnlineRooms by playEarnVm.recentOnlineRooms.collectAsStateWithLifecycle()
    val selectedEntryFee by playEarnVm.selectedEntryFee.collectAsStateWithLifecycle()
    val tournamentLeaderboard by playEarnVm.tournamentLeaderboard.collectAsStateWithLifecycle()
    val lastSettlement by playEarnVm.lastSettlement.collectAsStateWithLifecycle()
    val playFeedback by playEarnVm.feedbackMessage.collectAsStateWithLifecycle()
    val isOnlineBusy by playEarnVm.isBusy.collectAsStateWithLifecycle()
    val playSecurityAudit by playEarnVm.securityAudit.collectAsStateWithLifecycle()

    val driveBackupPreview by mainVm.driveBackupPreview.collectAsStateWithLifecycle()
    val backupProgress by mainVm.backupProgress.collectAsStateWithLifecycle()
    val driveBackups by mainVm.driveBackups.collectAsStateWithLifecycle()
    val driveHistoryLoading by mainVm.driveHistoryLoading.collectAsStateWithLifecycle()
    val driveDiagnostics by mainVm.driveDiagnostics.collectAsStateWithLifecycle()
    val encryptedRestorePrompt by mainVm.encryptedRestorePrompt.collectAsStateWithLifecycle()
    val hasActiveEncryptionPassphrase by mainVm.hasActiveEncryptionPassphrase.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val biometricAvailable = remember(activity) { BiometricHelper.isBiometricAvailable(activity) }

    // Upfront Play-Policy-compliant runtime permissions requested on app launch
    // (Microphone for universal in-game voice chat + Notifications on Android 13+ for task/tournament alerts)
    val startupPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ -> }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                add(Manifest.permission.RECORD_AUDIO)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        if (needed.isNotEmpty()) {
            startupPermissionsLauncher.launch(needed.toTypedArray())
        }
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            mainVm.onDriveAuthorizationResult(
                activity = activity,
                data = result.data,
                backupSuccessMsg = strings.driveBackupSuccess,
                restoreSuccessMsg = strings.driveRestoreSuccess
            )
        } else {
            mainVm.onDriveConsentCancelled(strings.driveConsentCancelled)
        }
    }

    driveBackupPreview?.let { preview ->
        RestoreBackupPreviewDialog(
            preview = preview,
            onConfirm = { mainVm.confirmRestorePreview(strings.driveRestoreSuccess) },
            onDismiss = mainVm::dismissRestorePreview
        )
    }

    encryptedRestorePrompt?.let { prompt ->
        EncryptedRestorePassphraseDialog(
            prompt = prompt,
            busy = driveBusy,
            onSubmit = mainVm::submitRestorePassphrase,
            onDismiss = mainVm::dismissEncryptedRestorePrompt
        )
    }

    LaunchedEffect(pendingDriveConsent) {
        pendingDriveConsent?.let { pi ->
            runCatching {
                driveAuthLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            }.onFailure {
                mainVm.clearPendingDriveConsent()
            }
        }
    }

    LaunchedEffect(uiMessage) {
        uiMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            mainVm.clearUiMessage()
        }
    }

    // 1. Admin Portal (Completely hidden from normal users)
    if (prefs.isAdminSession) {
        val allUsers by adminVm.allUsers.collectAsStateWithLifecycle()
        val allTransactions by adminVm.allTransactions.collectAsStateWithLifecycle()
        val allCategories by adminVm.allCategories.collectAsStateWithLifecycle()
        val appConfigs by adminVm.appConfigs.collectAsStateWithLifecycle()
        val adminPlayRequests by adminVm.playWalletRequests.collectAsStateWithLifecycle()
        val adminPlayPaymentConfig by adminVm.playPaymentConfig.collectAsStateWithLifecycle()
        val adminAllPlayWallets by adminVm.allPlayWallets.collectAsStateWithLifecycle()
        val adminTournamentTiers by adminVm.tournamentTiers.collectAsStateWithLifecycle()
        val adminGameBotConfigs by adminVm.gameBotConfigs.collectAsStateWithLifecycle()
        val adminExternalTournaments by adminVm.externalTournaments.collectAsStateWithLifecycle()
        val adminBroadcasts by adminVm.broadcastNotifications.collectAsStateWithLifecycle()
        val adminEarnings by adminVm.adminEarnings.collectAsStateWithLifecycle()
        val securityAudit by adminVm.securityAudit.collectAsStateWithLifecycle()
        val screenShieldEnabled by adminVm.screenShieldEnabled.collectAsStateWithLifecycle()
        val isDefaultAdminRotated by adminVm.isDefaultAdminRotated.collectAsStateWithLifecycle()
        val adminBiometricLockEnabled by adminVm.adminBiometricLockEnabled.collectAsStateWithLifecycle()
        val adminDriveEmail by adminVm.adminDriveEmail.collectAsStateWithLifecycle()
        val adminAutoDriveSyncEnabled by adminVm.adminAutoDriveSyncEnabled.collectAsStateWithLifecycle()
        val adminDriveSyncStatus by adminVm.adminDriveSyncStatus.collectAsStateWithLifecycle()
        val isAdminDriveBusy by adminVm.isDriveBusy.collectAsStateWithLifecycle()
        val adminVoiceProviders by adminVm.voiceProviders.collectAsStateWithLifecycle()
        val adminVoiceHistory by adminVm.voiceMonthlyHistory.collectAsStateWithLifecycle()
        val adminGlobalUpdateConfig by adminVm.globalUpdateConfig.collectAsStateWithLifecycle()
        val adminUpdateConfigHistory by adminVm.updateConfigHistory.collectAsStateWithLifecycle()
        val adminFirebaseEmail by adminVm.adminFirebaseEmail.collectAsStateWithLifecycle()
        val isUpdateConfigBusy by adminVm.updateConfigBusy.collectAsStateWithLifecycle()
        val updateDiagnosticResult by adminVm.updateDiagnosticResult.collectAsStateWithLifecycle()
        val adminPipraPayConfig by adminVm.pipraPayConfig.collectAsStateWithLifecycle()
        val isPipraPayBusy by adminVm.pipraPayBusy.collectAsStateWithLifecycle()
        val pipraPayTestResult by adminVm.pipraPayTestResult.collectAsStateWithLifecycle()
        val adminMsg by adminVm.adminMessage.collectAsStateWithLifecycle()
        val adminPendingDriveConsent by adminVm.pendingDriveConsent.collectAsStateWithLifecycle()

        val adminDriveConsentLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartIntentSenderForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                adminVm.onAdminDriveAuthorizationResult(activity, result.data)
            } else {
                adminVm.onAdminDriveConsentCancelled()
            }
        }

        LaunchedEffect(adminPendingDriveConsent) {
            adminPendingDriveConsent?.let { pi ->
                runCatching {
                    adminDriveConsentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                }.onFailure {
                    adminVm.clearPendingDriveConsent()
                }
            }
        }

        var adminBiometricUnlocked by remember(prefs.isAdminSession) { mutableStateOf(false) }
        var adminBiometricError by remember { mutableStateOf<String?>(null) }

        DisposableEffect(screenShieldEnabled) {
            SecurityShield.applyScreenCaptureShield(activity, screenShieldEnabled)
            onDispose { SecurityShield.applyScreenCaptureShield(activity, false) }
        }

        // Automatic 15-minute Admin session security timeout
        LaunchedEffect(prefs.isAdminSession) {
            kotlinx.coroutines.delay(15L * 60L * 1000L)
            mainVm.logout()
        }

        LaunchedEffect(adminMsg) {
            adminMsg?.let {
                snackbarHostState.showSnackbar(it)
                adminVm.clearMessage()
            }
        }

        if (adminBiometricLockEnabled && !adminBiometricUnlocked) {
            val bioAvailable = remember { BiometricHelper.isBiometricAvailable(activity) }
            LaunchedEffect(Unit) {
                if (bioAvailable) {
                    BiometricHelper.authenticate(
                        activity = activity,
                        title = "Unlock Admin Portal",
                        subtitle = "Verify your identity to access FynPlay Pro Admin",
                        negativeText = "Cancel",
                        onSuccess = {
                            adminBiometricError = null
                            adminBiometricUnlocked = true
                        },
                        onError = { err -> adminBiometricError = err }
                    )
                }
            }
            com.example.ui.components.AdminBiometricLockOverlay(
                biometricAvailable = bioAvailable,
                errorMessage = adminBiometricError,
                onUnlockWithBiometric = {
                    if (bioAvailable) {
                        BiometricHelper.authenticate(
                            activity = activity,
                            title = "Unlock Admin Portal",
                            subtitle = "Verify your identity to access FynPlay Pro Admin",
                            negativeText = "Cancel",
                            onSuccess = {
                                adminBiometricError = null
                                adminBiometricUnlocked = true
                            },
                            onError = { err -> adminBiometricError = err }
                        )
                    } else {
                        adminBiometricUnlocked = true
                    }
                },
                onExitAdmin = mainVm::logout
            )
            return
        }

        Box(modifier = Modifier.fillMaxSize()) {
            AdminDashboardScreen(
                users = allUsers,
                transactions = allTransactions,
                categories = allCategories,
                configs = appConfigs,
                playWalletRequests = adminPlayRequests,
                playPaymentConfig = adminPlayPaymentConfig,
                allPlayWallets = adminAllPlayWallets,
                tournamentTiers = adminTournamentTiers,
                gameBotConfigs = adminGameBotConfigs,
                externalTournaments = adminExternalTournaments,
                broadcastNotifications = adminBroadcasts,
                adminEarnings = adminEarnings,
                securityAudit = securityAudit,
                screenShieldEnabled = screenShieldEnabled,
                isDefaultAdminRotated = isDefaultAdminRotated,
                adminBiometricLockEnabled = adminBiometricLockEnabled,
                adminDriveEmail = adminDriveEmail,
                adminAutoDriveSyncEnabled = adminAutoDriveSyncEnabled,
                adminDriveSyncStatus = adminDriveSyncStatus,
                isDriveBusy = isAdminDriveBusy,
                currencyCode = prefs.currencyCode,
                currentLanguage = prefs.language,
                onLanguageChange = mainVm::setLanguage,
                onAddUser = { u, p, d ->
                    adminVm.addUser(u, p, d, strings.userAlreadyExists, strings.save)
                },
                onToggleLockUser = adminVm::toggleUserLock,
                onResetUserPassword = { user, pass ->
                    adminVm.resetUserPassword(user, pass, strings.passwordUpdatedSuccess)
                },
                onDeleteUser = adminVm::deleteUser,
                onAdjustUserWallet = adminVm::adjustUserWallet,
                onDeleteTransaction = adminVm::deleteTransactionPermanently,
                onEditTransactionAmount = { tx, amt, note ->
                    adminVm.updateTransaction(tx.copy(amount = amt, note = note))
                },
                onExportAll = { uri, format ->
                    adminVm.exportEntireDatabase(uri, format, strings.exportSuccess)
                },
                onRestoreEntireDb = { uri ->
                    adminVm.restoreEntireDatabase(uri, strings.driveRestoreSuccess)
                },
                onClearTrash = { adminVm.clearAllTrash(strings.emptyTrash) },
                onUpdateConfig = adminVm::updateConfig,
                onUpdateSecretAdminCredentials = adminVm::updateSecretAdminCredentials,
                onUpdateAdminPortalKey = adminVm::updateAdminPortalKey,
                onApproveDeposit = { id -> adminVm.approveDepositRequest(id) },
                onRejectDeposit = { id -> adminVm.rejectDepositRequest(id) },
                onMarkWithdrawalPaid = { id -> adminVm.markWithdrawalPaid(id) },
                onRejectWithdrawalRefund = { id -> adminVm.rejectWithdrawalAndRefund(id) },
                onSavePlayPaymentConfig = adminVm::savePlayPaymentConfig,
                onSaveTournamentTier = adminVm::saveTournamentTier,
                onDeleteTournamentTier = adminVm::deleteTournamentTier,
                onSaveGameBotConfig = adminVm::saveGameBotConfig,
                onCreateExternalTournament = adminVm::createExternalTournament,
                onUpdateExternalTournament = adminVm::updateExternalTournament,
                onSendRoomAlert = adminVm::sendRoomAlertToJoinedPlayers,
                onCompleteExternalTournament = adminVm::completeExternalTournament,
                onDeleteExternalTournament = adminVm::deleteExternalTournament,
                onSendBroadcast = adminVm::sendBroadcastNotification,
                onDeleteBroadcast = adminVm::deleteBroadcastNotification,
                onToggleScreenShield = adminVm::toggleScreenShield,
                onToggleAdminBiometricLock = adminVm::toggleAdminBiometricLock,
                onCopySigningFingerprint = { sha256 ->
                    val cm = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("FynPlay SHA-256", sha256))
                    adminVm.postAdminNotice("Signing SHA-256 copied to clipboard!")
                },
                onRefreshSecurityAudit = adminVm::refreshSecurityAudit,
                onConnectAdminDrive = { adminVm.connectAdminGoogleDrive(activity) },
                onSyncAdminDriveNow = { adminVm.syncAdminMasterDriveNow(activity) },
                onRecoverAdminDrive = { adminVm.recoverAdminMasterFromDrive(activity) },
                onToggleAdminAutoDriveSync = adminVm::toggleAdminAutoDriveSync,
                voiceProviders = adminVoiceProviders,
                voiceMonthlyHistory = adminVoiceHistory,
                onAddOrUpdateVoiceProvider = adminVm::addOrUpdateVoiceProvider,
                onUpdateVoiceProviderStatus = adminVm::updateVoiceProviderStatus,
                onReconcileVoiceUsage = adminVm::reconcileVoiceProviderUsage,
                onDeleteVoiceProvider = adminVm::deleteVoiceProvider,
                onSyncVoiceProvidersNow = adminVm::syncVoiceProvidersCloudNow,
                globalUpdateConfig = adminGlobalUpdateConfig,
                installedAppVersion = adminVm.installedAppVersion,
                updateConfigHistory = adminUpdateConfigHistory,
                adminFirebaseEmail = adminFirebaseEmail,
                isUpdateConfigBusy = isUpdateConfigBusy,
                updateDiagnosticResult = updateDiagnosticResult,
                onSignInAdminGoogleForCloud = { adminVm.signInAdminGoogleForCloud(activity) },
                onSaveGlobalUpdateUrls = adminVm::saveGlobalUpdateUrls,
                onRefreshGlobalUpdateConfig = adminVm::refreshGlobalUpdateConfig,
                onTestUpdateVersionUrl = adminVm::testUpdateVersionUrl,
                pipraPayConfig = adminPipraPayConfig,
                isPipraPayApiKeyConfigured = adminVm.isPipraPayApiKeyConfigured,
                isPipraPayBusy = isPipraPayBusy,
                pipraPayTestResult = pipraPayTestResult,
                onSavePipraPayConfig = adminVm::savePipraPayGlobalConfig,
                onTestPipraPayConnection = adminVm::testPipraPayConnection,
                onRefundPipraPayDeposit = adminVm::refundPipraPayDeposit,
                onPostAdminNotice = adminVm::postAdminNotice,
                onExitAdmin = mainVm::logout
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
        return
    }

    // 2. Authentication Gate
    val isLoggedIn = prefs.currentUserId > 0L
    if (!isLoggedIn) {
        Box(modifier = Modifier.fillMaxSize()) {
            AuthScreen(
                currentLanguage = prefs.language,
                authError = authError,
                authBusy = authBusy,
                driveBusy = driveBusy,
                onLanguageChange = mainVm::setLanguage,
                onLogin = { u, p, rem ->
                    mainVm.login(u, p, rem, strings.invalidCredentials, strings.accountLockedError)
                },
                onRegister = { u, p, d, q, a ->
                    mainVm.register(u, p, d, q, a, strings.userAlreadyExists)
                },
                onForgotPassword = { u, a, np ->
                    mainVm.resetForgottenPassword(
                        u, a, np,
                        strings.passwordUpdatedSuccess,
                        strings.wrongSecurityAnswer,
                        strings.invalidCredentials
                    )
                },
                onAdminLogin = { key ->
                    mainVm.loginAdmin(key, strings.invalidAdminKey)
                },
                onRestoreFromDrive = { mainVm.restoreFromDrive(activity, strings.driveRestoreSuccess, previewFirst = true) },
                onClearError = mainVm::clearAuthError
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
        return
    }

    // 3. PIN / Biometric App Lock Gate
    val requiresLock = (prefs.pinEnabled || prefs.biometricEnabled) && !sessionUnlocked
    if (requiresLock) {
        LockScreen(
            biometricAvailable = biometricAvailable,
            biometricEnabled = prefs.biometricEnabled,
            expectedPinLength = prefs.pinLength,
            authError = authError,
            onVerifyPin = { pin -> mainVm.verifyPin(pin, strings.wrongPinError) },
            onVerifyPinAsync = { pin, onResult -> mainVm.verifyPinAsync(pin, strings.wrongPinError, onResult) },
            onClearError = mainVm::clearAuthError,
            onRequestBiometric = {
                BiometricHelper.authenticate(
                    activity = activity,
                    title = strings.biometricPromptTitle,
                    subtitle = strings.biometricPromptSubtitle,
                    negativeText = strings.cancel,
                    onSuccess = { mainVm.unlockWithBiometric() },
                    onError = {}
                )
            },
            onLogout = mainVm::logout
        )
        return
    }

    // 4. Authenticated Main App Shell
    val royal = LocalMidnightRoyalColors.current
    var activeTab by rememberSaveable { mutableStateOf(MainTab.DASHBOARD) }
    var wealthInitialSection by remember { mutableStateOf(WealthSection.ACCOUNTS) }
    var showNotifications by remember { mutableStateOf(false) }
    var showAiAssistant by remember { mutableStateOf(false) }
    var showAnalyticsOverlay by remember { mutableStateOf(false) }
    var showWealthOverlay by remember { mutableStateOf(false) }
    var showProfileSwitcher by remember { mutableStateOf(false) }
    var showGamesArena by rememberSaveable { mutableStateOf(false) }

    var showTxSheet by remember { mutableStateOf(false) }
    var txSheetType by remember { mutableStateOf(TransactionType.EXPENSE) }
    var txSheetQrFocus by remember { mutableStateOf(false) }
    var txSheetInitialAmount by remember { mutableStateOf<Double?>(null) }
    var editingTransaction by remember { mutableStateOf<TransactionEntity?>(null) }
    var showQuickCalculator by remember { mutableStateOf(false) }

    LaunchedEffect(pendingWidgetAction) {
        if (pendingWidgetAction == BalanceSummaryWidget.ACTION_NEW_TRANSACTION) {
            showNotifications = false
            showAiAssistant = false
            showAnalyticsOverlay = false
            showWealthOverlay = false
            showProfileSwitcher = false
            showGamesArena = false
            activeTab = MainTab.DASHBOARD
            editingTransaction = null
            txSheetInitialAmount = null
            txSheetType = TransactionType.EXPENSE
            txSheetQrFocus = false
            showTxSheet = true
            onConsumeWidgetAction()
        }
    }

    if (showGamesArena) {
        BackHandler { showGamesArena = false }
        GamesArenaScreen(
            leaderboard = gameLeaderboard,
            playWallet = playWallet,
            walletRequests = playWalletRequests,
            walletLedger = playWalletLedger,
            cloudWalletSummary = cloudWalletSummary,
            cloudWalletLedger = cloudWalletLedger,
            paymentConfig = playPaymentConfig,
            tournamentTiers = tournamentTiers,
            gameBotConfigs = gameBotConfigs,
            externalTournaments = externalTournaments,
            cloudTournaments = cloudTournaments,
            myExternalEntries = myExternalEntries,
            allExternalEntries = allExternalEntries,
            joinedCloudEntries = joinedCloudEntries,
            inspectedCloudRoster = inspectedCloudRoster,
            tournamentLeaderboard = tournamentLeaderboard,
            currentUserId = prefs.currentUserId,
            broadcastNotifications = broadcastNotifications,
            liveSeatStatuses = liveSeatStatuses,
            matchmakingScanState = matchmakingScanState,
            onlineAuth = onlineAuth,
            activeOnlineRoom = activeOnlineRoom,
            activeRoomEmojiReactions = activeRoomEmojiReactions,
            recentOnlineRooms = recentOnlineRooms,
            selectedEntryFee = selectedEntryFee,
            lastSettlement = lastSettlement,
            playFeedbackMessage = playFeedback,
            isOnlineBusy = isOnlineBusy,
            onClearPlayFeedback = playEarnVm::clearFeedback,
            onClearSettlement = playEarnVm::clearSettlement,
            onClearScanState = playEarnVm::clearScanState,
            onRefreshLiveSeats = playEarnVm::refreshLiveSeatStatuses,
            onSelectTournamentFee = { fee -> playEarnVm.selectTournamentFee(fee) },
            onEnterTournamentMatch = playEarnVm::enterTournamentMatch,
            onStartSmartMatchmaking = playEarnVm::startSmartMatchmaking,
            onSettleTournamentMatch = playEarnVm::settleTournamentMatch,
            onJoinExternalTournament = playEarnVm::joinExternalTournament,
            onJoinHubTournament = playEarnVm::joinHubTournament,
            onInspectTournamentRoster = playEarnVm::inspectTournamentRoster,
            onTriggerPreMatchAlert = playEarnVm::triggerPreMatchRoomAlertIfDue,
            onSubmitDeposit = playEarnVm::submitDeposit,
            pipraPayConfig = pipraPayConfig,
            pipraPayUiState = pipraPayUiState,
            defaultPayerName = currentUser?.displayName ?: onlineAuth?.displayName.orEmpty(),
            defaultPayerContact = onlineAuth?.email.orEmpty(),
            onStartPipraPayDeposit = playEarnVm::startPipraPayDeposit,
            onPipraPayRedirectSuccess = playEarnVm::onPipraPayRedirectSuccess,
            onPipraPayCheckoutCancelled = playEarnVm::onPipraPayCheckoutCancelled,
            onVerifyPipraPayPayment = playEarnVm::verifyPipraPayPayment,
            onDismissPipraPayOverlay = playEarnVm::dismissPipraPayOverlay,
            onDiscardPendingPipraPay = playEarnVm::discardPendingPipraPaySession,
            onSubmitWithdraw = playEarnVm::submitWithdraw,
            onTransferTournamentToGame = playEarnVm::transferTournamentToGame,
            onPruneWalletHistory = playEarnVm::pruneExpiredWalletHistory,
            onBuyArmoryItem = playEarnVm::buyArmoryItem,
            onEquipArmoryItem = playEarnVm::equipArmoryItem,
            onConsumeSkill = playEarnVm::consumeSkill,
            customPlayerName = customPlayerName,
            onUseNameChangeCard = { newName -> playEarnVm.useNameChangeCard(newName) { _, _ -> } },
            onSaveCarHp = playEarnVm::saveCarHpPercent,
            onRepairCarWithCoins = playEarnVm::repairCarWithCoins,
            onConsumeVoiceSeconds = playEarnVm::consumeVoiceSeconds,
            onSendOnlineEmoji = playEarnVm::sendOnlineEmojiReaction,
            onSignInGoogleForOnline = { playEarnVm.signInWithGoogleForOnline(activity) },
            onSignOutOnline = playEarnVm::signOutOnlineAccount,
            onCreateOnlineRoom = playEarnVm::createOnlineRoom,
            onJoinOnlineRoom = playEarnVm::joinOnlineRoom,
            onQuickMatchOnline = playEarnVm::startQuickMatch,
            onReopenOnlineRoom = playEarnVm::reopenRoom,
            onSubmitOnlineMove = playEarnVm::submitOnlineMove,
            onLeaveOnlineRoom = playEarnVm::leaveOrForfeitActiveRoom,
            onRecordMatch = mainVm::recordGameMatch,
            onAwardMatchCoins = playEarnVm::awardMatchCompletionCoins,
            onAwardBonusGameCoins = playEarnVm::awardLiveGameCoins,
            onRecordLeaderboardPoints = { gid, outcome, score ->
                playEarnVm.recordCloudLeaderboardPoints(gid, outcome, score)
            },
            onResetLeaderboard = mainVm::resetGameLeaderboard,
            themeMode = prefs.themeMode,
            onThemeModeChange = mainVm::setThemeMode,
            securityAudit = playSecurityAudit,
            onShowSecurityDetails = playEarnVm::showSecurityRestrictionDetails,
            onBack = { showGamesArena = false }
        )
        return
    }

    if (showNotifications) {
        BackHandler { showNotifications = false }
        NotificationsScreen(
            notifications = notifications,
            onBack = { showNotifications = false },
            onMarkAllRead = mainVm::markAllNotificationsRead
        )
        return
    }

    if (showAiAssistant) {
        BackHandler { showAiAssistant = false }
        val pendingTasksCount = remember(taskItems) { taskItems.count { !it.isCompleted } }
        val profileSummary = remember(activeProfile, dashboardMetrics, deepAnalytics, pendingTasksCount, prefs.currencyCode) {
            "Profile: ${activeProfile?.name ?: "Personal"} | Currency: ${prefs.currencyCode} | " +
                "Balance: ${dashboardMetrics.totalBalance} | Monthly Income: ${dashboardMetrics.monthlyIncome} | " +
                "Monthly Expense: ${dashboardMetrics.monthlyExpense} | Savings Rate: ${dashboardMetrics.monthlySavingsRate.toInt()}% | " +
                "Health Score: ${deepAnalytics.financialHealthScore}/100 | Pending Tasks: $pendingTasksCount"
        }
        AiAssistantScreen(
            userId = prefs.currentUserId,
            providers = aiProviders,
            activeProvider = activeAiProvider,
            messages = aiChatMessages,
            busy = aiChatBusy,
            errorText = aiChatError,
            autoFailoverEnabled = prefs.aiAutoFailoverEnabled,
            profileContextSummary = profileSummary,
            onBack = { showAiAssistant = false },
            onToggleAutoFailover = mainVm::setAiAutoFailoverEnabled,
            onSelectProvider = mainVm::selectAiProvider,
            onSelectModel = mainVm::selectAiProviderModel,
            onSaveProvider = mainVm::saveAiProvider,
            onDeleteProvider = mainVm::deleteAiProvider,
            onSendMessage = mainVm::sendAiMessage,
            onClearChat = mainVm::clearAiConversation,
            onClearError = mainVm::clearAiChatError,
            onSaveReplyToNote = { replyText ->
                mainVm.saveKeepNote(
                    KeepNoteEntity(
                        ownerUserId = prefs.currentUserId,
                        title = "AI Note",
                        content = replyText,
                        tagsCsv = "AI"
                    )
                )
            },
            onNotify = mainVm::showMessage
        )
        return
    }

    if (showAnalyticsOverlay) {
        BackHandler { showAnalyticsOverlay = false }
        @OptIn(ExperimentalMaterial3Api::class)
        Scaffold(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            topBar = {
                TopAppBar(
                    title = { Text(strings.analytics, fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { showAnalyticsOverlay = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                        }
                    }
                )
            }
        ) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad)) {
                AnalyticsReportsScreen(
                    currencyCode = prefs.currencyCode,
                    deepAnalytics = deepAnalytics,
                    computeReport = mainVm::computeReport
                )
            }
        }
        return
    }

    if (showWealthOverlay) {
        BackHandler { showWealthOverlay = false }
        @OptIn(ExperimentalMaterial3Api::class)
        Scaffold(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            topBar = {
                TopAppBar(
                    title = { Text("${activeProfile?.name ?: "Personal"} • ${strings.navWealth}", fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { showWealthOverlay = false }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.cancel)
                        }
                    }
                )
            }
        ) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad)) {
                WealthHubScreen(
                    userId = prefs.currentUserId,
                    profileId = activeProfile?.id ?: prefs.activeProfileId,
                    currencyCode = prefs.currencyCode,
                    initialSection = wealthInitialSection,
                    accounts = accounts,
                    categories = categories,
                    transactions = transactions,
                    budgets = budgets,
                    savingsGoals = savingsGoals,
                    recurringRules = recurringRules,
                    loans = loans,
                    wishlist = wishlist,
                    investments = investments,
                    notes = notes,
                    onSaveAccount = mainVm::saveAccount,
                    onDeleteAccount = mainVm::deleteAccount,
                    onSaveCategory = mainVm::saveCategory,
                    onDeleteCategory = mainVm::deleteCategory,
                    onSaveBudget = mainVm::saveBudget,
                    onDeleteBudget = mainVm::deleteBudget,
                    onSaveGoal = mainVm::saveSavingsGoal,
                    onDepositGoal = mainVm::depositSavings,
                    onDeleteGoal = mainVm::deleteSavingsGoal,
                    onSaveRecurring = mainVm::saveRecurringRule,
                    onDeleteRecurring = mainVm::deleteRecurringRule,
                    onRunRecurringNow = mainVm::processDueRecurringNow,
                    onSaveLoan = mainVm::saveLoan,
                    onPayLoan = mainVm::payLoan,
                    onDeleteLoan = mainVm::deleteLoan,
                    onSaveWishlist = mainVm::saveWishlist,
                    onDeleteWishlist = mainVm::deleteWishlist,
                    onSaveInvestment = mainVm::saveInvestment,
                    onDeleteInvestment = mainVm::deleteInvestment,
                    onSaveNote = mainVm::saveNote,
                    onDeleteNote = mainVm::deleteNote
                )
            }
        }
        return
    }

    if (activeTab != MainTab.DASHBOARD) {
        BackHandler { activeTab = MainTab.DASHBOARD }
    }

    val navItems = listOf(
        Triple(MainTab.DASHBOARD, strings.navDashboard, Pair(Icons.Filled.Dashboard, Icons.Outlined.Dashboard)),
        Triple(MainTab.LEDGER, strings.navLedger, Pair(Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong)),
        Triple(MainTab.NOTES_TASKS, strings.navNotesTasks, Pair(Icons.Filled.NoteAlt, Icons.Outlined.NoteAlt)),
        Triple(MainTab.TOOLS, strings.navTools, Pair(Icons.Filled.Build, Icons.Outlined.Build)),
        Triple(MainTab.SETTINGS, strings.navSettings, Pair(Icons.Filled.Settings, Icons.Outlined.Settings))
    )

    val triggerSoftDelete: (TransactionEntity) -> Unit = { tx ->
        mainVm.softDeleteTransaction(tx.id)
        scope.launch {
            val res = snackbarHostState.showSnackbar(
                message = strings.transactionDeleted,
                actionLabel = strings.undo,
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                mainVm.restoreTransaction(tx.id)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (activeTab == MainTab.DASHBOARD || activeTab == MainTab.LEDGER) {
                    FloatingActionButton(
                        onClick = {
                            editingTransaction = null
                            txSheetInitialAmount = null
                            txSheetType = TransactionType.EXPENSE
                            txSheetQrFocus = false
                            showTxSheet = true
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_transaction")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = strings.addRecord)
                    }
                }
            },
            bottomBar = {
                if (!isWideScreen) {
                    Column {
                        HorizontalDivider(thickness = 1.dp, color = royal.borderSubtle)
                        NavigationBar(
                            containerColor = royal.bgSecondary,
                            contentColor = royal.textPrimary,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            navItems.forEach { (tab, label, icons) ->
                                val selected = activeTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeTab = tab },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = royal.primary,
                                        selectedTextColor = royal.primary,
                                        indicatorColor = royal.primarySoft,
                                        unselectedIconColor = royal.textMuted,
                                        unselectedTextColor = royal.textMuted
                                    ),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) icons.first else icons.second,
                                            contentDescription = label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isWideScreen) {
                    NavigationRail(
                        containerColor = royal.bgSecondary,
                        contentColor = royal.textPrimary,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        navItems.forEach { (tab, label, icons) ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = royal.primary,
                                    selectedTextColor = royal.primary,
                                    indicatorColor = royal.primarySoft,
                                    unselectedIconColor = royal.textMuted,
                                    unselectedTextColor = royal.textMuted
                                ),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        (fadeIn(animationSpec = tween(220)) + scaleIn(initialScale = 0.985f, animationSpec = tween(220))) togetherWith
                            fadeOut(animationSpec = tween(140))
                    },
                    label = "mainTabTransition",
                    modifier = Modifier.weight(1f).fillMaxSize()
                ) { currentTab ->
                    when (currentTab) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            user = currentUser,
                            activeProfile = activeProfile,
                            prefs = prefs,
                            metrics = dashboardMetrics,
                            accounts = accounts,
                            categories = categories,
                            recentTransactions = transactions,
                            unreadNotifications = notifications.count { !it.isRead },
                            deepAnalytics = deepAnalytics,
                            allProfilesNetWorth = allUserAccounts.sumOf { it.balance },
                            profileCount = profiles.size.coerceAtLeast(1),
                            playWallet = playWallet,
                            onOpenProfileSwitcher = { showProfileSwitcher = true },
                            onOpenAiAssistant = { showAiAssistant = true },
                            onOpenGamesArena = { showGamesArena = true },
                            onOpenAnalytics = { showAnalyticsOverlay = true },
                            onOpenWealthHub = {
                                wealthInitialSection = WealthSection.ACCOUNTS
                                showWealthOverlay = true
                            },
                            onQuickAdd = { type, qr ->
                                editingTransaction = null
                                txSheetInitialAmount = null
                                txSheetType = type
                                txSheetQrFocus = qr
                                showTxSheet = true
                            },
                            onOpenQuickCalculator = { showQuickCalculator = true },
                            onPayObligation = { ob ->
                                mainVm.payUpcomingObligation(ob, strings.save)
                            },
                            onEditTransaction = { tx ->
                                editingTransaction = tx
                                txSheetInitialAmount = null
                                txSheetType = tx.type
                                txSheetQrFocus = false
                                showTxSheet = true
                            },
                            onDuplicateTransaction = mainVm::duplicateTransaction,
                            onToggleFavorite = mainVm::toggleFavorite,
                            onDeleteTransaction = triggerSoftDelete,
                            onOpenNotifications = { showNotifications = true },
                            onOpenDriveBackup = { activeTab = MainTab.SETTINGS },
                            onOpenAllTransactions = { activeTab = MainTab.LEDGER },
                            onOpenBudgets = {
                                wealthInitialSection = WealthSection.BUDGETS
                                showWealthOverlay = true
                            },
                            onThemeChange = mainVm::setThemeMode
                        )

                        MainTab.LEDGER -> TransactionsScreen(
                            transactions = transactions,
                            trashTransactions = trashTransactions,
                            categories = categories,
                            accounts = accounts,
                            currencyCode = prefs.currencyCode,
                            onEditTransaction = { tx ->
                                editingTransaction = tx
                                txSheetInitialAmount = null
                                txSheetType = tx.type
                                txSheetQrFocus = false
                                showTxSheet = true
                            },
                            onDuplicateTransaction = mainVm::duplicateTransaction,
                            onToggleFavorite = mainVm::toggleFavorite,
                            onDeleteTransaction = triggerSoftDelete,
                            onRestoreFromTrash = mainVm::restoreTransaction,
                            onPermanentDelete = mainVm::permanentDeleteTransaction
                        )

                        MainTab.NOTES_TASKS -> NotesAndTasksScreen(
                            userId = prefs.currentUserId,
                            activeNotes = keepNotes,
                            archivedNotes = archivedKeepNotes,
                            trashedNotes = trashedKeepNotes,
                            tasks = taskItems,
                            taskLists = taskLists,
                            reminders = allReminders,
                            pinEnabled = prefs.pinEnabled,
                            biometricEnabled = prefs.biometricEnabled,
                            taskAlertSoundPath = prefs.taskAlertSoundPath,
                            taskAlertSoundName = prefs.taskAlertSoundName,
                            onPickCustomAlertSound = { uri ->
                                val isBn = prefs.language == AppLanguage.BANGLA
                                mainVm.pickCustomTaskAlertSound(
                                    uri = uri,
                                    successPrefix = if (isBn) "অ্যালার্ট সাউন্ড সেট হয়েছে" else "Alert sound updated",
                                    failMsg = if (isBn) "অডিও ফাইলটি সাপোর্টেড নয়" else "Unsupported audio file selected"
                                )
                            },
                            onResetAlertSoundToDefault = {
                                val isBn = prefs.language == AppLanguage.BANGLA
                                mainVm.resetTaskAlertSoundToDefault(
                                    if (isBn) "ডিফল্ট অ্যালার্ট সাউন্ড চালু করা হয়েছে" else "Default alert sound restored"
                                )
                            },
                            onEvaluateDueReminders = mainVm::evaluateDueRemindersNow,
                            onVerifyPin = mainVm::checkPinMatch,
                            observeNoteVersions = mainVm::observeNoteVersions,
                            onRunNoteAiAction = mainVm::runNoteAiAction,
                            onCreateTasksFromAi = mainVm::createTasksBatchFromAi,
                            onSaveNote = mainVm::saveKeepNote,
                            onRestoreNoteVersion = mainVm::restoreNoteVersion,
                            onBulkUpdateNotes = mainVm::bulkUpdateNotes,
                            onDeleteNoteForever = mainVm::deleteKeepNotePermanently,
                            onSaveTaskList = mainVm::saveTaskList,
                            onDeleteTaskList = mainVm::deleteTaskList,
                            onSaveTask = mainVm::saveTaskItem,
                            onToggleTaskCompleted = mainVm::toggleTaskCompleted,
                            onReorderTasks = mainVm::reorderTasks,
                            onDeleteTask = mainVm::deleteTaskItem,
                            onSaveReminder = mainVm::saveItemReminder,
                            onSnoozeReminder = mainVm::snoozeReminder,
                            onRescheduleReminder1Day = mainVm::rescheduleReminder1Day,
                            onDismissReminder = mainVm::dismissReminder,
                            onDeleteReminder = mainVm::deleteItemReminder
                        )

                        MainTab.TOOLS -> SmartToolsScreen(
                            userId = prefs.currentUserId,
                            quickTodos = quickTodos,
                            onSaveQuickTodo = mainVm::saveQuickTodo,
                            onDeleteQuickTodo = mainVm::deleteQuickTodo,
                            onOpenAiAssistant = { showAiAssistant = true },
                            onOpenGamesArena = { showGamesArena = true },
                            onSaveToNote = { noteTitle, noteContent ->
                                mainVm.saveKeepNote(
                                    KeepNoteEntity(
                                        ownerUserId = prefs.currentUserId,
                                        title = noteTitle,
                                        content = noteContent,
                                        tagsCsv = "SmartTool"
                                    )
                                )
                            },
                            onNotify = mainVm::showMessage
                        )

                        MainTab.SETTINGS -> BackupSettingsScreen(
                            prefs = prefs,
                            activeProfileName = activeProfile?.name ?: "Personal",
                            driveBusy = driveBusy,
                            backupProgress = backupProgress,
                            driveBackups = driveBackups,
                            driveHistoryLoading = driveHistoryLoading,
                            driveDiagnostics = driveDiagnostics,
                            hasActiveEncryptionPassphrase = hasActiveEncryptionPassphrase,
                            biometricAvailable = biometricAvailable,
                            onConnectGmailDrive = { mainVm.connectGmailDrive(activity, strings.connectedGmail, switchAccount = false) },
                            onReconnectGmailDrive = { mainVm.reconnectGoogleDrive(activity, strings.connectedGmail) },
                            onSwitchGmailDrive = { mainVm.connectGmailDrive(activity, strings.connectedGmail, switchAccount = true) },
                            onDisconnectGmailDrive = { mainVm.disconnectGmailDrive(strings.driveDisconnectedMsg) },
                            onConnectGmailVault = { email, pass -> mainVm.connectGmailWithEmailVault(email, pass, strings.connectedGmail) },
                            onBackupNowToDrive = { mainVm.backupNowToDrive(activity, strings.driveBackupSuccess, forceDirectDriveOAuth = false) },
                            onRestoreFromDrive = { mainVm.restoreFromDrive(activity, strings.driveRestoreSuccess, previewFirst = true, forceDirectDriveOAuth = false) },
                            onRefreshDriveHistory = { mainVm.refreshDriveBackupHistory(activity, interactive = true) },
                            onInspectDriveBackup = { item -> mainVm.inspectSelectedDriveBackup(activity, item) },
                            onDeleteDriveBackup = { item -> mainVm.deleteDriveBackup(activity, item) },
                            onDirectDriveOAuthSync = { mainVm.backupNowToDrive(activity, strings.driveBackupSuccess, forceDirectDriveOAuth = true) },
                            onToggleAutoBackupOnChange = mainVm::setAutoBackupOnNewData,
                            onToggleDailyAutoBackup = mainVm::setDailyAutoBackup,
                            onScheduleChange = mainVm::setBackupSchedule,
                            onRetentionCountChange = mainVm::setBackupRetentionCount,
                            onConfigureEncryption = mainVm::configureBackupEncryption,
                            onUnlockEncryptionPassphrase = mainVm::unlockSessionBackupPassphrase,
                            onRunDiagnostics = mainVm::runDriveDiagnostics,
                            onDismissDiagnostics = mainVm::dismissDriveDiagnostics,
                            onRestoreDefaultBackupSettings = {
                                mainVm.restoreDefaultBackupSettings("Backup settings restored to defaults.")
                            },
                            onExportFormat = { uri, fmt -> mainVm.exportToUri(uri, fmt, strings.exportSuccess) },
                            onRestoreJsonUri = { uri -> mainVm.restoreFromJsonUri(uri, strings.driveRestoreSuccess) },
                            onLanguageChange = mainVm::setLanguage,
                            onThemeChange = mainVm::setThemeMode,
                            onCurrencyChange = mainVm::setCurrencyCode,
                            onSetPin = mainVm::setPin,
                            onToggleBiometric = mainVm::setBiometricEnabled,
                            onNotificationSettingsChange = mainVm::setNotificationSettings,
                            onNotificationPermissionDenied = { mainVm.showMessage(strings.notificationPermissionDenied) },
                            onChangePassword = { cur, newPass ->
                                mainVm.changePassword(cur, newPass, strings.passwordUpdatedSuccess, strings.invalidCredentials)
                            },
                            onResetAllData = { secret, onResult ->
                                mainVm.verifyAndResetUserData(secret, strings.resetSuccessMsg, onResult)
                            },
                            onLogout = mainVm::logout
                        )
                    }
                }
            }
        }
    }

    if (showProfileSwitcher) {
        ProfileSwitcherSheet(
            profiles = profiles,
            activeProfileId = activeProfile?.id ?: prefs.activeProfileId,
            allUserAccounts = allUserAccounts,
            allUserTransactions = allUserTransactions,
            currencyCode = prefs.currencyCode,
            themeMode = prefs.themeMode,
            isBn = prefs.language == AppLanguage.BANGLA,
            onThemeChange = mainVm::setThemeMode,
            onSelectProfile = mainVm::switchProfile,
            onCreateProfile = { name, iconKey, colorHex, desc ->
                mainVm.createProfile(name, iconKey, colorHex, desc, strings.profileCreatedMsg)
            },
            onUpdateProfile = mainVm::updateProfile,
            onDeleteProfile = mainVm::deleteProfile,
            onDismiss = { showProfileSwitcher = false }
        )
    }

    if (showQuickCalculator) {
        QuickCalculatorSheet(
            activeCurrencyCode = prefs.currencyCode,
            onDismiss = { showQuickCalculator = false },
            onUseAmountForTransaction = { calcAmount, txType ->
                showQuickCalculator = false
                editingTransaction = null
                txSheetInitialAmount = calcAmount
                txSheetType = txType
                txSheetQrFocus = false
                showTxSheet = true
            }
        )
    }

    if (showTxSheet) {
        TransactionFormSheet(
            userId = prefs.currentUserId,
            profileId = activeProfile?.id ?: prefs.activeProfileId,
            initialType = txSheetType,
            initialQrFocus = txSheetQrFocus,
            editingTransaction = editingTransaction,
            initialAmount = txSheetInitialAmount,
            accounts = accounts,
            categories = categories,
            onDismiss = { showTxSheet = false },
            onSave = { tx ->
                mainVm.saveTransaction(tx)
                showTxSheet = false
            }
        )
    }
}

@Composable
private fun RestoreBackupPreviewDialog(
    preview: DriveBackupPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val snap = preview.snapshot
    val ownerName = snap.ownerUserId?.let { id -> snap.users.firstOrNull { it.id == id }?.displayName }
        ?: snap.users.lastOrNull()?.displayName
        ?: "Smart User"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.driveBackupFoundTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                preview.email?.let {
                    Text("${strings.connectedGmail}: $it", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                if (preview.fileName.isNotBlank()) {
                    Text(
                        text = "File: ${preview.fileName} (${BackupProgressTracker.formatBytes(preview.sizeBytes)})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    "${strings.lastBackupLabel}: ${DateTimeUtil.formatDateTime(snap.exportedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val integrityLine = buildString {
                    append(if (preview.checksumVerified) "SHA-256 Verified" else "Legacy JSON")
                    if (preview.sha256Short.isNotBlank()) append(" (${preview.sha256Short})")
                    if (preview.encrypted) append(" • AES-256-GCM")
                }
                Text(
                    text = integrityLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text("${strings.displayName}: $ownerName", style = MaterialTheme.typography.bodyMedium)
                Text("Profiles: ${snap.financeProfiles.size.coerceAtLeast(1)} • ${strings.accounts}: ${snap.accounts.size}", style = MaterialTheme.typography.bodyMedium)
                Text("${strings.transactions}: ${snap.transactions.size} • Budgets: ${snap.budgets.size}", style = MaterialTheme.typography.bodyMedium)
                Text("${strings.keepNotesTab}: ${snap.keepNotes.size} • ${strings.goodTasksTab}: ${snap.taskItems.size}", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "A local safety snapshot is saved automatically before restoring. Game wallets and security credentials are safely preserved.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_drive_restore_button")
            ) {
                Text(strings.restoreNowAndLogin)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}

@Composable
private fun EncryptedRestorePassphraseDialog(
    prompt: EncryptedRestorePrompt,
    busy: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    var passphrase by remember(prompt.fileId) { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Decrypt Backup Archive", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "This backup (${prompt.fileName}) is encrypted with AES-256-GCM. Enter your backup passphrase to preview and restore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text("Backup Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    isError = prompt.errorMessage.isNotBlank(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_passphrase_input")
                )
                if (prompt.errorMessage.isNotBlank()) {
                    Text(
                        text = prompt.errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && passphrase.isNotBlank(),
                onClick = { onSubmit(passphrase) },
                modifier = Modifier.testTag("submit_restore_passphrase_button")
            ) {
                Text("Decrypt")
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(strings.cancel)
            }
        }
    )
}
