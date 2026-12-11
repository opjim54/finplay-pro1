package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.backup.BackupPhase
import com.example.data.backup.BackupProgressState
import com.example.data.backup.BackupProgressTracker
import com.example.data.backup.BackupScheduleFrequency
import com.example.data.backup.DriveBackupHistoryItem
import com.example.data.backup.DriveConnectionDiagnostics
import com.example.data.local.UserPreferencesState
import com.example.domain.DateTimeUtil
import com.example.i18n.AppLanguage
import com.example.i18n.LocalStrings
import com.example.ui.components.LedgerCard
import com.example.ui.theme.LocalMidnightRoyalColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoogleDriveBackupSection(
    prefs: UserPreferencesState,
    driveBusy: Boolean,
    backupProgress: BackupProgressState,
    driveBackups: List<DriveBackupHistoryItem>,
    driveHistoryLoading: Boolean,
    driveDiagnostics: DriveConnectionDiagnostics?,
    hasActiveEncryptionPassphrase: Boolean,
    onConnectGmailDrive: () -> Unit,
    onReconnectGmailDrive: () -> Unit,
    onSwitchGmailDrive: () -> Unit,
    onDisconnectGmailDrive: () -> Unit,
    onBackupNowToDrive: () -> Unit,
    onRestoreFromDrive: () -> Unit,
    onRefreshDriveHistory: () -> Unit,
    onInspectDriveBackup: (DriveBackupHistoryItem) -> Unit,
    onDeleteDriveBackup: (DriveBackupHistoryItem) -> Unit,
    onToggleAutoBackupOnChange: (Boolean) -> Unit,
    onScheduleChange: (BackupScheduleFrequency) -> Unit,
    onRetentionCountChange: (Int) -> Unit,
    onConfigureEncryption: (enabled: Boolean, passphrase: String, hint: String) -> Unit,
    onUnlockEncryptionPassphrase: (String) -> Unit,
    onRunDiagnostics: () -> Unit,
    onDismissDiagnostics: () -> Unit,
    onRestoreDefaultBackupSettings: () -> Unit,
    onSaveViaDriveApp: () -> Unit,
    onRestoreViaDriveApp: () -> Unit,
    onConnectGmailVault: (email: String, password: String) -> Unit = { _, _ -> }
) {
    val strings = LocalStrings.current
    val royal = LocalMidnightRoyalColors.current
    val isBn = prefs.language == AppLanguage.BANGLA

    var showEncryptionDialog by remember { mutableStateOf(false) }
    var showUnlockPassphraseDialog by remember { mutableStateOf(false) }
    var showRestoreDefaultsConfirm by remember { mutableStateOf(false) }
    var showHistoryExpanded by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember { mutableStateOf(false) }
    var showEmailVaultDialog by remember { mutableStateOf(false) }
    var itemToDelete by remember { mutableStateOf<DriveBackupHistoryItem?>(null) }

    val isConnectedAndAuthorized = prefs.connectedGmail.isNotBlank() && prefs.driveAuthorized
    val needsReauthorization = prefs.connectedGmail.isNotBlank() && !prefs.driveAuthorized

    val statusLabel = when {
        backupProgress.isActive || driveBusy -> if (isBn) "সিঙ্ক হচ্ছে..." else "Syncing..."
        isConnectedAndAuthorized && prefs.pendingCloudSync -> if (isBn) "অনলাইনের অপেক্ষায়" else "Queued Offline"
        isConnectedAndAuthorized -> if (isBn) "সংযুক্ত" else "Connected"
        needsReauthorization -> if (isBn) "অনুমতি প্রয়োজন" else "Action Required"
        else -> if (isBn) "সংযুক্ত নয়" else "Not Connected"
    }

    val statusBadgeBg = when {
        backupProgress.isActive || driveBusy -> MaterialTheme.colorScheme.primaryContainer
        isConnectedAndAuthorized && !prefs.pendingCloudSync -> royal.success.copy(alpha = 0.16f)
        needsReauthorization || prefs.pendingCloudSync -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    val statusBadgeFg = when {
        backupProgress.isActive || driveBusy -> MaterialTheme.colorScheme.onPrimaryContainer
        isConnectedAndAuthorized && !prefs.pendingCloudSync -> royal.success
        needsReauthorization || prefs.pendingCloudSync -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("google_drive_backup_section")
    ) {
        // Header Row: Title + Honest Connection Status Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = when {
                        backupProgress.isActive || driveBusy -> Icons.Default.CloudSync
                        isConnectedAndAuthorized -> Icons.Default.CloudDone
                        needsReauthorization -> Icons.Default.WarningAmber
                        else -> Icons.Default.CloudUpload
                    },
                    contentDescription = strings.googleDriveBackup,
                    tint = if (needsReauthorization) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = strings.googleDriveBackup,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "FynPlay Pro Backups",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = statusBadgeBg
            ) {
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = statusBadgeFg,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Clean Account Summary Surface
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                DriveMetaRow(
                    label = if (isBn) "Google অ্যাকাউন্ট" else "Google Account",
                    value = prefs.connectedGmail.ifBlank { strings.notConnected },
                    highlight = isConnectedAndAuthorized
                )
                DriveMetaRow(
                    label = strings.lastBackupLabel,
                    value = if (prefs.lastDriveBackupAt > 0L) {
                        DateTimeUtil.formatDateTime(prefs.lastDriveBackupAt)
                    } else {
                        strings.neverBackedUp
                    }
                )
                if (prefs.lastDriveBackupStatus.isNotBlank()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 3.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                    Text(
                        text = prefs.lastDriveBackupStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Honest warning if Drive scope is not yet authorized
        if (needsReauthorization) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (isBn) {
                            "Google অ্যাকাউন্ট নির্বাচিত হয়েছে, তবে Google Drive অ্যাক্সেস অনুমতি এখনো সম্পন্ন হয়নি। নিচে 'Reconnect' চাপুন।"
                        } else {
                            "Google account selected, but Drive storage authorization is still required. Tap Reconnect to approve Google Drive access."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        // Honest error banner when last backup failed
        if (prefs.lastBackupError.isNotBlank() && !backupProgress.isActive) {
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drive_last_error_banner")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = prefs.lastBackupError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        // Live Byte-Level Progress Bar Card
        val showProgressCard = backupProgress.isActive ||
            backupProgress.phase == BackupPhase.COMPLETED ||
            backupProgress.phase == BackupPhase.ERROR
        AnimatedVisibility(visible = showProgressCard) {
            Column {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = when (backupProgress.phase) {
                        BackupPhase.COMPLETED -> royal.success.copy(alpha = 0.14f)
                        BackupPhase.ERROR -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("drive_live_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = backupProgress.statusMessage.ifBlank {
                                    when (backupProgress.phase) {
                                        BackupPhase.UPLOADING -> "Uploading to Google Drive..."
                                        BackupPhase.DOWNLOADING -> "Downloading from Google Drive..."
                                        BackupPhase.COMPLETED -> "Google Drive Backup Completed Successfully"
                                        BackupPhase.ERROR -> backupProgress.errorDetail ?: "Backup failed"
                                        else -> "Processing backup..."
                                    }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${backupProgress.percent}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (backupProgress.isIndeterminate && backupProgress.isActive) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        } else {
                            LinearProgressIndicator(
                                progress = { (backupProgress.percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                        }
                        if (backupProgress.totalBytes > 0L) {
                            Text(
                                text = "${BackupProgressTracker.formatBytes(backupProgress.bytesTransferred)} / ${BackupProgressTracker.formatBytes(backupProgress.totalBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Account Connection Controls
        if (prefs.connectedGmail.isBlank()) {
            Button(
                onClick = onConnectGmailDrive,
                enabled = !driveBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("connect_drive_gmail_button")
            ) {
                if (driveBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isBn) "Google অ্যাকাউন্ট যোগ করুন" else "Add Google Account", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = { showEmailVaultDialog = true },
                enabled = !driveBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("connect_gmail_vault_button")
            ) {
                Icon(Icons.Default.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "জিমেইল দিয়ে ক্লাউড ভল্ট সংযোগ" else "Connect via Gmail Cloud Vault",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            if (needsReauthorization) {
                Button(
                    onClick = onReconnectGmailDrive,
                    enabled = !driveBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reconnect_drive_gmail_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isBn) "Google Drive অনুমতি দিন (Reconnect)" else "Reconnect & Approve Google Drive")
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onSwitchGmailDrive,
                    enabled = !driveBusy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("switch_drive_gmail_button")
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.switchGmail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = onDisconnectGmailDrive,
                    enabled = !driveBusy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("disconnect_drive_gmail_button")
                ) {
                    Icon(Icons.Default.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(strings.disconnectGmail, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Primary Backup & Data Recovery Actions
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onBackupNowToDrive,
                enabled = !driveBusy,
                modifier = Modifier
                    .weight(1f)
                    .testTag("drive_backup_now_button")
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBn) "ব্যাকআপ নিন" else "Backup Now", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onRestoreFromDrive,
                enabled = !driveBusy,
                modifier = Modifier
                    .weight(1f)
                    .testTag("drive_restore_now_button")
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isBn) "ডেটা রিকভারি" else "Data Recovery", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Clean Automatic Backup Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = if (isBn) "স্বয়ংক্রিয় ক্লাউড ব্যাকআপ" else "Auto Cloud Backup",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (isBn) {
                        "নতুন হিসাব যোগ হলে ব্যাকগ্রাউন্ডে নিরাপদভাবে সংরক্ষিত হবে"
                    } else {
                        "Saves changes automatically when online"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = prefs.autoBackupOnNewData,
                onCheckedChange = onToggleAutoBackupOnChange,
                modifier = Modifier.testTag("auto_backup_on_change_switch")
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // Collapsible Backup History
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { showHistoryExpanded = !showHistoryExpanded },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isBn) "ব্যাকআপ হিস্ট্রি (${driveBackups.size})" else "Backup History (${driveBackups.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (showHistoryExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onRefreshDriveHistory,
                enabled = !driveHistoryLoading && !driveBusy,
                modifier = Modifier.testTag("refresh_drive_history_button")
            ) {
                if (driveHistoryLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = if (isBn) "হিস্ট্রি রিফ্রেশ করুন" else "Refresh backup history"
                    )
                }
            }
        }

        AnimatedVisibility(visible = showHistoryExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (driveBackups.isEmpty()) {
                    Text(
                        text = if (prefs.connectedGmail.isBlank()) {
                            if (isBn) "ব্যাকআপ হিস্ট্রি দেখতে Google অ্যাকাউন্ট যোগ করুন।" else "Add a Google Account to view saved backups."
                        } else {
                            if (isBn) "কোনো ব্যাকআপ পাওয়া যায়নি। রিফ্রেশ বা Backup Now চাপুন।" else "No backups listed yet. Tap Refresh or Backup Now."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    driveBackups.take(8).forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("drive_history_item_${item.fileId}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val dateStr = when {
                                        item.modifiedAtMillis > 0L -> DateTimeUtil.formatDateTime(item.modifiedAtMillis)
                                        item.modifiedTimeIso.isNotBlank() -> item.modifiedTimeIso.take(19).replace('T', ' ')
                                        else -> item.folderName
                                    }
                                    val sizeStr = if (item.sizeBytes > 0L) BackupProgressTracker.formatBytes(item.sizeBytes) else ""
                                    val tagStr = buildList {
                                        if (sizeStr.isNotBlank()) add(sizeStr)
                                        if (item.encrypted) add("AES-256")
                                        if (item.isLegacy) add("Legacy")
                                    }.joinToString(" • ")
                                    Text(
                                        text = if (tagStr.isNotBlank()) "$dateStr • $tagStr" else dateStr,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { onInspectDriveBackup(item) },
                                    enabled = !driveBusy
                                ) {
                                    Text(if (isBn) "রিস্টোর" else "Restore")
                                }
                                IconButton(
                                    onClick = { itemToDelete = item },
                                    enabled = !driveBusy
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = if (isBn) "ব্যাকআপ মুছুন" else "Delete backup",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Advanced Backup Options (keeps Settings clean!)
        TextButton(
            onClick = { showAdvancedOptions = !showAdvancedOptions },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("toggle_advanced_backup_options")
        ) {
            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = if (isBn) "অ্যাডভান্সড ব্যাকআপ সেটিংস" else "Advanced Backup Options",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (showAdvancedOptions) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(visible = showAdvancedOptions) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isBn) "স্বয়ংক্রিয় ব্যাকআপ শিডিউল" else "Automatic Backup Schedule",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        BackupScheduleFrequency.OFF to (if (isBn) "বন্ধ" else "Off"),
                        BackupScheduleFrequency.DAILY to (if (isBn) "প্রতিদিন" else "Daily"),
                        BackupScheduleFrequency.WEEKLY to (if (isBn) "সাপ্তাহিক" else "Weekly")
                    ).forEach { (freq, label) ->
                        FilterChip(
                            selected = prefs.backupScheduleFrequency == freq,
                            onClick = { onScheduleChange(freq) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("backup_schedule_${freq.name.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isBn) "ব্যাকআপ ভার্সন সংরক্ষণ" else "Keep Recent Versions",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(5, 10, 20).forEach { count ->
                            FilterChip(
                                selected = prefs.backupRetentionCount == count,
                                onClick = { onRetentionCountChange(count) },
                                label = { Text("$count") },
                                modifier = Modifier.testTag("backup_retention_$count")
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (prefs.backupEncryptionEnabled) Icons.Default.EnhancedEncryption else Icons.Default.Shield,
                                contentDescription = null,
                                tint = if (prefs.backupEncryptionEnabled) royal.success else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isBn) "এনক্রিপ্টেড ব্যাকআপ (AES-256)" else "Encrypted Backups (AES-256)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = when {
                                        prefs.backupEncryptionEnabled && !hasActiveEncryptionPassphrase ->
                                            if (isBn) "পাসফ্রেজ আনলক করুন" else "Passphrase locked"
                                        prefs.backupEncryptionEnabled ->
                                            if (prefs.backupPassphraseHint.isNotBlank()) "Hint: ${prefs.backupPassphraseHint}" else "Active"
                                        else ->
                                            if (isBn) "ঐচ্ছিক পাসওয়ার্ড সুরক্ষা" else "Optional passphrase lock"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (prefs.backupEncryptionEnabled && !hasActiveEncryptionPassphrase) {
                                TextButton(
                                    onClick = { showUnlockPassphraseDialog = true },
                                    modifier = Modifier.testTag("unlock_backup_passphrase_button")
                                ) {
                                    Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (isBn) "আনলক" else "Unlock")
                                }
                            }
                            TextButton(
                                onClick = { showEncryptionDialog = true },
                                modifier = Modifier.testTag("configure_backup_encryption_button")
                            ) {
                                Text(
                                    if (prefs.backupEncryptionEnabled) {
                                        if (isBn) "পরিবর্তন" else "Manage"
                                    } else {
                                        if (isBn) "চালু" else "Enable"
                                    }
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onSaveViaDriveApp,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_to_drive_app_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = strings.saveToDriveAppBtn,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onRestoreViaDriveApp,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("restore_from_drive_app_button")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = strings.restoreFromDriveAppBtn,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onRunDiagnostics,
                        enabled = !driveBusy,
                        modifier = Modifier.testTag("drive_diagnostics_button")
                    ) {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "কানেকশন চেক" else "Diagnostics",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    TextButton(
                        onClick = { showRestoreDefaultsConfirm = true },
                        enabled = !driveBusy,
                        modifier = Modifier.testTag("restore_default_backup_settings_button")
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "ডিফল্ট সেটিংস" else "Default Settings",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }

    // Encryption Setup / Disable Dialog
    if (showEncryptionDialog) {
        var passphrase by remember { mutableStateOf("") }
        var confirmPass by remember { mutableStateOf("") }
        var hint by remember { mutableStateOf(prefs.backupPassphraseHint) }
        var errText by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showEncryptionDialog = false },
            title = {
                Text(
                    text = if (isBn) "AES-256 ব্যাকআপ এনক্রিপশন" else "AES-256-GCM Backup Encryption",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) {
                            "আপনার পাসফ্রেজ কখনো Google Drive-এ সংরক্ষিত হয় না। ব্যাকআপ রিস্টোর করতে এই পাসফ্রেজ মনে রাখুন।"
                        } else {
                            "Your passphrase is never saved inside Google Drive archives. You will need it whenever restoring encrypted backups."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = { passphrase = it; errText = null },
                        label = { Text(if (isBn) "পাসফ্রেজ (কমপক্ষে ৬ অক্ষর)" else "Passphrase (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPass,
                        onValueChange = { confirmPass = it; errText = null },
                        label = { Text(if (isBn) "পাসফ্রেজ নিশ্চিত করুন" else "Confirm Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = hint,
                        onValueChange = { hint = it },
                        label = { Text(if (isBn) "ঐচ্ছিক হিন্ট (ডিভাইসে থাকবে)" else "Optional Hint (Local Only)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    errText?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (prefs.backupEncryptionEnabled) {
                        TextButton(
                            onClick = {
                                onConfigureEncryption(false, "", "")
                                showEncryptionDialog = false
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text(if (isBn) "এনক্রিপশন বন্ধ করুন" else "Disable Backup Encryption")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    when {
                        passphrase.trim().length < 6 ->
                            errText = if (isBn) "কমপক্ষে ৬ অক্ষরের পাসফ্রেজ দিন" else "Passphrase must be at least 6 characters"
                        passphrase != confirmPass ->
                            errText = if (isBn) "পাসফ্রেজ মেলেনি" else "Passphrases do not match"
                        else -> {
                            onConfigureEncryption(true, passphrase.trim(), hint.trim())
                            showEncryptionDialog = false
                        }
                    }
                }) {
                    Text(strings.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEncryptionDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // Unlock Session Encryption Passphrase Dialog
    if (showUnlockPassphraseDialog) {
        var pass by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showUnlockPassphraseDialog = false },
            title = { Text(if (isBn) "ব্যাকআপ পাসফ্রেজ আনলক করুন" else "Unlock Backup Passphrase", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (prefs.backupPassphraseHint.isNotBlank()) {
                        Text(
                            text = "Hint: ${prefs.backupPassphraseHint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it; err = null },
                        label = { Text(if (isBn) "এনক্রিপশন পাসফ্রেজ" else "Encryption Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (pass.trim().length < 6) {
                        err = "Enter at least 6 characters"
                    } else {
                        onUnlockEncryptionPassphrase(pass.trim())
                        showUnlockPassphraseDialog = false
                    }
                }) { Text(if (isBn) "আনলক" else "Unlock") }
            },
            dismissButton = {
                TextButton(onClick = { showUnlockPassphraseDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    // Delete Specific Drive Backup Confirmation
    itemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text(if (isBn) "Google Drive ব্যাকআপ মুছবেন?" else "Delete Drive Backup?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = if (isBn) {
                        "\"${target.fileName}\" ফাইলটি আপনার Google Drive থেকে স্থায়ীভাবে মুছে ফেলা হবে।"
                    } else {
                        "Permanently delete \"${target.fileName}\" from your Google Drive?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDriveBackup(target)
                        itemToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(if (isBn) "মুছুন" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) { Text(strings.cancel) }
            }
        )
    }

    // Restore Default Backup Settings Confirmation
    if (showRestoreDefaultsConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreDefaultsConfirm = false },
            title = { Text(if (isBn) "ব্যাকআপ সেটিংস ডিফল্ট করবেন?" else "Restore Default Backup Settings?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = if (isBn) {
                        "অটো-ব্যাকআপ চালু, ডেইলি শিডিউল, ১০ ভার্সন সংরক্ষণ এবং এনক্রিপশন বন্ধ করে ডিফল্ট অবস্থায় ফেরানো হবে। আপনার সংযুক্ত Google অ্যাকাউন্ট ও ডেটা নিরাপদ থাকবে।"
                    } else {
                        "This resets Auto Backup to ON, Schedule to Daily, Version Retention to 10, and disables optional encryption. Your connected Google account and financial data remain untouched."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRestoreDefaultBackupSettings()
                    showRestoreDefaultsConfirm = false
                }) {
                    Text(if (isBn) "রিসেট করুন" else "Restore Defaults")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDefaultsConfirm = false }) { Text(strings.cancel) }
            }
        )
    }

    // Connection Diagnostics Modal
    driveDiagnostics?.let { diag ->
        AlertDialog(
            onDismissRequest = onDismissDiagnostics,
            title = {
                Text(
                    text = if (isBn) "Google Drive কানেকশন ডায়াগনস্টিক" else "Google Drive Diagnostics",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DiagnosticRow("Google Play Services", diag.playServicesAvailable)
                    DiagnosticRow("OAuth Client Config", diag.webClientConfigured)
                    DiagnosticRow("Internet Connection", diag.networkOnline)
                    DiagnosticRow(
                        label = "Google Account (${diag.connectedEmail.ifBlank { "None" }})",
                        passed = diag.googleAccountSignedIn
                    )
                    DiagnosticRow("Drive OAuth Scope Granted", diag.driveScopeGranted)
                    DiagnosticRow("Google Drive API Reachable", diag.driveApiReachable)
                    DiagnosticRow(
                        label = "FynPlay Pro Backups Folder (${diag.backupCountOnDrive} files)",
                        passed = diag.backupFolderExists
                    )
                    if (diag.lastErrorMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = diag.lastErrorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = onDismissDiagnostics) {
                    Text(if (isBn) "ঠিক আছে" else "Close")
                }
            }
        )
    }

    // Gmail Cloud Vault Direct Sign-In Dialog
    if (showEmailVaultDialog) {
        var gmail by remember { mutableStateOf(prefs.connectedGmail) }
        var vaultPass by remember { mutableStateOf("") }
        var formErr by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showEmailVaultDialog = false },
            title = {
                Text(
                    text = if (isBn) "জিমেইল ক্লাউড ভল্ট সংযোগ" else "Connect Gmail Cloud Vault",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isBn) {
                            "আপনার জিমেইল এবং একটি ব্যাকআপ পাসওয়ার্ড দিন। অটো ব্যাকআপ ও ডেটা রিকভারি নিরাপদভাবে ক্লাউডে সংরক্ষিত থাকবে।"
                        } else {
                            "Sign in or register your Gmail with a vault password for automatic cloud backup & instant recovery on any device."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = gmail,
                        onValueChange = { gmail = it; formErr = null },
                        label = { Text(if (isBn) "জিমেইল ঠিকানা" else "Gmail Address") },
                        placeholder = { Text("name@gmail.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gmail_vault_email_input")
                    )
                    OutlinedTextField(
                        value = vaultPass,
                        onValueChange = { vaultPass = it; formErr = null },
                        label = { Text(if (isBn) "পাসওয়ার্ড (কমপক্ষে ৬ অক্ষর)" else "Vault Password (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gmail_vault_password_input")
                    )
                    formErr?.let {
                        Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleanMail = gmail.trim()
                        val cleanPass = vaultPass.trim()
                        when {
                            !cleanMail.contains("@") || !cleanMail.contains(".") ->
                                formErr = if (isBn) "সঠিক জিমেইল ঠিকানা দিন" else "Enter a valid Gmail address"
                            cleanPass.length < 6 ->
                                formErr = if (isBn) "কমপক্ষে ৬ অক্ষরের পাসওয়ার্ড দিন" else "Password must be at least 6 characters"
                            else -> {
                                onConnectGmailVault(cleanMail, cleanPass)
                                showEmailVaultDialog = false
                            }
                        }
                    },
                    modifier = Modifier.testTag("gmail_vault_connect_confirm")
                ) {
                    Text(if (isBn) "সংযোগ করুন" else "Connect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmailVaultDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun DriveMetaRow(
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    passed: Boolean
) {
    val royal = LocalMidnightRoyalColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (passed) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = if (passed) royal.success else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
    }
}
