package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.backup.BackupProgressState
import com.example.data.backup.BackupScheduleFrequency
import com.example.data.backup.DriveBackupHistoryItem
import com.example.data.backup.DriveConnectionDiagnostics
import com.example.data.local.UserPreferencesState
import com.example.domain.CurrencyUtil
import com.example.domain.DateTimeUtil
import com.example.i18n.AppLanguage
import com.example.i18n.LocalStrings
import com.example.ui.components.LedgerCard
import com.example.ui.components.RoyalThemeModeSelector
import com.example.ui.theme.LocalMidnightRoyalColors
import com.example.ui.theme.ThemeMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupSettingsScreen(
    prefs: UserPreferencesState,
    activeProfileName: String = "Personal",
    driveBusy: Boolean,
    backupProgress: BackupProgressState = BackupProgressState(),
    driveBackups: List<DriveBackupHistoryItem> = emptyList(),
    driveHistoryLoading: Boolean = false,
    driveDiagnostics: DriveConnectionDiagnostics? = null,
    hasActiveEncryptionPassphrase: Boolean = false,
    biometricAvailable: Boolean,
    onConnectGmailDrive: () -> Unit,
    onReconnectGmailDrive: () -> Unit = onConnectGmailDrive,
    onSwitchGmailDrive: () -> Unit,
    onDisconnectGmailDrive: () -> Unit,
    onConnectGmailVault: (String, String) -> Unit = { _, _ -> },
    onBackupNowToDrive: () -> Unit,
    onRestoreFromDrive: () -> Unit,
    onRefreshDriveHistory: () -> Unit = {},
    onInspectDriveBackup: (DriveBackupHistoryItem) -> Unit = {},
    onDeleteDriveBackup: (DriveBackupHistoryItem) -> Unit = {},
    onDirectDriveOAuthSync: () -> Unit = {},
    onToggleAutoBackupOnChange: (Boolean) -> Unit,
    onToggleDailyAutoBackup: (Boolean) -> Unit,
    onScheduleChange: (BackupScheduleFrequency) -> Unit = { freq ->
        onToggleDailyAutoBackup(freq != BackupScheduleFrequency.OFF)
    },
    onRetentionCountChange: (Int) -> Unit = {},
    onConfigureEncryption: (enabled: Boolean, passphrase: String, hint: String) -> Unit = { _, _, _ -> },
    onUnlockEncryptionPassphrase: (String) -> Unit = {},
    onRunDiagnostics: () -> Unit = {},
    onDismissDiagnostics: () -> Unit = {},
    onRestoreDefaultBackupSettings: () -> Unit = {},
    onExportFormat: (android.net.Uri, String) -> Unit,
    onRestoreJsonUri: (android.net.Uri) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onSetPin: (Boolean, String) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onNotificationSettingsChange: (Boolean?, Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onNotificationPermissionDenied: () -> Unit,
    onChangePassword: (String, String) -> Unit,
    onResetAllData: (secret: String, onResult: (Boolean) -> Unit) -> Unit,
    onLogout: () -> Unit
) {
    val strings = LocalStrings.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showExportsExpanded by remember { mutableStateOf(false) }
    var showNotificationsExpanded by remember { mutableStateOf(false) }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { onExportFormat(it, "JSON") } }

    val csvExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let { onExportFormat(it, "CSV") } }

    val xlsExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.ms-excel")
    ) { uri -> uri?.let { onExportFormat(it, "XLS") } }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> uri?.let { onExportFormat(it, "PDF") } }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { onRestoreJsonUri(it) } }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        onNotificationSettingsChange(granted, null, null, null, null)
        if (!granted) {
            onNotificationPermissionDenied()
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = strings.settings,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            // Real Google Drive Automatic Backup, Live Progress, History & Safe Recovery
            item {
                GoogleDriveBackupSection(
                    prefs = prefs,
                    driveBusy = driveBusy,
                    backupProgress = backupProgress,
                    driveBackups = driveBackups,
                    driveHistoryLoading = driveHistoryLoading,
                    driveDiagnostics = driveDiagnostics,
                    hasActiveEncryptionPassphrase = hasActiveEncryptionPassphrase,
                    onConnectGmailDrive = onConnectGmailDrive,
                    onReconnectGmailDrive = onReconnectGmailDrive,
                    onSwitchGmailDrive = onSwitchGmailDrive,
                    onDisconnectGmailDrive = onDisconnectGmailDrive,
                    onBackupNowToDrive = onBackupNowToDrive,
                    onRestoreFromDrive = onRestoreFromDrive,
                    onRefreshDriveHistory = onRefreshDriveHistory,
                    onInspectDriveBackup = onInspectDriveBackup,
                    onDeleteDriveBackup = onDeleteDriveBackup,
                    onToggleAutoBackupOnChange = onToggleAutoBackupOnChange,
                    onScheduleChange = onScheduleChange,
                    onRetentionCountChange = onRetentionCountChange,
                    onConfigureEncryption = onConfigureEncryption,
                    onUnlockEncryptionPassphrase = onUnlockEncryptionPassphrase,
                    onRunDiagnostics = onRunDiagnostics,
                    onDismissDiagnostics = onDismissDiagnostics,
                    onRestoreDefaultBackupSettings = onRestoreDefaultBackupSettings,
                    onSaveViaDriveApp = { jsonExportLauncher.launch("FynPlayPro_Backup.fpb") },
                    onRestoreViaDriveApp = { jsonImportLauncher.launch(arrayOf("application/json", "application/octet-stream", "*/*")) },
                    onConnectGmailVault = onConnectGmailVault
                )
            }

            // Local Exports & File Recovery (Collapsible to keep Settings uncluttered)
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showExportsExpanded = !showExportsExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(strings.exportFormats, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (prefs.language == AppLanguage.BANGLA) "JSON, CSV, Excel, PDF ও লোকাল রিকভারি" else "JSON, CSV, Excel, PDF & File Recovery",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = { showExportsExpanded = !showExportsExpanded }) {
                            Icon(
                                imageVector = if (showExportsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null
                            )
                        }
                    }
                    AnimatedVisibility(visible = showExportsExpanded) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = { jsonExportLauncher.launch("SmartFinance_Backup.json") }) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.exportJson)
                                }
                                OutlinedButton(onClick = { csvExportLauncher.launch("SmartFinance_Ledger.csv") }) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.exportCsv)
                                }
                                OutlinedButton(onClick = { xlsExportLauncher.launch("SmartFinance_Ledger.xls") }) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.exportExcel)
                                }
                                OutlinedButton(onClick = { pdfExportLauncher.launch("SmartFinance_Report.pdf") }) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.exportPdf)
                                }
                                OutlinedButton(onClick = { jsonImportLauncher.launch(arrayOf("application/json", "*/*")) }) {
                                    Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(strings.restoreLocalJson)
                                }
                            }
                        }
                    }
                }
            }

            // Language, Theme & Currency
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = prefs.language == lang,
                                onClick = { onLanguageChange(lang) },
                                label = { Text(lang.flagLabel) },
                                modifier = Modifier.testTag("lang_chip_${lang.code}")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    val royal = LocalMidnightRoyalColors.current
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Palette, contentDescription = null, tint = royal.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(strings.themeMode, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (prefs.language == AppLanguage.BANGLA) "মিডনাইট রয়্যাল (ডার্ক) ও রয়্যাল ক্লাউড (লাইট)" else "Midnight Royal (Dark) & Royal Cloud (Light)",
                                style = MaterialTheme.typography.labelSmall,
                                color = royal.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    RoyalThemeModeSelector(
                        currentMode = prefs.themeMode,
                        onSelectMode = onThemeChange,
                        isBn = prefs.language == AppLanguage.BANGLA
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(strings.currencyLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CurrencyUtil.supportedCurrencies.forEach { cur ->
                            FilterChip(
                                selected = prefs.currencyCode == cur.code,
                                onClick = { onCurrencyChange(cur.code) },
                                label = { Text("${cur.symbol} ${cur.code}") }
                            )
                        }
                    }
                }
            }

            // Security & App Lock
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(strings.securityLock, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsSwitchRow(
                        label = strings.pinLock,
                        checked = prefs.pinEnabled,
                        onCheckedChange = { enable ->
                            if (enable) showPinDialog = true else onSetPin(false, "")
                        }
                    )
                    if (prefs.pinEnabled) {
                        TextButton(onClick = { showPinDialog = true }) {
                            Text(strings.setPin)
                        }
                    }
                    SettingsSwitchRow(
                        label = if (biometricAvailable) strings.biometricUnlock else "${strings.biometricUnlock} (${strings.biometricNotAvailable})",
                        checked = prefs.biometricEnabled,
                        enabled = biometricAvailable,
                        onCheckedChange = onToggleBiometric
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showPasswordDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.changePassword)
                    }
                }
            }

            // Notifications Preferences (Clean main toggle + collapsible breakdown)
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showNotificationsExpanded = !showNotificationsExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(strings.notifications, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { showNotificationsExpanded = !showNotificationsExpanded }) {
                            Icon(
                                imageVector = if (showNotificationsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = null
                            )
                        }
                    }
                    SettingsSwitchRow(
                        label = strings.notifications,
                        checked = prefs.notificationsEnabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onNotificationSettingsChange(enable, null, null, null, null)
                            }
                        }
                    )
                    AnimatedVisibility(visible = showNotificationsExpanded) {
                        Column {
                            SettingsSwitchRow(
                                label = strings.budgetWarningsToggle,
                                checked = prefs.budgetWarningsEnabled,
                                enabled = prefs.notificationsEnabled,
                                onCheckedChange = { onNotificationSettingsChange(null, it, null, null, null) }
                            )
                            SettingsSwitchRow(
                                label = strings.savingsRemindersToggle,
                                checked = prefs.savingsRemindersEnabled,
                                enabled = prefs.notificationsEnabled,
                                onCheckedChange = { onNotificationSettingsChange(null, null, it, null, null) }
                            )
                            SettingsSwitchRow(
                                label = strings.monthlyReportReminderToggle,
                                checked = prefs.monthlyReportReminderEnabled,
                                enabled = prefs.notificationsEnabled,
                                onCheckedChange = { onNotificationSettingsChange(null, null, null, it, null) }
                            )
                            SettingsSwitchRow(
                                label = strings.billRemindersToggle,
                                checked = prefs.billRemindersEnabled,
                                enabled = prefs.notificationsEnabled,
                                onCheckedChange = { onNotificationSettingsChange(null, null, null, null, it) }
                            )
                        }
                    }
                }
            }

            // Developer / Creator Profile Section (MD Jim)
            item {
                DeveloperProfileSettingsCard(language = prefs.language)
            }

            // Professional About FynPlay Pro, Privacy Policy, Terms & Data Safety
            item {
                AboutFynPlayPoliciesCard(language = prefs.language)
            }

            // Reset & Logout
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { showResetDialog = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("reset_all_data_button")
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset: $activeProfileName", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = onLogout,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.logout)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showPinDialog) {
        var pinText by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(strings.setPin) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = pinText,
                        onValueChange = {
                            if (it.length <= 6) {
                                pinText = it.filter(Char::isDigit)
                                pinError = null
                            }
                        },
                        label = { Text(strings.enter4DigitPin) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation(),
                        isError = pinError != null,
                        singleLine = true
                    )
                    pinError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (pinText.length in 4..6) {
                        onSetPin(true, pinText)
                        showPinDialog = false
                    } else {
                        pinError = strings.pinLengthError
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showPasswordDialog) {
        var cur by remember { mutableStateOf("") }
        var newPass by remember { mutableStateOf("") }
        var passError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text(strings.changePassword) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cur,
                        onValueChange = { cur = it; passError = null },
                        label = { Text(strings.currentPassword) },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = passError != null,
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newPass,
                        onValueChange = { newPass = it; passError = null },
                        label = { Text(strings.newPassword) },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = passError != null,
                        singleLine = true
                    )
                    passError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (cur.isNotBlank() && newPass.isNotBlank()) {
                        onChangePassword(cur, newPass)
                        showPasswordDialog = false
                    } else {
                        passError = strings.passwordEmptyError
                    }
                }) { Text(strings.save) }
            },
            dismissButton = { TextButton(onClick = { showPasswordDialog = false }) { Text(strings.cancel) } }
        )
    }

    if (showResetDialog) {
        var secretInput by remember { mutableStateOf("") }
        var resetError by remember { mutableStateOf<String?>(null) }
        var resetBusy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!resetBusy) showResetDialog = false },
            title = { Text("Reset \"$activeProfileName\" Data", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Only the active profile \"$activeProfileName\" will be reset (balances zeroed & its transactions/budgets/goals/loans cleared). All other profiles, Keep Notes, Tasks & AI Providers stay completely safe, and Google Drive / Cloud Vault will immediately update.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                    OutlinedTextField(
                        value = secretInput,
                        onValueChange = {
                            secretInput = it
                            resetError = null
                        },
                        label = { Text(strings.resetVerifyLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = resetError != null,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reset_secret_input")
                    )
                    resetError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("reset_secret_error")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !resetBusy && secretInput.isNotBlank(),
                    onClick = {
                        resetBusy = true
                        resetError = null
                        onResetAllData(secretInput) { ok ->
                            resetBusy = false
                            if (ok) {
                                showResetDialog = false
                            } else {
                                resetError = strings.resetVerifyError
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_reset_button")
                ) {
                    if (resetBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        Text(strings.resetConfirmAction)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !resetBusy,
                    onClick = { showResetDialog = false }
                ) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

private enum class PolicyDialogType {
    ABOUT,
    PRIVACY,
    TERMS,
    DATA_SAFETY
}

@Composable
private fun AboutFynPlayPoliciesCard(language: AppLanguage) {
    val isBn = language == AppLanguage.BANGLA
    val royal = LocalMidnightRoyalColors.current
    var activeDialog by remember { mutableStateOf<PolicyDialogType?>(null) }

    LedgerCard(modifier = Modifier.fillMaxWidth().testTag("about_policies_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = royal.gold)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isBn) "FynPlay Pro — অ্যাপ তথ্য ও নীতিমালা" else "FynPlay Pro — About & Legal Policies",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Offline-First + Cloud Vault",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))

        PolicyMenuRow(
            icon = Icons.Default.Info,
            title = if (isBn) "অ্যাপ সম্পর্কে (About FynPlay Pro)" else "About FynPlay Pro",
            subtitle = if (isBn) "ভার্সন, সিকিউরিটি আর্কিটেকচার ও গেম-ফিন্যান্স স্যুট" else "Release details, offline ledger engine & 9-game arena",
            testTag = "policy_row_about",
            onClick = { activeDialog = PolicyDialogType.ABOUT }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        PolicyMenuRow(
            icon = Icons.Default.PrivacyTip,
            title = if (isBn) "গোপনীয়তা নীতি (Privacy Policy)" else "Privacy Policy",
            subtitle = if (isBn) "আপনার আর্থিক হিসাব, প্রোফাইল আইসোলেশন ও ক্লাউড ডেটা সুরক্ষা" else "How financial records, profile isolation & cloud backups are protected",
            testTag = "policy_row_privacy",
            onClick = { activeDialog = PolicyDialogType.PRIVACY }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        PolicyMenuRow(
            icon = Icons.Default.Gavel,
            title = if (isBn) "ব্যবহারের শর্তাবলি (Terms of Service)" else "Terms of Service & Fair Play",
            subtitle = if (isBn) "টুর্নামেন্ট, অনলাইন মাল্টিপ্লেয়ার ও ওয়ালেট নিয়মাবলি" else "Usage guidelines, tournament fair play & online room conduct",
            testTag = "policy_row_terms",
            onClick = { activeDialog = PolicyDialogType.TERMS }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        PolicyMenuRow(
            icon = Icons.Default.VerifiedUser,
            title = if (isBn) "অফলাইন ডেটা নিরাপত্তা ও অনুমতি" else "Offline Data Safety & Permissions",
            subtitle = if (isBn) "জিরো-পারমিশন স্টোরেজ, PBKDF2 এনক্রিপশন ও ব্যাকআপ নিয়ন্ত্রণ" else "On-device Room storage, encryption & least-privilege permissions",
            testTag = "policy_row_data_safety",
            onClick = { activeDialog = PolicyDialogType.DATA_SAFETY }
        )
    }

    activeDialog?.let { dialogType ->
        val (title, body) = when (dialogType) {
            PolicyDialogType.ABOUT -> if (isBn) {
                "FynPlay Pro" to
                    "সংস্করণ: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})\n" +
                    "প্ল্যাটফর্ম: Android Jetpack Compose + Material 3\n\n" +
                    "FynPlay Pro একটি সম্পূর্ণ অফলাইন-ফার্স্ট ব্যক্তিগত ও ব্যবসা হিসাব-নিকাশ এবং প্রিমিয়াম গেমিং প্ল্যাটফর্ম।\n\n" +
                    "• আলাদা প্রোফাইল ভিত্তিক হিসাব (Personal, Business, Family) — কোনো প্রোফাইলের ডেটা অন্য প্রোফাইলের সাথে মিশে না।\n" +
                    "• অফলাইন নোটস, টাস্ক ও কাস্টম অ্যালার্ট সাউন্ড রিমাইন্ডার।\n" +
                    "• ৯টি প্রিমিয়াম গেম: Ludo, Sholo Guti, Crown Conquest 3D, Carrom 3D, 8-Ball Pool, Crown Connect Four, Chess, Fruit Slash 3D এবং WarLand 3D।\n" +
                    "• রিয়েল-টাইম অনলাইন মাল্টিপ্লেয়ার, Play With Friends এবং স্বয়ংক্রিয় Cloud Vault + Google Drive ব্যাকআপ।"
            } else {
                "About FynPlay Pro" to
                    "Version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})\n" +
                    "Architecture: Offline-First Room Ledger + Cloud Vault Sync\n\n" +
                    "FynPlay Pro combines multi-profile personal & business accounting, smart reminders, and a 9-game royal arena in one secure Android suite.\n\n" +
                    "• Strict Per-Profile Ledger Isolation (Personal, Business, Family) with zero cross-profile mixing.\n" +
                    "• Offline Notes, Tasks & custom alert tone reminders.\n" +
                    "• 9 Built-in Games: Ludo, Sholo Guti, Crown Conquest 3D, Carrom 3D, 8-Ball Pool, Crown Connect Four, Chess, Fruit Slash 3D, and WarLand 3D.\n" +
                    "• Live Online Multiplayer, Private Friend Rooms, and automatic Cloud Vault + Google Drive backups."
            }

            PolicyDialogType.PRIVACY -> if (isBn) {
                "গোপনীয়তা নীতি (Privacy Policy)" to
                    "১. লোকাল-ফার্স্ট মালিকানা: আপনার সব আয়-ব্যয়, অ্যাকাউন্ট, বাজেট, ঋণ, নোটস ও টাস্ক প্রথমেই আপনার নিজের ডিভাইসে নিরাপদভাবে সংরক্ষিত থাকে।\n\n" +
                    "২. প্রোফাইল বিচ্ছিন্নতা: প্রতিটি ফিন্যান্স প্রোফাইলের ডেটা আলাদা profileId দ্বারা পৃথক থাকে এবং এক প্রোফাইল রিসেট করলে অন্য প্রোফাইল অক্ষত থাকে।\n\n" +
                    "৩. ক্লাউড ব্যাকআপ ও গুগল ড্রাইভ: আপনি অনুমতি দিলেই কেবল আপনার নিজের Google অ্যাকাউন্টের অ্যাপ-ডেটা ফোল্ডার অথবা ব্যক্তিগত Firebase Cloud Vault-এ ব্যাকআপ সিঙ্ক হয়। আমরা আপনার ব্যক্তিগত হিসাব কোনো তৃতীয় পক্ষের কাছে বিক্রি বা শেয়ার করি না।\n\n" +
                    "৪. ডেটা মুছে ফেলার অধিকার: আপনি যেকোনো সময় Settings থেকে প্রোফাইল ডেটা রিসেট, Google Drive ডিসকানেক্ট বা লোকাল JSON এক্সপোর্ট করতে পারবেন।"
            } else {
                "Privacy Policy" to
                    "1. Local-First Ownership: Your transactions, accounts, budgets, loans, notes, and tasks are stored locally on your device first and work 100% offline.\n\n" +
                    "2. Strict Profile Isolation: Each finance profile is segregated by a dedicated profile ID so records never mix across profiles, and resetting one profile leaves others intact.\n\n" +
                    "3. Optional Cloud Sync: Cloud Vault (Firebase Firestore) and Google Drive backups run only when you explicitly sign in and enable backup. Your private ledger is scoped exclusively to your authenticated user ID and is never sold or shared with third-party advertisers.\n\n" +
                    "4. Full User Control: You can export JSON/CSV/PDF copies, disconnect cloud sync, or wipe individual profile data at any time from Backup & Settings."
            }

            PolicyDialogType.TERMS -> if (isBn) {
                "ব্যবহারের শর্তাবলি ও ফেয়ার প্লে" to
                    "১. আর্থিক রেকর্ড দায়বদ্ধতা: FynPlay Pro ব্যক্তিগত ও ক্ষুদ্র ব্যবসার হিসাব রাখার টুল; ট্যাক্স বা আইনি অডিটের জন্য অনুগ্রহ করে নিয়মিত PDF/CSV/JSON ব্যাকআপ সংরক্ষণ করুন।\n\n" +
                    "২. গেম এরিনা ও ফেয়ার প্লে: অনলাইন মাল্টিপ্লেয়ার ও Play With Friends রুমে সার্ভার-যাচাইকৃত টার্ন নিয়ম কার্যকর থাকে। ইচ্ছাকৃত ডিসকানেক্ট বা অসৎ উপায় অবলম্বন করলে ম্যাচ ফরফিট হিসেবে গণ্য হতে পারে।\n\n" +
                    "৩. ওয়ালেট ও টুর্নামেন্ট: ইন-অ্যাপ গেম কয়েন ও টুর্নামেন্ট এন্ট্রি নিয়মাবলি অ্যাপের টুর্নামেন্ট নীতিমালা অনুযায়ী পরিচালিত হয়।\n\n" +
                    "৪. নিরাপত্তা: অ্যাপ লক (PIN/Biometric) এবং শক্তিশালী পাসওয়ার্ড ব্যবহার করে আপনার ডিভাইসের ডেটা সুরক্ষিত রাখুন।"
            } else {
                "Terms of Service & Fair Play" to
                    "1. Financial Recordkeeping: FynPlay Pro is a personal and small-business ledger tool. Keep periodic JSON/CSV/PDF exports for official tax or auditing purposes.\n\n" +
                    "2. Online Arena & Fair Play: Multiplayer and Play With Friends matches enforce authenticated turn-order rules via Firestore Security Rules. Intentional abandonment during an active room counts as a forfeit.\n\n" +
                    "3. Tournaments & Wallet: In-app game coins and tournament entries are governed by posted match rules and admin verification.\n\n" +
                    "4. Account Security: Protect your device with the built-in App PIN or Biometric Lock and keep your backup credentials private."
            }

            PolicyDialogType.DATA_SAFETY -> if (isBn) {
                "অফলাইন ডেটা নিরাপত্তা ও অনুমতি" to
                    "• পাসওয়ার্ড ও PIN সুরক্ষা: PBKDF2-HMAC-SHA256 (১,২০,০০০ ইটারেশন) সল্টেড হ্যাশিং ব্যবহৃত হয়।\n" +
                    "• অফলাইন-প্রথম স্থায়িত্ব: ইন্টারনেট ছাড়াই লেনদেন, নোটস, টাস্ক এবং ইন-বিল্ট গেমস কাজ করে; অনলাইন হলেই ব্যাকগ্রাউন্ড অটো-ব্যাকআপ সিঙ্ক হয়।\n" +
                    "• ন্যূনতম অনুমতি (Least Privilege): FynPlay Pro কখনো অপ্রয়োজনীয় ব্রড স্টোরেজ পারমিশন (READ_EXTERNAL_STORAGE) চায় না। কাস্টম অ্যালার্ট সাউন্ড বা ব্যাকআপ ফাইল বাছাই করতে সিস্টেম ফাইল পিকার ব্যবহার করা হয়।\n" +
                    "• রিমাইন্ডার ও নোটিফিকেশন: কেবল আপনার চালু করা বিল/নোট/টাস্ক অ্যালার্টের জন্যই নোটিফিকেশন ও সাউন্ড ব্যবহৃত হয়।"
            } else {
                "Offline Data Safety & Permissions" to
                    "• Credential Hardening: Passwords and PINs are hashed using salted PBKDF2-HMAC-SHA256 (120,000 iterations).\n" +
                    "• Resilient Offline Engine: Accounting, notes, reminders, and offline bot games operate with zero internet dependency; when reconnected, WorkManager syncs pending backups automatically.\n" +
                    "• Least-Privilege Permissions: FynPlay Pro does not request broad legacy storage permissions. Backup import/export and custom reminder audio selection use Android's scoped system document picker.\n" +
                    "• Notifications: Notification permission is requested only if you enable reminders or budget alerts."
            }
        }

        AlertDialog(
            onDismissRequest = { activeDialog = null },
            title = { Text(title, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(onClick = { activeDialog = null }) {
                    Text(if (isBn) "বুঝেছি" else "Got It")
                }
            }
        )
    }
}

@Composable
private fun PolicyMenuRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
